package com.zovial.goscrap.notifications

import android.content.Context
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.core.util.PbHelpers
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
        val app = applicationContext as? GoScrapApp ?: return
        val session = runBlocking { app.container.sessionStore.current() }
        if (!session.isLoggedIn) return

        val data = message.data
        val type = data["type"].orEmpty()

        // Handle silent multi-device sync events even if notification popups are muted.
        if (type == "CONVERSATION_READ") {
            val convId = data["conversationId"].orEmpty()
            val totalUnread = data["totalUnreadMessages"]?.toIntOrNull()
            val unreadConvs = data["unreadConversationsCount"]?.toIntOrNull()
            if (convId.isNotBlank()) {
                runBlocking {
                    app.container.database.conversationDao().markReadLocally(convId)
                    ChatNotificationManager.cancelConversationNotification(
                        context = this@GoScrapFirebaseMessagingService,
                        conversationId = convId,
                        backendTotalMessages = totalUnread,
                        backendUnreadConversations = unreadConvs,
                    )
                }
            }
            return
        }

        if (type == "CONVERSATION_MUTED") {
            val convId = data["conversationId"].orEmpty()
            val isMuted = data["isMuted"].equals("true", ignoreCase = true)
            val mutedUntil = data["mutedUntil"]?.takeIf { it.isNotBlank() }
            if (convId.isNotBlank()) {
                runBlocking {
                    app.container.database.conversationDao().updateMute(convId, isMuted, mutedUntil)
                    if (isMuted) {
                        ChatNotificationManager.cancelConversationNotification(
                            context = this@GoScrapFirebaseMessagingService,
                            conversationId = convId,
                        )
                    } else {
                        ChatNotificationManager.refreshGroupSummary(
                            context = this@GoScrapFirebaseMessagingService,
                            useBackendFetchIfMissing = true,
                        )
                    }
                }
            }
            return
        }

        if (!session.notificationsEnabled) return

        val conversationId = data["conversationId"].orEmpty()
        if (type == "CHAT_MESSAGE" && conversationId.isNotBlank()) {
            val createdIso = data["createdAt"]?.takeIf { it.isNotBlank() }
                ?: java.time.Instant.now().toString()
            val createdMillis = PbHelpers.parseTimestampMillis(createdIso)
                .takeIf { it > 0L } ?: System.currentTimeMillis()
            val isGroup = data["isGroup"].equals("true", ignoreCase = true)
            val isMuted = data["isMuted"].equals("true", ignoreCase = true)
            val senderName = data["senderName"].orEmpty()
                .ifBlank { message.notification?.title ?: data["title"] ?: "Member" }
            val body = data["messageBody"].orEmpty()
                .ifBlank { message.notification?.body ?: data["body"] ?: "New message" }

            val push = IncomingChatPush(
                conversationId = conversationId,
                conversationType = data["conversationType"].orEmpty().ifBlank { "DIRECT" },
                conversationTitle = data["conversationTitle"].orEmpty().ifBlank { senderName },
                messageId = data["messageId"].orEmpty(),
                clientMsgId = data["clientMsgId"].orEmpty(),
                senderId = data["senderId"].orEmpty(),
                senderName = senderName,
                senderAvatarUrl = data["senderAvatarUrl"].orEmpty(),
                senderGoScrapId = data["senderGoScrapId"].orEmpty(),
                messageBody = body,
                messageType = data["messageType"].orEmpty().ifBlank { "TEXT" },
                createdAtIso = createdIso,
                createdMillis = createdMillis,
                isGroup = isGroup,
                conversationUnreadCount = data["conversationUnreadCount"]?.toIntOrNull(),
                totalUnreadMessages = data["totalUnreadMessages"]?.toIntOrNull(),
                unreadConversationsCount = data["unreadConversationsCount"]?.toIntOrNull(),
                isMuted = isMuted,
            )

            runBlocking {
                ChatNotificationManager.handleIncomingChatPush(
                    context = this@GoScrapFirebaseMessagingService,
                    push = push,
                )
            }
            return
        }

        // System, pickup status, complaint, and admin agent-request announcements
        val title = message.notification?.title ?: data["title"] ?: "GO SCRAP"
        val body = message.notification?.body ?: data["body"] ?: "You have a new update."
        ChatNotificationManager.showAnnouncementNotification(
            context = this,
            title = title,
            body = body,
            notificationIdKey = data["notificationId"],
            notificationType = type.ifBlank { null },
            requestId = data["requestId"],
            pickupId = data["pickupId"],
        )
    }

    companion object {
        const val CHANNEL_ID = NotificationChannels.DIRECT_MESSAGES
        const val EXTRA_CONVERSATION_ID = ChatNotificationManager.EXTRA_CONVERSATION_ID
        const val EXTRA_NOTIFICATION_TYPE = ChatNotificationManager.EXTRA_NOTIFICATION_TYPE
        const val EXTRA_AGENT_REQUEST_ID = ChatNotificationManager.EXTRA_AGENT_REQUEST_ID

        fun ensureChannel(context: Context) {
            NotificationChannels.ensureAll(context)
        }
    }
}
