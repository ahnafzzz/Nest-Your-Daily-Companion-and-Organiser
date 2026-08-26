# Nest Detailed Technical Report

## 1. Overview
Nest is an Android mobile application built in Kotlin that provides a voice-enabled emotional companion. It supports real-time speech capture, live streaming to Gemini Live, AI-driven audio responses, session persistence, and post-session emotional analysis.

This report documents the system architecture, data flow, key components, and implementation details using actual source code examples from the repository.

---

## 2. Architecture and Layering
The implementation follows a Clean Architecture style with the following layers:

- UI layer: Compose screens and navigation
- ViewModel layer: state management and business workflow
- Domain layer: repository interfaces
- Data layer: Room database, remote API client, authentication, export logic

### Primary source files
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/MainActivity.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/CompanionViewModel.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/remote/GeminiLiveClient.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/audio/AudioManager.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/NestDatabase.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/dao/WellnessDao.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/ChatLog.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/EmotionRecord.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/WellnessRepositoryImpl.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/DashboardViewModel.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/DataExportManager.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/CompanionScreen.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/DashboardScreen.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/ConversationsScreen.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/worker/SurveyScheduler.kt`

---

## 3. Application Entry and Navigation
### `MainActivity.kt`
The `MainActivity` sets up:
- edge-to-edge UI
- WorkManager-based scheduling
- Room database singleton
- repository and ViewModel instances
- navigation via `NavDisplay` and `rememberNavBackStack`

Key code:

```kotlin
val database = NestDatabase.getDatabase(applicationContext)
val repository = WellnessRepositoryImpl(database.wellnessDao())
val authRepository = AuthRepositoryImpl()

val surveyViewModel = SurveyViewModel(repository, authRepository)
val dashboardViewModel = DashboardViewModel(repository, authRepository)
val authViewModel = AuthViewModel(authRepository)
```

The AI Companion screen creates a local ViewModel scoped to Compose:

```kotlin
val localCompanionViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
    CompanionViewModel(application, repository, authRepository)
}
```

This ensures companion lifecycle and cleanup happen with navigation.

---

## 4. Audio Capture and Real-Time Streaming
### `AudioManager.kt`
The `AudioManager` captures microphone audio at 16 kHz mono PCM and streams it as Base64.

Important methods:

```kotlin
fun startRecording() {
    if (isRecording) return
    audioRecord = AudioRecord(
        MediaRecorder.AudioSource.MIC,
        SAMPLE_RATE,
        CHANNEL_CONFIG_IN,
        AUDIO_FORMAT,
        BUFFER_SIZE_IN
    )

    audioRecord?.startRecording()
    isRecording = true

    scope.launch {
        val buffer = ByteArray(BUFFER_SIZE_IN)
        while (isRecording) {
            val read = audioRecord?.read(buffer, 0, buffer.size) ?: 0
            if (read > 0) {
                val chunk = buffer.copyOf(read)
                val base64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
                onAudioChunkCaptured(base64)
                calculateRms(chunk)
            }
        }
    }
}
```

The RMS amplitude is calculated for UI visualization using a simple power estimate:

```kotlin
private fun calculateRms(audioData: ByteArray) {
    if (audioData.size < 2) return
    var sum = 0.0
    for (i in 0 until (audioData.size - 1) step 2) {
        val sample = ((audioData[i+1].toInt() shl 8) or (audioData[i].toInt() and 0xFF)).toShort()
        sum += sample * sample
    }
    val rms = sqrt(sum / (audioData.size / 2))
    val db = if (rms > 0) 20 * log10(rms / 32768.0) + 30 else -2.0
    onRmsChanged(db.toFloat())
}
```

---

## 5. Gemini Live API Client
### `GeminiLiveClient.kt`
This class maintains a WebSocket connection to the Gemini Live API and handles bidirectional audio and text.

#### Setup
The connection is established using the `v1beta` endpoint and `models/gemini-2.5-flash-native-audio-latest`.

```kotlin
val url = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
```

The initial setup message configures audio output and empathy instructions:

```kotlin
val setup = SetupMessage(
    setup = SetupConfig(
        model = "models/gemini-2.5-flash-native-audio-latest",
        generationConfig = GenerationConfig(
            responseModalities = listOf("AUDIO"),
            speechConfig = SpeechConfig(
                voiceConfig = VoiceConfig(
                    prebuiltVoiceConfig = PrebuiltVoiceConfig(voiceName = "Aoede")
                )
            )
        ),
        systemInstruction = Content(
            parts = listOf(Part(text = "You are Nest, a deeply empathetic emotional wellness companion..."))
        )
    )
)
```

#### Audio and text streaming
Audio is sent as `RealtimeInput` with MIME type `audio/pcm;rate=16000`.

```kotlin
val input = RealtimeInput(
    realtimeInput = MediaChunks(
        mediaChunks = listOf(
            InlineData(mimeType = "audio/pcm;rate=16000", data = audioBase64)
        )
    )
)
```

#### Receiving server messages
Incoming WebSocket messages are parsed into `ServerContent` and model audio or text is routed to callbacks:

```kotlin
message.serverContent?.inputTranscription?.text?.let { userText ->
    onUserTextReceived(userText)
}

