package com.example.nestyourdailyemotionalcompanion.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ChatLog
import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.data.local.entity.SurveyResponse
import kotlinx.coroutines.flow.Flow

@Dao
interface WellnessDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmotionRecord(record: EmotionRecord)

    @Query("SELECT * FROM emotion_records WHERE userId = :userId ORDER BY timestamp DESC")
    fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSurveyResponse(response: SurveyResponse)

    @Query("SELECT * FROM survey_responses WHERE userId = :userId AND sessionId = :sessionId")
    suspend fun getResponsesForSession(userId: String, sessionId: String): List<SurveyResponse>

    @Query("SELECT * FROM survey_responses WHERE userId = :userId ORDER BY timestamp DESC")
    fun getAllSurveyResponses(userId: String): Flow<List<SurveyResponse>>

    @Query("SELECT * FROM emotion_records WHERE userId = :userId AND timestamp >= :startTime")
    fun getEmotionRecordsSince(userId: String, startTime: Long): Flow<List<EmotionRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatLog(log: ChatLog)

    @Query("SELECT * FROM chat_logs WHERE userId = :userId ORDER BY timestamp ASC")
    fun getAllChatLogs(userId: String): Flow<List<ChatLog>>
}
