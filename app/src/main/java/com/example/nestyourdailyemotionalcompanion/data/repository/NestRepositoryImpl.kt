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
import okhttp3.RequestBody.Companion.toRequestBody
import com.example.nestyourdailyemotionalcompanion.data.remote.SynthesisRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionAnalysisRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionCandidateStateRequest
import android.util.Base64
import android.util.Log
import android.os.SystemClock
import org.json.JSONObject

object RuntimeHealthMapper {
    fun from(response: com.example.nestyourdailyemotionalcompanion.data.remote.HealthResponse) = RuntimeHealth(
        backend = Availability.AVAILABLE,
        companion = response.core.toAvailability(),
        organizer = response.core.toAvailability(),
        voice = response.voice.toAvailability(),
        emotion = response.emotion.toAvailability(),
        stt = response.stt.toAvailability(),
        tts = response.tts.toAvailability()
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

    override suspend fun sendVoiceTurn(
        conversationId: String,
        requestId: String,
        wavFile: java.io.File?,
        recognizedTranscript: String?
    ): Result<VoiceTurnResult> = runCatching {
        val audioPart = wavFile?.let { file ->
            MultipartBody.Part.createFormData(
                "audio",
                file.name,
                file.asRequestBody("audio/wav".toMediaType())
            )
        }
        val startedAt = SystemClock.elapsedRealtime()
        val response = api.sendVoiceTurn(
            url("api/v1/nest/voice-turn"),
            conversationId.toRequestBody("text/plain".toMediaType()),
            requestId.toRequestBody("text/plain".toMediaType()),
            recognizedTranscript?.toRequestBody("text/plain".toMediaType()),
            audioPart
        )
        val duration = SystemClock.elapsedRealtime() - startedAt
        Log.i(
            "NestVoice",
            "stage=BACKEND_RESPONSE status=${response.code()} duration_ms=$duration " +
                "content_type=${response.headers()["Content-Type"].orEmpty()}"
        )
        if (!response.isSuccessful) throw HttpException(response)
        val body = response.body() ?: throw MalformedBackendResponseException()
        body.also {
            if (it.conversationId != conversationId) throw ConversationMismatchException()
            if (it.transcript.isBlank()) throw EmptyTranscriptException()
            if (it.message.role != "ASSISTANT" || it.message.content.isBlank()) {
                throw EmptyAssistantResponseException()
            }
        }.let {
            VoiceTurnResult(
                transcript = it.transcript.trim(),
                assistantText = it.message.content.trim(),
                emotionSignal = it.emotionSignal,
                audioWav = Base64.decode(it.audioBase64, Base64.DEFAULT).also { audio ->
                    if (audio.size < 45) throw TtsFailedException()
                    Log.i("NestVoice", "stage=AUDIO_RESPONSE_RECEIVED audio_bytes=${audio.size}")
                }
            )
        }
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { error -> Result.failure(mapVoiceTurnFailure(error)) }
    )

    override suspend fun startVoiceSession(conversationId: String): Result<Unit> = runCatching {
        api.startVoiceSession(url("api/v1/nest/voice-session/$conversationId/start")).also {
            if (it.conversationId != conversationId || it.status != "ready") {
                throw MalformedBackendResponseException()
            }
        }
    }.map { Unit }.voiceSessionFailure()

    override suspend fun endVoiceSession(conversationId: String): Result<Unit> = runCatching {
        api.endVoiceSession(url("api/v1/nest/voice-session/$conversationId/end")).also {
            if (it.conversationId != conversationId) throw MalformedBackendResponseException()
        }
    }.map { Unit }.voiceSessionFailure()

    override suspend fun analyzeConversation(
        conversationId: String,
        context: SessionAnalysisRequest
    ): Result<Unit> = runCatching {
        api.analyzeConversation(
            url("api/v1/nest/conversations/$conversationId/analyze"),
            context
        ).also {
            if (it.conversationId != conversationId || it.status != "ANALYZING") {
                throw MalformedBackendResponseException()
            }
        }
    }.map { Unit }.mapFailure("companion")

    override suspend fun getPendingCandidates(conversationId: String) = runCatching {
        api.getSessionCandidates(
            url("api/v1/nest/session-candidates?conversation_id=$conversationId&state=PENDING")
        )
    }.mapFailure("companion")

    override suspend fun updateCandidateState(candidateId: String, state: String): Result<Unit> =
        runCatching {
            api.updateSessionCandidate(
                url("api/v1/nest/session-candidates/$candidateId/state"),
                SessionCandidateStateRequest(state)
            ).also { if (it.id != candidateId || it.state != state) throw MalformedBackendResponseException() }
        }.map { Unit }.mapFailure("companion")

    override suspend fun getConversationInsights() =
        runCatching { api.getSessionInsights(url("api/v1/nest/session-insights")) }
            .mapFailure("companion")

    override suspend fun getFeedSuggestion(): Result<String?> =
        runCatching { api.getFeed(url("api/v1/nest/feed")).suggestion }
            .mapFailure("companion")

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

    private fun mapVoiceTurnFailure(error: Throwable): Throwable {
        if (error is HttpException) {
            val responseCode = runCatching { error.response()?.errorBody()?.string().orEmpty() }
                .getOrDefault("")
            val detail = runCatching { JSONObject(responseCode).optJSONObject("detail") }.getOrNull()
            val code = detail?.optString("code").orEmpty()
            val transcript = detail?.optString("transcript")?.takeIf(String::isNotBlank)
            val assistant = detail?.optString("assistant_text")?.takeIf(String::isNotBlank)
            val mapped = when (code) {
                "STT_UNAVAILABLE" -> SttUnavailableException()
                "STT_FAILED" -> SttFailedException()
                "NO_SPEECH" -> EmptyTranscriptException()
                "VOICE_MODEL_UNAVAILABLE" -> VoiceModelUnavailableException()
                "TTS_UNAVAILABLE" -> TtsUnavailableException()
                "TTS_FAILED" -> TtsFailedException()
                else -> error
            }
            return VoiceTurnRemoteException(mapped, transcript, assistant)
        }
        return when (error) {
            is SocketTimeoutException -> BackendTimeoutException(error)
            is ConnectException, is UnknownHostException -> BackendUnavailableException(error)
            is JsonDataException, is IllegalArgumentException -> MalformedBackendResponseException(error)
            else -> error
        }
    }

    private fun <T> Result<T>.voiceSessionFailure(): Result<T> = fold(
        onSuccess = { Result.success(it) },
        onFailure = { error -> Result.failure(when {
            error is HttpException && error.code() == 503 -> VoiceModelUnavailableException()
            error is SocketTimeoutException -> BackendTimeoutException(error)
            error is ConnectException || error is UnknownHostException -> BackendUnavailableException(error)
            error is JsonDataException -> MalformedBackendResponseException(error)
            else -> error
        }) }
    )
}
