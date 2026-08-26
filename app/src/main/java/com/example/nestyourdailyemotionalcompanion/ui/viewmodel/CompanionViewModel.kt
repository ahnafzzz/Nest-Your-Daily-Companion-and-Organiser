package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.BuildConfig
import com.example.nestyourdailyemotionalcompanion.audio.AudioManager
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ChatLog
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.remote.GeminiLiveClient
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import com.google.ai.client.generativeai.GenerativeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CompanionState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isThinking: Boolean = false,
    val isAnalyzing: Boolean = false,
    val lastUserText: String = "",
    val lastAiText: String = "",
    val error: String? = null,
    val rmsAmplitude: Float = 0f,
    val analysisResult: EmotionRecord? = null,
    val analysisSummary: String? = null
)

class CompanionViewModel(
    application: Application,
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository
) : AndroidViewModel(application) {

    private val sessionId = java.util.UUID.randomUUID().toString()

    private val _uiState = MutableStateFlow(CompanionState())
    val uiState: StateFlow<CompanionState> = _uiState.asStateFlow()

    private val audioManager: AudioManager = AudioManager(
        onAudioChunkCaptured = { base64 ->
            geminiClient.sendAudio(base64)
        },
        onRmsChanged = { rms ->
            _uiState.value = _uiState.value.copy(rmsAmplitude = rms)
        }
    )

    private val sessionMessages = mutableListOf<String>()

    private val geminiClient: GeminiLiveClient = GeminiLiveClient(
        apiKey = BuildConfig.GEMINI_API_KEY,
        onAudioReceived = { pcmData ->
            _uiState.value = _uiState.value.copy(isSpeaking = true, isThinking = false)
            // Audio playback is handled by GeminiLiveClient's internal AudioTrack playback loop
        },
        onTextReceived = { text ->
            _uiState.value = _uiState.value.copy(lastAiText = text, isThinking = false)
            saveMessage("model", text)
        },
        onUserTextReceived = { text ->
            _uiState.value = _uiState.value.copy(lastUserText = text, isThinking = true)
            saveMessage("user", text)
        },
        onTurnComplete = {
            _uiState.value = _uiState.value.copy(isSpeaking = false, isThinking = false)
        },
        onError = { error ->
            _uiState.value = _uiState.value.copy(error = error, isListening = false, isThinking = false)
        }
    )

    init {
        geminiClient.connect()
        // Audio playback is handled by GeminiLiveClient's internal AudioTrack playback loop
    }

    fun startListening() {
        if (_uiState.value.isListening) return
        _uiState.value = _uiState.value.copy(isSpeaking = false, error = null)
        if (audioManager.startRecording()) {
            _uiState.value = _uiState.value.copy(isListening = true)
        } else {
            _uiState.value = _uiState.value.copy(
                isListening = false,
                error = "Microphone could not be started"
            )
        }
    }

    fun stopListening() {
        _uiState.value = _uiState.value.copy(isListening = false, isSpeaking = false, isThinking = true)
        audioManager.stopRecording()
        geminiClient.sendAudioStreamEnd()
        // Gemini Live handles turn completion via voice activity detection, so we avoid
        // sending an empty turnComplete message that can be rejected by the server.
    }

    private fun saveMessage(role: String, content: String) {
        val userId = authRepository.currentUserUid ?: return
        synchronized(sessionMessages) {
            sessionMessages.add(if (role == "user") "User: $content" else "Nest: $content")
        }
        viewModelScope.launch {
            repository.saveChatLog(ChatLog(userId = userId, role = role, content = content, sessionId = sessionId))
        }
    }

    private val applicationScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    fun analyzeConversationAndSaveRecord(onNoConversation: (() -> Unit)? = null) {
        // If no valid user session exists or the conversation log is empty,
        // invoke the optional callback and skip analysis.
        // This prevents unnecessary API calls during silent teardown or when
        // the user navigates away without speaking.
        val userId = authRepository.currentUserUid ?: run {
            onNoConversation?.invoke()
            return
        }
        val conversationText = synchronized(sessionMessages) {
            sessionMessages.joinToString("\n").also { sessionMessages.clear() }
        }
        if (conversationText.isBlank()) {
            onNoConversation?.invoke()
            return
        }

        _uiState.value = _uiState.value.copy(isAnalyzing = true)
        applicationScope.launch {
            try {
                val apiKey = BuildConfig.GEMINI_API_KEY
                if (apiKey.isBlank()) {
                    _uiState.value = _uiState.value.copy(isAnalyzing = false)
                    onNoConversation?.invoke()
                    return@launch
                }

                val generativeModel = GenerativeModel(
                    modelName = "gemini-1.5-flash",
                    apiKey = apiKey
                )

                val prompt = """
                    You are an emotional analysis assistant for the Nest wellness app.
                    Analyze the following conversation between the User and Nest (an empathetic companion).
                    
                    Based on the user's statements, perform two tasks:
                    1. Extract the following 9 wellness metrics on a scale of 1 to 10 (where 1 is lowest/poorest and 10 is highest/best):
                       - stress
                       - anxiety
                       - mood
                       - hope
                       - confidence
                       - energy
                       - productivity
                       - sleep
                       - social
                       If the conversation does not contain enough information to judge a metric, assign a neutral score of 5.
                    2. Write a short, empathetic summary (2-3 sentences) reflecting on the user's emotional state, offering gentle support or validation.
                    
                    Respond ONLY with a valid raw JSON object matching this structure (no markdown formatting, no other text):
                    {
                      "metrics": {
                        "stress": Int,
                        "anxiety": Int,
                        "mood": Int,
                        "hope": Int,
                        "confidence": Int,
                        "energy": Int,
                        "productivity": Int,
                        "sleep": Int,
                        "social": Int
                      },
                      "summary": "Empathetic summary text..."
                    }

                    Conversation:
                    $conversationText
                """.trimIndent()

                val response = generativeModel.generateContent(prompt)
                val responseText = response.text?.trim() ?: run {
                    _uiState.value = _uiState.value.copy(isAnalyzing = false)
                    onNoConversation?.invoke()
                    return@launch
                }

                // Clean response if markdown blocks are included
                val cleanedJson = responseText.replace("```json", "").replace("```", "").trim()
                val rootJson = org.json.JSONObject(cleanedJson)
                val metricsJson = rootJson.getJSONObject("metrics")
                val summaryText = rootJson.optString("summary", "")

                val record = EmotionRecord(
                    userId = userId,
                    stress = metricsJson.optInt("stress", 5),
                    anxiety = metricsJson.optInt("anxiety", 5),
                    mood = metricsJson.optInt("mood", 5),
                    hope = metricsJson.optInt("hope", 5),
                    confidence = metricsJson.optInt("confidence", 5),
                    energy = metricsJson.optInt("energy", 5),
                    productivity = metricsJson.optInt("productivity", 5),
                    sleep = metricsJson.optInt("sleep", 5),
                    social = metricsJson.optInt("social", 5),
                    sessionId = sessionId
                )

                repository.saveEmotionRecord(record)
                Log.d("CompanionViewModel", "Successfully extracted and saved wellness data from conversation: $record")

                _uiState.value = _uiState.value.copy(
                    analysisResult = record,
                    analysisSummary = summaryText,
                    isAnalyzing = false
                )
            } catch (e: Exception) {
                Log.e("CompanionViewModel", "Error analyzing conversation: ${e.message}", e)
                _uiState.value = _uiState.value.copy(isAnalyzing = false)
                onNoConversation?.invoke()
            }
        }
    }

    fun clearAnalysis() {
        _uiState.value = _uiState.value.copy(
            analysisResult = null,
            analysisSummary = null,
            isAnalyzing = false
        )
    }

    // Ensure conversation analysis and persistence happen when the ViewModel is destroyed.
    // This covers both explicit back navigation and any other lifecycle teardown where the companion
    // session is no longer active.
    override fun onCleared() {
        super.onCleared()
        analyzeConversationAndSaveRecord(null)
        audioManager.release()
        geminiClient.disconnect()
    }
}
