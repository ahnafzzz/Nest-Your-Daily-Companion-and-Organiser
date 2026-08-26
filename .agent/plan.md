# Project Plan

Implement a complete authentication and user profile system for the 'Nest' app. This includes Firebase integration, UI for Login and Registration, and securing existing data collection by linking it to the user's identity.

## Project Brief

Nest (GAP Companion) is an AI-powered, voice-enabled emotional wellness application. It now requires a complete authentication system.

Features:
- Secure Authentication: Firebase Auth (Email/Password, Google).
- Onboarding Flow: Login and Registration screens.
- Session Management: Automatic redirect based on auth state.
- Secure Data: Associating research metrics with User UID.
- Existing Features: Daily surveys, Gemini AI voice companion, Wellness Dashboard.

Tech Stack:
- Kotlin, Jetpack Compose, Navigation 3, Firebase Auth, Room, WorkManager, Gemini API.

## Implementation Steps
**Total Duration:** 15m 15s

### Task_1_DataLayer_Persistence: Set up the project structure and implement the data layer. Create Room database entities for emotion records and survey responses. Implement DAOs and a Repository. Set up DataStore for user preferences.
- **Status:** COMPLETED
- **Updates:** Set up the project structure following Clean Architecture. Implemented Room database with entities for EmotionRecord and SurveyResponse. Created WellnessDao and WellnessRepository. Integrated DataStore for user preferences. Added dependencies for WorkManager, Gemini API, and Navigation 3. Project builds successfully with SDK 37.
- **Acceptance Criteria:**
  - Room database and entities created
  - DAOs and Repository functional
  - DataStore for preferences implemented
  - Project builds successfully

### Task_2_Scheduling_Surveys_Navigation: Implement background task scheduling and the survey UI. Use WorkManager to schedule 3-5 random daily emotional check-in notifications. Build the Jetpack Compose survey screens and the Navigation 3 shell.
- **Status:** COMPLETED
- **Updates:** Implemented SurveyScheduler using WorkManager to schedule 4 random daily check-ins. Created NotificationWorker for deep-linked notifications. Built an animated, Material 3 SurveyScreen that saves data to Room. Implemented Jetpack Navigation 3 shell and enabled full edge-to-edge display. Applied a vibrant color scheme and created an adaptive app icon. Project builds successfully.
- **Acceptance Criteria:**
  - WorkManager schedules notifications at random intervals
  - Survey UI captures and saves data to Room
  - Navigation 3 shell functional
  - Full edge-to-edge display implemented
- **Duration:** 5m 18s

### Task_3_AI_Voice_Integration: Integrate the Google Gemini API to power the empathetic AI companion. Implement Voice-to-Voice interaction (Speech-to-Text and Text-to-Speech) supporting English and Bangla.
- **Status:** COMPLETED
- **Updates:** Integrated Google Gemini SDK with a detailed "GAP Companion" persona instruction. Implemented Speech-to-Text (STT) and Text-to-Speech (TTS) for voice interaction. Added a responsive Companion UI with pulsing animations. Created a ChatLog entity in Room for local conversation storage. Secured API key via local.properties and BuildConfig. Project builds successfully.
- **Acceptance Criteria:**
  - Google Gemini API integrated with API_KEY
  - Voice-to-voice interaction functional
  - Companion responds empathetically in English/Bangla
- **Duration:** 2m 41s

### Task_4_Authentication_DataLinking: Integrate Firebase Auth (Email/Password, Google) and build Login/Registration screens. Implement session management for automatic redirection and update the Room database to associate all emotion metrics and chat logs with the User UID.
- **Status:** COMPLETED
- **Updates:** Successfully integrated Firebase Auth. Built vibrant Material 3 Login and Registration screens. Implemented session-based redirection using Navigation 3. Updated Room database schema to link all records (EmotionRecord, SurveyResponse, ChatLog) to the Firebase User UID. Data is now securely associated with the authenticated user.
- **Acceptance Criteria:**
  - Firebase Auth integrated successfully
  - Login/Registration UI functional with session redirection
  - Room entities updated with userId field
  - Data collection linked to user identity
- **Duration:** 7m 16s

### Task_5_Dashboard_Export_Final_Verify: Build the wellness trends dashboard and research data export (CSV/JSON). Perform final run and verify to ensure application stability, auth persistence, and alignment with research goals.
- **Status:** COMPLETED
- **Updates:** Updated Dashboard to visualize wellness metrics. Implemented a data export option supporting both CSV and JSON. Integrated full user data collection (EmotionRecord, SurveyResponse, ChatLog) into the export functionality. Wrote local unit tests to verify CSV and JSON export processes, ensuring robust data handling. Verified compilation and that all tests successfully pass.
- **Acceptance Criteria:**
  - Dashboard visualizes emotion trends per user
  - Data export to CSV/JSON functional
  - App is stable (no crashes)
  - Auth session persists correctly
  - Build pass and all existing tests pass

