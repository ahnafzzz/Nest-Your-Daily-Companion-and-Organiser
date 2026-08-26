from datetime import datetime, timezone
from typing import Optional

from pydantic import BaseModel, ConfigDict, Field as PydanticField, field_validator
from sqlmodel import Field, SQLModel


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


class Conversation(SQLModel, table=True):
    __tablename__ = "conversations"

    id: str = Field(primary_key=True)
    created_at: datetime = Field(default_factory=utc_now)
    updated_at: datetime = Field(default_factory=utc_now)


class ConversationMessage(SQLModel, table=True):
    __tablename__ = "conversation_messages"

    id: Optional[int] = Field(default=None, primary_key=True)
    conversation_id: str = Field(index=True, foreign_key="conversations.id")
    role: str
    content: str
    client_request_id: Optional[str] = Field(default=None, index=True)
    timestamp: datetime = Field(default_factory=utc_now, index=True)


class EmotionRecord(SQLModel, table=True):
    __tablename__ = "emotion_records"

    id: Optional[int] = Field(default=None, primary_key=True)
    conversation_id: str = Field(index=True, foreign_key="conversations.id")
    message_id: int = Field(foreign_key="conversation_messages.id")
    primary_emotion: str
    scores_json: str
    timestamp: datetime = Field(default_factory=utc_now)


class HealthResponse(BaseModel):
    status: str
    service: str
    companion: str = "unknown"
    organizer: str = "unknown"


class HelloResponse(BaseModel):
    message: str


class NestMessageRequest(BaseModel):
    conversation_id: str = PydanticField(min_length=1, max_length=128)
    message: str = PydanticField(min_length=1, max_length=8_000)
    client_request_id: str | None = PydanticField(default=None, min_length=1, max_length=128)

    @field_validator("conversation_id", "message")
    @classmethod
    def reject_blank(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("must not be blank")
        return cleaned


class MessageResponse(BaseModel):
    role: str
    content: str


class EmotionSignalResponse(BaseModel):
    primary: str
    scores: dict[str, float]


class NestMessageResponse(BaseModel):
    conversation_id: str
    message: MessageResponse
    emotion_signal: EmotionSignalResponse | None = None


class BrainDumpRequest(BaseModel):
    source_text: str = PydanticField(min_length=1, max_length=12_000)

    @field_validator("source_text")
    @classmethod
    def reject_blank_source(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("must not be blank")
        return cleaned


class TranscriptionResponse(BaseModel):
    transcript: str


class SynthesisRequest(BaseModel):
    text: str = PydanticField(min_length=1, max_length=8_000)

    @field_validator("text")
    @classmethod
    def reject_blank_text(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("must not be blank")
        return cleaned


class OrganizerTaskResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str
    title: str
    description: str | None = None
    due_at: int | None = None
    priority: str | None = None


class OrganizerEventResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str
    title: str
    description: str | None = None
    start_at: int | None = None
    end_at: int | None = None
    location: str | None = None


class OrganizerMemoryResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str
    content: str
    category: str | None = None


class BrainDumpResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    brain_dump_id: str
    source_text: str
    tasks: list[OrganizerTaskResponse]
    events: list[OrganizerEventResponse]
    memories: list[OrganizerMemoryResponse]
    unresolved: list[str]
