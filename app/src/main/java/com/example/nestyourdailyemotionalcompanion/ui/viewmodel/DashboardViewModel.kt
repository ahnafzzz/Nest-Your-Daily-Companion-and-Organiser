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
import com.example.nestyourdailyemotionalcompanion.domain.repository.NestRepository
import com.example.nestyourdailyemotionalcompanion.data.remote.ConversationInsightsResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionAnalysisRequest
import com.example.nestyourdailyemotionalcompanion.data.remote.SessionCandidateDto
import com.example.nestyourdailyemotionalcompanion.data.repository.UserPreferencesRepository
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Memory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository,
    private val nestRepository: NestRepository,
    private val preferencesRepository: UserPreferencesRepository? = null
) : ViewModel() {

    private val _pendingCandidates = MutableStateFlow<List<SessionCandidateDto>>(emptyList())
    val pendingCandidates: StateFlow<List<SessionCandidateDto>> = _pendingCandidates.asStateFlow()
    private val _candidateStatus = MutableStateFlow<String?>(null)
    val candidateStatus: StateFlow<String?> = _candidateStatus.asStateFlow()

    private val _conversationInsights = MutableStateFlow<ConversationInsightsResponse?>(null)
    val conversationInsights: StateFlow<ConversationInsightsResponse?> = _conversationInsights.asStateFlow()
    private val _feedSuggestion = MutableStateFlow<String?>(null)
    val feedSuggestion: StateFlow<String?> = _feedSuggestion.asStateFlow()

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
        refreshNestContext()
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

    fun refreshNestContext(delayMs: Long = 0L) {
        viewModelScope.launch {
            if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
            nestRepository.getConversationInsights().onSuccess { _conversationInsights.value = it }
            nestRepository.getFeedSuggestion().onSuccess { _feedSuggestion.value = it }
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
        if (conversationId == null) _pendingCandidates.value = emptyList()
        else loadPendingCandidates(conversationId)
    }

    fun loadPendingCandidates(conversationId: String) {
        viewModelScope.launch {
            nestRepository.getPendingCandidates(conversationId).onSuccess {
                _pendingCandidates.value = it
            }
        }
    }

    fun approveCandidates(candidates: List<SessionCandidateDto>) {
        val userId = authRepository.currentUserUid ?: return
        val supported = candidates.filter { it.candidateType == "TASK" || it.candidateType == "MEMORY" }
        if (supported.isEmpty()) return
        viewModelScope.launch {
            val result = repository.saveOrganizerItems(
                tasks = supported.filter { it.candidateType == "TASK" }
                    .map { Task(userId = userId, title = it.content) },
                events = emptyList(),
                memories = supported.filter { it.candidateType == "MEMORY" }
                    .map { Memory(userId = userId, content = it.content, category = "conversation") }
            )
            supported.forEach { nestRepository.updateCandidateState(it.id, "APPROVED") }
            _candidateStatus.value = "Added ${result.tasksInserted + result.memoriesInserted} item(s)"
            _selectedConversationId.value?.let(::loadPendingCandidates)
        }
    }

    fun approveEventCandidate(candidate: SessionCandidateDto, startAt: Long) {
        val userId = authRepository.currentUserUid ?: return
        viewModelScope.launch {
            repository.saveOrganizerItems(
                tasks = emptyList(),
                events = listOf(Event(userId = userId, title = candidate.content, startAt = startAt)),
                memories = emptyList()
            )
            nestRepository.updateCandidateState(candidate.id, "APPROVED")
            _candidateStatus.value = "Event added"
            _selectedConversationId.value?.let(::loadPendingCandidates)
        }
    }

    fun dismissCandidates(candidates: List<SessionCandidateDto>) {
        if (candidates.isEmpty()) return
        viewModelScope.launch {
            candidates.forEach { nestRepository.updateCandidateState(it.id, "DISMISSED") }
            _candidateStatus.value = "Suggestion dismissed"
            _selectedConversationId.value?.let(::loadPendingCandidates)
        }
    }

    fun reanalyzeConversation(conversation: Conversation) {
        if (conversation.endedAt == null) return
        val userId = authRepository.currentUserUid ?: return
        viewModelScope.launch {
            _candidateStatus.value = "Analyzing conversation…"
            val goals = preferencesRepository?.personalGoals?.first().orEmpty()
                .lineSequence().map(String::trim).filter(String::isNotBlank).take(20).toList()
            val context = SessionAnalysisRequest(
                conversationType = conversation.type,
                title = conversation.title,
                profileGoals = goals,
                existingTasks = repository.getAllTasks(userId).first().map { it.title }.take(100),
                existingEvents = repository.getAllEvents(userId).first().map { it.title }.take(100),
                existingMemories = repository.getAllMemories(userId).first().map { it.content }.take(100)
            )
            nestRepository.analyzeConversation(conversation.id, context).fold(
                onSuccess = {
                    _candidateStatus.value = "Analysis started"
                    delay(8_000)
                    loadPendingCandidates(conversation.id)
                    refreshNestContext()
                },
                onFailure = { _candidateStatus.value = "Nest could not analyze this conversation right now." }
            )
        }
    }

    fun deleteConversation(conversation: Conversation) {
        viewModelScope.launch {
            repository.deleteConversation(conversation)
            conversation.audioUri?.takeIf { !it.contains("://") }?.let { path ->
                runCatching { File(path).takeIf(File::isFile)?.delete() }
            }
            if (_selectedConversationId.value == conversation.id) selectConversation(null)
        }
    }
}
