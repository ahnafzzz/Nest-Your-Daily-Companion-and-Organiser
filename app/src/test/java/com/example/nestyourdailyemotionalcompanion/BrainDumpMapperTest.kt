package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.data.remote.BrainDumpResponse
import com.example.nestyourdailyemotionalcompanion.data.remote.OrganizerEventDto
import com.example.nestyourdailyemotionalcompanion.data.remote.OrganizerMemoryDto
import com.example.nestyourdailyemotionalcompanion.data.remote.OrganizerTaskDto
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.BrainDumpMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrainDumpMapperTest {
    @Test
    fun mixedResultMapsToExistingEntitiesWithoutSchemaChanges() {
        val response = BrainDumpResponse(
            brainDumpId = "dump-1",
            sourceText = "mixed",
            tasks = listOf(OrganizerTaskDto("t1", "Submit report", null, null, "high")),
            events = listOf(
                OrganizerEventDto("e1", "Presentation", null, 1_800_000_000_000, null, "Lab 2")
            ),
            memories = listOf(OrganizerMemoryDto("m1", "Mina prefers email", null)),
            unresolved = emptyList()
        )

        val mapped = BrainDumpMapper.map(response, "user-1")

        assertEquals("Priority: high", mapped.tasks.single().description)
        assertEquals("Location: Lab 2", mapped.events.single().description)
        assertEquals("general", mapped.memories.single().category)
    }

    @Test
    fun ambiguousEventIsNotPersistableAndRemainsUnresolved() {
        val response = BrainDumpResponse(
            brainDumpId = "dump-2",
            sourceText = "Meet Alex sometime",
            tasks = emptyList(),
            events = listOf(OrganizerEventDto("e1", "Meet Alex", null, null, null, null)),
            memories = emptyList(),
            unresolved = emptyList()
        )

        val mapped = BrainDumpMapper.map(response, "user-1")

        assertTrue(mapped.events.isEmpty())
        assertTrue(mapped.unresolved.single().contains("not saved"))
    }
}
