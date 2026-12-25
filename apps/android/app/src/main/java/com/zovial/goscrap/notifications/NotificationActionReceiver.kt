package com.zovial.goscrap.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.zovial.goscrap.GoScrapApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val conversationId = intent.getStringExtra(ChatNotificationManager.EXTRA_CONVERSATION_ID).orEmpty()
        val conversationTitle = intent.getStringExtra(ChatNotificationManager.EXTRA_CONVERSATION_TITLE).orEmpty()
        val isGroup = intent.getBooleanExtra(ChatNotificationManager.EXTRA_IS_GROUP, false)

        when (action) {
            ChatNotificationManager.ACTION_REPLY -> {
                val replyText = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(ChatNotificationManager.KEY_TEXT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (conversationId.isBlank() || replyText.isBlank()) return

                val clientMsgId = UUID.randomUUID().toString()
                enqueueReply(
                    context = context,
                    conversationId = conversationId,
                    conversationTitle = conversationTitle,
                    isGroup = isGroup,
                    replyText = replyText,
                    clientMsgId = clientMsgId,
                )
            }

            ChatNotificationManager.ACTION_RETRY_REPLY -> {
                val replyText = intent.getStringExtra(ChatNotificationManager.EXTRA_REPLY_TEXT).orEmpty()
                val clientMsgId = intent.getStringExtra(ChatNotificationManager.EXTRA_CLIENT_MSG_ID)
                    ?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                if (conversationId.isBlank() || replyText.isBlank()) return

                enqueueReply(
                    context = context,
                    conversationId = conversationId,
                    conversationTitle = conversationTitle,
                    isGroup = isGroup,
                    replyText = replyText,
                    clientMsgId = clientMsgId,
                )
            }

            ChatNotificationManager.ACTION_MARK_READ -> {
                if (conversationId.isBlank()) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val app = context.applicationContext as? GoScrapApp
                        app?.container?.database?.conversationDao()?.markReadLocally(conversationId)
                        ChatNotificationManager.cancelConversationNotification(context, conversationId)
                        enqueueActionWorker(context, NotificationActionWorker.OP_MARK_READ, conversationId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ChatNotificationManager.ACTION_MUTE -> {
                if (conversationId.isBlank()) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val app = context.applicationContext as? GoScrapApp
                        app?.container?.database?.conversationDao()?.updateMute(conversationId, true, null)
                        ChatNotificationManager.cancelConversationNotification(context, conversationId)
                        enqueueActionWorker(context, NotificationActionWorker.OP_MUTE, conversationId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ChatNotificationManager.ACTION_DISMISS_CONVERSATION -> {
                if (conversationId.isBlank()) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        // Never mark as read on dismiss; only remove orphaned summary and record dismissal metadata.
                        ChatNotificationManager.onConversationDismissedFromTray(context)
                        enqueueActionWorker(context, NotificationActionWorker.OP_DISMISS, conversationId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ChatNotificationManager.ACTION_DISMISS_SUMMARY -> {
                NotificationManagerCompat.from(context).cancel(ChatNotificationManager.SUMMARY_NOTIFICATION_ID)
            }
        }
    }

    private fun enqueueReply(
        context: Context,
        conversationId: String,
        conversationTitle: String,
        isGroup: Boolean,
        replyText: String,
        clientMsgId: String,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Immediately update the notification to show sending state
                ChatNotificationManager.showConversationNotification(
                    context = context,
                    conversationId = conversationId,
                    conversationTitle = conversationTitle,
                    isGroup = isGroup,
                    unreadCount = 0,
                    sendingStatusText = replyText,
                    onlyAlertOnce = true,
                )

                val request = OneTimeWorkRequestBuilder<DirectReplyWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build(),
                    )
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                    .setInputData(
                        workDataOf(
                            DirectReplyWorker.KEY_CONVERSATION_ID to conversationId,
                            DirectReplyWorker.KEY_CONVERSATION_TITLE to conversationTitle,
                            DirectReplyWorker.KEY_IS_GROUP to isGroup,
                            DirectReplyWorker.KEY_REPLY_TEXT to replyText,
                            DirectReplyWorker.KEY_CLIENT_MSG_ID to clientMsgId,
                        ),
                    )
                    .build()

                WorkManager.getInstance(context).enqueueUniqueWork(
                    "direct_reply_$clientMsgId",
                    ExistingWorkPolicy.KEEP,
                    request,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun enqueueActionWorker(
        context: Context,
        operation: String,
        conversationId: String,
    ) {
        val request = OneTimeWorkRequestBuilder<NotificationActionWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .setInputData(
                workDataOf(
                    NotificationActionWorker.KEY_OPERATION to operation,
                    NotificationActionWorker.KEY_CONVERSATION_ID to conversationId,
                ),
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "notif_action_${operation}_$conversationId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
