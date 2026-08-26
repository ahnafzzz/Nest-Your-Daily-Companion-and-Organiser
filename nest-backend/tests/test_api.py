from pathlib import Path
import sys

import httpx
import pytest
from sqlalchemy.pool import StaticPool
from sqlmodel import Session, SQLModel, create_engine, select

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from database import get_session
from main import create_app
from models import ConversationMessage, EmotionRecord
from services.companion import CompanionUnavailable
from services.emotion import EmotionSignal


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


class MockEmotion:
    def classify(self, text):
        return EmotionSignal("nervousness", {"nervousness": 0.81, "fear": 0.72})


class FailingEmotion:
    def classify(self, text):
        raise RuntimeError("classifier failed")


def make_client(companion=None, emotion=None):
    engine = create_engine(
        "sqlite://",
        connect_args={"check_same_thread": False},
        poolclass=StaticPool,
    )
    SQLModel.metadata.create_all(engine)
    app = create_app(companion or MockCompanion(), emotion or MockEmotion())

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
