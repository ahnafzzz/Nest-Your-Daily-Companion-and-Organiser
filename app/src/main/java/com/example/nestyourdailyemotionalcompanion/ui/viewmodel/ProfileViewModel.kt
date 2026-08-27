package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.data.repository.UserPreferencesRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal fun resolvedNestName(preferredName: String?, displayName: String?): String? =
    preferredName?.trim()?.takeIf { it.isNotBlank() && '@' !in it }
        ?: displayName?.trim()?.takeIf { it.isNotBlank() && '@' !in it }

data class ProfileState(
    val preferredName: String = "",
    val effectiveName: String? = null,
    val accountDisplayName: String? = null,
    val email: String? = null,
    val goals: String = "",
    val planningTime: String = "09:00",
    val photoUri: String? = null,
    val joinedAt: Long? = null,
    val saved: Boolean = false
)

class ProfileViewModel(
    private val preferences: UserPreferencesRepository,
    private val auth: AuthRepository
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(preferences.preferredName, preferences.personalGoals, preferences.dailyPlanningTime, preferences.profilePhotoUri) { name, goals, time, photoUri ->
                ProfileState(
                    preferredName = name.orEmpty(),
                    effectiveName = resolvedNestName(name, auth.currentDisplayName),
                    accountDisplayName = auth.currentDisplayName,
                    email = auth.currentEmail,
                    goals = goals,
                    planningTime = time,
                    photoUri = photoUri,
                    joinedAt = auth.currentUserCreatedAt
                )
            }.collect { _state.value = it }
        }
    }

    fun save(preferredName: String, goals: String, planningTime: String) {
        viewModelScope.launch {
            preferences.updateProfile(preferredName, goals, planningTime)
            _state.value = _state.value.copy(saved = true)
        }
    }

    fun updatePhoto(uri: String?) {
        viewModelScope.launch { preferences.updateProfilePhoto(uri) }
    }
}
