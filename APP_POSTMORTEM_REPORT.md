# System Dissection & Postmortem Report: Nest Wellness App
**Author**: Antigravity AI Pair Programmer  
**Date**: June 30, 2026  
**Context**: Fixing the Gemini Live WebSocket interaction loops, adding Conversation History, and resolving serialization and endpoint mismatches.

---

## 1. Executive Summary & Objective

The objective of this engineering sprint was to:
1. Enable the **Gemini Multimodal Live API** stateful voice chat interaction on physical devices.
2. Automate a background **emotional analysis** of the conversation once the chat session terminates.
3. Save the resulting 9 wellness metrics to the local **Room SQLite database**.
4. Export the data to a downloadable **CSV file** with matching `sessionId` alignments.
5. Create a **Conversations History** screen inside the app to let users review transcripts of their past voice chats.

---

## 2. Chronological Debugging Dissection

The integration of the Gemini Live WebSocket was initially broken, leading to silent sessions, immediate server drops, and connection failures. Below is the step-by-step postmortem of the bugs identified, their diagnoses, and the final resolutions.

```
                  [ INITIAL DISCOVERY: SILENT CHAT / DISCONNECTS ]
                                         │
                                         ▼
   ┌────────────────────────────────────────────────────────────────────────────┐
   │ Bug #1: ViewModel Lifecycle & Scope                                        │
   │ ├─ Symptom: Backing out of chat screen aborted database writing.            │
   │ └─ Fix: Scoped VM local to Nav graph; launched Gemini analysis in custom   │
   │         Supervisor-backed applicationScope.                                │
   ┌────────────────────────────────────────────────────────────────────────────┐
                                         │
                                         ▼
   ┌────────────────────────────────────────────────────────────────────────────┐
   │ Bug #2: Setup Configuration JSON Nesting Error                             │
   │ ├─ Symptom: Code 1007 - Unknown name "input_audio_transcription"            │
   │ └─ Fix: Relocated input_audio_transcription to SetupConfig root level.      │
   └────────────────────────────────────────────────────────────────────────────┘
                                         │
                                         ▼
   ┌────────────────────────────────────────────────────────────────────────────┐
   │ Bug #3: API Endpoint Mismatch                                              │
   │ ├─ Symptom: Code 1008 - Model gemini-2.0-flash-exp not found in v1alpha    │
   │ └─ Fix: Switched WebSocket URL to v1beta API endpoint.                     │
   └────────────────────────────────────────────────────────────────────────────┘
                                         │
                                         ▼
   ┌────────────────────────────────────────────────────────────────────────────┐
   │ Bug #4: Turn-Completion Protocol Violation                                  │
   │ ├─ Symptom: Code 1007 - Invalid argument on triggerResponse()              │
   │ └─ Fix: Removed triggerResponse() call. Gemini Live handles turn           │
   │         generation automatically via Voice Activity Detection (VAD).       │
   └────────────────────────────────────────────────────────────────────────────┘
                                         │
                                         ▼
   ┌────────────────────────────────────────────────────────────────────────────┐
   │ Bug #5: JSON Key Casing Mismatch (snake_case vs camelCase)                 │
   │ ├─ Symptom: Server silently ignored setup configurations (no audio out).   │
   │ └─ Fix: Removed snake_case @SerialName annotations so Kotlin defaults to   │
   │         camelCase matching the WebSocket mapping.                          │
   └────────────────────────────────────────────────────────────────────────────┘
                                         │
                                         ▼
   ┌────────────────────────────────────────────────────────────────────────────┐
   │ Bug #6: Deprecated Model Access                                            │
   │ ├─ Symptom: Code 1008 - gemini-2.0-flash-exp not found in v1beta           │
   │ └─ Fix: Upgraded connection model to gemini-2.5-flash-native-audio-latest. │
   └────────────────────────────────────────────────────────────────────────────┘
                                         │
                                         ▼
                 [ SUCCESS: VOICE SYNTHESIS & TRANSCRIPT SAVED ]
```

