package com.zovial.goscrap.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.zovial.goscrap.GoScrapApp

class MessageSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as GoScrapApp).container
        return runCatching {
            container.chatRepository.syncPendingMessages()
            Result.success()
        }.getOrElse {
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }
}

class PickupSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as GoScrapApp).container
        return runCatching {
            container.pickupRepository.syncPendingPickups()
            Result.success()
        }.getOrElse {
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }
}
