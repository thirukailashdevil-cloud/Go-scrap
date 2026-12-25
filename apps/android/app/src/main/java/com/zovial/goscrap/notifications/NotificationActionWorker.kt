package com.zovial.goscrap.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.data.remote.dto.MuteConversationRequestDto
import retrofit2.HttpException
import java.io.IOException

class NotificationActionWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val op = inputData.getString(KEY_OPERATION).orEmpty()
        val conversationId = inputData.getString(KEY_CONVERSATION_ID).orEmpty()
        if (op.isBlank() || conversationId.isBlank()) return Result.failure()

        val app = applicationContext as? GoScrapApp ?: return Result.failure()
        val container = app.container
        if (!container.sessionStore.current().isLoggedIn) return Result.failure()

        return try {
            when (op) {
                OP_MARK_READ -> {
                    container.api.markConversationRead(conversationId)
                    container.database.conversationDao().markReadLocally(conversationId)
                    runCatching { container.chatRepository.refreshConversations() }
                    ChatNotificationManager.refreshGroupSummary(
                        context = applicationContext,
                        useBackendFetchIfMissing = true,
                    )
                }

                OP_MUTE -> {
                    container.api.updateConversationMute(
                        conversationId,
                        MuteConversationRequestDto(isMuted = true, mutedUntil = null),
                    )
                    container.database.conversationDao().updateMute(conversationId, true, null)
                    ChatNotificationManager.refreshGroupSummary(
                        context = applicationContext,
                        useBackendFetchIfMissing = true,
                    )
                }

                OP_DISMISS -> {
                    // Dismissal never changes read receipts.
                    container.api.recordNotificationDismissed(conversationId)
                }
            }
            Result.success()
        } catch (err: Throwable) {
            val retryable = err is IOException || (err is HttpException && err.code() >= 500)
            if (retryable && runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_OPERATION = "operation"
        const val KEY_CONVERSATION_ID = "conversationId"
        const val OP_MARK_READ = "mark_read"
        const val OP_MUTE = "mute"
        const val OP_DISMISS = "dismiss"
    }
}
