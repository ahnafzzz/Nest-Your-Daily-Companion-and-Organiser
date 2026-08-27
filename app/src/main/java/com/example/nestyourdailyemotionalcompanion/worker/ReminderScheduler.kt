package com.example.nestyourdailyemotionalcompanion.worker

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Event
import com.example.nestyourdailyemotionalcompanion.data.local.entity.Task
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    private const val DAILY_WORK = "nest_daily_plan_reminder"

    fun ensureDailyReminder(context: Context) {
        val now = ZonedDateTime.now()
        var next = now.withHour(9).withMinute(0).withSecond(0).withNano(0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<NotificationWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(java.time.Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putString(NotificationWorker.KEY_KIND, NotificationWorker.KIND_DAILY).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    fun scheduleOrganizerReminders(context: Context, tasks: List<Task>, events: List<Event>) {
        val now = System.currentTimeMillis()
        tasks.filter { !it.isCompleted && it.id != 0L }.forEach { task ->
            task.dueAt?.let { due ->
                val reminderAt = taskReminderAt(due, now)
                enqueue(context, "nest_task_${task.id}", NotificationWorker.KIND_TASK, task.id, reminderAt)
            }
        }
        events.filter { it.id != 0L && it.startAt > now }.forEach { event ->
            enqueue(context, "nest_event_${event.id}", NotificationWorker.KIND_EVENT, event.id,
                eventReminderAt(event.startAt, now))
        }
    }

    private fun enqueue(context: Context, name: String, kind: String, id: Long, at: Long) {
        if (at <= System.currentTimeMillis()) return
        val request = OneTimeWorkRequestBuilder<NotificationWorker>()
            .setInitialDelay(at - System.currentTimeMillis(), TimeUnit.MILLISECONDS)
            .setInputData(Data.Builder().putString(NotificationWorker.KEY_KIND, kind)
                .putLong(NotificationWorker.KEY_ITEM_ID, id).build())
            .build()
        // Replacing updates the delivery time after an organizer item is edited. The worker
        // re-reads Room and exits silently for deleted/completed records.
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    internal fun taskReminderAt(dueAt: Long, now: Long): Long =
        (dueAt - TimeUnit.DAYS.toMillis(1)).takeIf { it > now } ?: dueAt

    internal fun eventReminderAt(startAt: Long, now: Long): Long =
        (startAt - TimeUnit.HOURS.toMillis(1)).coerceAtLeast(now)
}
