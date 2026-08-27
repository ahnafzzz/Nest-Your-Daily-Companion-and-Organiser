from pathlib import Path
import base64
import sys
import threading

import httpx
import pytest
from sqlalchemy.pool import StaticPool
from sqlmodel import Session, SQLModel, create_engine, select

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from database import get_session
from main import create_app
from models import (
    BrainDumpResponse,
    Conversation,
    ConversationMessage,
    EmotionRecord,
    OrganizerEventResponse,
    OrganizerMemoryResponse,
    OrganizerTaskResponse,
    SessionCandidate,
)
from services.companion import CompanionUnavailable
from services.emotion import EmotionSignal
from services.organizer import OrganizerInvalidOutput, OrganizerService, OrganizerUnavailable
from services.voice_companion import (
    MODEL_ID as VOICE_MODEL_ID,
    NEST_VOICE_SYSTEM_PROMPT,
    VoiceCompanionUnavailable,
    VoiceCompanionService,
)
from services.speech import SttFailed, SttUnavailable, TtsUnavailable


class MockCompanion:
    def __init__(self, reply="That sounds heavy. Which part feels least prepared?"):
        self.reply = reply
        self.contexts = []

    def generate_reply(self, recent_messages, emotion_summary):
        self.contexts.append((recent_messages, emotion_summary))
        return self.reply


class FailingCompanion:
    def generate_reply(self, recent_messages, emotion_summary):
        raise CompanionUnavailable("The local Nest companion model is unavailable")


class FailOnceCompanion(MockCompanion):
    def __init__(self):
        super().__init__()
        self.failed = False

    def generate_reply(self, recent_messages, emotion_summary):
        if not self.failed:
            self.failed = True
            raise CompanionUnavailable("cold model")
        return super().generate_reply(recent_messages, emotion_summary)


class MockEmotion:
    def classify(self, text):
        return EmotionSignal("nervousness", {"nervousness": 0.81, "fear": 0.72})


class CountingEmotion(MockEmotion):
    def __init__(self):
        self.calls = 0

    def classify(self, text):
        self.calls += 1
        return super().classify(text)


class CapturingEmotion(MockEmotion):
    def __init__(self):
        self.inputs = []

    def classify(self, text):
        self.inputs.append(text)
        return super().classify(text)


class FailingEmotion:
    def classify(self, text):
        raise RuntimeError("classifier failed")


class MockOrganizer:
    def organize(self, source_text):
        return BrainDumpResponse(
            brain_dump_id="stable-brain-dump-id",
            source_text=source_text,
            tasks=[
                OrganizerTaskResponse(
                    id="task-1", title="Submit report", due_at=None, priority="high"
                )
            ],
            events=[
                OrganizerEventResponse(
                    id="event-1", title="Project meeting", start_at=1_800_000_000_000
                )
            ],
            memories=[
                OrganizerMemoryResponse(
                    id="memory-1", content="Mina prefers email", category="people"
                )
            ],
            unresolved=[],
        )


class InvalidOrganizer:
    def organize(self, source_text):
        raise OrganizerInvalidOutput("The organizer returned invalid structured data")


class FailingOrganizer:
    def organize(self, source_text):
        raise OrganizerUnavailable("The local Nest organizer model is unavailable")


class AmbiguousOrganizer:
    def organize(self, source_text):
        return BrainDumpResponse(
            brain_dump_id="ambiguous-id",
            source_text=source_text,
            tasks=[],
            events=[OrganizerEventResponse(id="event-ambiguous", title="Meet Alex")],
            memories=[],
            unresolved=["Event 'Meet Alex' needs a specific date and time."],
        )


class MockSpeech:
    def __init__(self):
        self.transcription_calls = 0

    def transcribe(self, audio):
        self.transcription_calls += 1
        return "Hello Nest"

    def synthesize(self, text):
        return b"RIFF" + bytes(64)

    def stt_available(self):
        return True

    def tts_available(self):
        return True


class FailingSpeech:
    def transcribe(self, audio):
        raise SttUnavailable("missing")

    def synthesize(self, text):
        raise TtsUnavailable("missing")

    def stt_available(self):
        return False

    def tts_available(self):
        return False


