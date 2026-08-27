package com.example.nestyourdailyemotionalcompanion.domain.repository

import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.NestEmotionSignal
import com.example.nestyourdailyemotionalcompanion.data.remote.ConversationInsightsResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionAnalysisRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionCandidateDto
import kotlinx.coroutines.flow.Flow

enum class Availability { UNKNOWN, CHECKING, AVAILABLE, UNAVAILABLE }
data class RuntimeHealth(
    val backend: Availability = Availability.UNKNOWN,
    val companion: Availability = Availability.UNKNOWN,
    val organizer: Availability = Availability.UNKNOWN,
    val voice: Availability = Availability.UNKNOWN,
    val emotion: Availability = Availability.UNKNOWN,
    val stt: Availability = Availability.UNKNOWN,
    val tts: Availability = Availability.UNKNOWN
)
class BackendUnavailableException(cause: Throwable? = null) : Exception(cause)
class BackendTimeoutException(cause: Throwable? = null) : Exception(cause)
class ModelUnavailableException(val model: String) : Exception()
class InvalidModelOutputException : Exception()
class MalformedBackendResponseException(cause: Throwable? = null) : Exception(cause)
class ConversationMismatchException : Exception()
class EmptyAssistantResponseException : Exception()
class SttUnavailableException : Exception()
class SttFailedException : Exception()
class EmptyTranscriptException : Exception()
class TtsUnavailableException : Exception()
class TtsFailedException : Exception()
class VoiceModelUnavailableException : Exception()
class VoiceTurnRemoteException(
    val failure: Throwable,
    val recognizedTranscript: String? = null,
    val assistantText: String? = null
) : Exception(failure)

data class VoiceTurnResult(
    val transcript: String,
    val assistantText: String,
    val emotionSignal: NestEmotionSignal?,
    val audioWav: ByteArray
)

interface NestRepository {
    val backendUrl: Flow<String>
    val health: Flow<RuntimeHealth>
    suspend fun updateBackendUrl(url: String): Result<String>
    suspend fun checkHealth()
    suspend fun sendMessage(conversationId: String, message: String, requestId: String): Result<NestMessageResponse>
    suspend fun organizeBrainDump(sourceText: String): Result<BrainDumpResponse>
    suspend fun transcribeVoice(wavFile: java.io.File): Result<String>
    suspend fun synthesizeVoice(text: String): Result<ByteArray>
    suspend fun sendVoiceTurn(
        conversationId: String,
        requestId: String,
        wavFile: java.io.File?,
        recognizedTranscript: String? = null
    ): Result<VoiceTurnResult>
    suspend fun startVoiceSession(conversationId: String): Result<Unit>
    suspend fun endVoiceSession(conversationId: String): Result<Unit>
    suspend fun analyzeConversation(conversationId: String, context: SessionAnalysisRequest): Result<Unit>
    suspend fun getPendingCandidates(conversationId: String): Result<List<SessionCandidateDto>>
    suspend fun updateCandidateState(candidateId: String, state: String): Result<Unit>
    suspend fun getConversationInsights(): Result<ConversationInsightsResponse>
    suspend fun getFeedSuggestion(): Result<String?>
}
