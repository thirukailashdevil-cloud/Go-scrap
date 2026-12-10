package com.zovial.goscrap.data.repository

import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.local.db.NotificationEntity
import com.zovial.goscrap.data.remote.GoScrapApi
import kotlinx.coroutines.flow.Flow

class NotificationRepository(
    private val api: GoScrapApi,
    private val db: GoScrapDatabase,
    private val sessionStore: SessionStore,
) {
    fun observeAll(): Flow<List<NotificationEntity>> = db.notificationDao().observeAll()
    fun observeUnreadCount(): Flow<Int> = db.notificationDao().observeUnreadCount()

    suspend fun refresh(): Result<Unit> = runCatching {
        if (!sessionStore.current().isLoggedIn) return@runCatching
        val items = api.listNotifications()
        val entities = items.map { n ->
            NotificationEntity(
                id = n.id,
                title = n.title,
                body = n.body,
                type = n.type,
                referenceId = n.id,
                isRead = n.isRead,
                createdIso = n.createdAt,
            )
        }
        db.notificationDao().upsertAll(entities)
    }

    suspend fun markRead(id: String) {
        db.notificationDao().markRead(id)
        runCatching { api.markNotificationRead(id) }
    }

    suspend fun markAllRead() {
        runCatching {
            api.markAllNotificationsRead()
            refresh()
        }
    }
}
