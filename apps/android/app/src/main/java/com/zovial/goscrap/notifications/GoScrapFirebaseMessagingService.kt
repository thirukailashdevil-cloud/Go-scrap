package com.zovial.goscrap.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.MainActivity
import com.zovial.goscrap.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class GoScrapFirebaseMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as? GoScrapApp ?: return
        serviceScope.launch {
            app.container.authRepository.updateFcmToken(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val app = applicationContext as? GoScrapApp
        val session = app?.let { runBlocking { it.container.sessionStore.current() } }
        if (session != null && (!session.isLoggedIn || !session.notificationsEnabled)) {
            return
        }
        val title = message.notification?.title ?: message.data["title"] ?: "GO SCRAP"
        val body = message.notification?.body ?: message.data["body"] ?: "You have a new update."
        val conversationId = message.data["conversationId"]
        val requestId = message.data["requestId"]
        val type = message.data["type"]
        showLocalNotification(this, title, body, conversationId, requestId, type)
    }

    companion object {
        const val CHANNEL_ID = "goscrap_updates"
        const val EXTRA_CONVERSATION_ID = "conversationId"
        const val EXTRA_NOTIFICATION_TYPE = "notificationType"
        const val EXTRA_AGENT_REQUEST_ID = "requestId"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GO SCRAP Updates",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Pickup status updates and chat messages"
            }
            nm.createNotificationChannel(channel)
        }

        fun showLocalNotification(
            context: Context,
            title: String,
            body: String,
            conversationId: String? = null,
            requestId: String? = null,
            notificationType: String? = null,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (!conversationId.isNullOrBlank()) {
                    putExtra(EXTRA_CONVERSATION_ID, conversationId)
                }
                if (!requestId.isNullOrBlank()) {
                    putExtra(EXTRA_AGENT_REQUEST_ID, requestId)
                }
                if (!notificationType.isNullOrBlank()) {
                    putExtra(EXTRA_NOTIFICATION_TYPE, notificationType)
                    putExtra("type", notificationType)
                }
            }
            val requestCode = (conversationId ?: requestId)?.hashCode() ?: System.currentTimeMillis().toInt()
            val pi = PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            NotificationManagerCompat.from(context).notify(System.currentTimeMillis().toInt(), notif)
        }
    }
}
