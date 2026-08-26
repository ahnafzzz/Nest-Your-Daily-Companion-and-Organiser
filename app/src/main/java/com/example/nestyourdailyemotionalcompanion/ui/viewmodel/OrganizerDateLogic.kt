package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

data class TodayItems(
    val overdueTasks: List<Task> = emptyList(),
    val dueTodayTasks: List<Task> = emptyList(),
    val todayEvents: List<Event> = emptyList(),
    val upcomingTasks: List<Task> = emptyList(),
    val upcomingEvents: List<Event> = emptyList()
)

object OrganizerDateLogic {
    fun derive(
        tasks: List<Task>,
        events: List<Event>,
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = clock.zone,
        upcomingLimit: Int = 3
    ): TodayItems {
        val today = Instant.now(clock).atZone(zoneId).toLocalDate()
        val start = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val nextStart = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

        val incomplete = tasks.filterNot(Task::isCompleted)
        return TodayItems(
            overdueTasks = incomplete.filter { it.dueAt != null && it.dueAt < start }
                .sortedBy { it.dueAt },
            dueTodayTasks = incomplete.filter { it.dueAt != null && it.dueAt >= start && it.dueAt < nextStart }
                .sortedBy { it.dueAt },
            todayEvents = events.filter { event ->
                event.startAt < nextStart && (event.endAt ?: event.startAt) >= start
            }.sortedBy { it.startAt },
            upcomingTasks = incomplete.filter { it.dueAt != null && it.dueAt >= nextStart }
                .sortedBy { it.dueAt }.take(upcomingLimit),
            upcomingEvents = events.filter { it.startAt >= nextStart }
                .sortedBy { it.startAt }.take(upcomingLimit)
        )
    }
}
