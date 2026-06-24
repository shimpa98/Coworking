package com.example.coworking.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object NotificationHelper {

    const val CHANNEL_BOOKINGS = "bookings"
    const val CHANNEL_TEAMS = "teams"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_BOOKINGS,
                "Бронирования",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Напоминания о ваших и командных бронях, оплата"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TEAMS,
                "Команды",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Новые брони в ваших командах"
            }
        )
    }

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun show(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        text: String
    ) {
        if (!canPost(context)) return
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS не выдан на Android 13+
        }
    }
}
