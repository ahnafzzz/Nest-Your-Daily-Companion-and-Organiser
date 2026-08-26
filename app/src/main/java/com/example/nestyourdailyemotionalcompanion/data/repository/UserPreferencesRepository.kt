package com.example.nestyourdailyemotionalcompanion.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

class UserPreferencesRepository(private val context: Context) {
    private val USER_NAME = stringPreferencesKey("user_name")
    private val NOTIFICATION_FREQUENCY = stringPreferencesKey("notification_frequency")

    val userName: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[USER_NAME]
        }

    suspend fun updateUserName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[USER_NAME] = name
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
