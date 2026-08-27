import asyncio
import base64
from concurrent.futures import ThreadPoolExecutor
from contextlib import asynccontextmanager
import logging
import os
import time
import threading

from fastapi import Depends, FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import Response
from sqlmodel import Session, select

from database import create_db_and_tables, engine, get_session
from models import (
    BrainDumpRequest,
    BrainDumpResponse,
    ConversationInsightsResponse,
    FeedResponse,
    HealthResponse,
    NestMessageRequest,
    NestMessageResponse,
    SessionAnalysisRequest,
    SessionAnalysisTriggerResponse,
    SessionCandidate,
    SessionCandidateResponse,
    SessionCandidateStateRequest,
    SynthesisRequest,
    TranscriptionResponse,
    VoiceSessionResponse,
    VoiceTurnResponse,
    utc_now,
)
from services.companion import CompanionService, CompanionUnavailable
from services.emotion import EmotionService
from services.orchestrator import NestOrchestrator
from services.organizer import OrganizerInvalidOutput, OrganizerService, OrganizerUnavailable
from services.speech import SpeechService, SttFailed, SttUnavailable, TtsFailed, TtsUnavailable
from services.voice_companion import VoiceCompanionUnavailable
from services.voice_orchestrator import VoiceOrchestrator
from services.voice_runtime import VoiceRuntimeController, VoiceRuntimeUnavailable
from services.session_analysis import (
    SessionAnalysisInvalid,
    SessionAnalysisService,
    SessionAnalysisUnavailable,
    conversation_aggregates,
    feed_from_insights,
)

logger = logging.getLogger("uvicorn.error")


async def run_model_call(function, *args):
    # A short-lived executor prevents Python 3.14's default executor from retaining stale
    # worker state across repeated ASGI event loops in the backend test/runtime environment.
    executor = ThreadPoolExecutor(max_workers=1, thread_name_prefix="nest-runtime")
    try:
        return await asyncio.get_running_loop().run_in_executor(executor, function, *args)
    finally:
        executor.shutdown(wait=False, cancel_futures=True)


@asynccontextmanager
async def lifespan(application: FastAPI):
    create_db_and_tables()
    if os.getenv("EMOTION_PRELOAD", "true").lower() == "true":
        started = time.monotonic()
        preload = getattr(application.state.emotion_service, "preload", None)
        if preload is not None:
            available = await run_model_call(preload)
            logger.info(
                "Emotion runtime preload %s in %.2fs",
                "completed" if available else "unavailable",
                time.monotonic() - started,
            )
    try:
        yield
    finally:
        shutdown_voice = getattr(application.state.voice_runtime_controller, "shutdown", None)
        if shutdown_voice is not None:
            await run_model_call(shutdown_voice)


