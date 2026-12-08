package com.zovial.goscrap.data.repository

import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.local.db.NotificationEntity
import com.zovial.goscrap.data.remote.PocketBaseApi
import kotlinx.coroutines.flow.Flow

class NotificationRepository(
    private val api: PocketBaseApi,
    private val db: GoScrapDatabase,
    private val sessionStore: SessionStore,
) {
    fun observeNotifications(): Flow<List<NotificationEntity>> = db.notificationDao().observeAll()

    fun observeUnreadCount(): Flow<Int> = db.notificationDao().observeUnreadCount()

    suspend fun refresh(): Result<Unit> = runCatching {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return@runCatching
        val resp = api.listNotifications(page = 1, perPage = 50)
        val entities = resp.items.map {
            NotificationEntity(
                id = it.id,
                title = it.title,
                body = it.body,
                type = it.type,
                referenceId = it.referenceId,
                isRead = it.isRead,
                createdIso = it.created,
            )
        }
        db.notificationDao().upsertAll(entities)
    }

    suspend fun markRead(id: String) {
        db.notificationDao().markRead(id)
        runCatching { api.markNotificationRead(id) }
    }
}
