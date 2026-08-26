package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse
import com.example.nestyourdailyemotionalcompanion.domain.repository.AuthRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class SurveyState(
    val currentQuestionIndex: Int = 0,
    val answers: Map<String, Int> = emptyMap(),
    val isCompleted: Boolean = false,
    val sessionId: String = UUID.randomUUID().toString()
)

class SurveyViewModel(
    private val repository: WellnessRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SurveyState())
    val uiState: StateFlow<SurveyState> = _uiState.asStateFlow()

    val questions = listOf(
        Question("stress", "How stressed do you feel right now?"),
        Question("anxiety", "How anxious do you feel?"),
        Question("mood", "Overall, how is your mood?"),
        Question("hope", "How hopeful are you about tomorrow?"),
        Question("confidence", "How confident do you feel today?"),
        Question("energy", "What is your energy level?"),
        Question("productivity", "How productive have you been?"),
        Question("sleep", "How was your sleep last night?"),
        Question("social", "How socially connected do you feel?")
    )

    fun onAnswer(value: Int) {
        val currentQuestion = questions[_uiState.value.currentQuestionIndex]
        val updatedAnswers = _uiState.value.answers.toMutableMap()
        updatedAnswers[currentQuestion.id] = value

        if (_uiState.value.currentQuestionIndex < questions.size - 1) {
            _uiState.value = _uiState.value.copy(
                currentQuestionIndex = _uiState.value.currentQuestionIndex + 1,
                answers = updatedAnswers
            )
        } else {
            _uiState.value = _uiState.value.copy(
                answers = updatedAnswers,
                isCompleted = true
            )
            saveResults()
        }
    }

    fun resetSurvey() {
        _uiState.value = SurveyState()
    }

    private fun saveResults() {
        val userId = authRepository.currentUserUid ?: return
        viewModelScope.launch {
            val answers = _uiState.value.answers
            val record = EmotionRecord(
                userId = userId,
                stress = answers["stress"] ?: 0,
                anxiety = answers["anxiety"] ?: 0,
                mood = answers["mood"] ?: 0,
                hope = answers["hope"] ?: 0,
                confidence = answers["confidence"] ?: 0,
                energy = answers["energy"] ?: 0,
                productivity = answers["productivity"] ?: 0,
                sleep = answers["sleep"] ?: 0,
                social = answers["social"] ?: 0,
                sessionId = _uiState.value.sessionId
            )
            repository.saveEmotionRecord(record)
            
            answers.forEach { (qId, value) ->
                repository.saveSurveyResponse(
                    SurveyResponse(
                        userId = userId,
                        questionId = qId,
                        response = value.toString(),
                        sessionId = _uiState.value.sessionId
                    )
                )
            }
        }
    }
}

data class Question(val id: String, val text: String)