class MockVoice:
    def __init__(self, reply="Hello from local Nest voice."):
        self.reply = reply
        self.contexts = []

    def generate_reply(self, recent_messages, emotion_summary=None):
        self.contexts.append((recent_messages, emotion_summary))
        return self.reply


class FailOnceVoice(MockVoice):
    def __init__(self):
        super().__init__()
        self.failed = False

    def generate_reply(self, recent_messages, emotion_summary=None):
        if not self.failed:
            self.failed = True
            raise VoiceCompanionUnavailable("cold voice model")
        return super().generate_reply(recent_messages, emotion_summary)


class MockVoiceRuntime:
    def __init__(self, voice=None):
        self.voice = voice or MockVoice()
        self.prepare_calls = 0
        self.begin_calls = 0
        self.finish_calls = 0
        self.end_calls = 0
        self.shutdown_calls = 0
        self.state = "available"

    def prepare_session(self, conversation_id):
        self.prepare_calls += 1

    def begin_turn(self, conversation_id):
        self.begin_calls += 1
        return self.voice

    def finish_turn(self, conversation_id):
        self.finish_calls += 1

    def end_session(self, conversation_id):
        self.end_calls += 1

    def shutdown(self):
        self.shutdown_calls += 1


class MockSessionAnalysis:
    def __init__(self):
        self.calls = []
        self.called = threading.Event()

    def analyze_and_persist(self, session, conversation_id, context=None):
        self.calls.append((conversation_id, context))
        self.called.set()
        return None


def make_client(companion=None, emotion=None, organizer=None, speech=None, voice_runtime=None, analysis=None):
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    SQLModel.metadata.create_all(engine)
    app = create_app(
        companion or MockCompanion(),
        emotion or MockEmotion(),
        organizer or MockOrganizer(),
        speech or MockSpeech(),
        voice_runtime or MockVoiceRuntime(),
        analysis or MockSessionAnalysis(),
        engine,
    )

    async def test_session():
        with Session(engine) as session:
            yield session

    app.dependency_overrides[get_session] = test_session
    return app, engine


@pytest.fixture
def anyio_backend():
    return "asyncio"


def client_for(app):
    return httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app),
        base_url="http://testserver",
    )


@pytest.mark.anyio
async def test_health_succeeds_without_models():
    app, _ = make_client(FailingCompanion(), FailingEmotion())
    async with client_for(app) as client:
        response = await client.get("/api/v1/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"
    assert response.json()["core"] == "unavailable"
    assert response.json()["voice"] == "available"


@pytest.mark.anyio
async def test_message_rejects_blank_input():
    app, _ = make_client()
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/message",
            json={"conversation_id": "conversation-1", "message": "   "},
        )
    assert response.status_code == 422


@pytest.mark.anyio
async def test_message_returns_structured_response_with_mocked_companion():
    app, _ = make_client()
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/message",
            json={"conversation_id": "conversation-1", "message": "I'm anxious."},
        )
    assert response.status_code == 200
    body = response.json()
    assert body["conversation_id"] == "conversation-1"
    assert body["message"]["role"] == "ASSISTANT"
    assert body["emotion_signal"]["primary"] == "nervousness"


@pytest.mark.anyio
async def test_emotion_failure_does_not_fail_chat():
    app, _ = make_client(emotion=FailingEmotion())
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/message",
            json={"conversation_id": "conversation-1", "message": "This is difficult."},
        )
    assert response.status_code == 200
    assert response.json()["emotion_signal"] is None


@pytest.mark.anyio
async def test_companion_failure_returns_structured_503():
    app, _ = make_client(companion=FailingCompanion())
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/message",
            json={"conversation_id": "conversation-1", "message": "Hello Nest"},
        )
    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "COMPANION_UNAVAILABLE"


