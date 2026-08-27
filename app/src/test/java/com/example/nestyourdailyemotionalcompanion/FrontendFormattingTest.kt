package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.ui.screens.consumerLabel
import com.example.nestyourdailyemotionalcompanion.ui.screens.formatOrganizerDateTime
import com.example.nestyourdailyemotionalcompanion.ui.screens.formatProfileTime
import com.example.nestyourdailyemotionalcompanion.ui.screens.pluralLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class FrontendFormattingTest {
    @Test fun userFacingLabelsNeverExposeSnakeCase() {
        assertEquals("Presentation preparation", consumerLabel("presentation_preparation"))
    }

    @Test fun quantitiesUseCorrectGrammar() {
        assertEquals("Task", pluralLabel(1, "Task"))
        assertEquals("Tasks", pluralLabel(0, "Task"))
        assertEquals("Tasks", pluralLabel(2, "Task"))
    }

    @Test fun profileTimeUsesFriendlyTwelveHourFormat() {
        assertEquals("8:05 AM", formatProfileTime("08:05"))
        assertEquals("6:30 PM", formatProfileTime("18:30"))
    }

    @Test fun organizerDateUsesFriendlyRelativeFormat() {
        val today = LocalDate.of(2026, 8, 27)
        val value = LocalDateTime.of(2026, 8, 28, 18, 30)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("Tomorrow, 6:30 PM", formatOrganizerDateTime(value, includeTime = true, now = today))
    }
}
