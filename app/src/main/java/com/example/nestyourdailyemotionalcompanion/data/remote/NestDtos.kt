package com.example.nestyourdailyemotionalcompanion.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class HealthResponse(
    @Json(name = "status") val status: String,
    @Json(name = "service") val service: String,
    @Json(name = "companion") val companion: String = "unknown",
    @Json(name = "organizer") val organizer: String = "unknown"
)

@JsonClass(generateAdapter = true)
data class HelloResponse(
    @Json(name = "message") val message: String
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
