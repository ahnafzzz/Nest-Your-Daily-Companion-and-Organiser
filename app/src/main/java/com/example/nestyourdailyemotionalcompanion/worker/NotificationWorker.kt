package com.example.nestyourdailyemotionalcompanion.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.nestyourdailyemotionalcompanion.MainActivity
import com.example.nestyourdailyemotionalcompanion.R
import com.example.nestyourdailyemotionalcompanion.data.local.NestDatabase

class NotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()
        val kind = inputData.getString(KEY_KIND) ?: KIND_DAILY
        val id = inputData.getLong(KEY_ITEM_ID, 0)
        val dao = NestDatabase.getDatabase(applicationContext).wellnessDao()
        val message = when (kind) {
            KIND_TASK -> dao.getTaskById(id)?.takeIf { !it.isCompleted }?.let {
                "Task reminder" to "${it.title} is due soon."
            }
            KIND_EVENT -> dao.getEventById(id)?.let {
                "Upcoming event" to "${it.title} is coming up."
            }
            else -> "Plan your day with Nest" to "See what matters today and choose your next step."
        } ?: return Result.success()
        showNotification(message.first, message.second, "$kind-$id".hashCode())
        return Result.success()
    }

    private fun showNotification(title: String, body: String, notificationId: Int) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, "Nest reminders", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Task, event, and daily planning reminders" })
        }
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_TODAY", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(notificationId, NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build())
    }

    companion object {
        const val KEY_KIND = "kind"
        const val KEY_ITEM_ID = "item_id"
        const val KIND_TASK = "task"
        const val KIND_EVENT = "event"
        const val KIND_DAILY = "daily"
        private const val CHANNEL_ID = "nest_reminders"
    }
}