### Bug #1: ViewModel Lifecycle Cancellation
* **Symptom**: When a user exited the chat companion screen, the ongoing emotional analysis request was instantly cancelled, preventing wellness metrics from being written to the database.
* **Diagnosis**: The `CompanionViewModel` was initialized with application-wide scope or parent activity scope, but its Kotlin `viewModelScope` was linked to the Composable screen lifecycle. Navigating away cancelled the scope.
* **Resolution**: 
  1. Localized `CompanionViewModel` initialization in [MainActivity.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/MainActivity.kt) using `androidx.lifecycle.viewmodel.compose.viewModel` inside the navigation entry provider.
  2. Built a supervisor-backed, non-cancellable `applicationScope` inside [CompanionViewModel.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/viewmodel/CompanionViewModel.kt#L98) to execute the `generativeModel.generateContent` analysis API request even after the view model was cleared.

### Bug #2: Setup Configuration JSON Nesting Error
* **Symptom**: Connection dropped on handshake with error:
  `WebSocket closing. Code: 1007, Reason: Invalid JSON payload received. Unknown name "input_audio_transcription" at 'setup.generation_config': Cannot find field.`
* **Diagnosis**: The serialization classes nested the `input_audio_transcription` parameter inside the `generation_config` nested object.
* **Resolution**: Moved `inputAudioTranscription` to the root of `SetupConfig` (on the same level as `model`, `generationConfig`, and `systemInstruction`) in [GeminiLiveClient.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/remote/GeminiLiveClient.kt#L23).

### Bug #3: API Endpoint Mismatch
* **Symptom**: Handshake failed with error:
  `WebSocket closing. Code: 1008, Reason: models/gemini-2.0-flash-exp is not found for API version v1alpha`
* **Diagnosis**: The real-time bidirectional WebSocket API (`bidiGenerateContent`) only supports `gemini-2.0-flash-exp` on the `v1beta` endpoint, not the legacy `v1alpha` endpoint.
* **Resolution**: Changed the OkHttp connection URL version to `v1beta`:
  `wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=...`

### Bug #4: Turn-Completion Protocol Violation
* **Symptom**: When the user stopped speaking and tapped "Stop Listening", the WebSocket was closed by the server with:
  `WebSocket closing. Code: 1007, Reason: Request contains an invalid argument.`
* **Diagnosis**: The client attempted to send an explicit `ClientContentMessage` containing an empty list of turns (`turns = emptyList()`) with `turnComplete = true`. The server rejected empty turns as an API protocol violation.
* **Resolution**: Removed the `geminiClient.triggerResponse()` call in `stopListening()`. The Gemini Live API handles turn completion automatically via **Voice Activity Detection (VAD)** on the streamed audio.

### Bug #5: JSON Key Casing Mismatch (snake_case vs camelCase)
* **Symptom**: The WebSocket handshake succeeded, but the server sent no audio responses or transcripts, eventually throwing a `Software caused connection abort` socket exception.
* **Diagnosis**: The gRPC WebSocket mapper maps JSON properties in `camelCase` (e.g. `generationConfig`, `responseModalities`). The serialization annotations forced the fields into `snake_case` (e.g. `generation_config`), causing the server to silently ignore the config blocks.
* **Resolution**: Stripped `@SerialName` tags from connection config models, allowing Kotlin Serialization to default to the properties' native `camelCase` structure.

### Bug #6: Deprecated Model Access
* **Symptom**: Handshake failed with error:
  `models/gemini-2.0-flash-exp is not found for API version v1beta, or is not supported for bidiGenerateContent.`
* **Diagnosis**: Executed a diagnostic Python list-models script using the user's API Key. Verified that `gemini-2.0-flash-exp` is no longer supported on the live endpoint for this key.
* **Resolution**: Upgraded the requested model to **`models/gemini-2.5-flash-native-audio-latest`**.

---

## 3. Conversation History Feature Implementation

To store and view conversation scripts, the system was extended to support grouping messages by session:

### 1. Database Schema Upgrade
* Modified [ChatLog.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/entity/ChatLog.kt) to include a `sessionId: String` column.
* Incremented `NestDatabase` version to `4` inside [NestDatabase.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/data/local/NestDatabase.kt#L12) to force a schema rebuild via `fallbackToDestructiveMigration()`.
* Bound the session ID in `CompanionViewModel`: when a session is initialized, a single `UUID` is generated, ensuring that all `ChatLog` items and the resulting `EmotionRecord` share the exact same `sessionId`.

### 2. User Interface Integration
* Developed [ConversationsScreen.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/ConversationsScreen.kt):
  * Groups all user `ChatLog` records by `sessionId`.
  * Renders a list of cards sorted chronologically (descending).
  * Implements a details panel where selecting a session expands a bubble-styled message log (User messages aligned right in primary color, Nest/AI messages aligned left in secondary container color).
* Expanded navigation parameters in [DashboardScreen.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/ui/screens/DashboardScreen.kt) and [MainActivity.kt](file:///home/_graywolf/AndroidStudioProjects/NestYourdailyemotionalcompanion/app/src/main/java/com/example/nestyourdailyemotionalcompanion/MainActivity.kt) to include a secondary-tinted "Conversations" button.

---

## 4. Final Architecture State & Data Flow

Below is the complete data flow mapping from user speech to local SQLite storage and CSV export:

```
[User Audio Input (16kHz PCM)]
             │
             ▼ (Streamed via AudioRecord)
  [Base64 PCM Encoded Chunks]
             │
             ▼ (Sent via OkHttp WebSocket RealtimeInput)
  [Gemini Live API Server (v1beta)]
             │
             ├─► Real-time Transcripts (inputTranscription)
             │        │
             │        ▼
             │   [ChatLog (Role=User)] ──► Saved to Room (DB v4)
             │
             └─► Model Responses (modelTurn)
                      │
                      ├─► Audio Bytes (PCM 24kHz) ──► AudioTrack Playback Loop
                      └─► Text Bytes              ──► [ChatLog (Role=Model)] ──► Saved to Room
                                                                │
                                                                ▼ (Exit Chat Screen)
                                                   [Compile Transcript Text]
                                                                │
                                                                ▼ (Gemini 1.5 Flash Analysis)
                                                   [Extract 9 Wellness Metrics]
                                                                │
                                                                ▼
                                                   [EmotionRecord] ──► Saved to Room
                                                                │
                                                                ▼ (User click Export)
                                                   [Download latest_data.csv]
```

This postmortem establishes a robust architecture for the real-time wellness companion, resolving all protocol mismatches while delivering an intuitive, persistent conversations history.
