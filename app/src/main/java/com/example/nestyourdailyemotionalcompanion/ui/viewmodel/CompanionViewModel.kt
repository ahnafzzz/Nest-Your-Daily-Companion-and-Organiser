package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.audio.AudioManager
import com.example.nestyourdailyemotionalcompanion.audio.LocalSpeechPlayer
import com.example.nestyourdailyemotionalcompanion.data.local.entity.*
import com.example.nestyourdailyemotionalcompanion.domain.repository.*
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import com.example.nestyourdailyemotionalcompanion.data.repository.UserPreferencesRepository
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionAnalysisRequest

private const val VOICE_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1_000L
private const val CONVERSATION_FINALIZE_TIMEOUT_MS = 2_000L

internal enum class TextFailureCode {
    BACKEND_UNREACHABLE,
    MODEL_UNAVAILABLE,
    REQUEST_TIMEOUT,
    UNKNOWN
}

internal fun textFailureCode(error: Throwable): TextFailureCode = when (error) {
    is BackendUnavailableException -> TextFailureCode.BACKEND_UNREACHABLE
    is ModelUnavailableException -> TextFailureCode.MODEL_UNAVAILABLE
    is BackendTimeoutException -> TextFailureCode.REQUEST_TIMEOUT
    else -> TextFailureCode.UNKNOWN
}

internal enum class VoiceFailureCode {
    STT_UNAVAILABLE,
    STT_FAILED,
    VOICE_MODEL_UNAVAILABLE,
    TTS_UNAVAILABLE,
    TTS_FAILED,
    BACKEND_UNREACHABLE,
    TIMEOUT,
    UNKNOWN
}

internal fun voiceFailureCode(error: Throwable): VoiceFailureCode = when (error) {
    is VoiceTurnRemoteException -> voiceFailureCode(error.failure)
    is SttUnavailableException -> VoiceFailureCode.STT_UNAVAILABLE
    is SttFailedException, is EmptyTranscriptException -> VoiceFailureCode.STT_FAILED
    is VoiceModelUnavailableException -> VoiceFailureCode.VOICE_MODEL_UNAVAILABLE
    is TtsUnavailableException -> VoiceFailureCode.TTS_UNAVAILABLE
    is TtsFailedException -> VoiceFailureCode.TTS_FAILED
    is BackendUnavailableException -> VoiceFailureCode.BACKEND_UNREACHABLE
    is BackendTimeoutException -> VoiceFailureCode.TIMEOUT
    else -> VoiceFailureCode.UNKNOWN
}

internal fun cleanupStaleVoiceCache(cacheDir: File, now: Long = System.currentTimeMillis()) {
    listOf("voice-turns", "voice-replies").forEach { directoryName ->
        val directory = File(cacheDir, directoryName)
        directory.listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() >= VOICE_CACHE_MAX_AGE_MS) file.delete()
        }
        if (directory.listFiles().isNullOrEmpty()) directory.delete()
    }
}

enum class VoiceStage { IDLE, CONNECTING, RECORDING, TRANSCRIBING, SENDING, THINKING, SPEAKING }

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
    val canRetry: Boolean = false,
    val canReplaySpeech: Boolean = false,
    val voiceConnected: Boolean = false,
    val voiceConversationStarted: Boolean = false,
    val voiceStage: VoiceStage = VoiceStage.IDLE
)

