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
from services.emotion import EmotionService, EmotionSignal
from services.voice_companion import VoiceCompanionService

logger = logging.getLogger(__name__)


class VoiceOrchestrator:
    """Persists a voice turn while delegating only reply generation to Nest Voice."""

    def __init__(
        self,
        companion: VoiceCompanionService,
        emotion: EmotionService,
        context_limit: int = 8,
    ):
        self.companion = companion
        self.emotion = emotion
        self.context_limit = context_limit

    def handle_message(self, session: Session, payload: NestMessageRequest) -> NestMessageResponse:
        existing = []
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

        user_message = next((item for item in existing if item.role == "USER"), None)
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

        signal = self._emotion_signal(session, payload, user_message)
        reply = self.companion.generate_reply(
            recent_messages=self._recent_context(session, payload.conversation_id),
            emotion_summary=signal.prompt_summary() if signal else None,
        )
        session.add(ConversationMessage(
            conversation_id=payload.conversation_id,
            role="ASSISTANT",
            content=reply,
            client_request_id=payload.client_request_id,
        ))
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

    def _emotion_signal(
        self,
        session: Session,
        payload: NestMessageRequest,
        user_message: ConversationMessage,
    ) -> EmotionSignal | None:
        stored = session.exec(
            select(EmotionRecord).where(EmotionRecord.message_id == user_message.id)
        ).first()
        if stored is not None:
            try:
                scores = json.loads(stored.scores_json)
                return EmotionSignal(stored.primary_emotion, scores) if isinstance(scores, dict) else None
            except (json.JSONDecodeError, TypeError):
                logger.warning("Stored voice emotion signal is unreadable")
                return None
        try:
            signal = self.emotion.classify(payload.message)
        except Exception as exc:
            logger.warning("Voice emotion service failed: %s", type(exc).__name__)
            return None
        if signal is not None:
            session.add(EmotionRecord(
                conversation_id=payload.conversation_id,
                message_id=user_message.id,
                primary_emotion=signal.primary,
                scores_json=json.dumps(signal.scores, separators=(",", ":")),
            ))
            session.commit()
        return signal

    def _recent_context(self, session: Session, conversation_id: str) -> list[dict[str, str]]:
        messages = list(reversed(session.exec(
            select(ConversationMessage)
            .where(ConversationMessage.conversation_id == conversation_id)
            .order_by(ConversationMessage.timestamp.desc(), ConversationMessage.id.desc())
            .limit(self.context_limit)
        ).all()))
        return [
            {"role": "user" if item.role == "USER" else "assistant", "content": item.content}
            for item in messages
        ]
