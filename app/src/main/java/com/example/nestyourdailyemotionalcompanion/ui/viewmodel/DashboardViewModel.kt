package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Conversation
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationMessage
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse
import com.example.nestyourdailyemotionalcompanion.data.repository.DataExportManager
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _emotionRecords = MutableStateFlow<List<EmotionRecord>>(emptyList())
    val emotionRecords: StateFlow<List<EmotionRecord>> = _emotionRecords.asStateFlow()

    private val _chatLogs = MutableStateFlow<List<ConversationMessage>>(emptyList())
    val chatLogs: StateFlow<List<ConversationMessage>> = _chatLogs.asStateFlow()

    private val _surveyResponses = MutableStateFlow<List<SurveyResponse>>(emptyList())
    val surveyResponses: StateFlow<List<SurveyResponse>> = _surveyResponses.asStateFlow()

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private val _selectedConversationId = MutableStateFlow<String?>(null)
    private val _selectedConversationMessages = MutableStateFlow<List<ConversationMessage>>(emptyList())
    val selectedConversationMessages: StateFlow<List<ConversationMessage>> =
        _selectedConversationMessages.asStateFlow()

    private val exportManager = DataExportManager()

    init {
        viewModelScope.launch {
            authRepository.authState.flatMapLatest { userId ->
                if (userId != null) {
                    repository.getAllEmotionRecords(userId)
                } else {
                    flowOf(emptyList())
                }
            }.collect {
                _emotionRecords.value = it
            }
        }
        viewModelScope.launch {
            authRepository.authState.flatMapLatest { userId ->
                if (userId != null) {
                    repository.getAllChatLogs(userId)
                } else {
                    flowOf(emptyList())
                }
            }.collect {
                _chatLogs.value = it
            }
        }
        viewModelScope.launch {
            authRepository.authState.flatMapLatest { userId ->
                if (userId != null) {
                    repository.getAllSurveyResponses(userId)
                } else {
                    flowOf(emptyList())
                }
            }.collect {
                _surveyResponses.value = it
            }
        }
        viewModelScope.launch {
            authRepository.authState.flatMapLatest { userId ->
                if (userId != null) repository.getConversationsForUser(userId) else flowOf(emptyList())
            }.collect { _conversations.value = it }
        }
        viewModelScope.launch {
            _selectedConversationId.flatMapLatest { conversationId ->
                if (conversationId != null) repository.getMessagesForConversation(conversationId)
                else flowOf(emptyList())
            }.collect { _selectedConversationMessages.value = it }
        }
    }

    fun getCsvData(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val records = emotionRecords.value
            val responses = surveyResponses.value
            val logs = chatLogs.value
            onResult(exportManager.exportToCsv(records, responses, logs))
        }
    }

    fun getJsonData(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val records = emotionRecords.value
            val responses = surveyResponses.value
            val logs = chatLogs.value
            onResult(exportManager.exportToJson(records, responses, logs))
        }
    }
    
    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
        }
    }

    fun selectConversation(conversationId: String?) {
        _selectedConversationId.value = conversationId
    }
}
