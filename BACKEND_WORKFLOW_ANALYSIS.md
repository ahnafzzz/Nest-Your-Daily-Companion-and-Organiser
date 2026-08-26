# Backend Workflow & Hooks Analysis Report: Nest App

This document provides a detailed breakdown of the "Nest" application's backend architecture, data flow, and specific integration points (hooks) for Firebase services.

## 1. Architectural Overview

The application follows a **Clean Architecture** pattern with a clear separation of concerns:
- **UI Layer**: Jetpack Compose screens.
- **ViewModel Layer**: Manages state and triggers business logic (e.g., `AuthViewModel`, `CompanionViewModel`).
- **Domain/Data Layer**: Repositories that abstract data sources (Room for local, Firebase for Auth).

---

## 2. Core Workflows & Hook Points

### A. Frontend Interaction Hooks (UI Layer)
These hooks are triggered by user actions within the Jetpack Compose screens.

| Hook Point | Screen/Component | Action | Purpose |
| :--- | :--- | :--- | :--- |
| **Navigation** | `NavHost` / `TopBar` | Log `screen_view` | Track which features are used most. |
| **Mic Click** | `CompanionScreen` | Log `mic_button_tapped` | Measure intent to use voice vs text. |
| **Survey Submit**| `SurveyScreen` | Log `survey_completed` | Track emotional assessment frequency. |
| **Logout** | `DashboardScreen` | Log `user_logout` | Monitor session termination patterns. |

**Example Implementation Hook:**
```kotlin
// File: ui/screens/CompanionScreen.kt
IconButton(onClick = { 
    // HOOK: UI Interaction Tracking
    analytics.logEvent("companion_mic_clicked", null)
    viewModel.startListening() 
}) {
    Icon(Icons.Default.Mic, contentDescription = "Speak")
}
```

---

### B. Authentication & Identity Workflow (Backend/VM)
**Primary File:** `AuthViewModel.kt`
... (existing content continues) ...

This is where the user's identity is established. It is the gatekeeper for all personalized data.

| Hook Point | Location (Function) | Action | Purpose |
| :--- | :--- | :--- | :--- |
| **Pre-Auth** | `login()` / `register()` | Log "Attempt" event | Track conversion and drop-off rates. |
| **Post-Success** | `isSuccess` block | `setUserId(uid)` | Connects local logs to a specific Firebase identity. |
| **Auth Failure** | `else` block | `logEvent("auth_error")` | Identifies UX friction or backend issues. |

**Example Implementation Hook:**
```kotlin
// File: ui/viewmodel/AuthViewModel.kt
if (result.isSuccess) {
    // HOOK: Analytics Identity Link
    analytics.setUserId(authRepository.currentUserUid)
    analytics.logEvent(FirebaseAnalytics.Event.LOGIN, null)
    
    _uiState.value = _uiState.value.copy(isLoading = false, isSuccess = true)
}
```

---

### B. Emotional AI Interaction Workflow
**Primary File:** `CompanionViewModel.kt`

This workflow handles the high-latency interaction between Speech-to-Text, Gemini AI, and Text-to-Speech.

| Hook Point | Location (Function) | Action | Purpose |
| :--- | :--- | :--- | :--- |
| **Input Capture** | `onResults` (STT) | Log `voice_input_received` | Measure how often users use voice vs text. |
| **Processing** | `processUserMessage()` | Log `ai_request_sent` | Track engagement with the AI companion. |
| **AI Response** | `generateContent()` success | Log `ai_response_time` | Monitor performance of the Gemini API. |
| **Error** | `catch` block | `recordException(e)` | Real-time monitoring of AI or Network failures. |

**Example Implementation Hook:**
```kotlin
// File: ui/viewmodel/CompanionViewModel.kt
try {
    val response = generativeModel.generateContent(text)
    // HOOK: Log successful AI interaction
    analytics.logEvent("ai_companion_responded") {
        param("input_length", text.length.toLong())
    }
    ...
} catch (e: Exception) {
    // HOOK: Crashlytics Error Tracking
    crashlytics.recordException(e)
}
```

---

### C. Data Persistence & Cloud Sync
**Primary File:** `WellnessRepositoryImpl.kt` (Data Layer)

Currently, data is saved locally in **Room**. This layer is the perfect "hook" for future cloud synchronization.

| Hook Point | Location (Function) | Action | Purpose |
| :--- | :--- | :--- | :--- |
| **Local Save** | `saveChatLog()` | Trigger Firestore Add | Real-time backup of emotional logs. |
| **Survey Save** | `saveSurveyResponse()` | Update User Profile | Sync user's emotional state across devices. |

**Example Implementation Hook:**
```kotlin
// File: data/repository/WellnessRepositoryImpl.kt
override suspend fun saveChatLog(log: ChatLog) {
    roomDao.insert(log) // Local persistence (Offline First)
    
    // HOOK: Cloud Sync Bridge
    firestore.collection("users")
        .document(log.userId)
        .collection("history")
        .add(log)
}
```

---

## 3. Implementation Recommendations

1. **Centralize Analytics**: Create an `AnalyticsManager` class injected via Hilt to keep ViewModels clean.
2. **Offline-First Sync**: Use the Repository hook to check for network availability before attempting a Firebase Cloud Sync.
3. **User Properties**: In `AuthViewModel`, use `setUserProperty("mental_wellness_goal", goal)` to segment your users in the Firebase Console.

---

## 4. Summary of Targeted Files

- `app/src/main/java/.../ui/viewmodel/AuthViewModel.kt`: Identity Hooks.
- `app/src/main/java/.../ui/viewmodel/CompanionViewModel.kt`: Engagement & Error Hooks.
- `app/src/main/java/.../data/repository/WellnessRepositoryImpl.kt`: Persistence & Sync Hooks.
- `app/src/main/java/.../di/AppModule.kt`: Dependency Hooks for Firebase instances.
