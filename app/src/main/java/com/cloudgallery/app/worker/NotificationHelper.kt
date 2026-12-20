package com.cloudgallery.app.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.cloudgallery.app.MainActivity
import com.cloudgallery.app.R
import com.cloudgallery.app.util.FormatUtils

object NotificationHelper {
    const val CHANNEL_TRANSFERS = "cloud_gallery_transfers"
    const val CHANNEL_SYNC = "cloud_gallery_sync"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val transferChannel = NotificationChannel(
            CHANNEL_TRANSFERS,
            context.getString(R.string.notification_channel_transfers_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_transfers_desc)
        }
        val syncChannel = NotificationChannel(
            CHANNEL_SYNC,
            context.getString(R.string.notification_channel_sync_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = context.getString(R.string.notification_channel_sync_desc)
        }
        nm.createNotificationChannel(transferChannel)
        nm.createNotificationChannel(syncChannel)
    }

    fun buildTransferProgressNotification(
        context: Context,
        title: String,
        fileName: String,
        transferredBytes: Long,
        totalBytes: Long
    ): Notification {
        ensureChannels(context)
        val percent = if (totalBytes > 0L) ((transferredBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val text = if (totalBytes > 0L) {
            "$fileName • $percent% (${FormatUtils.formatBytes(transferredBytes)} / ${FormatUtils.formatBytes(totalBytes)})"
        } else {
            "$fileName • ${FormatUtils.formatBytes(transferredBytes)}"
        }
        return NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, totalBytes <= 0L)
            .setContentIntent(launchAppIntent(context))
            .build()
    }

    fun notifyTransferResult(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        isError: Boolean
    ) {
        ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(
                if (isError) android.R.drawable.stat_notify_error
                else android.R.drawable.stat_sys_download_done
            )
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setContentIntent(launchAppIntent(context))
            .build()
        runCatching { nm.notify(notificationId, notif) }
    }

    private fun launchAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
