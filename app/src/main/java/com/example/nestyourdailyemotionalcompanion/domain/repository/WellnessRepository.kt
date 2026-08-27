package com.example.nestyourdailyemotionalcompanion.domain.repository

import com.example.nestyourdailyemotionalcompanion.data.local.entity.*
import kotlinx.coroutines.flow.Flow

data class OrganizerPersistenceResult(
    val tasksInserted: Int,
    val eventsInserted: Int,
    val memoriesInserted: Int
)

interface WellnessRepository {
    // Emotion Records
    fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>>
    suspend fun saveEmotionRecord(record: EmotionRecord)
    fun getEmotionRecordsSince(userId: String, startTime: Long): Flow<List<EmotionRecord>>

    // Survey Responses
    suspend fun saveSurveyResponse(response: SurveyResponse)
    suspend fun getResponsesForSession(userId: String, sessionId: String): List<SurveyResponse>
    fun getAllSurveyResponses(userId: String): Flow<List<SurveyResponse>>

    // Conversations & Messages
    suspend fun saveConversation(conversation: Conversation)
    suspend fun updateConversation(conversation: Conversation)
    suspend fun getConversationById(conversationId: String): Conversation?
    fun getConversationsForUser(userId: String): Flow<List<Conversation>>
    suspend fun saveChatLog(log: ConversationMessage)
    fun getAllChatLogs(userId: String): Flow<List<ConversationMessage>>
    fun getMessagesForConversation(conversationId: String): Flow<List<ConversationMessage>>
    suspend fun deleteConversation(conversation: Conversation)

    // Tasks
    suspend fun saveTask(task: Task)
    suspend fun updateTask(task: Task)
    fun getAllTasks(userId: String): Flow<List<Task>>
    suspend fun deleteTask(task: Task)

    // Events
    suspend fun saveEvent(event: Event)
    suspend fun updateEvent(event: Event)
    fun getAllEvents(userId: String): Flow<List<Event>>
    suspend fun deleteEvent(event: Event)

    // Memories
    suspend fun saveMemory(memory: Memory)
    suspend fun updateMemory(memory: Memory)
    fun getAllMemories(userId: String): Flow<List<Memory>>
    suspend fun deleteMemory(memory: Memory)

    suspend fun saveOrganizerItems(
        tasks: List<Task>,
        events: List<Event>,
        memories: List<Memory>
    ): OrganizerPersistenceResult
}
