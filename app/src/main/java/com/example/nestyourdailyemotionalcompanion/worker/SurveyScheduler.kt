package com.example.nestyourdailyemotionalcompanion.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.random.Random

object SurveyScheduler {
    private const val TAG = "SurveyScheduler"

    fun scheduleDailyCheckins(context: Context) {
        val workManager = WorkManager.getInstance(context)

        // Schedule 4 windows: Morning (8-11), Afternoon (13-16), Evening (18-21), Night (22-00)
        val windows = listOf(
            8 to 11,
            13 to 16,
            18 to 21,
            22 to 23
        )

        windows.forEachIndexed { index, (start, end) ->
            val delay = calculateDelayForWindow(start, end)
            val workRequest = OneTimeWorkRequestBuilder<NotificationWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .addTag("nest_survey_$index")
                .build()

            workManager.enqueueUniqueWork(
                "nest_survey_$index",
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        }
        
        // Also schedule a daily reset/reschedule
        val resetRequest = PeriodicWorkRequestBuilder<RescheduleWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(calculateDelayUntilMidnight(), TimeUnit.MILLISECONDS)
            .build()
        
        workManager.enqueueUniquePeriodicWork(
            "daily_reschedule",
            ExistingPeriodicWorkPolicy.KEEP,
            resetRequest
        )
    }

    private fun calculateDelayForWindow(startHour: Int, endHour: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, Random.nextInt(startHour, endHour + 1))
            set(Calendar.MINUTE, Random.nextInt(0, 60))
            set(Calendar.SECOND, 0)
        }

        if (target.before(now)) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }

        return target.timeInMillis - now.timeInMillis
    }
    
    private fun calculateDelayUntilMidnight(): Long {
        val now = Calendar.getInstance()
        val midnight = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 5)
            set(Calendar.SECOND, 0)
        }
        return midnight.timeInMillis - now.timeInMillis
    }
}

class RescheduleWorker(context: Context, params: androidx.work.WorkerParameters) : androidx.work.CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        SurveyScheduler.scheduleDailyCheckins(applicationContext)
        return Result.success()
    }
}
