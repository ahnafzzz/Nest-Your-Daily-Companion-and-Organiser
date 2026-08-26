from pathlib import Path
import sys

import httpx
import pytest
from sqlalchemy.pool import StaticPool
from sqlmodel import Session, SQLModel, create_engine, select

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from database import get_session
from main import create_app
from models import (
    BrainDumpResponse,
    ConversationMessage,
    EmotionRecord,
    OrganizerEventResponse,
    OrganizerMemoryResponse,
    OrganizerTaskResponse,
)
from services.companion import CompanionUnavailable
from services.emotion import EmotionSignal
from services.organizer import OrganizerInvalidOutput, OrganizerService, OrganizerUnavailable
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
    def transcribe(self, audio):
        return "Hello Nest"

    def synthesize(self, text):
        return b"RIFF" + bytes(64)


class FailingSpeech:
    def transcribe(self, audio):
        raise SttUnavailable("missing")

    def synthesize(self, text):
        raise TtsUnavailable("missing")


def make_client(companion=None, emotion=None, organizer=None, speech=None):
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
    assert response.json()["companion"] == "unavailable"
    assert response.json()["organizer"] == "unavailable"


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
