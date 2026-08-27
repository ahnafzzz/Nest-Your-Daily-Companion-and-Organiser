package com.example.nestyourdailyemotionalcompanion

import com.example.nestyourdailyemotionalcompanion.worker.ReminderScheduler
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderSchedulerTest {
    @Test fun taskUsesDayBeforeWhenPossibleAndEventUsesHourBefore() {
        val now = 1_000_000L
        val due = now + TimeUnit.DAYS.toMillis(2)
        val event = now + TimeUnit.HOURS.toMillis(3)
        assertEquals(due - TimeUnit.DAYS.toMillis(1), ReminderScheduler.taskReminderAt(due, now))
        assertEquals(event - TimeUnit.HOURS.toMillis(1), ReminderScheduler.eventReminderAt(event, now))
    }
}
