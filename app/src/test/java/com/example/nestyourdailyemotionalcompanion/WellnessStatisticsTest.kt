package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.data.local.entity.EmotionRecord
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.WellnessRange
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.WellnessStatisticsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WellnessStatisticsTest {
    private val now = 2_000_000_000_000L
    private fun record(mood: Int, stress: Int, energy: Int, daysAgo: Int) = EmotionRecord(
        userId = "u", stress = stress, anxiety = 3, mood = mood, hope = 6,
        confidence = 6, energy = energy, productivity = 6, sleep = 7, social = 5,
        timestamp = now - daysAgo * 86_400_000L, sessionId = "s$daysAgo"
    )

    @Test fun `calculates current and previous seven day periods`() {
        val result = WellnessStatisticsCalculator.calculate(
            listOf(record(8, 3, 7, 1), record(6, 5, 5, 3), record(4, 7, 3, 8)), WellnessRange.WEEK, now
        )
        assertEquals(7.0, result.metrics.getValue("Mood").current!!, .001)
        assertEquals(4.0, result.metrics.getValue("Mood").previous!!, .001)
        assertEquals(2, result.checkIns)
    }

    @Test fun `does not fabricate values with no data`() {
        val result = WellnessStatisticsCalculator.calculate(emptyList(), WellnessRange.WEEK, now)
        assertNull(result.metrics.getValue("Mood").current)
        assertEquals("—", result.metrics.getValue("Mood").displayValue)
    }
}
