# Nest: Technical Overview for Presentation

## 1. Project Identity
*   **App Name:** Nest – Your Daily Emotional Companion
*   **Primary Goal:** Providing real-time, empathetic emotional support using multi-modal AI and tracking wellness trends through data visualization.

## 2. App Structure & Architecture
The project follows **Clean Architecture** principles with a clear separation of concerns using the **MVVM (Model-View-ViewModel)** pattern.

```mermaid
graph TD
    UI[Jetpack Compose UI] --> VM[ViewModels]
    VM --> Repo[Repositories]
    Repo --> Local[Room Database]
    Repo --> Remote[Gemini Live Client]
    Remote <--> GeminiAPI((Gemini 2.5 API))
    Repo --> DataExport[Data Export Manager]
    Repo --> Workers[WorkManager Automation]
```

### Key Layers:
```mermaid
graph LR
    subgraph "app Module"
        subgraph "ui"
            Screens[screens/]
            VMs[viewmodel/]
            Nav[navigation/]
            Theme[theme/]
        end
        subgraph "domain"
            DR[repository/ interfaces]
        end
        subgraph "data"
            Local[local/ Room DB]
            Remote[remote/ Gemini Client]
            RepoImpl[repository/ implementations]
        end
        subgraph "audio"
            AM[AudioManager]
        end
        subgraph "worker"
            WM[WorkManager Tasks]
        end
    end
```
*   **Data Layer:**
    *   `local/`: Room database (`NestDatabase`), DAOs (`WellnessDao`), and Entities (`ChatLog`, `EmotionRecord`, `SurveyResponse`).
    *   `remote/`: `GeminiLiveClient` for WebSocket communication with Google’s Gemini API.
    *   `repository/`: Implementations of `AuthRepository`, `WellnessRepository`, and `DataExportManager`.
*   **Domain Layer:** Interface definitions for repositories, ensuring business logic remains independent of implementation details.
*   **UI Layer (Jetpack Compose):**
    *   `screens/`: Individual feature screens (`CompanionScreen`, `DashboardScreen`, `SurveyScreen`, etc.).
    *   `viewmodel/`: State management and business logic coordination for the UI.
    *   `navigation/`: App routing using **Navigation 3**.
*   **Worker Layer:** `NotificationWorker` and `SurveyScheduler` for background automation.

## 3. Languages & Frameworks
*   **Language:** Kotlin (100%)
*   **UI Framework:** Jetpack Compose with Material 3.
*   **Asynchronous Programming:** Kotlin Coroutines & Flow.
*   **Local Persistence:** Room Database (SQL-based) and DataStore (Preferences).
*   **Networking:** OkHttp (WebSockets), Retrofit, Kotlinx Serialization.
*   **Background Processing:** WorkManager.
*   **Permissions:** Accompanist Permissions.
*   **Image Loading:** Coil.

## 4. LLM & AI Integration (The Core)
Nest leverages cutting-edge AI for real-time companionship.

```mermaid
sequenceDiagram
    participant Mic as Microphone (AudioManager)
    participant Client as GeminiLiveClient
    participant API as Gemini 2.5 API
    participant UI as UI (Visualizers)

    Mic->>Client: Raw PCM Audio Chunks
    Client->>API: WebSocket (Binary Data)
    API-->>Client: WebSocket (AI Voice + Text)
    Client->>UI: Update Visualizer (Amplitude)
    Client->>UI: Play Audio (AudioTrack)
    Client->>UI: Display Transcription
```

*   **Plugin/Service:** **Google Gemini API** (using `models/gemini-2.5-flash-native-audio-latest`).
*   **Integration Method:** **Bidirectional WebSockets**.
    *   Sends raw PCM audio chunks captured from the microphone.
    *   Receives real-time audio and text responses.
*   **Real-time Transcription:** Uses `LiveAudioTranscriptionConfig` to provide immediate feedback of user speech in the UI.

## 5. Voice Agent & Audio Processing
*   **Audio Capture:** Custom `AudioManager` using `AudioRecord` (PCM 16-bit, 16kHz).
*   **Visual Feedback:** RMS-based amplitude calculation drives the "Orbital" visualizer on the `CompanionScreen`.
*   **Audio Playback:** Low-latency playback using `AudioTrack` within `GeminiLiveClient`.
*   **Voice Customization:** Prebuilt AI voice ("Aoede") for a natural, empathetic tone.

## 6. Background Automation
*   **Daily Check-ins:** `SurveyScheduler` uses WorkManager to trigger periodic notifications.
*   **Engagement:** `NotificationWorker` handles user reminders to ensure consistent wellness tracking.

## 7. App Screens & User Flow

```mermaid
graph LR
    Start((Start)) --> Auth[Login / Register]
    Auth --> Dash[Dashboard]
    Dash --> Companion[AI Companion]
    Dash --> Survey[Daily Survey]
    Companion --> Record[Emotion Record Saved]
    Survey --> Record
    Record --> Dash
    Dash --> History[Conversations History]
    Dash --> Export[Data Export]
```

### 🔐 Authentication (Login/Register)
*   **Purpose:** Secure user sessions and personalize wellness data.
*   **Features:** Email/Password authentication with a clean, centered UI.

### 🏠 Dashboard (The Home Base)
*   **Purpose:** At-a-glance wellness monitoring.
*   **Key Features:**
    *   **Trend Cards:** "Mood Trends" and "Stress Levels" visualized using custom line charts.
    *   **Quick Actions:** Large buttons for starting a survey or launching the AI chat.
    *   **Data Hub:** Access to historical conversations and data export tools (CSV/JSON).

### 🎙️ AI Companion (The Core Experience)
*   **Purpose:** Active emotional support through voice.
*   **Key Features:**
    *   **Orbital Visualizer:** A dynamic, glowing orb that reacts to speech amplitude.
    *   **Waveform Visualizer:** Real-time frequency bars shown during audio interaction.
    *   **State-Aware UI:** Different colors and animations for Listening, Thinking (Analyzing), and Speaking states.
    *   **Privacy First:** Explicit microphone permission handling.

### 📝 Wellness Survey
*   **Purpose:** Structured quantitative data collection.
*   **Key Features:**
    *   Multiple-choice questions covering Stress, Anxiety, Mood, Hope, Confidence, etc.
    *   Step-by-step progress through wellness dimensions.

### 📜 Conversations
*   **Purpose:** Reviewing past emotional processing sessions.
*   **Key Features:**
    *   **Session List:** Grouped logs by date and unique session IDs.
    *   **Chat Details:** Threaded view of past interactions with user and AI messages in distinct bubbles.

## 8. Data Sovereignty
*   **Privacy:** High-sensitivity emotional data is stored locally first.
*   **Exportability:** `DataExportManager` allows users to export all history (Chat, Surveys, Emotions) as **CSV** or **JSON**, ensuring data portability and user control.
