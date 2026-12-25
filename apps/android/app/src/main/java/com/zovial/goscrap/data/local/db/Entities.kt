package com.zovial.goscrap.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cached_users")
data class CachedUserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatarUrl: String,
    val city: String,
    val isOnline: Boolean,
    val lastSeen: String,
    val updatedAt: Long,
)

@Entity(tableName = "pickups")
data class PickupEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val materialsCsv: String,
    val address: String,
    val city: String,
    val phone: String,
    val preferredDate: String,
    val timeWindow: String,
    val notes: String,
    val photoUrl: String,
    val status: String,
    val syncPending: Boolean,
    val createdAt: String,
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val type: String = "PICKUP_CHAT",
    val peerId: String,
    val peerGoScrapId: String = "",
    val peerName: String,
    val peerAvatarUrl: String,
    val peerOnline: Boolean,
    val peerLastSeen: String,
    val lastMessage: String,
    val lastMessageAt: String,
    val unreadCount: Int,
    val isPeerTyping: Boolean,
    val isParticipantA: Boolean,
    val isBlocked: Boolean,
    val isMuted: Boolean = false,
    val mutedUntil: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isFavourite: Boolean = false,
    val mediaVisibility: String = "DEFAULT",
    val wallpaperKey: String = "DEFAULT",
    val messageTone: String? = null,
    val messageVibrate: Boolean = true,
    val callTone: String? = null,
    val callVibrate: Boolean = true,
)

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["conversationId", "createdMillis"]),
        Index(value = ["clientMsgId"], unique = true),
    ],
)
data class MessageEntity(
    @PrimaryKey val clientMsgId: String,
    val serverId: String?,
    val conversationId: String,
    val senderId: String,
    val senderName: String = "",
    val senderAvatarUrl: String = "",
    val body: String,
    val attachmentUrl: String,
    val attachmentMimeType: String = "",
    val attachmentFileName: String = "",
    val attachmentSizeBytes: Int = 0,
    val localAttachmentUri: String?,
    val replyToServerId: String?,
    val replyPreview: String?,
    val status: String, // PENDING, SENDING, SENT, DELIVERED, READ, FAILED
    val createdIso: String,
    val createdMillis: Long,
    val editedAt: String? = null,
    val isDeleted: Boolean = false,
    val isStarred: Boolean = false,
    val reactionsJson: String = "[]",
    val messageType: String = "TEXT",
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val body: String,
    val type: String,
    val referenceId: String,
    val isRead: Boolean,
    val createdIso: String,
)