message.serverContent?.modelTurn?.parts?.forEach { part ->
    part.inlineData?.let { ... }
    part.text?.let { onTextReceived(it) }
}
```

#### Audio playback
The client consumes audio chunks in a dedicated `AudioTrack` playback thread:

```kotlin
audioTrack?.play()
...
while (isPlaying) {
    val chunk = audioQueue.poll(100, TimeUnit.MILLISECONDS)
    if (chunk != null && isPlaying) {
        audioTrack?.write(chunk, 0, chunk.size)
    }
}
```

---

## 6. Companion State and Business Logic
### `CompanionViewModel.kt`
The companion ViewModel manages the live session state, saves conversation logs, and performs post-session emotional analysis.

#### State model
The UI state is captured in `CompanionState`:

```kotlin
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
```

#### Saving conversation logs
Each user or AI utterance is persisted to the local database with `sessionId`.

```kotlin
private fun saveMessage(role: String, content: String) {
    val userId = authRepository.currentUserUid ?: return
    sessionMessages.add(if (role == "user") "User: $content" else "Nest: $content")
    viewModelScope.launch {
        repository.saveChatLog(ChatLog(userId = userId, role = role, content = content, sessionId = sessionId))
    }
}
```

#### Live audio lifecycle
Start and stop listening commands trigger audio recording and Gemini streaming:

```kotlin
fun startListening() {
    if (_uiState.value.isListening) return
    _uiState.value = _uiState.value.copy(isListening = true, error = null)
    audioManager.startRecording()
}

fun stopListening() {
    _uiState.value = _uiState.value.copy(isListening = false, isThinking = true)
    audioManager.stopRecording()
    geminiClient.triggerResponse()
}
```

#### Post-session emotional analysis
The method `analyzeConversationAndSaveRecord` sends the conversation transcript to a Gemini text model and saves parsed metrics.

```kotlin
val prompt = """
You are an emotional analysis assistant for the Nest wellness app.
Analyze the following conversation...
""".trimIndent()

val response = generativeModel.generateContent(prompt)
val responseText = response.text?.trim() ?: ...
val rootJson = org.json.JSONObject(cleanedJson)
val metricsJson = rootJson.getJSONObject("metrics")

val record = EmotionRecord(
    userId = userId,
    stress = metricsJson.optInt("stress", 5),
    anxiety = metricsJson.optInt("anxiety", 5),
    mood = metricsJson.optInt("mood", 5),
    ...
    sessionId = sessionId
)
repository.saveEmotionRecord(record)
```

#### Lifecycle cleanup
When the ViewModel is cleared, it triggers analysis and disconnects the audio and WebSocket resources:

```kotlin
override fun onCleared() {
    super.onCleared()
    analyzeConversationAndSaveRecord(null)
    audioManager.release()
    geminiClient.disconnect()
}
```

---

## 7. Local Persistence
### `NestDatabase.kt`
A Room database supplies the data layer:

```kotlin
@Database(entities = [EmotionRecord::class, SurveyResponse::class, ChatLog::class], version = 4, exportSchema = false)
abstract class NestDatabase : RoomDatabase() {
    abstract fun wellnessDao(): WellnessDao
}
```

The database uses `fallbackToDestructiveMigration(true)` to avoid upgrade complexity during development.

### `WellnessDao.kt`
DAO methods include inserts and query flows:

```kotlin
@Insert(onConflict = OnConflictStrategy.REPLACE)
suspend fun insertChatLog(log: ChatLog)

@Query("SELECT * FROM chat_logs WHERE userId = :userId ORDER BY timestamp ASC")
fun getAllChatLogs(userId: String): Flow<List<ChatLog>>
```

### Entities
`ChatLog.kt` stores message metadata:

```kotlin
@Entity(tableName = "chat_logs")
data class ChatLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val role: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis(),
    val sessionId: String = ""
)
```

`EmotionRecord.kt` stores the nine wellness metrics:

```kotlin
@Entity(tableName = "emotion_records")
data class EmotionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val stress: Int,
    val anxiety: Int,
    val mood: Int,
    val hope: Int,
    val confidence: Int,
    val energy: Int,
    val productivity: Int,
    val sleep: Int,
    val social: Int,
    val timestamp: Long = System.currentTimeMillis(),
    val sessionId: String
)
```

---

## 8. Repository and Data Access
### `WellnessRepository.kt`
The domain interface defines data operations:

```kotlin
interface WellnessRepository {
    fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>>
    suspend fun saveEmotionRecord(record: EmotionRecord)
    suspend fun saveChatLog(log: ChatLog)
    fun getAllChatLogs(userId: String): Flow<List<ChatLog>>
}
```

### `WellnessRepositoryImpl.kt`
The implementation simply delegates to Room DAO methods:

```kotlin
override suspend fun saveChatLog(log: ChatLog) =
    wellnessDao.insertChatLog(log)

override fun getAllChatLogs(userId: String): Flow<List<ChatLog>> =
    wellnessDao.getAllChatLogs(userId)
