package com.nxthub.wabridge.work

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nxthub.wabridge.MainActivity
import com.nxthub.wabridge.R
import com.nxthub.wabridge.WABridgeApp
import com.nxthub.wabridge.domain.model.CampaignStatus
import java.util.concurrent.TimeUnit

/**
 * Scheduled campaigns are reminders only: WABridge notifies the user when it is time to start
 * the guided queue. It never sends anything by itself.
 */
object CampaignScheduler {
    const val CHANNEL_ID = "campaign_reminders"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Campaign reminders", NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Reminders to start scheduled broadcast campaigns" }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    fun schedule(context: Context, campaignId: Long, atMillis: Long) {
        val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(ReminderWorker.KEY_CAMPAIGN_ID to campaignId))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("reminder_$campaignId", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context, campaignId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("reminder_$campaignId")
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_CAMPAIGN_ID, -1L)
        if (id <= 0) return Result.success()
        val repo = (applicationContext as WABridgeApp).repository
        val campaign = repo.getCampaign(id) ?: return Result.success()
        if (campaign.status != CampaignStatus.PENDING) return Result.success()

        val open = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_CAMPAIGN, id)
        }
        val pending = PendingIntent.getActivity(
            applicationContext, id.toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CampaignScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Time to send: ${campaign.name}")
            .setContentText("Tap to open the guided queue. Messages are only sent when you press Send in WhatsApp.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Tap to open the guided queue. Messages are only sent when you press Send in WhatsApp."))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            val manager = NotificationManagerCompat.from(applicationContext)
            if (manager.areNotificationsEnabled()) manager.notify(id.toInt(), notification)
        } catch (e: SecurityException) {
            // Notification permission denied; nothing else to do.
        }
        return Result.success()
    }

    companion object {
        const val KEY_CAMPAIGN_ID = "campaignId"
    }
}
