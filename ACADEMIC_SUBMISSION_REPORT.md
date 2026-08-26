# Nest: Your Daily Emotional Companion

## Academic Submission Report

### Abstract
Nest is an Android application designed to provide a real-time emotional companion experience by combining live voice interaction, automated sentiment analysis, and wellness tracking. The app integrates a low-latency voice chat pipeline with the Gemini Live API, captures conversational data, and generates structured emotional metrics that are persisted locally. This report presents the architecture, implementation, data flow, and key engineering challenges addressed during development.

---

## 1. Introduction
Modern mobile users increasingly seek personalized emotional support and self-reflection tools. Nest addresses this need by offering a conversational companion that listens to spoken input, responds in voice, and analyzes emotional wellness through automated AI-driven metrics. The system supports:

- Real-time voice-based interaction
- Persistent local storage of conversation and wellness data
- Background scheduling of wellness check-ins
- Post-session emotional analytics

---

## 2. Objectives
The primary goals of Nest are:

1. Enable a bidirectional voice companion using stateful WebSocket audio streaming.
2. Capture user speech, convert it to text, and preserve both user and AI dialogue.
3. Analyze conversations to derive nine wellness metrics.
4. Store emotional metrics and conversation history in a local database.
5. Provide exportable data for later review or research.

---

## 3. Technology Stack
- Language: Kotlin 2.2.10
- UI Framework: Jetpack Compose with Material 3
- Local Storage: Room 2.7.0
- Authentication: Firebase Authentication 23.1.5
- Networking: OkHttp 4.10.0
- Concurrency: Kotlin Coroutines
- Serialization: kotlinx.serialization JSON
- Scheduling: Android WorkManager

---

## 4. Architecture
Nest follows a Clean Architecture pattern with clear separation of concerns.

### 4.1 Layers
- UI Layer: Composable screens render application state and handle navigation.
- ViewModel Layer: `StateFlow` and coroutine-based state management.
- Domain Layer: repository interfaces and business models.
- Data Layer: database, remote API, authentication, and export services.

### 4.2 Components
- `WellnessRepository` and `AuthRepository` abstract data operations.
- `CompanionViewModel`, `DashboardViewModel`, `SurveyViewModel`, and `AuthViewModel` manage workflows for the companion, dashboard, survey, and authentication.
- `NestDatabase` with DAO interfaces persists `ChatLog`, `EmotionRecord`, and `SurveyResponse`.
- `GeminiLiveClient` maintains the WebSocket voice connection.

---

## 5. Implementation

### 5.1 Real-Time Voice Interaction
The core interaction loop is:

1. User speaks into the device microphone.
2. `AudioManager` captures 16 kHz PCM audio.
3. Audio is Base64-encoded and sent via WebSocket to Gemini Live.
4. Server returns transcripts and audio responses.
5. Responses are played back through `AudioTrack`.

This loop supports low latency by streaming raw audio chunks continuously and processing streamed transcripts and model-generated audio in real time.

### 5.2 Conversation Storage
Conversation data is stored as structured records:

- `ChatLog` stores role, content, timestamp, and session ID.
- `EmotionRecord` stores nine metrics: stress, anxiety, mood, hope, confidence, energy, productivity, sleep, and social.

A unique session ID groups all messages and analytics from one interaction.

### 5.3 Post-Session Analysis
Rather than analyze sentiment in real time, Nest defers metrics extraction until session end:

- Conversation transcripts are compiled when the user exits the companion screen.
- The transcript is analyzed using Gemini 1.5 Flash.
- The result is a JSON payload containing the nine wellness metrics and a summary.
- Parsed metrics are saved in Room for later review.

### 5.4 Scheduling and Engagement
Nest uses `WorkManager` to schedule daily wellness check-ins:

- Four windows are defined throughout the day.
- Notifications prompt users to complete wellness surveys.
- Tapping the notification opens the survey directly.

This design encourages regular engagement without relying on fixed alarms.

---

## 6. Reliability and Engineering Lessons
A postmortem analysis identified and resolved several critical integration challenges.

### 6.1 Lifecycle and Scope Management
- Problem: Exiting the companion screen could cancel background analysis tasks.
- Resolution: A supervisor-backed application scope was implemented to ensure analysis completes even after view model teardown.

### 6.2 API Protocol and Serialization
- Problem: WebSocket setup payload mismatches caused handshake failures.
- Resolution: `input_audio_transcription` was moved to the root level of the setup payload and serialization naming was aligned to camelCase.

### 6.3 Endpoint and Model Compatibility
- Problem: The earlier API version and model selection were incompatible with the chosen endpoint.
- Resolution: The app was updated to use the `v1beta` endpoint and `models/gemini-2.5-flash-native-audio-latest`.

---

## 7. Discussion
Nest combines existing mobile technologies with a generative AI voice interface, supporting both interactive companionship and measurable wellness tracking. Its architecture emphasizes:

- modular design for maintainability
- offline persistence for user data
- decoupling of real-time streaming from analytics
- reliable background scheduling

As a prototype, Nest demonstrates that emotionally aware mobile assistants can be built with modern Android primitives and generative AI APIs.

---

## 8. Future Work
Potential extensions include:

- personalized wellness models based on longitudinal user data
- more advanced emotion recognition from voice prosody
- richer analytics dashboard with trend forecasting
- privacy-preserving local model inference
- cross-platform support beyond Android

---

## 9. Conclusion
Nest successfully implements a stateful voice-based emotional companion that captures conversation, extracts wellness metrics, and persists user data locally. The project resolves real-world API, lifecycle, and serialization challenges while providing a foundation for future wellbeing and mental health research applications.