@pytest.mark.anyio
async def test_conversation_history_and_emotion_are_stored_in_order():
    companion = MockCompanion()
    app, engine = make_client(companion=companion)
    async with client_for(app) as client:
        await client.post(
            "/api/v1/nest/message",
            json={"conversation_id": "same-id", "message": "I present Friday."},
        )
        await client.post(
            "/api/v1/nest/message",
            json={"conversation_id": "same-id", "message": "I'm not prepared."},
        )

    with Session(engine) as session:
        messages = session.exec(
            select(ConversationMessage).order_by(ConversationMessage.id)
        ).all()
        emotions = session.exec(select(EmotionRecord)).all()

    assert [(message.role, message.content) for message in messages] == [
        ("USER", "I present Friday."),
        ("ASSISTANT", companion.reply),
        ("USER", "I'm not prepared."),
        ("ASSISTANT", companion.reply),
    ]
    assert len(emotions) == 2
    second_context = companion.contexts[1][0]
    assert second_context[0]["content"] == "I present Friday."
    assert second_context[-1]["content"] == "I'm not prepared."


@pytest.mark.anyio
async def test_voice_turn_uses_voice_companion_not_core_and_returns_audio():
    core = MockCompanion(reply="WRONG CORE RESPONSE")
    voice = MockVoice(reply="Hello from local Nest voice.")
    runtime = MockVoiceRuntime(voice)
    emotion = CapturingEmotion()
    app, engine = make_client(companion=core, voice_runtime=runtime, emotion=emotion)
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/voice-turn",
            data={
                "conversation_id": "voice-conversation",
                "client_request_id": "voice-turn-1",
            },
            files={"audio": ("turn.wav", b"RIFF" + bytes(64), "audio/wav")},
        )

    assert response.status_code == 200
    body = response.json()
    assert body["conversation_id"] == "voice-conversation"
    assert body["transcript"] == "Hello Nest"
    assert body["message"] == {"role": "ASSISTANT", "content": "Hello from local Nest voice."}
    assert base64.b64decode(body["audio_base64"]).startswith(b"RIFF")
    with Session(engine) as session:
        messages = session.exec(
            select(ConversationMessage).order_by(ConversationMessage.id)
        ).all()
    assert [(message.role, message.content) for message in messages] == [
        ("USER", "Hello Nest"),
        ("ASSISTANT", "Hello from local Nest voice."),
    ]
    assert len(voice.contexts) == 1
    assert core.contexts == []
    assert emotion.inputs == ["Hello Nest"]
    assert runtime.begin_calls == 1
    assert runtime.finish_calls == 1


@pytest.mark.anyio
async def test_voice_retry_reuses_recognized_transcript_without_retranscribing():
    speech = MockSpeech()
    app, engine = make_client(
        speech=speech,
        voice_runtime=MockVoiceRuntime(FailOnceVoice()),
    )
    form = {
        "conversation_id": "voice-retry",
        "client_request_id": "voice-retry-request",
    }
    async with client_for(app) as client:
        failed = await client.post(
            "/api/v1/nest/voice-turn",
            data=form,
            files={"audio": ("turn.wav", b"RIFF" + bytes(64), "audio/wav")},
        )
        retried = await client.post(
            "/api/v1/nest/voice-turn",
            data={**form, "transcript": failed.json()["detail"]["transcript"]},
        )

    assert failed.status_code == 503
    assert retried.status_code == 200
    assert speech.transcription_calls == 1
    with Session(engine) as session:
        messages = session.exec(
            select(ConversationMessage).where(
                ConversationMessage.conversation_id == "voice-retry"
            )
        ).all()
    assert [message.role for message in messages] == ["USER", "ASSISTANT"]


@pytest.mark.anyio
async def test_voice_session_start_and_end_use_lifecycle_controller():
    runtime = MockVoiceRuntime()
    app, _ = make_client(voice_runtime=runtime)
    async with client_for(app) as client:
        started = await client.post("/api/v1/nest/voice-session/voice-1/start")
        ended = await client.post("/api/v1/nest/voice-session/voice-1/end")
    assert started.status_code == 200
    assert started.json()["status"] == "ready"
    assert ended.status_code == 200
    assert ended.json()["status"] == "ending"
    assert runtime.prepare_calls == 1
    assert runtime.end_calls == 1


