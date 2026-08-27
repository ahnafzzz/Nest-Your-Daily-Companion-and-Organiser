package com.example.nestyourdailyemotionalcompanion.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.example.nestyourdailyemotionalcompanion.data.remote.BackendUrlValidator

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

enum class AppearanceMode { LIGHT, DARK, SYSTEM }

class UserPreferencesRepository(private val context: Context) {
    private val USER_NAME = stringPreferencesKey("user_name")
    private val NOTIFICATION_FREQUENCY = stringPreferencesKey("notification_frequency")
    private val BACKEND_URL = stringPreferencesKey("backend_url")
    private val APPEARANCE = stringPreferencesKey("appearance")
    private val PREFERRED_NAME = stringPreferencesKey("preferred_name")
    private val PERSONAL_GOALS = stringPreferencesKey("personal_goals")
    private val DAILY_PLANNING_TIME = stringPreferencesKey("daily_planning_time")
    private val PROFILE_PHOTO_URI = stringPreferencesKey("profile_photo_uri")

    val appearanceMode: Flow<AppearanceMode> = context.dataStore.data.map { preferences ->
        preferences[APPEARANCE]?.let { runCatching { AppearanceMode.valueOf(it) }.getOrNull() }
            ?: AppearanceMode.LIGHT
    }

    suspend fun updateAppearanceMode(mode: AppearanceMode) {
        context.dataStore.edit { it[APPEARANCE] = mode.name }
    }

    val backendUrl: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[BACKEND_URL] ?: BackendUrlValidator.EMULATOR_DEFAULT
    }

    suspend fun updateBackendUrl(url: String): Result<String> {
        val normalized = BackendUrlValidator.normalize(url).getOrElse { return Result.failure(it) }
        context.dataStore.edit { it[BACKEND_URL] = normalized }
        return Result.success(normalized)
    }

    val userName: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[USER_NAME]
        }

    suspend fun updateUserName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[USER_NAME] = name
        }
    }

    val preferredName: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[PREFERRED_NAME]?.trim()?.takeIf(String::isNotBlank)
    }

    val personalGoals: Flow<String> = context.dataStore.data.map { it[PERSONAL_GOALS].orEmpty() }
    val dailyPlanningTime: Flow<String> = context.dataStore.data.map { it[DAILY_PLANNING_TIME] ?: "09:00" }
    val profilePhotoUri: Flow<String?> = context.dataStore.data.map { it[PROFILE_PHOTO_URI] }

    suspend fun updateProfilePhoto(uri: String?) {
        context.dataStore.edit { preferences ->
            if (uri.isNullOrBlank()) preferences.remove(PROFILE_PHOTO_URI)
            else preferences[PROFILE_PHOTO_URI] = uri
        }
    }

    suspend fun updateProfile(preferredName: String, goals: String, planningTime: String) {
        context.dataStore.edit { preferences ->
            val cleanName = preferredName.trim().take(60)
            if (cleanName.isBlank()) preferences.remove(PREFERRED_NAME)
            else preferences[PREFERRED_NAME] = cleanName
            preferences[PERSONAL_GOALS] = goals.trim().take(2_000)
            preferences[DAILY_PLANNING_TIME] = planningTime.trim().take(5)
        }
    }

    val notificationFrequency: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[NOTIFICATION_FREQUENCY]
        }

    suspend fun updateNotificationFrequency(frequency: String) {
        context.dataStore.edit { preferences ->
            preferences[NOTIFICATION_FREQUENCY] = frequency
        }
    }
}
