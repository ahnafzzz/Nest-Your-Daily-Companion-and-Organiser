import asyncio
from concurrent.futures import ThreadPoolExecutor
from contextlib import asynccontextmanager
import logging
import os
import time

from fastapi import Depends, FastAPI, File, HTTPException, UploadFile
from fastapi.responses import Response
from sqlmodel import Session

from database import create_db_and_tables, get_session
from models import (
    BrainDumpRequest,
    BrainDumpResponse,
    HealthResponse,
    NestMessageRequest,
    NestMessageResponse,
    SynthesisRequest,
    TranscriptionResponse,
)
from services.companion import CompanionService, CompanionUnavailable
from services.emotion import EmotionService
from services.orchestrator import NestOrchestrator
from services.organizer import OrganizerInvalidOutput, OrganizerService, OrganizerUnavailable
from services.speech import SpeechService, SttFailed, SttUnavailable, TtsFailed, TtsUnavailable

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
    yield


def create_app(
    companion_service: CompanionService | None = None,
    emotion_service: EmotionService | None = None,
    organizer_service: OrganizerService | None = None,
    speech_service: SpeechService | None = None,
) -> FastAPI:
    application = FastAPI(title="Nest Backend", version="1.0.0", lifespan=lifespan)
    application.state.companion_service = companion_service or CompanionService()
    application.state.emotion_service = emotion_service or EmotionService()
    application.state.organizer_service = organizer_service or OrganizerService()
    application.state.speech_service = speech_service or SpeechService()

    @application.get("/api/v1/health", response_model=HealthResponse)
    async def get_health():
        companion_check = getattr(application.state.companion_service, "is_available", lambda: False)
        organizer_check = getattr(application.state.organizer_service, "is_available", lambda: False)
        # A readiness probe is bounded to 750 ms and avoids starting either model.
        companion_ready = companion_check()
        organizer_ready = organizer_check()
        return HealthResponse(
            status="ok",
            service="Nest Backend",
            companion="available" if companion_ready else "unavailable",
            organizer="available" if organizer_ready else "unavailable",
        )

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