```

---

## 9. Dashboard and Export
### `DashboardViewModel.kt`
The dashboard collects live Flow state from the repository based on authentication state.

```kotlin
viewModelScope.launch {
    authRepository.authState.flatMapLatest { userId ->
        if (userId != null) {
            repository.getAllEmotionRecords(userId)
        } else {
            flowOf(emptyList())
        }
    }.collect {
        _emotionRecords.value = it
    }
}
```

Export functions gather raw records and convert them to CSV or JSON:

```kotlin
fun getCsvData(onResult: (String) -> Unit) {
    viewModelScope.launch {
        val records = emotionRecords.value
        val responses = surveyResponses.value
        val logs = chatLogs.value
        onResult(exportManager.exportToCsv(records, responses, logs))
    }
}
```

### `DataExportManager.kt`
Exports are formatted explicitly:

```kotlin
fun exportToCsv(...): String {
    val sb = StringBuilder()
    sb.append("Type,Timestamp,Stress,Anxiety,Mood,Hope,Confidence,Energy,Productivity,Sleep,Social,QuestionId,Response,Role,Content,SessionId\n")
    records.forEach { ... }
    responses.forEach { ... }
    chatLogs.forEach { ... }
    return sb.toString()
}
```

JSON export uses `org.json.JSONObject` and `JSONArray` for structured output.

---

## 10. Compose UI Screens
### `CompanionScreen.kt`
This screen binds `CompanionViewModel` state to UI and offers voice controls.

A `Button` toggles listening:

```kotlin
Button(
    onClick = {
        if (permissionState.status.isGranted) {
            if (state.isListening) viewModel.stopListening()
            else viewModel.startListening()
        } else {
            permissionState.launchPermissionRequest()
        }
    }
) {
    Icon(imageVector = icon, contentDescription = null)
    Text(text = text)
}
```

The top app bar back button triggers analysis before navigation:

```kotlin
IconButton(onClick = {
    viewModel.analyzeConversationAndSaveRecord()
    onBack()
}) {
    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
}
```

### `DashboardScreen.kt`
The dashboard displays mood and stress charts and actions for survey, AI chat, and conversation history.

Export is invoked via a CreateDocument launcher and `DashboardViewModel.getCsvData` / `getJsonData`.

### `ConversationsScreen.kt`
Conversation history is grouped by `sessionId` and displayed in session cards.

Each session expands to a chronological chat bubble view with user and model messages.

---

## 11. Scheduling and Background Engagement
### `SurveyScheduler.kt`
The app schedules four daily windows for wellness prompts using WorkManager: morning, afternoon, evening, and night.

```kotlin
val windows = listOf(
    8 to 11,
    13 to 16,
    18 to 21,
    22 to 23
)

windows.forEachIndexed { index, (start, end) ->
    val delay = calculateDelayForWindow(start, end)
    val workRequest = OneTimeWorkRequestBuilder<NotificationWorker>()
        .setInitialDelay(delay, TimeUnit.MILLISECONDS)
        .addTag("nest_survey_$index")
        .build()
    workManager.enqueue(workRequest)
}
```

A periodic `RescheduleWorker` refreshes the schedule daily.

---

## 12. End-to-End Data Flow
### Live conversation flow
1. User presses `Start Talking` in `CompanionScreen`
2. `CompanionViewModel.startListening()` activates `AudioManager.startRecording()`
3. Audio chunks are Base64-encoded and sent to `GeminiLiveClient.sendAudio()`
4. Gemini Live sends `inputTranscription` back and `onUserTextReceived()` persists the user message
5. Gemini model returns audio and text; `onTextReceived()` saves the response and plays audio

### Post-session analytics
1. When the user navigates back, `CompanionViewModel.analyzeConversationAndSaveRecord()` compiles captured session text.
2. The text is sent to `gemini-1.5-flash` for JSON metric extraction.
3. The nine wellness metrics are stored in `EmotionRecord`.
4. The dashboard collects and visualizes these emotion records.

---

## 13. Key Implementation Notes
- The app uses `StateFlow` for UI state propagation.
- `sessionId` is generated in `CompanionViewModel` to group chat logs and analytics.
- `GeminiLiveClient` uses `AudioTrack` for low-latency PCM playback.
- The app persists both raw chat logs (`ChatLog`) and derived analytics (`EmotionRecord`).
- Data export supports CSV and JSON formats with `DataExportManager`.

---

## 14. File Reference Summary
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/MainActivity.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/audio/AudioManager.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/remote/GeminiLiveClient.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/CompanionViewModel.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/NestDatabase.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/dao/WellnessDao.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/ChatLog.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/EmotionRecord.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/WellnessRepositoryImpl.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/DashboardViewModel.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/DataExportManager.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/CompanionScreen.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/DashboardScreen.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/ConversationsScreen.kt`
- `app/src/main/java/com/example/nestyourdailyemotionalcompanion/worker/SurveyScheduler.kt`

---

## 15. Conclusion
This report provides a complete technical overview of Nest, including the real-time voice pipeline, persistence architecture, state management, UI composition, and analytics workflow. The code samples above are drawn from the repository and show the exact implementation structure used to support an intelligent emotional companion on Android.
