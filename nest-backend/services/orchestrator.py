import json
import logging

from sqlmodel import Session, select

from models import (
    Conversation,
    ConversationMessage,
    EmotionRecord,
    EmotionSignalResponse,
    MessageResponse,
    NestMessageRequest,
    NestMessageResponse,
    utc_now,
)
from services.companion import CompanionService
from services.emotion import EmotionService, EmotionSignal

logger = logging.getLogger(__name__)


class NestOrchestrator:
    def __init__(
        self,
        companion: CompanionService,
        emotion: EmotionService,
        context_limit: int = 12,
    ):
        self.companion = companion
        self.emotion = emotion
        self.context_limit = context_limit

    def handle_message(self, session: Session, payload: NestMessageRequest) -> NestMessageResponse:
        if payload.client_request_id:
            existing = session.exec(
                select(ConversationMessage)
                .where(ConversationMessage.conversation_id == payload.conversation_id)
                .where(ConversationMessage.client_request_id == payload.client_request_id)
                .order_by(ConversationMessage.id)
            ).all()
            assistant = next((item for item in existing if item.role == "ASSISTANT"), None)
            if assistant is not None:
                return NestMessageResponse(
                    conversation_id=payload.conversation_id,
                    message=MessageResponse(role="ASSISTANT", content=assistant.content),
                    emotion_signal=None,
                )
        conversation = session.get(Conversation, payload.conversation_id)
        if conversation is None:
            conversation = Conversation(id=payload.conversation_id)
            session.add(conversation)

        user_message = next((item for item in existing if item.role == "USER"), None) if payload.client_request_id else None
        if user_message is None:
            user_message = ConversationMessage(
                conversation_id=payload.conversation_id,
                role="USER",
                content=payload.message,
                client_request_id=payload.client_request_id,
            )
            session.add(user_message)
            conversation.updated_at = utc_now()
            session.commit()
            session.refresh(user_message)

        existing_emotion = session.exec(
            select(EmotionRecord).where(EmotionRecord.message_id == user_message.id)
        ).first()
        if existing_emotion is not None:
            try:
                scores = json.loads(existing_emotion.scores_json)
                if not isinstance(scores, dict):
                    raise ValueError("emotion scores must be an object")
                signal = EmotionSignal(existing_emotion.primary_emotion, scores)
            except (json.JSONDecodeError, TypeError, ValueError):
                logger.warning("Stored emotion signal is unreadable")
                signal = None
        else:
            try:
                signal = self.emotion.classify(payload.message)
            except Exception as exc:
                logger.warning("Emotion service failed: %s", type(exc).__name__)
                signal = None
        if signal is not None and existing_emotion is None:
            session.add(
                EmotionRecord(
                    conversation_id=payload.conversation_id,
                    message_id=user_message.id,
                    primary_emotion=signal.primary,
                    scores_json=json.dumps(signal.scores, separators=(",", ":")),
                )
            )
            session.commit()

        reply = self.companion.generate_reply(
            recent_messages=self._recent_context(session, payload.conversation_id),
            emotion_summary=signal.prompt_summary() if signal else None,
        )

        assistant_message = ConversationMessage(
            conversation_id=payload.conversation_id,
            role="ASSISTANT",
            content=reply,
            client_request_id=payload.client_request_id,
        )
        session.add(assistant_message)
        conversation.updated_at = utc_now()
        session.add(conversation)
        session.commit()

        return NestMessageResponse(
            conversation_id=payload.conversation_id,
            message=MessageResponse(role="ASSISTANT", content=reply),
            emotion_signal=(
                EmotionSignalResponse(primary=signal.primary, scores=signal.scores)
                if signal else None
            ),
        )

    def _recent_context(self, session: Session, conversation_id: str) -> list[dict[str, str]]:
        statement = (
            select(ConversationMessage)
            .where(ConversationMessage.conversation_id == conversation_id)
            .order_by(ConversationMessage.timestamp.desc(), ConversationMessage.id.desc())
            .limit(self.context_limit)
        )
        messages = list(reversed(session.exec(statement).all()))
        return [
            {
                "role": "user" if message.role == "USER" else "assistant",
                "content": message.content,
            }
            for message in messages
        ]
