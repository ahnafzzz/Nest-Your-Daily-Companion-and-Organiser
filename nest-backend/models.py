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


class SessionInsight(SQLModel, table=True):
    __tablename__ = "session_insights"

    conversation_id: str = Field(primary_key=True, foreign_key="conversations.id")
    summary: str
    analysis_json: str
    emotion_json: str
    created_at: datetime = Field(default_factory=utc_now, index=True)
    updated_at: datetime = Field(default_factory=utc_now)


class InsightNarrative(SQLModel, table=True):
    __tablename__ = "insight_narratives"

    key: str = Field(primary_key=True)
    source_signature: str
    observation: str
    updated_at: datetime = Field(default_factory=utc_now)


class SessionCandidate(SQLModel, table=True):
    __tablename__ = "session_candidates"

    id: str = Field(primary_key=True)
    conversation_id: str = Field(index=True, foreign_key="conversations.id")
    candidate_type: str = Field(index=True)
    content: str
    state: str = Field(default="PENDING", index=True)
    created_at: datetime = Field(default_factory=utc_now)
    updated_at: datetime = Field(default_factory=utc_now)


class HealthResponse(BaseModel):
    status: str
    service: str
    backend: bool = True
    core: str = "unknown"
    voice: str = "unknown"
    emotion: str = "unknown"
    stt: str = "unknown"
    tts: str = "unknown"


class VoiceSessionResponse(BaseModel):
    conversation_id: str
    status: str


class SessionInsightContent(BaseModel):
    model_config = ConfigDict(extra="forbid")

    session_summary: str = PydanticField(min_length=1, max_length=2_000)
    topics: list[str] = PydanticField(default_factory=list, max_length=20)
    observations: list[str] = PydanticField(default_factory=list, max_length=30)
    goals: list[str] = PydanticField(default_factory=list, max_length=20)
    stressors: list[str] = PydanticField(default_factory=list, max_length=20)
    positive_events: list[str] = PydanticField(default_factory=list, max_length=20)
    commitments: list[str] = PydanticField(default_factory=list, max_length=20)
    task_candidates: list[str] = PydanticField(default_factory=list, max_length=20)
    event_candidates: list[str] = PydanticField(default_factory=list, max_length=20)
    memory_candidates: list[str] = PydanticField(default_factory=list, max_length=20)


class SessionInsightResponse(SessionInsightContent):
    conversation_id: str
    created_at: datetime


class InsightCount(BaseModel):
    label: str
    count: int
    percentage: float


class ConversationEmotionSummary(BaseModel):
    conversation_id: str
    title: str
    timestamp: datetime
    primary_emotion: str | None
    emotion_scores: dict[str, float]


class ConversationInsightsResponse(BaseModel):
    conversation_count: int
    top_topics: list[InsightCount]
    recurring_themes: list[InsightCount]
    goals_mentioned: list[InsightCount]
    recurring_stressors: list[InsightCount]
    positive_event_counts: list[InsightCount]
    emotion_signals: list[InsightCount]
    recent_goals: list[str]
    recent_stressors: list[str]
    positive_events: list[str]
    conversations: list[ConversationEmotionSummary]
    nest_noticed: str | None = None


class FeedResponse(BaseModel):
    suggestion: str | None = None


class SessionAnalysisRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    conversation_type: str = PydanticField(default="TEXT", pattern="^(TEXT|VOICE)$")
    title: str | None = PydanticField(default=None, max_length=200)
    profile_goals: list[str] = PydanticField(default_factory=list, max_length=20)
    existing_tasks: list[str] = PydanticField(default_factory=list, max_length=100)
    existing_events: list[str] = PydanticField(default_factory=list, max_length=100)
    existing_memories: list[str] = PydanticField(default_factory=list, max_length=100)


class SessionAnalysisTriggerResponse(BaseModel):
    conversation_id: str
    status: str


class SessionCandidateResponse(BaseModel):
    id: str
    conversation_id: str
    candidate_type: str
    content: str
    state: str


class SessionCandidateStateRequest(BaseModel):
    state: str = PydanticField(pattern="^(APPROVED|DISMISSED)$")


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


class VoiceTurnResponse(BaseModel):
    conversation_id: str
    transcript: str
    message: MessageResponse
    emotion_signal: EmotionSignalResponse | None = None
    audio_base64: str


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
