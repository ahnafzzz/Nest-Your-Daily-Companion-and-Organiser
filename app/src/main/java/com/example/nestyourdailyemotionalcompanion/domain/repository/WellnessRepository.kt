package com.example.nestyourdailyemotionalcompanion.domain.repository

import com.example.nestyourdailyemotionalcompanion.data.local.entity.ChatLog
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse
import kotlinx.coroutines.flow.Flow

interface WellnessRepository {
    fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>>
    suspend fun saveEmotionRecord(record: EmotionRecord)
    suspend fun saveSurveyResponse(response: SurveyResponse)
    suspend fun getResponsesForSession(userId: String, sessionId: String): List<SurveyResponse>
    fun getAllSurveyResponses(userId: String): Flow<List<SurveyResponse>>
    fun getEmotionRecordsSince(userId: String, startTime: Long): Flow<List<EmotionRecord>>
    suspend fun saveChatLog(log: ChatLog)
    fun getAllChatLogs(userId: String): Flow<List<ChatLog>>
}
