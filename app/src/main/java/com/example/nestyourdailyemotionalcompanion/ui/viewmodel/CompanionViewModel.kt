package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.BuildConfig
import com.example.nestyourdailyemotionalcompanion.audio.AudioManager
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Conversation
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationMessage
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationRole
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationType
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.remote.GeminiLiveClient
import com.example.nestyourdailyemotionalcompanion.data.remote.TranscriptAccumulator
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.NestRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import com.google.ai.client.generativeai.GenerativeModel
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.example.nestyourdailyemotionalcompanion.domain.repository.*

data class CompanionState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isThinking: Boolean = false,
    val isAnalyzing: Boolean = false,
    val isFinalizing: Boolean = false,
    val lastUserText: String = "",
    val lastAiText: String = "",
    val error: String? = null,
    val rmsAmplitude: Float = 0f,
    val analysisResult: EmotionRecord? = null,
    val analysisSummary: String? = null,
    val textMessages: List<ConversationMessage> = emptyList(),
    val canRetry: Boolean = false
)

class CompanionViewModel(
    application: Application,
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository,
    private val nestRepository: NestRepository,
    private val conversationType: String = ConversationType.VOICE
) : AndroidViewModel(application) {

    val conversationId: String = UUID.randomUUID().toString()
    private val startedAt = System.currentTimeMillis()
    private val userTranscript = TranscriptAccumulator()
    private val assistantTranscript = TranscriptAccumulator()
    private val transcriptMutex = Mutex()
    private val sessionMessages = mutableListOf<String>()
    private val finalizationStarted = AtomicBoolean(false)
    private val textSendInProgress = AtomicBoolean(false)
    private var turnCompleteSignal: CompletableDeferred<Unit>? = null
    private var firstUserUtterance: String? = null
    private val textRetry = TextSendRetry()

    private val recordingFile = File(
        application.filesDir,
        "conversations/$conversationId.wav"
    )

    private val _uiState = MutableStateFlow(CompanionState())
    val uiState: StateFlow<CompanionState> = _uiState.asStateFlow()

    private val audioManager: AudioManager = AudioManager(
        onAudioChunkCaptured = { base64 -> geminiClient?.sendAudio(base64) },
        onRmsChanged = { rms -> _uiState.value = _uiState.value.copy(rmsAmplitude = rms) }
    )

    private val geminiClient: GeminiLiveClient? = if (conversationType == ConversationType.VOICE) GeminiLiveClient(
        apiKey = BuildConfig.GEMINI_API_KEY,
        onAudioReceived = { pcmData ->
            audioManager.appendAssistantAudio(pcmData)
            _uiState.value = _uiState.value.copy(isSpeaking = true, isThinking = false)
        },
        onTextReceived = { text ->
            val accumulated = assistantTranscript.append(text)
            _uiState.value = _uiState.value.copy(lastAiText = accumulated, isThinking = false)
        },
        onUserTextReceived = { text ->
            val accumulated = userTranscript.append(text)
            _uiState.value = _uiState.value.copy(lastUserText = accumulated, isThinking = true)
        },
        onTurnComplete = {
            viewModelScope.launch {
                persistPendingTranscripts()
                _uiState.value = _uiState.value.copy(isSpeaking = false, isThinking = false)
                turnCompleteSignal?.complete(Unit)
            }
        },
        onError = { error ->
            _uiState.value = _uiState.value.copy(error = error, isListening = false, isThinking = false)
            turnCompleteSignal?.complete(Unit)
        }
    ) else null

    private val conversationCreation = viewModelScope.async(Dispatchers.IO) {
        val userId = authRepository.currentUserUid ?: return@async false
        repository.saveConversation(
            Conversation(
                id = conversationId,
                userId = userId,
                title = if (conversationType == ConversationType.VOICE) "Voice conversation" else "Text conversation",
                type = conversationType,
                startedAt = startedAt
            )
        )
        true
    }

    init {
        geminiClient?.connect()
    }

    fun startListening() {
        if (_uiState.value.isListening || _uiState.value.isFinalizing) return
        _uiState.value = _uiState.value.copy(isSpeaking = false, error = null)
        val file = if (conversationType == ConversationType.VOICE) recordingFile else null
        if (audioManager.startRecording(file)) {
            turnCompleteSignal = CompletableDeferred()
            _uiState.value = _uiState.value.copy(isListening = true)
        } else {
            _uiState.value = _uiState.value.copy(
                isListening = false,
                error = "Microphone or local recording could not be started"
            )
        }
    }

    fun stopListening() {
        if (!_uiState.value.isListening) return
        _uiState.value = _uiState.value.copy(isListening = false, isSpeaking = false, isThinking = true)
        audioManager.stopRecording()
        geminiClient?.sendAudioStreamEnd()
    }

    fun sendTextMessage(text: String) {
        if (conversationType != ConversationType.TEXT || text.isBlank() || _uiState.value.isFinalizing) return
        if (!textSendInProgress.compareAndSet(false, true)) return
        val clean = text.trim()
        val attempt = textRetry.begin(clean)
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isThinking = true, error = null, canRetry = false)
                persistMessage(ConversationRole.USER, clean)
                _uiState.value = _uiState.value.copy(
                    textMessages = _uiState.value.textMessages + ConversationMessage(
                        userId = authRepository.currentUserUid.orEmpty(),
                        conversationId = conversationId,
                        role = ConversationRole.USER,
                        content = clean
                    )
                )

                performTextRequest(attempt.payload)
            } catch (error: Exception) {
                showTextFailure(error)
            } finally {
                textSendInProgress.set(false)
                _uiState.value = _uiState.value.copy(isThinking = false)
            }
        }
    }

    fun retryLastTextMessage() {
        val attempt = textRetry.retry() ?: return
        if (!textSendInProgress.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isThinking = true, error = null, canRetry = false)
                // The local USER row is intentionally not inserted again. The stable request ID
                // also makes backend replay safe after an ambiguous timeout or lost response.
                performTextRequest(attempt.payload)
            } catch (error: Exception) {
                showTextFailure(error)
            } finally {
                textSendInProgress.set(false)
                _uiState.value = _uiState.value.copy(isThinking = false)
            }
        }
    }

    private suspend fun performTextRequest(pending: PendingTextSend) {
        val response = nestRepository.sendMessage(conversationId, pending.text, pending.requestId).getOrThrow()
        val reply = response.message.content.trim()
        persistMessage(ConversationRole.ASSISTANT, reply)
        textRetry.complete()
        _uiState.value = _uiState.value.copy(
            lastAiText = reply,
            canRetry = false,
            textMessages = _uiState.value.textMessages + ConversationMessage(
                userId = authRepository.currentUserUid.orEmpty(), conversationId = conversationId,
                role = ConversationRole.ASSISTANT, content = reply
            )
        )
    }

    private fun showTextFailure(error: Exception) {
        _uiState.value = _uiState.value.copy(
            canRetry = true,
            error = when (error) {
                is ModelUnavailableException -> "FastAPI is available, but the Companion model is not ready. Your message was saved."
                is BackendTimeoutException -> "Nest timed out while starting or replying. Your message was saved; retry is safe."
                is BackendUnavailableException, is IOException -> "Cannot reach FastAPI. Check the backend URL and server. Your message was saved."
                is MalformedBackendResponseException -> "FastAPI returned an unreadable response. Your message was saved."
                is ConversationMismatchException -> "FastAPI returned the wrong conversation. Your message was saved."
                is EmptyAssistantResponseException -> "Nest returned an empty response. Your message was saved."
                else -> "Nest could not reply right now. Your message was saved."
            }
        )
    }

    fun finalizeConversation(onComplete: () -> Unit) {
        if (!finalizationStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val wasListening = _uiState.value.isListening
                _uiState.value = _uiState.value.copy(isFinalizing = true, isListening = false)
                if (wasListening) {
                    audioManager.stopRecording()
                    geminiClient?.sendAudioStreamEnd()
                }
                // turnComplete is Gemini's finality boundary. On exit, wait briefly for it and
                // then drain once as a fallback if the connection never sends the boundary.
                withTimeoutOrNull(2_500) { turnCompleteSignal?.await() }
                persistPendingTranscripts()
                audioManager.finishRecording()
                geminiClient?.disconnect()

                val endedAt = System.currentTimeMillis()
                val transcript = synchronized(sessionMessages) { sessionMessages.joinToString("\n") }
                val analysis = if (conversationType == ConversationType.VOICE) {
                    withTimeoutOrNull(15_000) { analyzeTranscript(transcript) }
                } else null
                val fallbackSummary = transcript.lineSequence().firstOrNull()?.take(140)
                val title = firstUserUtterance
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.take(48)
                    ?.ifBlank { null }

                if (conversationCreation.await()) {
                    repository.getConversationById(conversationId)?.let { existing ->
                        repository.updateConversation(
                            existing.copy(
                                title = title ?: existing.title,
                                endedAt = endedAt,
                                duration = endedAt - startedAt,
                                audioUri = recordingFile.takeIf { it.exists() && it.length() > 44 }?.absolutePath,
                                summary = analysis?.second?.ifBlank { null } ?: fallbackSummary
                            )
                        )
                    }
                }

                _uiState.value = _uiState.value.copy(
                    analysisResult = analysis?.first,
                    analysisSummary = analysis?.second
                )
            } catch (e: Exception) {
                Log.e("CompanionViewModel", "Conversation finalization failed", e)
            } finally {
                audioManager.finishRecording()
                geminiClient?.disconnect()
                _uiState.value = _uiState.value.copy(isFinalizing = false, isAnalyzing = false)
                onComplete()
            }
        }
    }

    private suspend fun persistPendingTranscripts() = transcriptMutex.withLock {
        persistMessage(ConversationRole.USER, userTranscript.drain())
        persistMessage(ConversationRole.ASSISTANT, assistantTranscript.drain())
    }

    private suspend fun persistMessage(role: String, content: String) {
        val clean = content.trim()
        val userId = authRepository.currentUserUid ?: return
        if (clean.isEmpty()) return
        conversationCreation.await()
        repository.saveChatLog(
            ConversationMessage(
                userId = userId,
                conversationId = conversationId,
                role = role,
                content = clean
            )
        )
        synchronized(sessionMessages) {
            sessionMessages += if (role == ConversationRole.USER) "User: $clean" else "Nest: $clean"
        }
        if (role == ConversationRole.USER && firstUserUtterance == null) firstUserUtterance = clean
    }

    private suspend fun analyzeTranscript(transcript: String): Pair<EmotionRecord, String>? {
        val userId = authRepository.currentUserUid ?: return null
        if (transcript.isBlank() || BuildConfig.GEMINI_API_KEY.isBlank()) return null
        _uiState.value = _uiState.value.copy(isAnalyzing = true)
        return withContext(Dispatchers.IO) {
            try {
                val model = GenerativeModel("gemini-1.5-flash", BuildConfig.GEMINI_API_KEY)
                val response = model.generateContent(
                    """
                    Analyze this emotional-wellness conversation. Return only raw JSON with
                    {"metrics":{"stress":Int,"anxiety":Int,"mood":Int,"hope":Int,
                    "confidence":Int,"energy":Int,"productivity":Int,"sleep":Int,"social":Int},
                    "summary":"A short empathetic 2-3 sentence summary"}.
                    Use scores 1-10 and use 5 when evidence is unavailable.

                    Conversation:
                    $transcript
                    """.trimIndent()
                )
                val raw = response.text?.replace("```json", "")?.replace("```", "")?.trim()
                    ?: return@withContext null
                val root = org.json.JSONObject(raw)
                val metrics = root.getJSONObject("metrics")
                val record = EmotionRecord(
                    userId = userId,
                    stress = metrics.optInt("stress", 5).coerceIn(1, 10),
                    anxiety = metrics.optInt("anxiety", 5).coerceIn(1, 10),
                    mood = metrics.optInt("mood", 5).coerceIn(1, 10),
                    hope = metrics.optInt("hope", 5).coerceIn(1, 10),
                    confidence = metrics.optInt("confidence", 5).coerceIn(1, 10),
                    energy = metrics.optInt("energy", 5).coerceIn(1, 10),
                    productivity = metrics.optInt("productivity", 5).coerceIn(1, 10),
                    sleep = metrics.optInt("sleep", 5).coerceIn(1, 10),
                    social = metrics.optInt("social", 5).coerceIn(1, 10),
                    sessionId = conversationId
                )
                repository.saveEmotionRecord(record)
                record to root.optString("summary", "")
            } catch (e: Exception) {
                Log.e("CompanionViewModel", "Conversation analysis failed", e)
                null
            }
        }
    }

    override fun onCleared() {
        // Explicit finalizeConversation is the persistence path. Teardown only releases resources.
        audioManager.release()
        geminiClient?.disconnect()
        super.onCleared()
    }
}
