package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.domain.repository.NestRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.RuntimeHealth
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RuntimeConfigViewModel(private val repository: NestRepository) : ViewModel() {
    val backendUrl = repository.backendUrl.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val health = repository.health.stateIn(viewModelScope, SharingStarted.Eagerly, RuntimeHealth())

    init { refreshHealth() }

    fun refreshHealth() { viewModelScope.launch { repository.checkHealth() } }

    fun saveUrl(value: String, result: (String?) -> Unit) {
        viewModelScope.launch {
            repository.updateBackendUrl(value).fold(
                onSuccess = { refreshHealth(); result(null) },
                onFailure = { result(it.message ?: "Invalid backend URL") }
            )
        }
    }
}
