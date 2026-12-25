package com.zovial.goscrap.notifications

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.MainActivity
import com.zovial.goscrap.R
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

data class IncomingChatPush(
    val conversationId: String,
    val conversationType: String,
    val conversationTitle: String,
    val messageId: String,
    val clientMsgId: String,
    val senderId: String,
    val senderName: String,
    val senderAvatarUrl: String,
    val senderGoScrapId: String,
    val messageBody: String,
    val messageType: String,
    val createdAtIso: String,
    val createdMillis: Long,
    val isGroup: Boolean,
    val conversationUnreadCount: Int?,
    val totalUnreadMessages: Int?,
    val unreadConversationsCount: Int?,
    val isMuted: Boolean,
)

object ChatNotificationManager {
    const val GROUP_KEY_CHAT = "com.zovial.goscrap.NOTIFICATION_GROUP_CHAT"
    const val SUMMARY_NOTIFICATION_ID = 10001
    const val CONVERSATION_NOTIFICATION_ID = 20000
    private const val ANNOUNCEMENT_ID_BASE = 1000000
    private const val MAX_SEEN_IDS = 300
    private const val MAX_MESSAGES_IN_STYLE = 10

    const val KEY_TEXT_REPLY = "key_text_reply"
    const val EXTRA_CONVERSATION_ID = "conversationId"
    const val EXTRA_CONVERSATION_TITLE = "conversationTitle"
    const val EXTRA_IS_GROUP = "isGroup"
    const val EXTRA_CLIENT_MSG_ID = "clientMsgId"
    const val EXTRA_REPLY_TEXT = "replyText"
    const val EXTRA_NOTIFICATION_TYPE = "notificationType"
    const val EXTRA_AGENT_REQUEST_ID = "requestId"
    const val EXTRA_PICKUP_ID = "pickupId"

    const val ACTION_REPLY = "com.zovial.goscrap.action.NOTIF_REPLY"
    const val ACTION_MARK_READ = "com.zovial.goscrap.action.NOTIF_MARK_READ"
    const val ACTION_MUTE = "com.zovial.goscrap.action.NOTIF_MUTE"
    const val ACTION_DISMISS_CONVERSATION = "com.zovial.goscrap.action.NOTIF_DISMISS_CONVERSATION"
    const val ACTION_DISMISS_SUMMARY = "com.zovial.goscrap.action.NOTIF_DISMISS_SUMMARY"
    const val ACTION_RETRY_REPLY = "com.zovial.goscrap.action.NOTIF_RETRY_REPLY"

    private val activeConversationId = AtomicReference<String?>(null)
    private val seenMessageIds: MutableSet<String> = Collections.synchronizedSet(
        object : LinkedHashSet<String>() {
            override fun add(element: String): Boolean {
                val added = super.add(element)
                while (size > MAX_SEEN_IDS) {
                    val it = iterator()
                    if (it.hasNext()) {
                        it.next()
                        it.remove()
                    }
                }
                return added
            }
        },
    )

    fun setActiveConversation(conversationId: String?) {
        activeConversationId.set(conversationId?.takeIf { it.isNotBlank() })
    }

    fun getActiveConversationId(): String? = activeConversationId.get()

    /**
     * Collision-free per-conversation notification tag.
     * Android uniquely identifies notifications by (tag, id), guaranteeing that
     * even two different conversations with the same sender never collide.
     */
    fun tagForConversation(conversationId: String): String = "chat:$conversationId"

