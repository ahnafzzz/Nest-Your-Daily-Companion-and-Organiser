# Nest Technical Report: Architecture, Components, and Workflows

This report details the technical implementation, architecture patterns, core components, APIs, and data-flow pipelines of the **Nest (Your Daily Emotional Companion)** Android application.

---

## 1. Technological & Language Stack

* **Language**: Kotlin 2.2.10 (leveraging modern features such as coroutines, flows, Kotlin serialization).
* **UI Framework**: Jetpack Compose (Declarative UI engine using Material 3 styling, customized color tokens, and canvas animations).
* **Local Database**: Room 2.7.0 (SQLite abstraction for offline persistence).
* **Authentication**: Firebase Authentication 23.1.5 (Remote user identity and sessions).
* **Networking**: OkHttp 4.10.0 (WebSocket connection for the Multimodal Live API).
* **Concurrency**: Kotlin Coroutines & kotlinx-coroutines-play-services.
* **Serialization**: Kotlinx Serialization JSON (`ignoreUnknownKeys = true` configuration).

---

## 2. System Architecture (Clean Architecture Pattern)

The codebase strictly adheres to the separation of concerns via three main layers:

```
[ UI LAYER (Jetpack Compose / M3) ]
               │
               ▼
[ VIEWMODEL LAYER (Kotlin Flows & StateFlows) ]
               │
               ▼
[ DOMAIN LAYER (Interfaces & Business Models) ]
               │
               ▼
[ DATA LAYER (Room DB, OkHttp WebSockets, Firebase Auth) ]
```

### 1. Data Layer (`com.example.nestyourdailyemotionalcompanion.data`)
* **Local Data**: [NestDatabase.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/NestDatabase.kt) coordinates the SQLite database. Under it, the [WellnessDao.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/dao/WellnessDao.kt) interfaces Room queries to execute database inserts and select queries.
* **Entities**: Defined in `data.local.entity`:
  * [ChatLog.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/ChatLog.kt): Represents messages exchanged inside a session (`role`, `content`, `timestamp`).
  * [EmotionRecord.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/EmotionRecord.kt): Represents the 9 extracted wellness metrics (`stress`, `anxiety`, `mood`, `hope`, `confidence`, `energy`, `productivity`, `sleep`, `social`).
  * [SurveyResponse.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/SurveyResponse.kt): Stores individual survey question answers mapped against a unique `sessionId`.
* **Remote Client**: [GeminiLiveClient.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/remote/GeminiLiveClient.kt) manages a bidirectional stateful WebSocket connection to stream raw PCM audio chunks and receive speech-to-text transcripts, voice audio responses, and text updates from the Gemini Live server.
* **Repository Implementations**:
  * [WellnessRepositoryImpl.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/WellnessRepositoryImpl.kt): Connects the local Room Database DAO with the domain repository interfaces.
  * [AuthRepositoryImpl.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/AuthRepositoryImpl.kt): Wraps the Firebase Authentication SDK inside asynchronous Coroutine tasks.
  * [DataExportManager.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/repository/DataExportManager.kt): Formats Room tables into structured CSV and JSON strings ready for user download.

### 2. Domain Layer (`com.example.nestyourdailyemotionalcompanion.domain`)
Provides absolute decoupling between UI logic and data storage using interface contracts:
* [AuthRepository.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/domain/repository/AuthRepository.kt)
* [WellnessRepository.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/domain/repository/WellnessRepository.kt)

### 3. UI & State Layer (`com.example.nestyourdailyemotionalcompanion.ui`)
* **Stateflows**: The ViewModels track screen state in a single reactive `StateFlow` (e.g., `CompanionState` in `CompanionViewModel`).
* **ViewModels**:
  * [CompanionViewModel.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/CompanionViewModel.kt): Manages the voice loop, speech recording lifecycle, and invokes conversation metrics extraction at session completion.
  * [DashboardViewModel.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/DashboardViewModel.kt): Reactive listener that processes user records and binds them to the dashboard chart using `flatMapLatest` on the Firebase login status.
  * [SurveyViewModel.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/SurveyViewModel.kt): Steps the user through the 9 core wellness check-in questions and commits the final survey values to the local database.
  * [AuthViewModel.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/AuthViewModel.kt): Manages user login and registration processes.

---

## 3. The Real-Time Voice Interaction Loop

A core feature of the application is the **live, bidirectional voice companion**. The data flow for this loop is highly optimized for low latency:

```
[ User Speaks ] ──► [ AudioManager (16kHz PCM) ] ──► Base64 String
                                                           │
                                                           ▼
[ WebSocket Server ] ◄── wss://... (v1beta API) ◄── [ GeminiLiveClient ]
       │
       ├─► input_audio_transcription ──► onUserTextReceived() ──► UI (User Balloon)
       │
       └─► Server Audio Response ──► onAudioReceived() ──► Playback Thread (AudioTrack)
```

