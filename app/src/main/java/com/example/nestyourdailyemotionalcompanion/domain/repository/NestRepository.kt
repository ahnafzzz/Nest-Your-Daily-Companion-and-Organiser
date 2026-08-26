package com.example.nestyourdailyemotionalcompanion.domain.repository

import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse
import kotlinx.coroutines.flow.Flow

enum class Availability { UNKNOWN, CHECKING, AVAILABLE, UNAVAILABLE }
data class RuntimeHealth(
    val backend: Availability = Availability.UNKNOWN,
    val companion: Availability = Availability.UNKNOWN,
    val organizer: Availability = Availability.UNKNOWN
)
class BackendUnavailableException(cause: Throwable? = null) : Exception(cause)
class BackendTimeoutException(cause: Throwable? = null) : Exception(cause)
class ModelUnavailableException(val model: String) : Exception()
class InvalidModelOutputException : Exception()
class MalformedBackendResponseException(cause: Throwable? = null) : Exception(cause)
class ConversationMismatchException : Exception()
class EmptyAssistantResponseException : Exception()

interface NestRepository {
    val backendUrl: Flow<String>
    val health: Flow<RuntimeHealth>
    suspend fun updateBackendUrl(url: String): Result<String>
    suspend fun checkHealth()
    suspend fun sendMessage(conversationId: String, message: String, requestId: String): Result<NestMessageResponse>
    suspend fun organizeBrainDump(sourceText: String): Result<BrainDumpResponse>
}
