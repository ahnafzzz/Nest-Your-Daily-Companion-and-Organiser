package com.example.nestyourdailyemotionalcompanion.data.local.dao

import androidx.room.*
import com.example.nestyourdailyemotionalcompanion.data.local.entity.*
import kotlinx.coroutines.flow.Flow

data class OrganizerInsertCounts(
    val tasks: Int,
    val events: Int,
    val memories: Int
)

@Dao
interface WellnessDao {
    // Emotion Records
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmotionRecord(record: EmotionRecord)

    @Query("SELECT * FROM emotion_records WHERE userId = :userId ORDER BY timestamp DESC")
    fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>>

    @Query("SELECT * FROM emotion_records WHERE userId = :userId AND timestamp >= :startTime")
    fun getEmotionRecordsSince(userId: String, startTime: Long): Flow<List<EmotionRecord>>

    // Survey Responses
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSurveyResponse(response: SurveyResponse)

    @Query("SELECT * FROM survey_responses WHERE userId = :userId AND sessionId = :sessionId")
    suspend fun getResponsesForSession(userId: String, sessionId: String): List<SurveyResponse>

    @Query("SELECT * FROM survey_responses WHERE userId = :userId ORDER BY timestamp DESC")
    fun getAllSurveyResponses(userId: String): Flow<List<SurveyResponse>>

    // Conversations & Messages
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: Conversation)

    @Update
    suspend fun updateConversation(conversation: Conversation)

    @Query("SELECT * FROM conversations WHERE sessionId = :conversationId LIMIT 1")
    suspend fun getConversationById(conversationId: String): Conversation?

    @Query("SELECT * FROM conversations WHERE userId = :userId ORDER BY startedAt DESC")
    fun getConversationsForUser(userId: String): Flow<List<Conversation>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversationMessage(message: ConversationMessage)

    @Query("SELECT * FROM chat_logs WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun getMessagesForConversation(conversationId: String): Flow<List<ConversationMessage>>

    @Query("SELECT * FROM chat_logs WHERE userId = :userId ORDER BY timestamp ASC")
    fun getAllChatLogs(userId: String): Flow<List<ConversationMessage>>

    @Query("DELETE FROM chat_logs WHERE conversationId = :conversationId")
    suspend fun deleteConversationMessages(conversationId: String)

    @Query("DELETE FROM conversations WHERE sessionId = :conversationId AND userId = :userId")
    suspend fun deleteConversationRow(conversationId: String, userId: String): Int

    @Transaction
    suspend fun deleteConversation(conversation: Conversation) {
        if (deleteConversationRow(conversation.id, conversation.userId) > 0) {
            deleteConversationMessages(conversation.id)
        }
    }

    // Tasks
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: Task)

    @Update
    suspend fun updateTask(task: Task)

    @Query("SELECT COUNT(*) FROM tasks WHERE userId = :userId AND title = :title AND description = :description AND (dueAt = :dueAt OR (dueAt IS NULL AND :dueAt IS NULL))")
    suspend fun countMatchingTasks(userId: String, title: String, description: String, dueAt: Long?): Int

    @Query("SELECT * FROM tasks WHERE userId = :userId ORDER BY dueAt ASC")
    fun getAllTasks(userId: String): Flow<List<Task>>

    @Query("SELECT * FROM tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: Long): Task?

    @Delete
    suspend fun deleteTask(task: Task)

    // Events
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: Event)

    @Update
    suspend fun updateEvent(event: Event)

    @Query("SELECT COUNT(*) FROM events WHERE userId = :userId AND title = :title AND startAt = :startAt AND (endAt = :endAt OR (endAt IS NULL AND :endAt IS NULL))")
    suspend fun countMatchingEvents(userId: String, title: String, startAt: Long, endAt: Long?): Int

    @Query("SELECT * FROM events WHERE userId = :userId ORDER BY startAt ASC")
    fun getAllEvents(userId: String): Flow<List<Event>>

    @Query("SELECT * FROM events WHERE id = :eventId LIMIT 1")
    suspend fun getEventById(eventId: Long): Event?

    @Delete
    suspend fun deleteEvent(event: Event)

    // Memories
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: Memory)

    @Update
    suspend fun updateMemory(memory: Memory)

    @Query("SELECT COUNT(*) FROM memories WHERE userId = :userId AND content = :content AND category = :category")
    suspend fun countMatchingMemories(userId: String, content: String, category: String): Int

    @Transaction
    suspend fun insertOrganizerItems(
        tasks: List<Task>,
        events: List<Event>,
        memories: List<Memory>
    ): OrganizerInsertCounts {
        var taskCount = 0
        var eventCount = 0
        var memoryCount = 0
        tasks.forEach { task ->
            if (countMatchingTasks(task.userId, task.title, task.description, task.dueAt) == 0) {
                insertTask(task)
                taskCount++
            }
        }
        events.forEach { event ->
            if (countMatchingEvents(event.userId, event.title, event.startAt, event.endAt) == 0) {
                insertEvent(event)
                eventCount++
            }
        }
        memories.forEach { memory ->
            if (countMatchingMemories(memory.userId, memory.content, memory.category) == 0) {
                insertMemory(memory)
                memoryCount++
            }
        }
        return OrganizerInsertCounts(taskCount, eventCount, memoryCount)
    }

    @Query("SELECT * FROM memories WHERE userId = :userId ORDER BY createdAt DESC")
    fun getAllMemories(userId: String): Flow<List<Memory>>

    @Delete
    suspend fun deleteMemory(memory: Memory)
}
