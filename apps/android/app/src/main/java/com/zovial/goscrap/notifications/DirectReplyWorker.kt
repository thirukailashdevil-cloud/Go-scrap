package com.zovial.goscrap.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.data.remote.dto.SendMessageRequestDto
import retrofit2.HttpException
import java.io.IOException
import java.time.Instant

class DirectReplyWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val conversationId = inputData.getString(KEY_CONVERSATION_ID).orEmpty()
        val conversationTitle = inputData.getString(KEY_CONVERSATION_TITLE).orEmpty()
        val isGroup = inputData.getBoolean(KEY_IS_GROUP, false)
        val replyText = inputData.getString(KEY_REPLY_TEXT).orEmpty().trim()
        val clientMsgId = inputData.getString(KEY_CLIENT_MSG_ID).orEmpty()

        if (conversationId.isBlank() || replyText.isBlank() || clientMsgId.isBlank()) {
            return Result.failure()
        }

        val app = applicationContext as? GoScrapApp ?: return Result.failure()
        val container = app.container
        val session = container.sessionStore.current()
        if (!session.isLoggedIn) {
            return Result.failure()
        }

        val nowIso = Instant.now().toString()
        val nowMillis = System.currentTimeMillis()
        val messageDao = container.database.messageDao()

        // Ensure local pending message row exists for immediate feedback & idempotency
        val existing = messageDao.findByClientMsgId(clientMsgId)
        if (existing?.serverId != null) {
            // Already delivered cleanly in a prior attempt; preserve notification with sent history.
            ChatNotificationManager.showConversationNotification(
                context = applicationContext,
                conversationId = conversationId,
                conversationTitle = conversationTitle,
                isGroup = isGroup,
                unreadCount = 0,
                onlyAlertOnce = true,
            )
            ChatNotificationManager.refreshGroupSummary(applicationContext, useBackendFetchIfMissing = true)
            return Result.success()
        }

        if (existing == null) {
            messageDao.upsert(
                MessageEntity(
                    clientMsgId = clientMsgId,
                    serverId = null,
                    conversationId = conversationId,
                    senderId = session.userId,
                    senderName = session.name,
                    senderAvatarUrl = session.avatar,
                    body = replyText,
                    attachmentUrl = "",
                    localAttachmentUri = null,
                    replyToServerId = null,
                    replyPreview = null,
                    status = "SENDING",
                    createdIso = nowIso,
                    createdMillis = nowMillis,
                ),
            )
        } else {
            messageDao.updateStatus(clientMsgId, "SENDING")
        }

        return try {
            val sent = container.api.sendTextMessage(
                conversationId = conversationId,
                body = SendMessageRequestDto(
                    body = replyText,
                    clientMsgId = clientMsgId,
                ),
            )

            messageDao.upsert(
                MessageEntity(
                    clientMsgId = sent.clientMsgId ?: clientMsgId,
                    serverId = sent.id,
                    conversationId = sent.conversationId,
                    senderId = sent.senderId,
                    senderName = sent.sender?.fullName ?: session.name,
                    senderAvatarUrl = sent.sender?.avatarUrl ?: session.avatar,
                    body = sent.body,
                    attachmentUrl = sent.attachments.firstOrNull()?.url.orEmpty(),
                    localAttachmentUri = null,
                    replyToServerId = sent.replyToId,
                    replyPreview = sent.replyTo?.body?.take(80),
                    status = "SENT",
                    createdIso = sent.createdAt,
                    createdMillis = com.zovial.goscrap.core.util.PbHelpers.parseTimestampMillis(sent.createdAt),
                ),
            )

            // Mark conversation read after user replies directly from notification
            runCatching { container.api.markConversationRead(conversationId) }
            container.database.conversationDao().markReadLocally(conversationId)
            runCatching { container.chatRepository.refreshConversations() }

            // Preserve the conversation notification and display the sent reply in MessagingStyle history.
            ChatNotificationManager.showConversationNotification(
                context = applicationContext,
                conversationId = conversationId,
                conversationTitle = conversationTitle,
                isGroup = isGroup,
                unreadCount = 0,
                latestTimestampMillis = com.zovial.goscrap.core.util.PbHelpers.parseTimestampMillis(sent.createdAt),
                onlyAlertOnce = true,
            )
            ChatNotificationManager.refreshGroupSummary(
                context = applicationContext,
                useBackendFetchIfMissing = true,
            )
            Result.success()
        } catch (err: Throwable) {
            val retryable = err is IOException || (err is HttpException && err.code() >= 500)
            if (retryable && runAttemptCount < MAX_RETRIES) {
                Result.retry()
            } else {
                messageDao.updateStatus(clientMsgId, "FAILED")
                ChatNotificationManager.showConversationNotification(
                    context = applicationContext,
                    conversationId = conversationId,
                    conversationTitle = conversationTitle,
                    isGroup = isGroup,
                    unreadCount = 1,
                    errorText = "Failed to send reply. Tap Retry or open chat.",
                    retryClientMsgId = clientMsgId,
                    retryBody = replyText,
                    onlyAlertOnce = true,
                )
                Result.failure()
            }
        }
    }

    companion object {
        const val KEY_CONVERSATION_ID = "conversationId"
        const val KEY_CONVERSATION_TITLE = "conversationTitle"
        const val KEY_IS_GROUP = "isGroup"
        const val KEY_REPLY_TEXT = "replyText"
        const val KEY_CLIENT_MSG_ID = "clientMsgId"
        private const val MAX_RETRIES = 3
    }
}
