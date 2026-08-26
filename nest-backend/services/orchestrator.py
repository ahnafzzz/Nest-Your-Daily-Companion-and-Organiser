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
from services.emotion import EmotionService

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
        conversation = session.get(Conversation, payload.conversation_id)
        if conversation is None:
            conversation = Conversation(id=payload.conversation_id)
            session.add(conversation)

        user_message = ConversationMessage(
            conversation_id=payload.conversation_id,
            role="USER",
            content=payload.message,
        )
        session.add(user_message)
        conversation.updated_at = utc_now()
        session.commit()
        session.refresh(user_message)

        try:
            signal = self.emotion.classify(payload.message)
        except Exception as exc:
            logger.warning("Emotion service failed: %s", type(exc).__name__)
            signal = None
        if signal is not None:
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
