package com.example.nestyourdailyemotionalcompanion.data.repository

import com.example.nestyourdailyemotionalcompanion.data.local.dao.WellnessDao
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ChatLog
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import kotlinx.coroutines.flow.Flow

class WellnessRepositoryImpl(private val wellnessDao: WellnessDao) : WellnessRepository {
    override fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>> = 
        wellnessDao.getAllEmotionRecords(userId)

    override suspend fun saveEmotionRecord(record: EmotionRecord) = 
        wellnessDao.insertEmotionRecord(record)

    override suspend fun saveSurveyResponse(response: SurveyResponse) = 
        wellnessDao.insertSurveyResponse(response)

    override suspend fun getResponsesForSession(userId: String, sessionId: String): List<SurveyResponse> = 
        wellnessDao.getResponsesForSession(userId, sessionId)

    override fun getAllSurveyResponses(userId: String): Flow<List<SurveyResponse>> = 
        wellnessDao.getAllSurveyResponses(userId)

    override fun getEmotionRecordsSince(userId: String, startTime: Long): Flow<List<EmotionRecord>> = 
        wellnessDao.getEmotionRecordsSince(userId, startTime)

    override suspend fun saveChatLog(log: ChatLog) = 
        wellnessDao.insertChatLog(log)

    override fun getAllChatLogs(userId: String): Flow<List<ChatLog>> = 
        wellnessDao.getAllChatLogs(userId)
}
