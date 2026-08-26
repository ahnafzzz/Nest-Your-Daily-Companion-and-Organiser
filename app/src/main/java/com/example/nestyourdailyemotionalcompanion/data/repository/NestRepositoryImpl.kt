package com.example.nestyourdailyemotionalcompanion.data.repository

import com.example.nestyourdailyemotionalcompanion.data.remote.NestApi
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.NestMessageResponse
import com.example.nestyourdailyemotionalcompanion.domain.repository.NestRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.*
import com.example.nestyourdailyemotionalcompanion.data.remote.apiUrl
import com.squareup.moshi.JsonDataException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import retrofit2.HttpException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import com.example.nestyourdailyemotionalcompanion.data.remote.SynthesisRequest

object RuntimeHealthMapper {
    fun from(response: com.example.nestyourdailyemotionalcompanion.data.remote.HealthResponse) = RuntimeHealth(
        backend = Availability.AVAILABLE,
        companion = response.companion.toAvailability(),
        organizer = response.organizer.toAvailability()
    )

    private fun String.toAvailability() = when (lowercase()) {
        "available" -> Availability.AVAILABLE
        "unavailable" -> Availability.UNAVAILABLE
        else -> Availability.UNKNOWN
    }
}

class NestRepositoryImpl(
    private val api: NestApi,
    private val preferences: UserPreferencesRepository
) : NestRepository {
    override val backendUrl: Flow<String> = preferences.backendUrl
    private val _health = MutableStateFlow(RuntimeHealth())
    override val health: Flow<RuntimeHealth> = _health

    override suspend fun updateBackendUrl(url: String): Result<String> =
        preferences.updateBackendUrl(url).onSuccess { _health.value = RuntimeHealth() }

    override suspend fun checkHealth() {
        _health.value = RuntimeHealth(backend = Availability.CHECKING)
        val result = runCatching { api.getHealth(url("api/v1/health")) }
        _health.value = result.fold(
            onSuccess = RuntimeHealthMapper::from,
            onFailure = { RuntimeHealth(backend = Availability.UNAVAILABLE) }
        )
    }

    override suspend fun sendMessage(
        conversationId: String,
        message: String,
        requestId: String
    ): Result<NestMessageResponse> = runCatching {
        api.sendNestMessage(url("api/v1/nest/message"), NestMessageRequest(conversationId, message, requestId)).also {
            if (it.conversationId != conversationId) throw ConversationMismatchException()
            if (it.message.role != "ASSISTANT" || it.message.content.isBlank()) throw EmptyAssistantResponseException()
        }
    }.mapFailure("companion")

    override suspend fun organizeBrainDump(sourceText: String): Result<BrainDumpResponse> =
        runCatching { api.organizeBrainDump(url("api/v1/nest/brain-dump"), BrainDumpRequest(sourceText)) }
            .mapFailure("organizer")

    override suspend fun transcribeVoice(wavFile: java.io.File): Result<String> = runCatching {
        val body = wavFile.asRequestBody("audio/wav".toMediaType())
        val part = MultipartBody.Part.createFormData("audio", wavFile.name, body)
        api.transcribeVoice(url("api/v1/voice/transcribe"), part).transcript.trim()
            .ifBlank { throw EmptyTranscriptException() }
    }.voiceFailure(isStt = true)

    override suspend fun synthesizeVoice(text: String): Result<ByteArray> = runCatching {
        api.synthesizeVoice(url("api/v1/voice/synthesize"), SynthesisRequest(text)).bytes()
            .also { if (it.size < 45) throw TtsFailedException() }
    }.voiceFailure(isStt = false)

    private suspend fun url(path: String) = backendUrl.first().apiUrl(path)

    private fun <T> Result<T>.mapFailure(model: String): Result<T> = fold(
        onSuccess = { Result.success(it) },
        onFailure = { error ->
            Result.failure(when {
                error is HttpException && error.code() == 503 -> ModelUnavailableException(model)
                error is HttpException && error.code() == 502 -> InvalidModelOutputException()
                error is SocketTimeoutException -> BackendTimeoutException(error)
                error is ConnectException || error is UnknownHostException -> BackendUnavailableException(error)
                error is JsonDataException -> MalformedBackendResponseException(error)
                else -> error
            })
        }
    )

    private fun <T> Result<T>.voiceFailure(isStt: Boolean): Result<T> = fold(
        onSuccess = { Result.success(it) },
        onFailure = { error -> Result.failure(when {
            error is HttpException && error.code() == 503 -> if (isStt) SttUnavailableException() else TtsUnavailableException()
            error is HttpException && error.code() == 502 -> if (isStt) SttFailedException() else TtsFailedException()
            error is SocketTimeoutException -> BackendTimeoutException(error)
            error is ConnectException || error is UnknownHostException -> BackendUnavailableException(error)
            else -> error
        }) }
    )
}
