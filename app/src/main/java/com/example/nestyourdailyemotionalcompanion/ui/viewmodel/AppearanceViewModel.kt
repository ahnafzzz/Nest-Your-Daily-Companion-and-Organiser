package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.data.repository.AppearanceMode
import com.example.nestyourdailyemotionalcompanion.data.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppearanceViewModel(private val preferences: UserPreferencesRepository) : ViewModel() {
    val mode = preferences.appearanceMode.stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceMode.LIGHT)
    fun setMode(mode: AppearanceMode) { viewModelScope.launch { preferences.updateAppearanceMode(mode) } }
}
