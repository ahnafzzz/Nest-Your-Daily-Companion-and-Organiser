from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, HTTPException
from sqlmodel import Session
from starlette.concurrency import run_in_threadpool

from database import create_db_and_tables, get_session
from models import (
    BrainDumpRequest,
    BrainDumpResponse,
    HealthResponse,
    HelloResponse,
    NestMessageRequest,
    NestMessageResponse,
)
from services.companion import CompanionService, CompanionUnavailable
from services.emotion import EmotionService
from services.orchestrator import NestOrchestrator
from services.organizer import OrganizerInvalidOutput, OrganizerService, OrganizerUnavailable


@asynccontextmanager
async def lifespan(_: FastAPI):
    create_db_and_tables()
    yield


def create_app(
    companion_service: CompanionService | None = None,
    emotion_service: EmotionService | None = None,
    organizer_service: OrganizerService | None = None,
) -> FastAPI:
    application = FastAPI(title="Nest Backend", version="1.0.0", lifespan=lifespan)
    application.state.companion_service = companion_service or CompanionService()
    application.state.emotion_service = emotion_service or EmotionService()
    application.state.organizer_service = organizer_service or OrganizerService()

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

    @application.get("/api/v1/hello", response_model=HelloResponse)
    async def get_hello():
        return HelloResponse(message="Hello from Nest 🪺")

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
            return await run_in_threadpool(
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
