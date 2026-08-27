package com.example.nestyourdailyemotionalcompanion.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class HealthResponse(
    @Json(name = "status") val status: String,
    @Json(name = "service") val service: String,
    @Json(name = "backend") val backend: Boolean = true,
    @Json(name = "core") val core: String = "unknown",
    @Json(name = "voice") val voice: String = "unknown",
    @Json(name = "emotion") val emotion: String = "unknown",
    @Json(name = "stt") val stt: String = "unknown",
    @Json(name = "tts") val tts: String = "unknown"
)

@JsonClass(generateAdapter = true)
data class VoiceSessionResponse(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "status") val status: String
)

@JsonClass(generateAdapter = true)
data class NestMessageRequest(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "message") val message: String,
    @Json(name = "client_request_id") val clientRequestId: String
)

@JsonClass(generateAdapter = true)
data class NestMessageResponse(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "message") val message: NestAssistantMessage,
    @Json(name = "emotion_signal") val emotionSignal: NestEmotionSignal?
)

@JsonClass(generateAdapter = true)
data class NestAssistantMessage(
    @Json(name = "role") val role: String,
    @Json(name = "content") val content: String
)

@JsonClass(generateAdapter = true)
data class NestEmotionSignal(
    @Json(name = "primary") val primary: String,
    @Json(name = "scores") val scores: Map<String, Double>
)

@JsonClass(generateAdapter = true)
data class BrainDumpRequest(
    @Json(name = "source_text") val sourceText: String
)

@JsonClass(generateAdapter = true)
data class BrainDumpResponse(
    @Json(name = "brain_dump_id") val brainDumpId: String,
    @Json(name = "source_text") val sourceText: String,
    @Json(name = "tasks") val tasks: List<OrganizerTaskDto>,
    @Json(name = "events") val events: List<OrganizerEventDto>,
    @Json(name = "memories") val memories: List<OrganizerMemoryDto>,
    @Json(name = "unresolved") val unresolved: List<String>
)

@JsonClass(generateAdapter = true)
data class OrganizerTaskDto(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "description") val description: String?,
    @Json(name = "due_at") val dueAt: Long?,
    @Json(name = "priority") val priority: String?
)

@JsonClass(generateAdapter = true)
data class OrganizerEventDto(
    @Json(name = "id") val id: String,
    @Json(name = "title") val title: String,
    @Json(name = "description") val description: String?,
    @Json(name = "start_at") val startAt: Long?,
    @Json(name = "end_at") val endAt: Long?,
    @Json(name = "location") val location: String?
)

@JsonClass(generateAdapter = true)
data class OrganizerMemoryDto(
    @Json(name = "id") val id: String,
    @Json(name = "content") val content: String,
    @Json(name = "category") val category: String?
)

@JsonClass(generateAdapter = true)
data class TranscriptionResponse(@Json(name = "transcript") val transcript: String)

@JsonClass(generateAdapter = true)
data class SynthesisRequest(@Json(name = "text") val text: String)

@JsonClass(generateAdapter = true)
data class VoiceTurnResponse(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "transcript") val transcript: String,
    @Json(name = "message") val message: NestAssistantMessage,
    @Json(name = "emotion_signal") val emotionSignal: NestEmotionSignal?,
    @Json(name = "audio_base64") val audioBase64: String
)

@JsonClass(generateAdapter = true)
data class InsightCountDto(
    @Json(name = "label") val label: String,
    @Json(name = "count") val count: Int,
    @Json(name = "percentage") val percentage: Double
)

@JsonClass(generateAdapter = true)
data class ConversationInsightsResponse(
    @Json(name = "conversation_count") val conversationCount: Int,
    @Json(name = "top_topics") val topTopics: List<InsightCountDto>,
    @Json(name = "recurring_themes") val recurringThemes: List<InsightCountDto>,
    @Json(name = "goals_mentioned") val goalsMentioned: List<InsightCountDto> = emptyList(),
    @Json(name = "recurring_stressors") val recurringStressors: List<InsightCountDto> = emptyList(),
    @Json(name = "positive_event_counts") val positiveEventCounts: List<InsightCountDto> = emptyList(),
    @Json(name = "emotion_signals") val emotionSignals: List<InsightCountDto>,
    @Json(name = "recent_goals") val recentGoals: List<String>,
    @Json(name = "recent_stressors") val recentStressors: List<String>,
    @Json(name = "positive_events") val positiveEvents: List<String>,
    @Json(name = "conversations") val conversations: List<ConversationEmotionSummaryDto>,
    @Json(name = "nest_noticed") val nestNoticed: String?
)

@JsonClass(generateAdapter = true)
data class ConversationEmotionSummaryDto(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "title") val title: String,
    @Json(name = "timestamp") val timestamp: String,
    @Json(name = "primary_emotion") val primaryEmotion: String?,
    @Json(name = "emotion_scores") val emotionScores: Map<String, Double>
)

@JsonClass(generateAdapter = true)
data class FeedResponse(@Json(name = "suggestion") val suggestion: String?)

@JsonClass(generateAdapter = true)
data class SessionAnalysisRequest(
    @Json(name = "conversation_type") val conversationType: String,
    @Json(name = "title") val title: String?,
    @Json(name = "profile_goals") val profileGoals: List<String>,
    @Json(name = "existing_tasks") val existingTasks: List<String>,
    @Json(name = "existing_events") val existingEvents: List<String>,
    @Json(name = "existing_memories") val existingMemories: List<String>
)

@JsonClass(generateAdapter = true)
data class SessionAnalysisTriggerResponse(
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "status") val status: String
)

@JsonClass(generateAdapter = true)
data class SessionCandidateDto(
    @Json(name = "id") val id: String,
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "candidate_type") val candidateType: String,
    @Json(name = "content") val content: String,
    @Json(name = "state") val state: String
)

@JsonClass(generateAdapter = true)
data class SessionCandidateStateRequest(@Json(name = "state") val state: String)
