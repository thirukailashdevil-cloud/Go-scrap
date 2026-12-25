package com.zovial.goscrap.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM cached_users ORDER BY name ASC")
    fun observeAll(): Flow<List<CachedUserEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(users: List<CachedUserEntity>)

    @Query("DELETE FROM cached_users")
    suspend fun clear()
}

@Dao
interface PickupDao {
    @Query("SELECT * FROM pickups WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeForUser(userId: String): Flow<List<PickupEntity>>

    @Query("SELECT * FROM pickups WHERE syncPending = 1")
    suspend fun getPendingSync(): List<PickupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pickup: PickupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(pickups: List<PickupEntity>)

    @Query("DELETE FROM pickups WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM pickups")
    suspend fun clear()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY isPinned DESC, lastMessageAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE unreadCount > 0 ORDER BY lastMessageAt DESC")
    suspend fun getUnreadConversations(): List<ConversationEntity>

    @Query("SELECT SUM(unreadCount) FROM conversations")
    fun observeTotalUnread(): Flow<Int?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(conversations: List<ConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Query("UPDATE conversations SET isPeerTyping = :isTyping WHERE id = :id")
    suspend fun updateTyping(id: String, isTyping: Boolean)

    @Query("UPDATE conversations SET peerOnline = :isOnline, peerLastSeen = :lastSeen WHERE peerId = :peerId")
    suspend fun updatePeerPresence(peerId: String, isOnline: Boolean, lastSeen: String)

    @Query("UPDATE conversations SET isBlocked = :isBlocked WHERE id = :id")
    suspend fun updateBlocked(id: String, isBlocked: Boolean)

    @Query("UPDATE conversations SET isMuted = :isMuted, mutedUntil = :mutedUntil WHERE id = :id")
    suspend fun updateMute(id: String, isMuted: Boolean, mutedUntil: String?)

    @Query("UPDATE conversations SET isPinned = :isPinned WHERE id = :id")
    suspend fun updatePin(id: String, isPinned: Boolean)

    @Query("UPDATE conversations SET isArchived = :isArchived WHERE id = :id")
    suspend fun updateArchive(id: String, isArchived: Boolean)

    @Query("UPDATE conversations SET isFavourite = :isFavourite WHERE id = :id")
    suspend fun updateFavourite(id: String, isFavourite: Boolean)

    @Query(
        """
        UPDATE conversations
        SET mediaVisibility = :mediaVisibility,
            wallpaperKey = :wallpaperKey,
            messageTone = :messageTone,
            messageVibrate = :messageVibrate,
            callTone = :callTone,
            callVibrate = :callVibrate
        WHERE id = :id
        """,
    )
    suspend fun updatePreferences(
        id: String,
        mediaVisibility: String,
        wallpaperKey: String,
        messageTone: String?,
        messageVibrate: Boolean,
        callTone: String?,
        callVibrate: Boolean,
    )

    @Query("UPDATE conversations SET unreadCount = 0 WHERE id = :id")
    suspend fun markReadLocally(id: String)

    @Query("UPDATE conversations SET unreadCount = :unreadCount, lastMessage = :lastMessage, lastMessageAt = :lastMessageAt WHERE id = :id")
    suspend fun updatePreviewAndUnread(id: String, unreadCount: Int, lastMessage: String, lastMessageAt: String)

    @Query("DELETE FROM conversations")
    suspend fun clear()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdMillis ASC")
    fun observeConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE status IN ('PENDING', 'FAILED') ORDER BY createdMillis ASC")
    suspend fun getUnsentMessages(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdMillis DESC LIMIT :limit")
    suspend fun getRecentForConversation(conversationId: String, limit: Int = 8): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE serverId = :serverId LIMIT 1")
    suspend fun findByServerId(serverId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE clientMsgId = :clientMsgId LIMIT 1")
    suspend fun findByClientMsgId(clientMsgId: String): MessageEntity?

    @Query("DELETE FROM messages WHERE clientMsgId = :clientMsgId")
    suspend fun deleteByClientMsgId(clientMsgId: String)

    @Query("SELECT MIN(createdIso) FROM messages WHERE conversationId = :conversationId AND serverId IS NOT NULL")
    suspend fun getOldestServerCreatedIso(conversationId: String): String?

    @Query("UPDATE messages SET status = 'DELIVERED' WHERE conversationId = :conversationId AND senderId = :myUserId AND status = 'SENT'")
    suspend fun markSentAsDelivered(conversationId: String, myUserId: String)

    @Query("UPDATE messages SET status = 'READ' WHERE conversationId = :conversationId AND senderId = :myUserId AND status IN ('SENT', 'DELIVERED')")
    suspend fun markSentAsRead(conversationId: String, myUserId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(messages: List<MessageEntity>)

    @Query("UPDATE messages SET status = :status WHERE clientMsgId = :clientMsgId")
    suspend fun updateStatus(clientMsgId: String, status: String)

    @Query("UPDATE messages SET body = :body, editedAt = :editedAt WHERE serverId = :serverId")
    suspend fun updateEdited(serverId: String, body: String, editedAt: String)

    @Query("UPDATE messages SET body = '', isDeleted = 1 WHERE serverId = :serverId")
    suspend fun markDeleted(serverId: String)

    @Query("UPDATE messages SET reactionsJson = :reactionsJson WHERE serverId = :serverId")
    suspend fun updateReactions(serverId: String, reactionsJson: String)

    @Query("UPDATE messages SET isStarred = :isStarred WHERE serverId = :serverId")
    suspend fun updateStarred(serverId: String, isStarred: Boolean)

    @Query("DELETE FROM messages")
    suspend fun clear()
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY createdIso DESC")
    fun observeAll(): Flow<List<NotificationEntity>>

    @Query("SELECT COUNT(*) FROM notifications WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<NotificationEntity>)

    @Query("UPDATE notifications SET isRead = 1 WHERE id = :id")
    suspend fun markRead(id: String)

    @Query("DELETE FROM notifications")
    suspend fun clear()
}
