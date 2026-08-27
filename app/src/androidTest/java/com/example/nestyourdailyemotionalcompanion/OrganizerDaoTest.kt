package com.example.nestyourdailyemotionalcompanion

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.nestyourdailyemotionalcompanion.data.local.NestDatabase
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Conversation
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationMessage
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Memory
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrganizerDaoTest {
    private lateinit var database: NestDatabase

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, NestDatabase::class.java).build()
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun identicalOrganizerBatchIsInsertedOnlyOnce() = runBlocking {
        val tasks = listOf(Task(userId = "user", title = "Submit report", dueAt = 1_800_000_000_000))
        val events = listOf(Event(userId = "user", title = "Presentation", startAt = 1_800_000_000_000))
        val memories = listOf(Memory(userId = "user", content = "Mina prefers email"))

        val first = database.wellnessDao().insertOrganizerItems(tasks, events, memories)
        val second = database.wellnessDao().insertOrganizerItems(tasks, events, memories)

        assertEquals(1, first.tasks)
        assertEquals(1, first.events)
        assertEquals(1, first.memories)
        assertEquals(0, second.tasks)
        assertEquals(0, second.events)
        assertEquals(0, second.memories)
    }

    @Test
    fun taskCrudCompletionAndUserIsolation() = runBlocking {
        val dao = database.wellnessDao()
        dao.insertTask(Task(userId = "alice", title = "Draft"))
        dao.insertTask(Task(userId = "bob", title = "Private"))
        val task = dao.getAllTasks("alice").first().single()

        dao.updateTask(task.copy(title = "Final", isCompleted = true))
        val updated = dao.getAllTasks("alice").first().single()
        assertEquals("Final", updated.title)
        assertEquals(true, updated.isCompleted)
        assertEquals(1, dao.getAllTasks("bob").first().size)

        dao.deleteTask(updated)
        assertEquals(0, dao.getAllTasks("alice").first().size)
    }

    @Test
    fun eventCrudAndUserIsolation() = runBlocking {
        val dao = database.wellnessDao()
        dao.insertEvent(Event(userId = "alice", title = "Meeting", startAt = 100))
        dao.insertEvent(Event(userId = "bob", title = "Other", startAt = 200))
        val event = dao.getAllEvents("alice").first().single()
        dao.updateEvent(event.copy(title = "Updated", endAt = 300))
        assertEquals("Updated", dao.getAllEvents("alice").first().single().title)
        assertEquals(1, dao.getAllEvents("bob").first().size)
        dao.deleteEvent(dao.getAllEvents("alice").first().single())
        assertEquals(0, dao.getAllEvents("alice").first().size)
    }

    @Test
    fun memoryCrudAndUserIsolation() = runBlocking {
        val dao = database.wellnessDao()
        dao.insertMemory(Memory(userId = "alice", content = "Email", category = "preference"))
        dao.insertMemory(Memory(userId = "bob", content = "Hidden"))
        val memory = dao.getAllMemories("alice").first().single()
        dao.updateMemory(memory.copy(content = "Prefers email"))
        assertEquals("Prefers email", dao.getAllMemories("alice").first().single().content)
        assertEquals(1, dao.getAllMemories("bob").first().size)
        dao.deleteMemory(dao.getAllMemories("alice").first().single())
        assertEquals(0, dao.getAllMemories("alice").first().size)
    }

    @Test
    fun brainDumpBatchImmediatelyAppearsInOrganizerQueries() = runBlocking {
        val dao = database.wellnessDao()
        dao.insertOrganizerItems(
            listOf(Task(userId = "user", title = "Task")),
            listOf(Event(userId = "user", title = "Event", startAt = 100)),
            listOf(Memory(userId = "user", content = "Memory"))
        )
        assertEquals("Task", dao.getAllTasks("user").first().single().title)
        assertEquals("Event", dao.getAllEvents("user").first().single().title)
        assertEquals("Memory", dao.getAllMemories("user").first().single().content)
    }

    @Test
    fun deletingConversationRemovesOnlyItsMessages() = runBlocking {
        val dao = database.wellnessDao()
        val first = Conversation(id = "first", userId = "alice")
        val second = Conversation(id = "second", userId = "alice")
        dao.insertConversation(first)
        dao.insertConversation(second)
        dao.insertConversationMessage(ConversationMessage(userId = "alice", conversationId = "first", role = "USER", content = "One"))
        dao.insertConversationMessage(ConversationMessage(userId = "alice", conversationId = "second", role = "USER", content = "Two"))

        dao.deleteConversation(first)

        assertEquals(null, dao.getConversationById("first"))
        assertEquals(0, dao.getMessagesForConversation("first").first().size)
        assertEquals(1, dao.getMessagesForConversation("second").first().size)
    }
}