@pytest.mark.anyio
async def test_analysis_trigger_is_shared_by_text_and_voice_and_returns_immediately():
    analysis = MockSessionAnalysis()
    app, _ = make_client(analysis=analysis)
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/conversations/text-1/analyze",
            json={
                "conversation_type": "TEXT",
                "title": "Study plan",
                "profile_goals": ["Study consistently"],
                "existing_tasks": [],
                "existing_events": [],
                "existing_memories": [],
            },
        )
    assert response.status_code == 202
    assert response.json() == {"conversation_id": "text-1", "status": "ANALYZING"}
    assert analysis.called.wait(1)
    assert analysis.calls[0][0] == "text-1"
    assert analysis.calls[0][1].profile_goals == ["Study consistently"]


@pytest.mark.anyio
async def test_candidate_review_state_is_idempotent_and_filtered():
    app, engine = make_client()
    with Session(engine) as session:
        session.add(Conversation(id="candidate-conversation"))
        session.add(SessionCandidate(
            id="candidate-1",
            conversation_id="candidate-conversation",
            candidate_type="TASK",
            content="Finish slides",
        ))
        session.commit()
    async with client_for(app) as client:
        pending = await client.get(
            "/api/v1/nest/session-candidates?conversation_id=candidate-conversation&state=PENDING"
        )
        approved = await client.post(
            "/api/v1/nest/session-candidates/candidate-1/state",
            json={"state": "APPROVED"},
        )
        repeated = await client.post(
            "/api/v1/nest/session-candidates/candidate-1/state",
            json={"state": "APPROVED"},
        )
        no_longer_pending = await client.get(
            "/api/v1/nest/session-candidates?conversation_id=candidate-conversation&state=PENDING"
        )
    assert pending.status_code == 200 and len(pending.json()) == 1
    assert approved.status_code == repeated.status_code == 200
    assert no_longer_pending.json() == []


@pytest.mark.anyio
async def test_retry_after_model_failure_does_not_duplicate_user_context():
    companion = FailOnceCompanion()
    emotion = CountingEmotion()
    app, engine = make_client(companion=companion, emotion=emotion)
    body = {
        "conversation_id": "retry-conversation",
        "message": "Hello Nest",
        "client_request_id": "stable-request-id",
    }
    async with client_for(app) as client:
        first = await client.post("/api/v1/nest/message", json=body)
        second = await client.post("/api/v1/nest/message", json=body)
        third = await client.post("/api/v1/nest/message", json=body)
    assert first.status_code == 503
    assert second.status_code == 200
    assert third.status_code == 200
    with Session(engine) as session:
        messages = session.exec(select(ConversationMessage)).all()
        emotions = session.exec(select(EmotionRecord)).all()
    assert [(item.role, item.content) for item in messages] == [
        ("USER", "Hello Nest"),
        ("ASSISTANT", companion.reply),
    ]
    assert emotion.calls == 1
    assert len(emotions) == 1


@pytest.mark.anyio
async def test_brain_dump_rejects_blank_input():
    app, _ = make_client()
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/brain-dump", json={"source_text": "   "}
        )
    assert response.status_code == 422


@pytest.mark.anyio
async def test_brain_dump_returns_mixed_structured_result():
    app, _ = make_client()
    source = "Submit my report, attend the project meeting, and remember Mina prefers email."
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/brain-dump", json={"source_text": source}
        )
    assert response.status_code == 200
    body = response.json()
    assert body["source_text"] == source
    assert body["tasks"][0]["title"] == "Submit report"
    assert body["events"][0]["start_at"] == 1_800_000_000_000
    assert body["memories"][0]["category"] == "people"


@pytest.mark.anyio
async def test_brain_dump_preserves_ambiguous_event_time():
    app, _ = make_client(organizer=AmbiguousOrganizer())
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/brain-dump", json={"source_text": "Meet Alex sometime."}
        )
    assert response.status_code == 200
    body = response.json()
    assert body["events"][0]["start_at"] is None
    assert body["unresolved"]