def create_app(
    companion_service: CompanionService | None = None,
    emotion_service: EmotionService | None = None,
    organizer_service: OrganizerService | None = None,
    speech_service: SpeechService | None = None,
    voice_runtime_controller: VoiceRuntimeController | None = None,
    session_analysis_service: SessionAnalysisService | None = None,
    database_engine=engine,
) -> FastAPI:
    application = FastAPI(title="Nest Backend", version="1.0.0", lifespan=lifespan)
    application.state.companion_service = companion_service or CompanionService()
    application.state.emotion_service = emotion_service or EmotionService()
    application.state.organizer_service = organizer_service or OrganizerService()
    application.state.speech_service = speech_service or SpeechService()
    application.state.voice_runtime_controller = voice_runtime_controller or VoiceRuntimeController()
    application.state.session_analysis_service = session_analysis_service or SessionAnalysisService()
    application.state.database_engine = database_engine
    application.state.active_session_analyses = set()
    application.state.session_analysis_lock = threading.Lock()

    def analyze_completed_session(conversation_id: str, context: SessionAnalysisRequest):
        try:
            with Session(application.state.database_engine) as analysis_session:
                application.state.session_analysis_service.analyze_and_persist(
                    analysis_session, conversation_id, context
                )
            logger.info("session_analysis stage=COMPLETE conversation_id=%s", conversation_id)
        except (SessionAnalysisUnavailable, SessionAnalysisInvalid) as exc:
            logger.warning(
                "session_analysis stage=FAILED code=%s conversation_id=%s",
                type(exc).__name__,
                conversation_id,
            )
        except Exception as exc:
            logger.warning(
                "session_analysis stage=FAILED code=%s conversation_id=%s",
                type(exc).__name__,
                conversation_id,
            )
        finally:
            with application.state.session_analysis_lock:
                application.state.active_session_analyses.discard(conversation_id)

    @application.get("/api/v1/health", response_model=HealthResponse)
    async def get_health():
        core_check = getattr(application.state.companion_service, "is_available", lambda: False)
        emotion_check = getattr(application.state.emotion_service, "is_available", lambda: False)
        speech = application.state.speech_service
        return HealthResponse(
            status="ok",
            service="Nest Backend",
            core="available" if core_check() else "unavailable",
            voice=application.state.voice_runtime_controller.state,
            emotion="available" if emotion_check() else "unavailable",
            stt="available" if speech.stt_available() else "unavailable",
            tts="available" if speech.tts_available() else "unavailable",
        )

    @application.post(
        "/api/v1/nest/voice-session/{conversation_id}/start",
        response_model=VoiceSessionResponse,
    )
    async def start_voice_session(conversation_id: str):
        try:
            await run_model_call(
                application.state.voice_runtime_controller.prepare_session,
                conversation_id,
            )
        except VoiceRuntimeUnavailable as exc:
            raise HTTPException(
                status_code=503,
                detail={"code": "VOICE_MODEL_UNAVAILABLE"},
            ) from exc
        return VoiceSessionResponse(conversation_id=conversation_id, status="ready")

    @application.post(
        "/api/v1/nest/voice-session/{conversation_id}/end",
        response_model=VoiceSessionResponse,
    )
    async def end_voice_session(conversation_id: str):
        application.state.voice_runtime_controller.end_session(conversation_id)
        return VoiceSessionResponse(conversation_id=conversation_id, status="ending")

    @application.post(
        "/api/v1/nest/conversations/{conversation_id}/analyze",
        response_model=SessionAnalysisTriggerResponse,
        status_code=202,
    )
    async def analyze_session(conversation_id: str, payload: SessionAnalysisRequest):
        with application.state.session_analysis_lock:
            if conversation_id in application.state.active_session_analyses:
                return SessionAnalysisTriggerResponse(
                    conversation_id=conversation_id, status="ANALYZING"
                )
            application.state.active_session_analyses.add(conversation_id)
        threading.Thread(
            target=analyze_completed_session,
            args=(conversation_id, payload),
            name=f"nest-session-analysis-{conversation_id[:8]}",
            daemon=True,
        ).start()
        return SessionAnalysisTriggerResponse(
            conversation_id=conversation_id, status="ANALYZING"
        )

    @application.get("/api/v1/nest/session-insights", response_model=ConversationInsightsResponse)
    async def get_session_insights(session: Session = Depends(get_session)):
        return conversation_aggregates(session)

    @application.get(
        "/api/v1/nest/session-candidates",
        response_model=list[SessionCandidateResponse],
    )
    async def get_session_candidates(
        conversation_id: str | None = None,
        state: str = "PENDING",
        session: Session = Depends(get_session),
    ):
        query = select(SessionCandidate).where(SessionCandidate.state == state)
        if conversation_id:
            query = query.where(SessionCandidate.conversation_id == conversation_id)
        rows = session.exec(query.order_by(SessionCandidate.created_at.desc())).all()
        return [SessionCandidateResponse.model_validate(row, from_attributes=True) for row in rows]

    @application.post(
        "/api/v1/nest/session-candidates/{candidate_id}/state",
        response_model=SessionCandidateResponse,
    )
    async def update_session_candidate(
        candidate_id: str,
        payload: SessionCandidateStateRequest,
        session: Session = Depends(get_session),
    ):
        candidate = session.get(SessionCandidate, candidate_id)
        if candidate is None:
            raise HTTPException(status_code=404, detail={"code": "CANDIDATE_NOT_FOUND"})
        if candidate.state == "PENDING":
            candidate.state = payload.state
            candidate.updated_at = utc_now()
            session.add(candidate)
            session.commit()
            session.refresh(candidate)
        elif candidate.state != payload.state:
            raise HTTPException(status_code=409, detail={"code": "CANDIDATE_ALREADY_REVIEWED"})
        return SessionCandidateResponse.model_validate(candidate, from_attributes=True)

    @application.get("/api/v1/nest/feed", response_model=FeedResponse)
    async def get_feed(session: Session = Depends(get_session)):
        return feed_from_insights(session)

    @application.post("/api/v1/voice/transcribe", response_model=TranscriptionResponse)
    async def transcribe_voice(audio: UploadFile = File(...)):
        data = await audio.read(10 * 1024 * 1024 + 1)
        if len(data) > 10 * 1024 * 1024:
            raise HTTPException(status_code=413, detail={"code": "AUDIO_TOO_LARGE"})
        try:
            transcript = await run_model_call(application.state.speech_service.transcribe, data)
            return TranscriptionResponse(transcript=transcript)
        except SttUnavailable as exc:
            raise HTTPException(status_code=503, detail={"code": "STT_UNAVAILABLE", "message": str(exc)}) from exc
        except SttFailed as exc:
            raise HTTPException(status_code=502, detail={"code": "STT_FAILED", "message": str(exc)}) from exc

    @application.post("/api/v1/voice/synthesize")
    async def synthesize_voice(payload: SynthesisRequest):
        try:
            audio = await run_model_call(application.state.speech_service.synthesize, payload.text)
            return Response(content=audio, media_type="audio/wav")
        except TtsUnavailable as exc:
            raise HTTPException(status_code=503, detail={"code": "TTS_UNAVAILABLE", "message": str(exc)}) from exc
        except TtsFailed as exc:
            raise HTTPException(status_code=502, detail={"code": "TTS_FAILED", "message": str(exc)}) from exc

    @application.post("/api/v1/nest/message", response_model=NestMessageResponse)
    async def post_nest_message(
        payload: NestMessageRequest,
        session: Session = Depends(get_session),
    ):
        orchestrator = NestOrchestrator(
            application.state.companion_service,
            application.state.emotion_service,
        )
        try:
            return orchestrator.handle_message(session, payload)
        except CompanionUnavailable as exc:
            raise HTTPException(
                status_code=503,
                detail={"code": "COMPANION_UNAVAILABLE", "message": str(exc)},
            ) from exc

    @application.post("/api/v1/nest/voice-turn", response_model=VoiceTurnResponse)
    async def post_voice_turn(
        conversation_id: str = Form(..., min_length=1, max_length=128),
        client_request_id: str = Form(..., min_length=1, max_length=128),
        transcript: str | None = Form(default=None, max_length=8_000),
        audio: UploadFile | None = File(default=None),
        session: Session = Depends(get_session),
    ):
        logger.info("voice_turn stage=BACKEND_REACHED")
        recognized = (transcript or "").strip()
        if not recognized:
            if audio is None:
                raise HTTPException(status_code=422, detail={"code": "AUDIO_OR_TRANSCRIPT_REQUIRED"})
            data = await audio.read(10 * 1024 * 1024 + 1)
            if len(data) > 10 * 1024 * 1024:
                raise HTTPException(status_code=413, detail={"code": "AUDIO_TOO_LARGE"})
            logger.info("voice_turn stage=STT_STARTED audio_bytes=%d", len(data))
            try:
                recognized = (await run_model_call(application.state.speech_service.transcribe, data)).strip()
            except SttUnavailable as exc:
                logger.warning("voice_turn stage=STT_FAILED code=STT_UNAVAILABLE")
                raise HTTPException(status_code=503, detail={"code": "STT_UNAVAILABLE"}) from exc
            except SttFailed as exc:
                logger.warning("voice_turn stage=STT_FAILED code=STT_FAILED")
                raise HTTPException(status_code=502, detail={"code": "STT_FAILED"}) from exc
            logger.info("voice_turn stage=STT_COMPLETE")
        else:
            logger.info("voice_turn stage=TRANSCRIPT_REUSED")
        if not recognized:
            raise HTTPException(status_code=422, detail={"code": "NO_SPEECH"})
        logger.info("voice_turn stage=TRANSCRIPT_CREATED")

        try:
            voice_service = await run_model_call(
                application.state.voice_runtime_controller.begin_turn,
                conversation_id,
            )
        except VoiceRuntimeUnavailable as exc:
            logger.warning("voice_turn stage=VOICE_MODEL_FAILED code=VOICE_MODEL_UNAVAILABLE")
            raise HTTPException(
                status_code=503,
                detail={"code": "VOICE_MODEL_UNAVAILABLE", "transcript": recognized},
            ) from exc
        logger.info("voice_turn stage=VOICE_MODEL_READY")
        orchestrator = VoiceOrchestrator(
            voice_service,
            application.state.emotion_service,
        )
        logger.info("voice_turn stage=VOICE_MODEL_REQUEST_STARTED")
        try:
            response = orchestrator.handle_message(
                session,
                NestMessageRequest(
                    conversation_id=conversation_id,
                    message=recognized,
                    client_request_id=client_request_id,
                ),
            )
        except VoiceCompanionUnavailable as exc:
            logger.warning("voice_turn stage=VOICE_MODEL_FAILED code=VOICE_MODEL_UNAVAILABLE")
            raise HTTPException(
                status_code=503,
                detail={"code": "VOICE_MODEL_UNAVAILABLE", "transcript": recognized},
            ) from exc
        finally:
            application.state.voice_runtime_controller.finish_turn(conversation_id)
        logger.info("voice_turn stage=VOICE_REPLY_COMPLETE")

        logger.info("voice_turn stage=TTS_STARTED")
        try:
            reply_audio = await run_model_call(
                application.state.speech_service.synthesize,
                response.message.content,
            )
        except TtsUnavailable as exc:
            logger.warning("voice_turn stage=TTS_FAILED code=TTS_UNAVAILABLE")
            raise HTTPException(
                status_code=503,
                detail={
                    "code": "TTS_UNAVAILABLE",
                    "transcript": recognized,
                    "assistant_text": response.message.content,
                },
            ) from exc
        except TtsFailed as exc:
            logger.warning("voice_turn stage=TTS_FAILED code=TTS_FAILED")
            raise HTTPException(
                status_code=502,
                detail={
                    "code": "TTS_FAILED",
                    "transcript": recognized,
                    "assistant_text": response.message.content,
                },
            ) from exc
        logger.info("voice_turn stage=TTS_COMPLETE audio_bytes=%d", len(reply_audio))

        return VoiceTurnResponse(
            conversation_id=response.conversation_id,
            transcript=recognized,
            message=response.message,
            emotion_signal=response.emotion_signal,
            audio_base64=base64.b64encode(reply_audio).decode("ascii"),
        )

    @application.post("/api/v1/nest/brain-dump", response_model=BrainDumpResponse)
    async def post_brain_dump(payload: BrainDumpRequest):
        try:
            return await run_model_call(
                application.state.organizer_service.organize,
                payload.source_text,
            )
        except OrganizerUnavailable as exc:
            raise HTTPException(
                status_code=503,
                detail={"code": "ORGANIZER_UNAVAILABLE", "message": str(exc)},
            ) from exc
        except OrganizerInvalidOutput as exc:
            raise HTTPException(
                status_code=502,
                detail={"code": "ORGANIZER_INVALID_OUTPUT", "message": str(exc)},
            ) from exc

    return application


app = create_app()

if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="0.0.0.0", port=8000)
