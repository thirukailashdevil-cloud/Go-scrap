package com.zovial.goscrap.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager

object NotificationChannels {
    const val DIRECT_MESSAGES = "direct_messages"
    const val GROUP_MESSAGES = "group_messages"
    const val ANNOUNCEMENTS = "announcements"
    const val LEGACY_UPDATES = "goscrap_updates"

    fun ensureAll(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val messageSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val directChannel = NotificationChannel(
            DIRECT_MESSAGES,
            "Direct Messages",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Individual chat message notifications"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 220, 120, 220)
            setShowBadge(true)
            setSound(messageSound, audioAttrs)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        val groupChannel = NotificationChannel(
            GROUP_MESSAGES,
            "Group Messages",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Group conversation message notifications"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 180, 100, 180)
            setShowBadge(true)
            setSound(messageSound, audioAttrs)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        val announcementsChannel = NotificationChannel(
            ANNOUNCEMENTS,
            "Announcements",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Pickup updates, support replies, and system announcements"
            enableVibration(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val legacyChannel = NotificationChannel(
            LEGACY_UPDATES,
            "GO SCRAP Updates",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Pickup status updates and general alerts"
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        nm.createNotificationChannels(
            listOf(directChannel, groupChannel, announcementsChannel, legacyChannel),
        )
    }

    fun channelForChat(isGroup: Boolean): String =
        if (isGroup) GROUP_MESSAGES else DIRECT_MESSAGES
}
