package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.SocketIoChatClient
import com.zovial.goscrap.data.remote.dto.ChatConversationDto
import com.zovial.goscrap.data.remote.dto.ChatMessageDto
import com.zovial.goscrap.data.remote.dto.CreateConversationRequestDto
import com.zovial.goscrap.data.remote.dto.SendMessageRequestDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID

class ChatRepository(
    private val context: Context,
    private val api: GoScrapApi,
    private val db: GoScrapDatabase,
    private val sessionStore: SessionStore,
    private val socketClient: SocketIoChatClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val isSocketConnected: StateFlow<Boolean> = socketClient.isConnected

    init {
        scope.launch {
            socketClient.incomingMessages.collect { msg ->
                upsertMessageFromServer(msg)
                refreshConversations()
            }
        }
        scope.launch {
            socketClient.readEvents.collect {
                refreshConversations()
            }
        }
    }

    fun observeConversations(): Flow<List<ConversationEntity>> = db.conversationDao().observeAll()

    fun observeConversation(id: String): Flow<ConversationEntity?> = db.conversationDao().observeById(id)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeConversation(conversationId)

    fun observeTotalUnread(): Flow<Int> = db.conversationDao().observeTotalUnread().map { it ?: 0 }

    fun startRealtime() {
        val token = sessionStore.fastToken()
        if (token.isNotBlank()) {
            socketClient.connect(token)
        }
    }

    fun stopRealtime() {
        socketClient.disconnect()
    }

    suspend fun refreshConversations(): Result<List<ChatConversationDto>> = runCatching {
        val myId = sessionStore.current().userId
        val list = api.listConversations()
        val entities = list.map { conv -> conv.toEntity(myId) }
        db.conversationDao().upsertAll(entities)
        list
    }

    suspend fun openSupportOrPickupConversation(
        pickupId: String? = null,
        recipientUserId: String? = null,
    ): Result<String> = runCatching {
        val conv = api.createOrGetConversation(
            CreateConversationRequestDto(
                pickupId = pickupId,
                recipientUserId = recipientUserId,
                type = if (pickupId != null) "PICKUP_CHAT" else "SUPPORT_CHAT",
            ),
        )
        val myId = sessionStore.current().userId
        db.conversationDao().upsert(conv.toEntity(myId))
        socketClient.joinConversation(conv.id)
        conv.id
    }

    suspend fun loadMessages(conversationId: String): Result<Unit> = runCatching {
        socketClient.joinConversation(conversationId)
        val messages = api.listMessages(conversationId, limit = 100)
        val entities = messages.map { it.toEntity() }
        db.messageDao().upsertAll(entities)
        runCatching {
            api.markConversationRead(conversationId)
            socketClient.markRead(conversationId)
        }
    }

    suspend fun sendMessage(
        conversationId: String,
        body: String,
        attachmentUri: Uri? = null,
    ): Result<Unit> = runCatching {
        val myId = sessionStore.current().userId
        val clientMsgId = UUID.randomUUID().toString()
        val nowIso = java.time.Instant.now().toString()
        val pending = MessageEntity(
            clientMsgId = clientMsgId,
            serverId = null,
            conversationId = conversationId,
            senderId = myId,
            body = body.ifBlank { if (attachmentUri != null) "[Attachment]" else "" },
            attachmentUrl = "",
            localAttachmentUri = attachmentUri?.toString(),
            replyToServerId = null,
            replyPreview = null,
            status = "SENDING",
            createdIso = nowIso,
            createdMillis = System.currentTimeMillis(),
        )
        db.messageDao().upsert(pending)

        val sent = runCatching {
            if (attachmentUri != null) {
                val part = PbHelpers.uriToMultipart(context, attachmentUri, "file", "chat_attachment.jpg")
                    ?: error("Failed to read attachment")
                api.sendAttachmentMessage(
                    conversationId = conversationId,
                    body = pending.body.toRequestBody("text/plain".toMediaType()),
                    clientMsgId = clientMsgId.toRequestBody("text/plain".toMediaType()),
                    file = part,
                )
            } else {
                api.sendTextMessage(
                    conversationId = conversationId,
                    body = SendMessageRequestDto(body = pending.body, clientMsgId = clientMsgId),
                )
            }
        }

        sent.onSuccess { serverMsg ->
            upsertMessageFromServer(serverMsg)
            refreshConversations()
        }.onFailure { err ->
            db.messageDao().updateStatus(clientMsgId, "FAILED")
            throw err
        }
    }

    suspend fun retryMessage(message: MessageEntity) {
        val uri = message.localAttachmentUri?.let { Uri.parse(it) }
        sendMessage(message.conversationId, message.body, uri)
    }

    suspend fun markConversationRead(conversationId: String) {
        runCatching {
            api.markConversationRead(conversationId)
            socketClient.markRead(conversationId)
            refreshConversations()
        }
    }

    suspend fun syncPendingMessages() {
        val unsent = db.messageDao().getUnsentMessages()
        for (msg in unsent) {
            runCatching {
                val sent = api.sendTextMessage(
                    conversationId = msg.conversationId,
                    body = SendMessageRequestDto(body = msg.body, clientMsgId = msg.clientMsgId),
                )
                upsertMessageFromServer(sent)
            }
        }
    }

    private suspend fun upsertMessageFromServer(msg: ChatMessageDto) {
        db.messageDao().upsert(msg.toEntity())
    }

    private fun ChatConversationDto.toEntity(myId: String): ConversationEntity {
        val peer = participants.firstOrNull { it.userId != myId }?.user
        val displayName = when {
            !title.isNullOrBlank() && peer != null -> "$title · ${peer.fullName}"
            peer != null -> peer.fullName
            else -> title ?: "GoScrap Support"
        }
        return ConversationEntity(
            id = id,
            peerId = peer?.id.orEmpty(),
            peerName = displayName,
            peerAvatarUrl = peer?.avatarUrl.orEmpty(),
            peerOnline = peer?.isOnline ?: false,
            peerLastSeen = peer?.lastSeenAt.orEmpty(),
            lastMessage = lastMessage?.body ?: "Tap to start chatting",
            lastMessageAt = lastMessageAt ?: lastMessage?.createdAt.orEmpty(),
            unreadCount = unreadCount,
            isPeerTyping = false,
            isParticipantA = true,
            isBlocked = false,
        )
    }

    private fun ChatMessageDto.toEntity(): MessageEntity {
        val key = clientMsgId ?: id
        return MessageEntity(
            clientMsgId = key,
            serverId = id,
            conversationId = conversationId,
            senderId = senderId,
            body = body,
            attachmentUrl = attachments.firstOrNull()?.url.orEmpty(),
            localAttachmentUri = null,
            replyToServerId = null,
            replyPreview = null,
            status = if (reads.size > 1) "READ" else "SENT",
            createdIso = createdAt,
            createdMillis = PbHelpers.parseTimestampMillis(createdAt),
        )
    }
}
