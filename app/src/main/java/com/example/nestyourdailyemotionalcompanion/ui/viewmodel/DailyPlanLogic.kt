package com.example.nestyourdailyemotionalcompanion.ui.viewmodel

import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import com.example.nestyourdailyemotionalcompanion.data.remote.ConversationInsightsResponse
import java.time.Clock
import java.time.Instant

data class DailyPlan(
    val greeting: String = "Hello.",
    val priorityTasks: List<Task> = emptyList(),
    val upcomingEvents: List<Event> = emptyList(),
    val suggestion: String = "Choose one useful next step."
)

data class FeedContext(
    val overdueTasks: List<Task>,
    val todayTasks: List<Task>,
    val upcomingEvents: List<Event>,
    val reminders: List<String>,
    val recentGoals: List<String>,
    val recentStressors: List<String>,
    val recentTopics: List<String>,
    val wellbeingSummary: String,
    val deterministicSuggestion: String
)

object FeedContextBuilder {
    fun build(
        today: TodayItems,
        dailyPlan: DailyPlan,
        insights: ConversationInsightsResponse?,
        wellbeingSummary: String
    ) = FeedContext(
        overdueTasks = today.overdueTasks,
        todayTasks = today.dueTodayTasks,
        upcomingEvents = (today.todayEvents + today.upcomingEvents).distinctBy(Event::id).take(5),
        reminders = buildList {
            today.dueTodayTasks.firstOrNull()?.let { add(it.title) }
            today.todayEvents.firstOrNull()?.let { add(it.title) }
        },
        recentGoals = insights?.recentGoals.orEmpty(),
        recentStressors = insights?.recentStressors.orEmpty(),
        recentTopics = insights?.topTopics.orEmpty().map { it.label },
        wellbeingSummary = wellbeingSummary,
        deterministicSuggestion = dailyPlan.suggestion
    )
}

object DailyPlanLogic {
    fun derive(tasks: List<Task>, today: TodayItems, clock: Clock = Clock.systemDefaultZone()): DailyPlan {
        val hour = Instant.now(clock).atZone(clock.zone).hour
        val greeting = when (hour) {
            in 5..11 -> "Good morning."
            in 12..16 -> "Good afternoon."
            else -> "Good evening."
        }
        val scheduled = today.overdueTasks + today.dueTodayTasks + today.upcomingTasks
        val normal = tasks.filter { !it.isCompleted && it.dueAt == null }
        val priorities = (scheduled + normal).distinctBy(Task::id).take(5)
        val events = (today.todayEvents + today.upcomingEvents).distinctBy(Event::id).take(3)
        val suggestion = when {
            today.overdueTasks.isNotEmpty() -> "Start with ${today.overdueTasks.first().title}; it is already overdue."
            today.dueTodayTasks.isNotEmpty() -> "Finish ${today.dueTodayTasks.first().title} first."
            today.todayEvents.isNotEmpty() -> "Prepare for ${today.todayEvents.first().title}."
            priorities.isNotEmpty() -> "Make progress on ${priorities.first().title}."
            else -> "Your schedule is clear. Capture anything on your mind in Notebook."
        }
        return DailyPlan(greeting, priorities, events, suggestion)
    }
}