1. **Audio Capture**: Inside [AudioManager.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/audio/AudioManager.kt), when `startRecording()` is triggered, a background coroutine continuously polls an `AudioRecord` hardware buffer (16kHz sample rate, mono configuration, 16-bit PCM).
2. **WebSocket Transmission**: The raw PCM bytes are converted into Base64 strings and forwarded to `GeminiLiveClient.sendAudio(base64)`.
3. **BidiGenerateContent WebSocket Protocol**:
   * **URL**: Connected using the `v1beta` API version:
     `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=...`
   * **Setup Payload**: Sent immediately after connection handshake. Specifies the model as `models/gemini-2.5-flash-native-audio-latest` and modal response format as `AUDIO`. Importantly, it instructs the server to stream user input transcriptions using the `input_audio_transcription` object at the root level of setup:
     ```json
     {
       "setup": {
         "model": "models/gemini-2.5-flash-native-audio-latest",
         "generation_config": {
           "response_modalities": ["AUDIO"],
           "speech_config": {
             "voice_config": {
               "prebuilt_voice_config": {
                 "voice_name": "Aoede"
               }
             }
           }
         },
         "input_audio_transcription": {}
       }
     }
     ```
4. **Server Modalities Callback**:
   * When user audio is transcribed, the server returns an `inputTranscription` JSON chunk. The client parses this and executes `onUserTextReceived(userText)`.
   * When the server generates audio replies, the base64-encoded PCM bytes are parsed from `modelTurn.parts` and pushed to a thread-safe `audioQueue`.
5. **Low-latency Audio Playback**: The client starts a background playback loop thread that reads PCM blocks from the `audioQueue` and writes them directly into an Android `AudioTrack` instance for speaker playback.

---

## 4. Post-Session Conversation Analysis

To avoid running expensive AI models during the voice loop, **conversation analysis is decoupled** and deferred to session termination:

1. **Session Accumulation**: Every user transcription (`onUserTextReceived`) and model response (`onTextReceived`) is appended to a list of strings called `sessionMessages` within the `CompanionViewModel`.
2. **Lifecycle Termination (Back Navigation)**:
   * When the user clicks the back arrow (`←`) on the [CompanionScreen.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/CompanionScreen.kt), it fires `viewModel.analyzeConversationAndSaveRecord()` and returns to the dashboard.
   * `CompanionViewModel` is scoped to the screen destination in [MainActivity.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/MainActivity.kt). When navigating away, `onCleared()` is called, which acts as a fallback triggers for the same analysis method to guarantee it always runs.
3. **Non-Cancellable Background Task**: Because back navigation tears down the Compose screen and the ViewModel's standard scope, the analysis is executed inside a customized, supervisor-controlled `applicationScope` that survives navigation events.
4. **Gemini 1.5 Flash Metric Extraction**:
   * The accumulated text log is joined into a transcript string.
   * A structured generation prompt is compiled, instructing a standard `GenerativeModel` client (`gemini-1.5-flash`) to analyze the dialog and return a strict JSON payload.
   * The prompt structure:
     ```json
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
     ```
5. **Database Commit & Export update**: The JSON response is parsed. The metrics are stored locally in the `emotion_records` database table. The local tables are immediately made available to the `DataExportManager` for any future CSV/JSON generation request.

---

## 5. Background Notification Scheduling

To keep users engaged, Nest schedules background check-ins using the **Android WorkManager** engine:

* **Trigger**: Initiated inside [MainActivity.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/MainActivity.kt) on application start using `SurveyScheduler.scheduleDailyCheckins(context)`.
* **Randomized Window Triggers**: Instead of standard alarms, the app defines 4 windows throughout the day:
  * Morning: 08:00 – 11:00
  * Afternoon: 13:00 – 16:00
  * Evening: 18:00 – 21:00
  * Night: 22:00 – 23:00
* **Scheduling Mechanics**:
  * For each window, the scheduler picks a randomized target hour and minute within the window boundaries, calculates the millisecond offset, and schedules a `OneTimeWorkRequest` executing [NotificationWorker.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/worker/NotificationWorker.kt).
  * To reschedule check-ins for the next day, a persistent `RescheduleWorker` is run every 24 hours (triggered right after midnight).
* **Launch Behavior**: When the user taps the notification, the system intent triggers `MainActivity` with an extra boolean `OPEN_SURVEY`. The navigation backstack immediately pushes the `SurveyScreen` as the starting destination, prompting a proactive wellness assessment.