@pytest.mark.anyio
async def test_invalid_organizer_output_returns_structured_502():
    app, _ = make_client(organizer=InvalidOrganizer())
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/brain-dump", json={"source_text": "Remember this."}
        )
    assert response.status_code == 502
    assert response.json()["detail"]["code"] == "ORGANIZER_INVALID_OUTPUT"


@pytest.mark.anyio
async def test_unavailable_organizer_returns_structured_503():
    app, _ = make_client(organizer=FailingOrganizer())
    async with client_for(app) as client:
        response = await client.post(
            "/api/v1/nest/brain-dump", json={"source_text": "Remember this."}
        )
    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "ORGANIZER_UNAVAILABLE"


@pytest.mark.anyio
async def test_voice_transcription_and_synthesis_are_structured():
    app, _ = make_client()
    async with client_for(app) as client:
        transcript = await client.post(
            "/api/v1/voice/transcribe", files={"audio": ("turn.wav", b"RIFF" + bytes(64), "audio/wav")}
        )
        speech = await client.post("/api/v1/voice/synthesize", json={"text": "Hello"})
    assert transcript.status_code == 200
    assert transcript.json() == {"transcript": "Hello Nest"}
    assert speech.status_code == 200
    assert speech.headers["content-type"] == "audio/wav"


@pytest.mark.anyio
async def test_stt_and_tts_unavailable_are_distinct():
    app, _ = make_client(speech=FailingSpeech())
    async with client_for(app) as client:
        stt = await client.post(
            "/api/v1/voice/transcribe", files={"audio": ("turn.wav", b"RIFF" + bytes(64), "audio/wav")}
        )
        tts = await client.post("/api/v1/voice/synthesize", json={"text": "Hello"})
    assert stt.status_code == 503
    assert stt.json()["detail"]["code"] == "STT_UNAVAILABLE"
    assert tts.status_code == 503
    assert tts.json()["detail"]["code"] == "TTS_UNAVAILABLE"


def test_malformed_model_json_is_rejected_before_response_or_persistence():
    with pytest.raises(OrganizerInvalidOutput):
        OrganizerService()._validate_result("Remember this", "not valid json")


def test_organizer_reuses_nest_core_qwen_endpoint():
    service = OrganizerService(endpoint="http://127.0.0.1:8080/v1/chat/completions")
    assert service.model == "Qwen/Qwen3.5-4B"
    assert service.endpoint == "http://127.0.0.1:8080/v1/chat/completions"


def test_voice_service_has_independent_smollm_boundary_and_spoken_prompt():
    service = VoiceCompanionService(endpoint="http://127.0.0.1:8081/v1/chat/completions")
    assert service.model == VOICE_MODEL_ID == "HuggingFaceTB/SmolLM3-3B"
    assert service.endpoint == "http://127.0.0.1:8081/v1/chat/completions"
    assert "speaking aloud" in NEST_VOICE_SYSTEM_PROMPT
    assert "one to three short sentences" in NEST_VOICE_SYSTEM_PROMPT


def test_identical_source_produces_stable_ids_for_duplicate_prevention():
    service = OrganizerService()
    raw = '{"tasks":[{"title":"Submit report","description":null,"due_at":null,"priority":null}],"events":[],"memories":[],"unresolved":[]}'
    first = service._validate_result("Submit report", raw)
    second = service._validate_result("Submit   report", raw)
    assert first.brain_dump_id == second.brain_dump_id
    assert first.tasks[0].id == second.tasks[0].id


def test_null_strings_and_invented_priority_are_removed():
    raw = '{"tasks":[{"title":"Submit report","description":null,"due_at":"null","priority":"medium"}],"events":[{"title":"Meeting","description":null,"start_at":"null","end_at":"none","location":"null"}],"memories":[],"unresolved":["null"]}'
    result = OrganizerService()._validate_result("Submit report and attend a meeting.", raw)
    assert result.tasks[0].priority is None
    assert result.tasks[0].due_at is None
    assert result.events[0].start_at is None
    assert result.events[0].end_at is None
    assert result.events[0].location is None
    assert "null" not in result.unresolved