    private fun shortcutIdForConversation(conversationId: String): String =
        "chat_$conversationId"

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun isConversationNotificationActive(context: Context, conversationId: String): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        val targetTag = tagForConversation(conversationId)
        return runCatching {
            nm.activeNotifications.any {
                it.tag == targetTag && it.id == CONVERSATION_NOTIFICATION_ID
            }
        }.getOrDefault(false)
    }

    private fun countActiveConversationNotifications(context: Context): Int {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return 0
        return runCatching {
            nm.activeNotifications.count {
                it.tag?.startsWith("chat:") == true && it.id == CONVERSATION_NOTIFICATION_ID
            }
        }.getOrDefault(0)
    }

    suspend fun handleIncomingChatPush(
        context: Context,
        push: IncomingChatPush,
    ) = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? GoScrapApp ?: return@withContext
        val container = app.container
        val session = container.sessionStore.current()
        if (!session.isLoggedIn || !session.notificationsEnabled) return@withContext
        if (push.conversationId.isBlank()) return@withContext

        // Duplicate detection via Room database first (survives process death), then in-memory cache
        if (push.messageId.isNotBlank()) {
            val existing = container.database.messageDao().findByServerId(push.messageId)
            if (existing != null) return@withContext
            if (seenMessageIds.contains(push.messageId)) return@withContext
        }
        if (push.clientMsgId.isNotBlank()) {
            val existingClient = container.database.messageDao().findByClientMsgId(push.clientMsgId)
            if (existingClient != null) return@withContext
        }

        // Retrieve missing conversation metadata from local Room or backend when needed
        var existingConv = container.database.conversationDao().getById(push.conversationId)
        var resolvedTitle = push.conversationTitle.ifBlank { existingConv?.peerName.orEmpty() }
            .ifBlank { push.senderName }
        var resolvedAvatar = push.senderAvatarUrl.ifBlank { existingConv?.peerAvatarUrl.orEmpty() }
        var resolvedIsGroup = push.isGroup
        var resolvedConvType = push.conversationType.ifBlank { existingConv?.type.orEmpty() }.ifBlank { "DIRECT" }

        if (existingConv == null || resolvedTitle.isBlank()) {
            val remoteConv = runCatching { container.api.getConversation(push.conversationId) }.getOrNull()
            if (remoteConv != null) {
                val peer = remoteConv.participants.firstOrNull { it.userId != session.userId }?.user
                resolvedIsGroup = remoteConv.participants.size > 2
                resolvedConvType = remoteConv.type
                resolvedTitle = when {
                    resolvedIsGroup && !remoteConv.title.isNullOrBlank() -> remoteConv.title
                    remoteConv.type == "DIRECT" && peer != null -> peer.fullName
                    !remoteConv.title.isNullOrBlank() && peer != null -> "${remoteConv.title} · ${peer.fullName}"
                    peer != null -> peer.fullName
                    else -> resolvedTitle.ifBlank { "Chat" }
                }
                if (resolvedAvatar.isBlank()) {
                    resolvedAvatar = peer?.avatarUrl.orEmpty()
                }
                val newConv = ConversationEntity(
                    id = remoteConv.id,
                    type = remoteConv.type,
                    peerId = peer?.id ?: push.senderId,
                    peerGoScrapId = peer?.goScrapId ?: push.senderGoScrapId,
                    peerName = resolvedTitle,
                    peerAvatarUrl = resolvedAvatar,
                    peerOnline = peer?.isOnline ?: false,
                    peerLastSeen = peer?.lastSeenAt.orEmpty(),
                    lastMessage = push.messageBody,
                    lastMessageAt = push.createdAtIso,
                    unreadCount = push.conversationUnreadCount ?: remoteConv.unreadCount.coerceAtLeast(1),
                    isPeerTyping = false,
                    isParticipantA = true,
                    isBlocked = remoteConv.isBlocked,
                    isMuted = remoteConv.isMuted || push.isMuted,
                    mutedUntil = remoteConv.mutedUntil,
                )
                container.database.conversationDao().upsert(newConv)
                existingConv = newConv
            }
        }

        // Persist message into Room so history & offline access stay consistent
        val messageKey = push.clientMsgId.ifBlank { push.messageId.ifBlank { "fcm-${push.createdMillis}" } }
        val messageEntity = MessageEntity(
            clientMsgId = messageKey,
            serverId = push.messageId.ifBlank { null },
            conversationId = push.conversationId,
            senderId = push.senderId,
            senderName = push.senderName.ifBlank { resolvedTitle },
            senderAvatarUrl = push.senderAvatarUrl.ifBlank { resolvedAvatar },
            body = push.messageBody,
            attachmentUrl = "",
            localAttachmentUri = null,
            replyToServerId = null,
            replyPreview = null,
            status = "DELIVERED",
            createdIso = push.createdAtIso,
            createdMillis = push.createdMillis,
        )
        container.database.messageDao().upsert(messageEntity)

        if (push.messageId.isNotBlank()) {
            seenMessageIds.add(push.messageId)
        }

        val isMutedLocally = push.isMuted || (existingConv?.isMuted == true && isStillMuted(existingConv.mutedUntil))
        val unreadCount = push.conversationUnreadCount
            ?: ((existingConv?.unreadCount ?: 0) + 1)

        if (existingConv != null) {
            container.database.conversationDao().updatePreviewAndUnread(
                id = push.conversationId,
                unreadCount = if (activeConversationId.get() == push.conversationId) 0 else unreadCount,
                lastMessage = push.messageBody,
                lastMessageAt = push.createdAtIso,
            )
        } else {
            container.database.conversationDao().upsert(
                ConversationEntity(
                    id = push.conversationId,
                    type = resolvedConvType,
                    peerId = push.senderId,
                    peerGoScrapId = push.senderGoScrapId,
                    peerName = resolvedTitle.ifBlank { "Chat" },
                    peerAvatarUrl = resolvedAvatar,
                    peerOnline = false,
                    peerLastSeen = "",
                    lastMessage = push.messageBody,
                    lastMessageAt = push.createdAtIso,
                    unreadCount = if (activeConversationId.get() == push.conversationId) 0 else unreadCount,
                    isPeerTyping = false,
                    isParticipantA = true,
                    isBlocked = false,
                    isMuted = isMutedLocally,
                ),
            )
        }

        // Suppress alert if muted or user is actively viewing this conversation
        if (isMutedLocally) return@withContext
        if (activeConversationId.get() == push.conversationId) return@withContext
        if (!canPostNotifications(context)) return@withContext

        // Alert once when the notification is newly created; silently update existing active notification.
        val alreadyActive = isConversationNotificationActive(context, push.conversationId)
        showConversationNotification(
            context = context,
            conversationId = push.conversationId,
            conversationTitle = resolvedTitle.ifBlank { "Chat" },
            isGroup = resolvedIsGroup,
            unreadCount = unreadCount,
            latestAvatarUrl = resolvedAvatar,
            latestTimestampMillis = push.createdMillis,
            onlyAlertOnce = alreadyActive,
        )

        refreshGroupSummary(
            context = context,
            backendTotalMessages = push.totalUnreadMessages,
            backendUnreadConversations = push.unreadConversationsCount,
        )
    }

    suspend fun showConversationNotification(
        context: Context,
        conversationId: String,
        conversationTitle: String,
        isGroup: Boolean,
        unreadCount: Int,
        latestAvatarUrl: String = "",
        latestTimestampMillis: Long = System.currentTimeMillis(),
        sendingStatusText: String? = null,
        errorText: String? = null,
        retryClientMsgId: String? = null,
        retryBody: String? = null,
        onlyAlertOnce: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        if (!canPostNotifications(context)) return@withContext
        NotificationChannels.ensureAll(context)

        val app = context.applicationContext as? GoScrapApp ?: return@withContext
        val container = app.container
        val session = container.sessionStore.current()
        val myUserId = session.userId
        val myName = session.name.ifBlank { "You" }

        val recent = container.database.messageDao()
            .getRecentForConversation(conversationId, MAX_MESSAGES_IN_STYLE)
            .sortedBy { it.createdMillis }

        val convEntity = container.database.conversationDao().getById(conversationId)
        val title = conversationTitle.ifBlank { convEntity?.peerName.orEmpty() }.ifBlank { "Conversation" }
        val resolvedAvatarUrl = latestAvatarUrl.ifBlank { convEntity?.peerAvatarUrl.orEmpty() }
        val conversationIcon = NotificationAvatarCache.loadIcon(context, resolvedAvatarUrl, title)

        val selfPerson = Person.Builder()
            .setKey(myUserId.ifBlank { "self" })
            .setName(myName)
            .build()

        // Only set conversationTitle for true group conversations (never for 1-to-1 chats).
        val messagingStyle = NotificationCompat.MessagingStyle(selfPerson)
            .setGroupConversation(isGroup)
            .setConversationTitle(if (isGroup) title else null)

        val personCache = mutableMapOf<String, Person>()
        for (msg in recent) {
            val isMe = myUserId.isNotBlank() && msg.senderId == myUserId
            val senderPerson = if (isMe) {
                selfPerson
            } else {
                val key = msg.senderId.ifBlank { msg.senderName.ifBlank { title } }
                personCache.getOrPut(key) {
                    val senderDisplayName = msg.senderName.ifBlank { title }
                    val icon = if (msg.senderAvatarUrl.isNotBlank()) {
                        NotificationAvatarCache.loadIcon(context, msg.senderAvatarUrl, senderDisplayName)
                    } else {
                        conversationIcon
                    }
                    Person.Builder()
                        .setKey(key)
                        .setName(senderDisplayName)
                        .setIcon(icon)
                        .build()
                }
            }
            val rawBody = msg.body.ifBlank {
                if (msg.attachmentUrl.isNotBlank()) "Photo" else "New message"
            }
            val displayText = when (msg.status) {
                "SENDING" -> "$rawBody (Sending...)"
                "FAILED" -> "$rawBody (Not sent)"
                else -> rawBody
            }
            messagingStyle.addMessage(displayText, msg.createdMillis, senderPerson)
        }

        if (!sendingStatusText.isNullOrBlank()) {
            messagingStyle.addMessage(
                "$sendingStatusText (Sending...)",
                System.currentTimeMillis(),
                selfPerson,
            )
        } else if (!errorText.isNullOrBlank()) {
            messagingStyle.addMessage(
                errorText,
                System.currentTimeMillis(),
                selfPerson,
            )
        }

        // Dynamic long-lived conversation shortcut for Android 11+ Conversations section
        val shortcutId = shortcutIdForConversation(conversationId)
        pushConversationShortcut(
            context = context,
            shortcutId = shortcutId,
            conversationId = conversationId,
            title = title,
            icon = conversationIcon,
        )

        val openIntent = buildOpenChatIntent(context, conversationId)
        val contentPi = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissPi = buildReceiverPendingIntent(
            context = context,
            action = ACTION_DISMISS_CONVERSATION,
            immutable = true,
            conversationId = conversationId,
            conversationTitle = title,
            isGroup = isGroup,
        )

        val markReadPi = buildReceiverPendingIntent(
            context = context,
            action = ACTION_MARK_READ,
            immutable = true,
            conversationId = conversationId,
            conversationTitle = title,
            isGroup = isGroup,
        )

        val mutePi = buildReceiverPendingIntent(
            context = context,
            action = ACTION_MUTE,
            immutable = true,
            conversationId = conversationId,
            conversationTitle = title,
            isGroup = isGroup,
        )

        val replyPi = buildReceiverPendingIntent(
            context = context,
            action = ACTION_REPLY,
            immutable = false, // Required by Android 12+ for RemoteInput inline replies
            conversationId = conversationId,
            conversationTitle = title,
            isGroup = isGroup,
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel("Reply to $title")
            .build()

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Reply",
            replyPi,
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(true)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()

        val markReadAction = NotificationCompat.Action.Builder(
            android.R.drawable.checkbox_on_background,
            "Mark as read",
            markReadPi,
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()

        val muteAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_lock_silent_mode,
            "Mute",
            mutePi,
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MUTE)
            .build()

        val channelId = NotificationChannels.channelForChat(isGroup)
        val sortKey = (Long.MAX_VALUE - latestTimestampMillis).toString().padStart(19, '0')
        val unreadSubText = if (unreadCount > 1) "$unreadCount new" else null
        val latestMessagePreview = recent.lastOrNull()?.let { m ->
            m.body.ifBlank { if (m.attachmentUrl.isNotBlank()) "Photo" else "New message" }
        } ?: "New message"

        val publicVersion = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle("GO SCRAP")
            .setContentText(
                if (unreadCount > 1) "$unreadCount new messages" else "New message",
            )
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setLargeIcon(NotificationAvatarCache.loadBitmap(context, resolvedAvatarUrl, title))
            .setContentTitle(title)
            .setContentText(latestMessagePreview)
            .setSubText(unreadSubText)
            .setStyle(messagingStyle)
            .setNumber(unreadCount.coerceAtLeast(0))
            .setWhen(latestTimestampMillis)
            .setShowWhen(true)
            .setGroup(GROUP_KEY_CHAT)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSortKey(sortKey)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setShortcutId(shortcutId)
            .setAutoCancel(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setContentIntent(contentPi)
            .setDeleteIntent(dismissPi)
            .addAction(replyAction)
            .addAction(markReadAction)
            .addAction(muteAction)

        if (!retryClientMsgId.isNullOrBlank() && !retryBody.isNullOrBlank()) {
            val retryPi = buildReceiverPendingIntent(
                context = context,
                action = ACTION_RETRY_REPLY,
                immutable = true,
                conversationId = conversationId,
                conversationTitle = title,
                isGroup = isGroup,
                clientMsgId = retryClientMsgId,
                replyText = retryBody,
            )
            builder.addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_popup_sync,
                    "Retry",
                    retryPi,
                ).build(),
            )
        }

        // Notify using stable (tag, id) pair so updates replace the exact conversation notification.
        NotificationManagerCompat.from(context).notify(
            tagForConversation(conversationId),
            CONVERSATION_NOTIFICATION_ID,
            builder.build(),
        )
    }

    suspend fun refreshGroupSummary(
        context: Context,
        backendTotalMessages: Int? = null,
        backendUnreadConversations: Int? = null,
        useBackendFetchIfMissing: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        if (!canPostNotifications(context)) return@withContext
        NotificationChannels.ensureAll(context)

        val app = context.applicationContext as? GoScrapApp ?: return@withContext
        val container = app.container
        val nm = NotificationManagerCompat.from(context)

        val localUnread = container.database.conversationDao()
            .getUnreadConversations()
            .filterNot { it.isMuted && isStillMuted(it.mutedUntil) }

        var totalMessages = backendTotalMessages
        var unreadConvCount = backendUnreadConversations
        var summaryLines: List<String> = emptyList()
        var latestPreview = ""
        var latestMillis = System.currentTimeMillis()

        val needsBackendFetch = useBackendFetchIfMissing ||
            totalMessages == null ||
            unreadConvCount == null ||
            (unreadConvCount > localUnread.size)

        if (needsBackendFetch) {
            val remote = runCatching { container.api.getUnreadSummary() }.getOrNull()
            if (remote != null) {
                totalMessages = remote.totalUnreadMessages
                unreadConvCount = remote.unreadConversationsCount
                summaryLines = remote.conversations.take(7).map { conv ->
                    val prefix = if (conv.unreadCount > 1) "(${conv.unreadCount}) " else ""
                    val preview = conv.lastMessageBody.ifBlank { "New message" }
                    "${conv.title}: $prefix$preview"
                }
                latestPreview = remote.conversations.firstOrNull()?.let { c ->
                    "${c.title}: ${c.lastMessageBody}"
                }.orEmpty()
                remote.conversations.firstOrNull()?.lastMessageAt?.let { iso ->
                    val parsed = PbHelpers.parseTimestampMillis(iso)
                    if (parsed > 0L) latestMillis = parsed
                }
            }
        }

        val finalTotalMessages = totalMessages ?: localUnread.sumOf { it.unreadCount }
        val finalUnreadConvCount = unreadConvCount ?: localUnread.size
        val activeTrayConversations = countActiveConversationNotifications(context)

        if ((finalTotalMessages <= 0 || finalUnreadConvCount <= 0) && activeTrayConversations == 0) {
            nm.cancel(SUMMARY_NOTIFICATION_ID)
            return@withContext
        }

        if (summaryLines.isEmpty() && localUnread.isNotEmpty()) {
            summaryLines = localUnread.take(7).map { conv ->
                val prefix = if (conv.unreadCount > 1) "(${conv.unreadCount}) " else ""
                "${conv.peerName}: $prefix${conv.lastMessage}"
            }
            latestPreview = localUnread.firstOrNull()?.let { "${it.peerName}: ${it.lastMessage}" }.orEmpty()
        }

        if (finalTotalMessages <= 0 || finalUnreadConvCount <= 0) {
            // Only keep the summary hidden when zero unread conversations remain.
            nm.cancel(SUMMARY_NOTIFICATION_ID)
            return@withContext
        }

        val summaryText = formatUnreadSummary(finalTotalMessages, finalUnreadConvCount)
        val inboxStyle = NotificationCompat.InboxStyle()
            .setBigContentTitle("GO SCRAP")
            .setSummaryText(summaryText)
        for (line in summaryLines) {
            inboxStyle.addLine(line)
        }

        val openInboxIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("goscrap://chat")
            putExtra(EXTRA_NOTIFICATION_TYPE, "CHAT_INBOX")
        }
        val contentPi = PendingIntent.getActivity(
            context,
            SUMMARY_NOTIFICATION_ID,
            openInboxIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val dismissPi = buildReceiverPendingIntent(
            context = context,
            action = ACTION_DISMISS_SUMMARY,
            immutable = true,
            conversationId = "__summary__",
            conversationTitle = "",
            isGroup = false,
        )

        val publicSummary = NotificationCompat.Builder(context, NotificationChannels.DIRECT_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle("GO SCRAP")
            .setContentText(summaryText)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val summaryNotif = NotificationCompat.Builder(context, NotificationChannels.DIRECT_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle("GO SCRAP")
            .setContentText(if (latestPreview.isNotBlank()) latestPreview else summaryText)
            .setSubText(summaryText)
            .setStyle(inboxStyle)
            .setNumber(finalTotalMessages)
            .setWhen(latestMillis)
            .setShowWhen(true)
            .setGroup(GROUP_KEY_CHAT)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicSummary)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
            .setDeleteIntent(dismissPi)
            .build()

        nm.notify(SUMMARY_NOTIFICATION_ID, summaryNotif)
    }

    suspend fun cancelConversationNotification(
        context: Context,
        conversationId: String,
        backendTotalMessages: Int? = null,
        backendUnreadConversations: Int? = null,
    ) {
        NotificationManagerCompat.from(context).cancel(
            tagForConversation(conversationId),
            CONVERSATION_NOTIFICATION_ID,
        )
        refreshGroupSummary(
            context = context,
            backendTotalMessages = backendTotalMessages,
            backendUnreadConversations = backendUnreadConversations,
        )
    }

    suspend fun onConversationDismissedFromTray(context: Context) {
        if (countActiveConversationNotifications(context) == 0) {
            NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFICATION_ID)
        } else {
            refreshGroupSummary(context = context, useBackendFetchIfMissing = false)
        }
    }

    fun showAnnouncementNotification(
        context: Context,
        title: String,
        body: String,
        notificationIdKey: String? = null,
        notificationType: String? = null,
        requestId: String? = null,
        pickupId: String? = null,
    ) {
        if (!canPostNotifications(context)) return
        NotificationChannels.ensureAll(context)

        val stableKey = notificationIdKey ?: requestId ?: pickupId ?: "$notificationType:$title:$body"
        val notifId = ANNOUNCEMENT_ID_BASE + (abs(stableKey.hashCode()) % 500000)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("goscrap://announcement/${Uri.encode(stableKey)}")
            if (!requestId.isNullOrBlank()) {
                putExtra(EXTRA_AGENT_REQUEST_ID, requestId)
                putExtra("requestId", requestId)
            }
            if (!pickupId.isNullOrBlank()) {
                putExtra(EXTRA_PICKUP_ID, pickupId)
            }
            if (!notificationType.isNullOrBlank()) {
                putExtra(EXTRA_NOTIFICATION_TYPE, notificationType)
                putExtra("type", notificationType)
            }
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(context, NotificationChannels.ANNOUNCEMENTS)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        NotificationManagerCompat.from(context).notify("announcement:$stableKey", notifId, notif)
    }

    suspend fun restoreUnreadNotifications(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? GoScrapApp ?: return@withContext
        val session = app.container.sessionStore.current()
        if (!session.isLoggedIn || !session.notificationsEnabled) return@withContext
        if (!canPostNotifications(context)) return@withContext

        val remote = runCatching { app.container.api.getUnreadSummary() }.getOrNull() ?: return@withContext
        if (remote.totalUnreadMessages <= 0) {
            NotificationManagerCompat.from(context).cancel(SUMMARY_NOTIFICATION_ID)
            return@withContext
        }

        for (conv in remote.conversations) {
            if (conv.isMuted) continue
            val ts = conv.lastMessageAt?.let {
                PbHelpers.parseTimestampMillis(it)
            } ?: System.currentTimeMillis()
            showConversationNotification(
                context = context,
                conversationId = conv.conversationId,
                conversationTitle = conv.title,
                isGroup = conv.isGroup,
                unreadCount = conv.unreadCount,
                latestAvatarUrl = conv.conversationAvatarUrl ?: conv.lastSenderAvatarUrl.orEmpty(),
                latestTimestampMillis = ts,
                onlyAlertOnce = true,
            )
        }
        refreshGroupSummary(
            context = context,
            backendTotalMessages = remote.totalUnreadMessages,
            backendUnreadConversations = remote.unreadConversationsCount,
        )
    }

    fun formatUnreadSummary(totalMessages: Int, unreadChats: Int): String {
        val msgWord = if (totalMessages == 1) "message" else "messages"
        val chatWord = if (unreadChats == 1) "chat" else "chats"
        return "$totalMessages $msgWord from $unreadChats $chatWord"
    }

    private fun isStillMuted(mutedUntilIso: String?): Boolean {
        if (mutedUntilIso.isNullOrBlank()) return true
        val millis = PbHelpers.parseTimestampMillis(mutedUntilIso)
        return millis > System.currentTimeMillis()
    }

    private fun buildOpenChatIntent(context: Context, conversationId: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("goscrap://chat/${Uri.encode(conversationId)}")
            putExtra(EXTRA_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_NOTIFICATION_TYPE, "CHAT_MESSAGE")
        }

    private fun buildReceiverPendingIntent(
        context: Context,
        action: String,
        immutable: Boolean,
        conversationId: String,
        conversationTitle: String,
        isGroup: Boolean,
        clientMsgId: String? = null,
        replyText: String? = null,
    ): PendingIntent {
        val uniqueSuffix = if (!clientMsgId.isNullOrBlank()) "/${Uri.encode(clientMsgId)}" else ""
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            // Distinct URI per (action, conversationId, optional clientMsgId) prevents PendingIntent collisions.
            data = Uri.parse("goscrap://notif-action/${Uri.encode(action)}/${Uri.encode(conversationId)}$uniqueSuffix")
            putExtra(EXTRA_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_CONVERSATION_TITLE, conversationTitle)
            putExtra(EXTRA_IS_GROUP, isGroup)
            if (!clientMsgId.isNullOrBlank()) putExtra(EXTRA_CLIENT_MSG_ID, clientMsgId)
            if (!replyText.isNullOrBlank()) putExtra(EXTRA_REPLY_TEXT, replyText)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (immutable) {
            PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_MUTABLE
        }
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    private fun pushConversationShortcut(
        context: Context,
        shortcutId: String,
        conversationId: String,
        title: String,
        icon: IconCompat,
    ) {
        runCatching {
            val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
                .setShortLabel(title.take(25))
                .setLongLabel(title)
                .setIcon(icon)
                .setLongLived(true)
                .setIntent(
                    buildOpenChatIntent(context, conversationId).apply {
                        action = Intent.ACTION_VIEW
                    },
                )
                .setPerson(
                    Person.Builder()
                        .setKey(conversationId)
                        .setName(title)
                        .setIcon(icon)
                        .build(),
                )
                .setCategories(setOf("androidx.shortcut.category.TEXT_SHARE_TARGET"))
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        }
    }
}
