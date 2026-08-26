package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.OrganizerDateLogic
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrganizerDateLogicTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val clock = Clock.fixed(Instant.parse("2026-08-27T06:00:00Z"), zone)
    private fun time(value: String) = Instant.parse(value).toEpochMilli()

    @Test
    fun separatesOverdueTodayUpcomingAndCompletedTasks() {
        val overdue = Task(1, "u", "Overdue", dueAt = time("2026-08-26T17:59:59Z"))
        val todayStart = Task(2, "u", "Today", dueAt = time("2026-08-26T18:00:00Z"))
        val nextDay = Task(3, "u", "Upcoming", dueAt = time("2026-08-27T18:00:00Z"))
        val complete = overdue.copy(id = 4, title = "Done", isCompleted = true)

        val result = OrganizerDateLogic.derive(listOf(overdue, todayStart, nextDay, complete), emptyList(), clock, zone)

        assertEquals(listOf(overdue), result.overdueTasks)
        assertEquals(listOf(todayStart), result.dueTodayTasks)
        assertEquals(listOf(nextDay), result.upcomingTasks)
        assertTrue(result.overdueTasks.none(Task::isCompleted))
    }

    @Test
    fun eventOverlappingLocalMidnightAppearsTodayButNextBoundaryDoesNot() {
        val overlap = Event(1, "u", "Overnight", startAt = time("2026-08-26T17:00:00Z"), endAt = time("2026-08-26T19:00:00Z"))
        val tomorrow = Event(2, "u", "Tomorrow", startAt = time("2026-08-27T18:00:00Z"))

        val result = OrganizerDateLogic.derive(emptyList(), listOf(overlap, tomorrow), clock, zone)

        assertEquals(listOf(overlap), result.todayEvents)
        assertEquals(listOf(tomorrow), result.upcomingEvents)
    }
}