class CompanionViewModel(
    application: Application,
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository,
    private val nestRepository: NestRepository,
    private val conversationType: String = ConversationType.VOICE,
    private val preferencesRepository: UserPreferencesRepository? = null
) : AndroidViewModel(application) {
    companion object {
        // The backend accepts analysis immediately and performs it in the background. This
        // process-level scope lets that small trigger survive screen navigation/ViewModel clear.
        private val postSessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
    val conversationId: String = UUID.randomUUID().toString()
    private val startedAt = System.currentTimeMillis()
    private val sessionMessages = mutableListOf<String>()
    private val finalizationStarted = AtomicBoolean(false)
    private val sendInProgress = AtomicBoolean(false)
    private val textRetry = TextSendRetry()
    private val voiceMachine = VoiceTurnStateMachine()
    private var firstUserUtterance: String? = null
    private var voiceTurnJob: Job? = null
    private var voiceRequestId: String? = null
    private var recognizedVoiceTranscript: String? = null
    private var voiceUserPersisted = false
    private var voiceAssistantPersisted = false
    private var greetingStarted = false
    private val recordingFile = File(application.filesDir, "conversations/$conversationId.wav")
    private val turnFile = File(application.cacheDir, "voice-turns/$conversationId.wav")
    private val replyFile = File(application.cacheDir, "voice-replies/$conversationId.wav")
    private val speechPlayer = LocalSpeechPlayer()

    private val _uiState = MutableStateFlow(CompanionState())
    val uiState: StateFlow<CompanionState> = _uiState.asStateFlow()
    private val audioManager = AudioManager(
        onRmsChanged = { rms -> _uiState.update { it.copy(rmsAmplitude = rms) } }
    )

    init {
        cleanupStaleVoiceCache(application.cacheDir)
        if (conversationType == ConversationType.VOICE) {
            setVoiceStage(VoiceStage.CONNECTING, null)
            viewModelScope.launch {
                nestRepository.startVoiceSession(conversationId).fold(
                    onSuccess = {
                        setVoiceStage(VoiceStage.IDLE, null)
                        _uiState.update { it.copy(voiceConnected = true) }
                    },
                    onFailure = { error ->
                        Log.w("NestVoice", "voice_session_start_failed code=${voiceFailureCode(error)}")
                        setVoiceStage(
                            VoiceStage.IDLE,
                            "Nest Voice is unavailable right now. Your recording was kept."
                        )
                        _uiState.update { it.copy(voiceConnected = false) }
                    }
                )
            }
        } else if (conversationType == ConversationType.TEXT) {
            viewModelScope.launch {
                val name = resolvedNestName(
                    preferencesRepository?.preferredName?.first(),
                    authRepository.currentDisplayName
                )
                val greeting = if (name == null) "Hi, how are you today?" else "Hi $name, how are you today?"
                appendVisibleMessage(ConversationRole.ASSISTANT, greeting)
                persistMessage(ConversationRole.ASSISTANT, greeting)
            }
        }
    }
    private val conversationCreation = viewModelScope.async(Dispatchers.IO) {
        val userId = authRepository.currentUserUid ?: return@async false
        repository.saveConversation(Conversation(
            id = conversationId, userId = userId,
            title = if (conversationType == ConversationType.VOICE) "Voice conversation" else "Text conversation",
            type = conversationType, startedAt = startedAt
        ))
        true
    }

    fun startListening() {
        if (conversationType != ConversationType.VOICE || !_uiState.value.voiceConnected || voiceMachine.current != VoiceStage.IDLE || _uiState.value.isFinalizing) return
        if (!greetingStarted) {
            playInitialGreeting()
            return
        }
        startMicrophoneCapture()
    }

    private fun startMicrophoneCapture() {
        if (!_uiState.value.voiceConnected || voiceMachine.current != VoiceStage.IDLE || _uiState.value.isFinalizing) return
        speechPlayer.stop(); replyFile.delete(); turnFile.parentFile?.mkdirs()
        voiceRequestId = UUID.randomUUID().toString()
        recognizedVoiceTranscript = null
        voiceUserPersisted = false
        voiceAssistantPersisted = false
        if (audioManager.startRecording(recordingFile, turnFile)) setVoiceStage(VoiceStage.RECORDING, null)
        else setVoiceStage(VoiceStage.IDLE, "Nest could not start the microphone")
    }

    private fun playInitialGreeting() {
        if (greetingStarted) return
        greetingStarted = true
        setVoiceStage(VoiceStage.THINKING, null)
        voiceTurnJob = viewModelScope.launch {
            val name = resolvedNestName(
                preferencesRepository?.preferredName?.first(),
                authRepository.currentDisplayName
            )?.take(40)
            val greeting = if (name == null) "Hi, how are you today?" else "Hi $name, how are you today?"
            nestRepository.synthesizeVoice(greeting).fold(
                onSuccess = { audio ->
                    try {
                        replyFile.parentFile?.mkdirs()
                        replyFile.writeBytes(audio)
                        audioManager.appendAssistantWav(audio)
                        persistMessage(ConversationRole.ASSISTANT, greeting)
                        appendVisibleMessage(ConversationRole.ASSISTANT, greeting)
                        _uiState.update { it.copy(
                            lastAiText = greeting,
                            voiceConversationStarted = true,
                            canReplaySpeech = true,
                            error = null
                        ) }
                        Log.i("NestVoice", "stage=AUDIO_RECEIVED audio_bytes=${audio.size} kind=greeting")
                        setVoiceStage(VoiceStage.SPEAKING, null)
                        playReplyAudio(autoListen = true)
                    } catch (error: Exception) {
                        greetingStarted = false
                        setVoiceStage(VoiceStage.IDLE, "Nest Voice is unavailable right now.")
                    }
                },
                onFailure = { error ->
                    greetingStarted = false
                    Log.w("NestVoice", "greeting_failed code=${voiceFailureCode(error)}")
                    setVoiceStage(VoiceStage.IDLE, "Nest Voice is unavailable right now.")
                }
            )
        }
    }

    fun microphonePermissionDenied() {
        if (_uiState.value.voiceStage == VoiceStage.IDLE) _uiState.update { it.copy(
            error = "Nest needs microphone access for voice conversations."
        ) }
    }

    fun stopListening() {
        if (_uiState.value.voiceStage != VoiceStage.RECORDING) return
        audioManager.stopRecording()
        Log.i("NestVoice", "stage=AUDIO_CAPTURED audio_bytes=${turnFile.length()}")
        processRecordedVoiceTurn()
    }

    fun retryLastVoiceMessage() {
        if (conversationType != ConversationType.VOICE || _uiState.value.voiceStage != VoiceStage.IDLE) return
        if (!turnFile.exists()) return
        if (voiceRequestId == null) voiceRequestId = UUID.randomUUID().toString()
        processRecordedVoiceTurn()
    }

    fun speakAgain() {
        if (_uiState.value.voiceStage != VoiceStage.IDLE || !replyFile.exists()) return
        setVoiceStage(VoiceStage.THINKING, null)
        setVoiceStage(VoiceStage.SPEAKING, null)
        playReplyAudio()
    }

    fun stopSpeaking() {
        if (_uiState.value.voiceStage == VoiceStage.SPEAKING) {
            speechPlayer.stop()
            setVoiceStage(VoiceStage.IDLE, null)
        }
    }

    fun cancelVoiceTurn() {
        when (_uiState.value.voiceStage) {
            VoiceStage.RECORDING -> audioManager.stopRecording()
            VoiceStage.SPEAKING -> speechPlayer.stop()
            else -> voiceTurnJob?.cancel()
        }
        voiceTurnJob?.cancel(); voiceTurnJob = null; audioManager.stopRecording(); turnFile.delete()
        setVoiceStage(VoiceStage.IDLE, "Voice turn cancelled")
    }

    fun sendTextMessage(text: String) {
        if (conversationType != ConversationType.TEXT || text.isBlank() || _uiState.value.isFinalizing) return
        if (!sendInProgress.compareAndSet(false, true)) return
        val clean = text.trim(); val attempt = textRetry.begin(clean)
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isThinking = true, error = null, canRetry = false) }
                appendVisibleMessage(ConversationRole.USER, clean)
                persistMessage(ConversationRole.USER, clean)
                performTextRequest(attempt.payload)
            } catch (error: Exception) { showTextFailure(error) }
            finally { sendInProgress.set(false); _uiState.update { it.copy(isThinking = false) } }
        }
    }

    fun retryLastTextMessage() {
        val attempt = textRetry.retry() ?: return
        if (!sendInProgress.compareAndSet(false, true)) return
        viewModelScope.launch {
            try { _uiState.update { it.copy(isThinking = true, error = null, canRetry = false) }; performTextRequest(attempt.payload) }
            catch (error: Exception) { showTextFailure(error) }
            finally { sendInProgress.set(false); _uiState.update { it.copy(isThinking = false) } }
        }
    }

    private suspend fun performTextRequest(pending: PendingTextSend) {
        val reply = nestRepository.sendMessage(conversationId, pending.text, pending.requestId).getOrThrow().message.content.trim()
        appendVisibleMessage(ConversationRole.ASSISTANT, reply)
        persistMessage(ConversationRole.ASSISTANT, reply)
        textRetry.complete(); _uiState.update { it.copy(lastAiText = reply, canRetry = false) }
    }

    private fun showTextFailure(error: Exception) {
        Log.w("NestText", "send_failed code=${textFailureCode(error)}")
        _uiState.update { it.copy(canRetry = true, error = networkError(error, true)) }
    }

    private fun networkError(error: Exception, transcriptSaved: Boolean, tts: Boolean = false): String {
        val suffix = if (transcriptSaved) " Your message is saved." else ""
        return when (error) {
            else -> if (tts) "Nest could not play that reply." else "Nest is not available right now.$suffix"
        }
    }

    fun finalizeConversation(onComplete: () -> Unit) {
        if (!finalizationStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isFinalizing = true) }
                withTimeout(CONVERSATION_FINALIZE_TIMEOUT_MS) {
                    voiceTurnJob?.cancel(); speechPlayer.stop()
                    if (_uiState.value.voiceStage == VoiceStage.RECORDING) audioManager.stopRecording()
                    audioManager.finishRecording()
                    val endedAt = System.currentTimeMillis()
                    val transcript = synchronized(sessionMessages) { sessionMessages.joinToString("\n") }
                    val title = firstUserUtterance?.replace(Regex("\\s+"), " ")?.trim()?.take(48)?.ifBlank { null }
                    if (conversationCreation.await()) repository.getConversationById(conversationId)?.let { existing ->
                        repository.updateConversation(existing.copy(
                            title = title ?: existing.title, endedAt = endedAt, duration = endedAt - startedAt,
                            audioUri = recordingFile.takeIf { it.exists() && it.length() > 44 }?.absolutePath,
                            summary = transcript.lineSequence().firstOrNull()?.take(140)
                        ))
                    }
                }
            } catch (_: TimeoutCancellationException) {
                Log.w("CompanionViewModel", "Conversation finalization timed out; continuing navigation")
            } catch (error: Exception) { Log.e("CompanionViewModel", "Conversation finalization failed", error) }
            finally {
                queuePostSessionAnalysis()
                audioManager.finishRecording(); speechPlayer.stop(); replyFile.delete(); turnFile.delete()
                _uiState.update { it.copy(isFinalizing = false) }; onComplete()
            }
        }
    }

    private fun queuePostSessionAnalysis() {
        val userId = authRepository.currentUserUid ?: return
        postSessionScope.launch {
            if (conversationType == ConversationType.VOICE) {
                withTimeoutOrNull(1_500) { nestRepository.endVoiceSession(conversationId) }
            }
            runCatching {
                val conversation = repository.getConversationById(conversationId)
                val goals = preferencesRepository?.personalGoals?.first().orEmpty()
                    .lineSequence().map(String::trim).filter(String::isNotBlank).take(20).toList()
                val context = SessionAnalysisRequest(
                    conversationType = conversationType,
                    title = conversation?.title,
                    profileGoals = goals,
                    existingTasks = repository.getAllTasks(userId).first().map { it.title }.take(100),
                    existingEvents = repository.getAllEvents(userId).first().map { it.title }.take(100),
                    existingMemories = repository.getAllMemories(userId).first().map { it.content }.take(100)
                )
                nestRepository.analyzeConversation(conversationId, context).getOrThrow()
            }.onFailure { error ->
                Log.w(
                    "NestAnalysis",
                    "queue_failed code=${error::class.java.simpleName} conversation_id=$conversationId"
                )
            }
        }
    }

    private suspend fun persistMessage(role: String, content: String) {
        val clean = content.trim(); val userId = authRepository.currentUserUid ?: return
        if (clean.isEmpty()) return
        conversationCreation.await()
        repository.saveChatLog(ConversationMessage(userId = userId, conversationId = conversationId, role = role, content = clean))
        synchronized(sessionMessages) { sessionMessages += if (role == ConversationRole.USER) "User: $clean" else "Nest: $clean" }
        if (role == ConversationRole.USER && firstUserUtterance == null) firstUserUtterance = clean
    }

    private fun appendVisibleMessage(role: String, content: String) {
        _uiState.update { current ->
            current.copy(textMessages = current.textMessages + ConversationMessage(
                userId = authRepository.currentUserUid.orEmpty(), conversationId = conversationId, role = role, content = content
            ))
        }
    }

    private fun setVoiceStage(stage: VoiceStage, error: String? = _uiState.value.error, canRetry: Boolean = _uiState.value.canRetry) {
        if (!voiceMachine.transition(stage)) return
        _uiState.update { current ->
            current.copy(
                voiceStage = stage, isListening = stage == VoiceStage.RECORDING,
                isThinking = stage in setOf(VoiceStage.CONNECTING, VoiceStage.TRANSCRIBING, VoiceStage.SENDING, VoiceStage.THINKING),
                isSpeaking = stage == VoiceStage.SPEAKING, error = error, canRetry = canRetry
            )
        }
    }

    override fun onCleared() {
        if (finalizationStarted.compareAndSet(false, true)) {
            // Finalize in the process-level scope so it survives ViewModel destruction
            postSessionScope.launch {
                try {
                    val endedAt = System.currentTimeMillis()
                    val transcript = synchronized(sessionMessages) { sessionMessages.joinToString("\n") }
                    val title = firstUserUtterance?.replace(Regex("\\s+"), " ")?.trim()?.take(48)?.ifBlank { null }
                    if (conversationCreation.await()) repository.getConversationById(conversationId)?.let { existing ->
                        repository.updateConversation(existing.copy(
                            title = title ?: existing.title, endedAt = endedAt, duration = endedAt - startedAt,
                            audioUri = recordingFile.takeIf { it.exists() && it.length() > 44 }?.absolutePath,
                            summary = transcript.lineSequence().firstOrNull()?.take(140)
                        ))
                    }
                } catch (_: Exception) {}
                finally { queuePostSessionAnalysis() }
            }
        }
        voiceTurnJob?.cancel(); speechPlayer.stop()
        audioManager.release(); turnFile.delete(); replyFile.delete(); super.onCleared()
    }

    private fun processRecordedVoiceTurn() {
        if (!turnFile.exists() || turnFile.length() <= 44L) {
            setVoiceStage(VoiceStage.IDLE, "Nest couldn't hear anything. Try again.")
            return
        }
        val requestId = voiceRequestId ?: UUID.randomUUID().toString().also { voiceRequestId = it }
        setVoiceStage(VoiceStage.TRANSCRIBING, null, canRetry = false)
        Log.i(
            "NestVoice",
            "stage=VOICE_REQUEST_STARTED transcript_reused=${recognizedVoiceTranscript != null} " +
                "audio_bytes=${if (recognizedVoiceTranscript == null) turnFile.length() else 0}"
        )
        voiceTurnJob?.cancel()
        voiceTurnJob = viewModelScope.launch {
            try {
                val retainedTranscript = recognizedVoiceTranscript
                val result = nestRepository.sendVoiceTurn(
                    conversationId = conversationId,
                    requestId = requestId,
                    wavFile = turnFile.takeIf { retainedTranscript == null },
                    recognizedTranscript = retainedTranscript
                ).getOrThrow()
                recognizedVoiceTranscript = result.transcript
                setVoiceStage(VoiceStage.SENDING, null)
                if (!voiceUserPersisted) {
                    persistMessage(ConversationRole.USER, result.transcript)
                    appendVisibleMessage(ConversationRole.USER, result.transcript)
                    voiceUserPersisted = true
                }
                Log.i("NestVoice", "stage=USER_TRANSCRIPT_PERSISTED")
                setVoiceStage(VoiceStage.THINKING, null)
                if (!voiceAssistantPersisted) {
                    persistMessage(ConversationRole.ASSISTANT, result.assistantText)
                    appendVisibleMessage(ConversationRole.ASSISTANT, result.assistantText)
                    voiceAssistantPersisted = true
                }
                Log.i("NestVoice", "stage=VOICE_REPLY_COMPLETE")
                replyFile.parentFile?.mkdirs()
                replyFile.writeBytes(result.audioWav)
                runCatching { audioManager.appendAssistantWav(result.audioWav) }
                    .onFailure { Log.w("NestVoice", "stage=SESSION_AUDIO_APPEND_FAILED code=${it::class.java.simpleName}") }
                _uiState.update { it.copy(
                    lastUserText = result.transcript,
                    lastAiText = result.assistantText,
                    canRetry = false,
                    canReplaySpeech = true,
                    error = null
                ) }
                voiceRequestId = null
                recognizedVoiceTranscript = null
                turnFile.delete()
                setVoiceStage(VoiceStage.SPEAKING, null)
                playReplyAudio()
            } catch (error: Exception) {
                val remote = error as? VoiceTurnRemoteException
                remote?.recognizedTranscript?.let { transcript ->
                    recognizedVoiceTranscript = transcript
                    if (!voiceUserPersisted) {
                        persistMessage(ConversationRole.USER, transcript)
                        appendVisibleMessage(ConversationRole.USER, transcript)
                        voiceUserPersisted = true
                    }
                    _uiState.update { it.copy(lastUserText = transcript) }
                }
                remote?.assistantText?.let { assistant ->
                    if (!voiceAssistantPersisted) {
                        persistMessage(ConversationRole.ASSISTANT, assistant)
                        appendVisibleMessage(ConversationRole.ASSISTANT, assistant)
                        voiceAssistantPersisted = true
                    }
                    _uiState.update { it.copy(lastAiText = assistant) }
                }
                Log.w(
                    "NestVoice",
                    "voice_turn_failed code=${voiceFailureCode(error)} cause=${error::class.java.simpleName}"
                )
                setVoiceStage(
                    VoiceStage.IDLE,
                    "Nest Voice is unavailable right now. Your recording was kept.",
                    canRetry = turnFile.exists()
                )
            }
        }
    }

    private fun playReplyAudio(autoListen: Boolean = false) {
        Log.i("NestVoice", "stage=PLAYBACK_STARTED audio_bytes=${replyFile.length()}")
        if (!speechPlayer.play(
                replyFile,
                onComplete = {
                    Log.i("NestVoice", "stage=PLAYBACK_COMPLETE")
                    setVoiceStage(VoiceStage.IDLE, null)
                    if (autoListen) startMicrophoneCapture()
                },
                onError = { setVoiceStage(VoiceStage.IDLE, "Nest could not play that reply.") }
            )
        ) {
            setVoiceStage(VoiceStage.IDLE, "Nest could not play that reply.")
        }
    }
}
