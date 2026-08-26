package com.example.nestyourdailyemotionalcompanion

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.nestyourdailyemotionalcompanion.data.local.NestDatabase
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Memory
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import kotlinx.coroutines.runBlocking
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
}
