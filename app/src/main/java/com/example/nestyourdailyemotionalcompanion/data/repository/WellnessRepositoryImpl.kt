package com.example.nestyourdailyemotionalcompanion.data.repository

import com.example.nestyourdailyemotionalcompanion.data.local.dao.WellnessDao
import com.example.nestyourdailyemotionalcompanion.data.local.entity.*
import com.example.nestyourdailyemotionalcompanion.domain.repository.WellnessRepository
import com.example.nestyourdailyemotionalcompanion.domain.repository.OrganizerPersistenceResult
import kotlinx.coroutines.flow.Flow

class WellnessRepositoryImpl(private val wellnessDao: WellnessDao) : WellnessRepository {
    override fun getAllEmotionRecords(userId: String): Flow<List<EmotionRecord>> = 
        wellnessDao.getAllEmotionRecords(userId)

    override suspend fun saveEmotionRecord(record: EmotionRecord) = 
        wellnessDao.insertEmotionRecord(record)

    override fun getEmotionRecordsSince(userId: String, startTime: Long): Flow<List<EmotionRecord>> =
        wellnessDao.getEmotionRecordsSince(userId, startTime)

    override suspend fun saveSurveyResponse(response: SurveyResponse) = 
        wellnessDao.insertSurveyResponse(response)

    override suspend fun getResponsesForSession(userId: String, sessionId: String): List<SurveyResponse> = 
        wellnessDao.getResponsesForSession(userId, sessionId)

    override fun getAllSurveyResponses(userId: String): Flow<List<SurveyResponse>> = 
        wellnessDao.getAllSurveyResponses(userId)

    override suspend fun saveConversation(conversation: Conversation) =
        wellnessDao.insertConversation(conversation)

    override suspend fun updateConversation(conversation: Conversation) =
        wellnessDao.updateConversation(conversation)

    override suspend fun getConversationById(conversationId: String): Conversation? =
        wellnessDao.getConversationById(conversationId)

    override fun getConversationsForUser(userId: String): Flow<List<Conversation>> =
        wellnessDao.getConversationsForUser(userId)

    override suspend fun saveChatLog(log: ConversationMessage) =
        wellnessDao.insertConversationMessage(log)

    override fun getAllChatLogs(userId: String): Flow<List<ConversationMessage>> =
        wellnessDao.getAllChatLogs(userId)

    override fun getMessagesForConversation(conversationId: String): Flow<List<ConversationMessage>> =
        wellnessDao.getMessagesForConversation(conversationId)

    override suspend fun deleteConversation(conversation: Conversation) =
        wellnessDao.deleteConversation(conversation)

    override suspend fun saveTask(task: Task) =
        wellnessDao.insertTask(task)

    override suspend fun updateTask(task: Task) = wellnessDao.updateTask(task)

    override fun getAllTasks(userId: String): Flow<List<Task>> =
        wellnessDao.getAllTasks(userId)

    override suspend fun deleteTask(task: Task) =
        wellnessDao.deleteTask(task)

    override suspend fun saveEvent(event: Event) =
        wellnessDao.insertEvent(event)

    override suspend fun updateEvent(event: Event) = wellnessDao.updateEvent(event)

    override fun getAllEvents(userId: String): Flow<List<Event>> =
        wellnessDao.getAllEvents(userId)

    override suspend fun deleteEvent(event: Event) =
        wellnessDao.deleteEvent(event)

    override suspend fun saveMemory(memory: Memory) =
        wellnessDao.insertMemory(memory)

    override suspend fun updateMemory(memory: Memory) = wellnessDao.updateMemory(memory)

    override fun getAllMemories(userId: String): Flow<List<Memory>> =
        wellnessDao.getAllMemories(userId)

    override suspend fun deleteMemory(memory: Memory) =
        wellnessDao.deleteMemory(memory)

    override suspend fun saveOrganizerItems(
        tasks: List<Task>,
        events: List<Event>,
        memories: List<Memory>
    ): OrganizerPersistenceResult {
        val counts = wellnessDao.insertOrganizerItems(tasks, events, memories)
        return OrganizerPersistenceResult(counts.tasks, counts.events, counts.memories)
    }
}
