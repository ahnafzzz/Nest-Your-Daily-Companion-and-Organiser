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
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

private const val VOICE_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1_000L

internal fun cleanupStaleVoiceCache(cacheDir: File, now: Long = System.currentTimeMillis()) {
    listOf("voice-turns", "voice-replies").forEach { directoryName ->
        val directory = File(cacheDir, directoryName)
        directory.listFiles()?.forEach { file ->
            if (file.isFile && now - file.lastModified() >= VOICE_CACHE_MAX_AGE_MS) file.delete()
        }
        if (directory.listFiles().isNullOrEmpty()) directory.delete()
    }
}

enum class VoiceStage { IDLE, RECORDING, TRANSCRIBING, SENDING, THINKING, SPEAKING }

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
    val voiceStage: VoiceStage = VoiceStage.IDLE
)

class CompanionViewModel(
    application: Application,
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository,
    private val nestRepository: NestRepository,
    private val conversationType: String = ConversationType.VOICE
) : AndroidViewModel(application) {
    init {
        cleanupStaleVoiceCache(application.cacheDir)
    }

    val conversationId: String = UUID.randomUUID().toString()
    private val startedAt = System.currentTimeMillis()
    private val sessionMessages = mutableListOf<String>()
    private val finalizationStarted = AtomicBoolean(false)
    private val sendInProgress = AtomicBoolean(false)
    private val textRetry = TextSendRetry()
    private val voiceRetry = TextSendRetry()
    private val voiceMachine = VoiceTurnStateMachine()
    private var firstUserUtterance: String? = null
    private var voiceTurnJob: Job? = null
    private val recordingFile = File(application.filesDir, "conversations/$conversationId.wav")
    private val turnFile = File(application.cacheDir, "voice-turns/$conversationId.wav")
    private val replyFile = File(application.cacheDir, "voice-replies/$conversationId.wav")
    private val speechPlayer = LocalSpeechPlayer()

    private val _uiState = MutableStateFlow(CompanionState())
    val uiState: StateFlow<CompanionState> = _uiState.asStateFlow()
    private val audioManager = AudioManager(
        onAudioChunkCaptured = {},
        onRmsChanged = { _uiState.value = _uiState.value.copy(rmsAmplitude = it) }
    )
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
        if (conversationType != ConversationType.VOICE || voiceMachine.current != VoiceStage.IDLE || _uiState.value.isFinalizing) return
        speechPlayer.stop(); turnFile.parentFile?.mkdirs()
        if (audioManager.startRecording(recordingFile, turnFile)) setVoiceStage(VoiceStage.RECORDING, null)
        else setVoiceStage(VoiceStage.IDLE, "Microphone permission or local recording is unavailable")
    }

    fun microphonePermissionDenied() {
        if (_uiState.value.voiceStage == VoiceStage.IDLE) _uiState.value = _uiState.value.copy(
            error = "Microphone permission is required for voice conversation"
        )
    }

    fun stopListening() {
        if (_uiState.value.voiceStage != VoiceStage.RECORDING) return
        audioManager.stopRecording(); setVoiceStage(VoiceStage.TRANSCRIBING, null)
        voiceTurnJob = viewModelScope.launch { transcribeAndSend() }
    }

    private suspend fun transcribeAndSend() {
        try {
            val transcript = nestRepository.transcribeVoice(turnFile).getOrThrow().trim()
            if (transcript.isBlank()) throw EmptyTranscriptException()
            _uiState.value = _uiState.value.copy(lastUserText = transcript)
            val attempt = voiceRetry.begin(transcript)
            persistMessage(ConversationRole.USER, transcript); appendVisibleMessage(ConversationRole.USER, transcript)
            performVoiceRequest(attempt.payload)
        } catch (error: Exception) {
            when (error) {
                is EmptyTranscriptException -> { turnFile.delete(); setVoiceStage(VoiceStage.IDLE, "No speech was detected. Try again closer to the microphone.") }
                is SttUnavailableException -> setVoiceStage(VoiceStage.IDLE, "Local speech-to-text is unavailable. Check the FastAPI STT runtime.")
                is SttFailedException -> setVoiceStage(VoiceStage.IDLE, "Speech transcription failed. Your turn was not sent.")
                is kotlinx.coroutines.CancellationException -> Unit
                else -> setVoiceStage(VoiceStage.IDLE, networkError(error, false))
            }
        } finally { turnFile.delete() }
    }

    private suspend fun performVoiceRequest(pending: PendingTextSend) {
        if (!sendInProgress.compareAndSet(false, true)) return
        try {
            setVoiceStage(VoiceStage.SENDING, null)
            yield()
            setVoiceStage(VoiceStage.THINKING, null)
            val response = nestRepository.sendMessage(conversationId, pending.text, pending.requestId).getOrThrow()
            val reply = response.message.content.trim()
            persistMessage(ConversationRole.ASSISTANT, reply); appendVisibleMessage(ConversationRole.ASSISTANT, reply)
            voiceRetry.complete()
            _uiState.value = _uiState.value.copy(lastAiText = reply, canRetry = false, canReplaySpeech = true)
            synthesizeAndPlay(reply)
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            setVoiceStage(VoiceStage.IDLE, networkError(error, true), canRetry = true)
        } finally { sendInProgress.set(false) }
    }

    fun retryLastVoiceMessage() {
        if (conversationType != ConversationType.VOICE || _uiState.value.voiceStage != VoiceStage.IDLE) return
        val attempt = voiceRetry.retry() ?: return
        voiceTurnJob = viewModelScope.launch { performVoiceRequest(attempt.payload) }
    }

    private suspend fun synthesizeAndPlay(text: String, appendToArchive: Boolean = true) {
        try {
            val wav = nestRepository.synthesizeVoice(text).getOrThrow()
            replyFile.parentFile?.mkdirs(); replyFile.writeBytes(wav)
            if (appendToArchive) audioManager.appendAssistantWav(wav)
            setVoiceStage(VoiceStage.SPEAKING, null)
            if (!speechPlayer.play(replyFile, { setVoiceStage(VoiceStage.IDLE, null) }, {
                    setVoiceStage(VoiceStage.IDLE, "Assistant text was saved, but audio playback failed")
                })) throw TtsFailedException()
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            val message = when (error) {
                is TtsUnavailableException -> "Assistant text was saved, but local text-to-speech is unavailable"
                is TtsFailedException -> "Assistant text was saved, but speech synthesis failed"
                else -> networkError(error, true, tts = true)
            }
            setVoiceStage(VoiceStage.IDLE, message)
        }
    }

    fun speakAgain() {
        val reply = _uiState.value.lastAiText.takeIf { it.isNotBlank() } ?: return
        if (_uiState.value.voiceStage == VoiceStage.IDLE) {
            setVoiceStage(VoiceStage.THINKING, null)
            voiceTurnJob = viewModelScope.launch { synthesizeAndPlay(reply, appendToArchive = false) }
        }
    }

    fun stopSpeaking() {
        if (_uiState.value.voiceStage == VoiceStage.SPEAKING) { speechPlayer.stop(); setVoiceStage(VoiceStage.IDLE, null) }
    }

    fun cancelVoiceTurn() {
        when (_uiState.value.voiceStage) {
            VoiceStage.RECORDING -> audioManager.stopRecording()
            VoiceStage.SPEAKING -> speechPlayer.stop()
            else -> voiceTurnJob?.cancel()
        }
        voiceTurnJob?.cancel(); voiceTurnJob = null; turnFile.delete()
        setVoiceStage(VoiceStage.IDLE, "Voice turn cancelled")
    }

    fun sendTextMessage(text: String) {
        if (conversationType != ConversationType.TEXT || text.isBlank() || _uiState.value.isFinalizing) return
        if (!sendInProgress.compareAndSet(false, true)) return
        val clean = text.trim(); val attempt = textRetry.begin(clean)
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isThinking = true, error = null, canRetry = false)
                persistMessage(ConversationRole.USER, clean); appendVisibleMessage(ConversationRole.USER, clean)
                performTextRequest(attempt.payload)
            } catch (error: Exception) { showTextFailure(error) }
            finally { sendInProgress.set(false); _uiState.value = _uiState.value.copy(isThinking = false) }
        }
    }

    fun retryLastTextMessage() {
        val attempt = textRetry.retry() ?: return
        if (!sendInProgress.compareAndSet(false, true)) return
        viewModelScope.launch {
            try { _uiState.value = _uiState.value.copy(isThinking = true, error = null, canRetry = false); performTextRequest(attempt.payload) }
            catch (error: Exception) { showTextFailure(error) }
            finally { sendInProgress.set(false); _uiState.value = _uiState.value.copy(isThinking = false) }
        }
    }

    private suspend fun performTextRequest(pending: PendingTextSend) {
        val reply = nestRepository.sendMessage(conversationId, pending.text, pending.requestId).getOrThrow().message.content.trim()
        persistMessage(ConversationRole.ASSISTANT, reply); appendVisibleMessage(ConversationRole.ASSISTANT, reply)
        textRetry.complete(); _uiState.value = _uiState.value.copy(lastAiText = reply, canRetry = false)
    }

    private fun showTextFailure(error: Exception) {
        _uiState.value = _uiState.value.copy(canRetry = true, error = networkError(error, true))
    }

    private fun networkError(error: Exception, transcriptSaved: Boolean, tts: Boolean = false): String {
        val suffix = if (transcriptSaved) " The recognized message remains saved." else ""
        return when (error) {
            is ModelUnavailableException -> "FastAPI is available, but the Companion model is unavailable.$suffix"
            is BackendTimeoutException -> "The local service timed out while starting or replying.$suffix"
            is BackendUnavailableException, is IOException -> "Cannot reach FastAPI. Check its URL and server.$suffix"
            is MalformedBackendResponseException -> "FastAPI returned an unreadable response.$suffix"
            is ConversationMismatchException -> "FastAPI returned the wrong conversation.$suffix"
            is EmptyAssistantResponseException -> "Nest returned an empty response.$suffix"
            else -> if (tts) "Assistant text was saved, but audio could not be generated" else "Nest could not reply right now.$suffix"
        }
    }

    fun finalizeConversation(onComplete: () -> Unit) {
        if (!finalizationStarted.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _uiState.value = _uiState.value.copy(isFinalizing = true)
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
            } catch (error: Exception) { Log.e("CompanionViewModel", "Conversation finalization failed", error) }
            finally {
                audioManager.finishRecording(); speechPlayer.stop(); replyFile.delete(); turnFile.delete()
                _uiState.value = _uiState.value.copy(isFinalizing = false); onComplete()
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
        _uiState.value = _uiState.value.copy(textMessages = _uiState.value.textMessages + ConversationMessage(
            userId = authRepository.currentUserUid.orEmpty(), conversationId = conversationId, role = role, content = content
        ))
    }

    private fun setVoiceStage(stage: VoiceStage, error: String? = _uiState.value.error, canRetry: Boolean = _uiState.value.canRetry) {
        if (!voiceMachine.transition(stage)) return
        _uiState.value = _uiState.value.copy(
            voiceStage = stage, isListening = stage == VoiceStage.RECORDING,
            isThinking = stage in setOf(VoiceStage.TRANSCRIBING, VoiceStage.SENDING, VoiceStage.THINKING),
            isSpeaking = stage == VoiceStage.SPEAKING, error = error, canRetry = canRetry
        )
    }

    override fun onCleared() {
        voiceTurnJob?.cancel(); speechPlayer.stop(); audioManager.release(); turnFile.delete(); replyFile.delete(); super.onCleared()
    }
}
