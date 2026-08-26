from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, HTTPException
from sqlmodel import Session

from database import create_db_and_tables, get_session
from models import HealthResponse, HelloResponse, NestMessageRequest, NestMessageResponse
from services.companion import CompanionService, CompanionUnavailable
from services.emotion import EmotionService
from services.orchestrator import NestOrchestrator


@asynccontextmanager
async def lifespan(_: FastAPI):
    create_db_and_tables()
    yield


def create_app(
    companion_service: CompanionService | None = None,
    emotion_service: EmotionService | None = None,
) -> FastAPI:
    application = FastAPI(title="Nest Backend", version="1.0.0", lifespan=lifespan)
    application.state.companion_service = companion_service or CompanionService()
    application.state.emotion_service = emotion_service or EmotionService()

    @application.get("/api/v1/health", response_model=HealthResponse)
    async def get_health():
        return HealthResponse(status="ok", service="Nest Backend")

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

    return application


app = create_app()

if __name__ == "__main__":
    import uvicorn

    uvicorn.run(app, host="0.0.0.0", port=8000)
