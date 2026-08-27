package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.DailyPlanLogic
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.FeedContextBuilder
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.TodayItems
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyPlanLogicTest {
    private val clock = Clock.fixed(Instant.parse("2026-08-27T02:00:00Z"), ZoneId.of("Asia/Dhaka"))

    @Test fun ordersOverdueThenTodayThenUndatedTasks() {
        val overdue = Task(1, "u", "Overdue")
        val today = Task(2, "u", "Today")
        val normal = Task(3, "u", "Normal")
        val plan = DailyPlanLogic.derive(
            listOf(normal, today, overdue),
            TodayItems(overdueTasks = listOf(overdue), dueTodayTasks = listOf(today)),
            clock
        )
        assertEquals(listOf(overdue, today, normal), plan.priorityTasks)
        assertTrue(plan.suggestion.contains("Overdue"))
        assertEquals("Good morning.", plan.greeting)
    }

    @Test fun feedContextKeepsDeterministicFallbackWithoutBackendInsights() {
        val due = Task(1, "u", "Slides")
        val today = TodayItems(dueTodayTasks = listOf(due))
        val plan = DailyPlanLogic.derive(listOf(due), today, clock)
        val context = FeedContextBuilder.build(today, plan, null, "No check-ins yet")
        assertEquals(listOf(due), context.todayTasks)
        assertEquals("Finish Slides first.", context.deterministicSuggestion)
        assertEquals("No check-ins yet", context.wellbeingSummary)
    }
}
