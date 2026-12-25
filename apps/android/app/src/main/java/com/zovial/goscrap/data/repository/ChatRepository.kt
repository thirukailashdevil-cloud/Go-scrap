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
import com.zovial.goscrap.data.remote.dto.ArchiveConversationRequestDto
import com.zovial.goscrap.data.remote.dto.CallIceConfigResponseDto
import com.zovial.goscrap.data.remote.dto.ChatConversationDto
import com.zovial.goscrap.data.remote.dto.ChatMessageDto
import com.zovial.goscrap.data.remote.dto.ChatReactionDto
import com.zovial.goscrap.data.remote.dto.ConversationMediaResponseDto
import com.zovial.goscrap.data.remote.dto.ConversationStorageResponseDto
import com.zovial.goscrap.data.remote.dto.CreateConversationRequestDto
import com.zovial.goscrap.data.remote.dto.CreateCustomFilterRequestDto
import com.zovial.goscrap.data.remote.dto.CreateDirectConversationRequestDto
import com.zovial.goscrap.data.remote.dto.CustomFilterDto
import com.zovial.goscrap.data.remote.dto.EditMessageRequestDto
import com.zovial.goscrap.data.remote.dto.FavouriteConversationRequestDto
import com.zovial.goscrap.data.remote.dto.ForwardMessageRequestDto
import com.zovial.goscrap.data.remote.dto.LinkPreviewDto
import com.zovial.goscrap.data.remote.dto.MuteConversationRequestDto
import com.zovial.goscrap.data.remote.dto.PinConversationRequestDto
import com.zovial.goscrap.data.remote.dto.SendMessageRequestDto
import com.zovial.goscrap.data.remote.dto.StickerPacksResponseDto
import com.zovial.goscrap.data.remote.dto.ToggleReactionRequestDto
import com.zovial.goscrap.data.remote.dto.UpdateConversationPreferencesRequestDto
import com.zovial.goscrap.notifications.ChatNotificationManager
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
    private val typingTimeoutJobs = mutableMapOf<String, Job>()

    val isSocketConnected: StateFlow<Boolean> = socketClient.isConnected
    val realtimeSocket: SocketIoChatClient
        get() = socketClient

    init {
        scope.launch {
            socketClient.incomingMessages.collect { msg ->
                upsertMessageFromServer(msg)
                val myId = sessionStore.current().userId
                if (msg.senderId != myId && myId.isNotBlank()) {
                    socketClient.markDelivered(msg.conversationId)
                }
                refreshConversations()
            }
        }
        scope.launch {
            socketClient.conversationUpdates.collect { conv ->
                val myId = sessionStore.current().userId
                if (myId.isNotBlank()) {
                    db.conversationDao().upsert(conv.toEntity(myId))
                    socketClient.joinConversation(conv.id)
                }
            }
        }
        scope.launch {
            socketClient.deliveredEvents.collect { evt ->
                val myId = sessionStore.current().userId
                if (myId.isNotBlank() && evt.userId != myId) {
                    db.messageDao().markSentAsDelivered(evt.conversationId, myId)
                }
            }
        }
        scope.launch {
            socketClient.readEvents.collect { evt ->
                val myId = sessionStore.current().userId
                if (myId.isNotBlank() && evt.userId != myId) {
                    db.messageDao().markSentAsRead(evt.conversationId, myId)
                }
                refreshConversations()
            }
        }
        scope.launch {
            socketClient.conversationReadEvents.collect { evt ->
                db.conversationDao().markReadLocally(evt.conversationId)
                ChatNotificationManager.cancelConversationNotification(
                    context = context,
                    conversationId = evt.conversationId,
                    backendTotalMessages = evt.totalUnreadMessages,
                    backendUnreadConversations = evt.unreadConversationsCount,
                )
                refreshConversations()
            }
        }
        scope.launch {
            socketClient.muteEvents.collect { evt ->
                db.conversationDao().updateMute(evt.conversationId, evt.isMuted, evt.mutedUntil)
                if (evt.isMuted) {
                    ChatNotificationManager.cancelConversationNotification(context, evt.conversationId)
                } else {
                    ChatNotificationManager.refreshGroupSummary(context, useBackendFetchIfMissing = true)
                }
            }
        }
        scope.launch {
            socketClient.pinEvents.collect { evt ->
                db.conversationDao().updatePin(evt.conversationId, evt.isPinned)
            }
        }
        scope.launch {
            socketClient.archiveEvents.collect { evt ->
                db.conversationDao().updateArchive(evt.conversationId, evt.isArchived)
            }
        }
        scope.launch {
            socketClient.messageUpdatedEvents.collect { msg ->
                db.messageDao().updateEdited(msg.id, msg.body, msg.editedAt ?: java.time.Instant.now().toString())
            }
        }
        scope.launch {
            socketClient.messageDeletedEvents.collect { evt ->
                db.messageDao().markDeleted(evt.messageId)
            }
        }
        scope.launch {
            socketClient.messageReactionEvents.collect { evt ->
                db.messageDao().updateReactions(evt.messageId, evt.reactionsJson)
            }
        }
        scope.launch {
            socketClient.typingEvents.collect { evt ->
                val myId = sessionStore.current().userId
                if (evt.userId == myId) return@collect
                db.conversationDao().updateTyping(evt.conversationId, evt.isTyping)
                typingTimeoutJobs[evt.conversationId]?.cancel()
                if (evt.isTyping) {
                    typingTimeoutJobs[evt.conversationId] = scope.launch {
                        delay(4500)
                        db.conversationDao().updateTyping(evt.conversationId, false)
                    }
                }
            }
        }
        scope.launch {
            socketClient.presenceEvents.collect { evt ->
                db.conversationDao().updatePeerPresence(
                    peerId = evt.userId,
                    isOnline = evt.isOnline,
                    lastSeen = evt.lastSeenAt,
                )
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
        typingTimeoutJobs.values.forEach { it.cancel() }
        typingTimeoutJobs.clear()
        socketClient.disconnect()
    }

    fun sendTyping(conversationId: String, isTyping: Boolean) {
        socketClient.emitTyping(conversationId, isTyping)
    }

    suspend fun refreshConversations(): Result<List<ChatConversationDto>> = runCatching {
        val myId = sessionStore.current().userId
        val list = api.listConversations()
        val entities = list.map { conv -> conv.toEntity(myId) }
        db.conversationDao().upsertAll(entities)
        list
    }

    suspend fun refreshConversation(conversationId: String): Result<ChatConversationDto> = runCatching {
        val myId = sessionStore.current().userId
        val conv = api.getConversation(conversationId)
        db.conversationDao().upsert(conv.toEntity(myId))
        conv
    }

    suspend fun openDirectConversationByGoScrapId(goScrapId: String): Result<String> = runCatching {
        val conv = api.createOrGetDirectConversation(
            CreateDirectConversationRequestDto(goScrapId = goScrapId.trim()),
        )
        val myId = sessionStore.current().userId
        db.conversationDao().upsert(conv.toEntity(myId))
        socketClient.joinConversation(conv.id)
        conv.id
    }

    suspend fun openDirectConversationByUserId(userId: String): Result<String> = runCatching {
        val conv = api.createOrGetDirectConversation(
            CreateDirectConversationRequestDto(recipientUserId = userId),
        )
        val myId = sessionStore.current().userId
        db.conversationDao().upsert(conv.toEntity(myId))
        socketClient.joinConversation(conv.id)
        conv.id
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

    suspend fun loadMessages(conversationId: String): Result<Boolean> = runCatching {
        socketClient.joinConversation(conversationId)
        runCatching { refreshConversation(conversationId) }
        val pageSize = 40
        val messages = api.listMessages(conversationId, limit = pageSize)
        val entities = messages.map { it.toEntity() }
        db.messageDao().upsertAll(entities)
        runCatching {
            api.markConversationRead(conversationId)
            socketClient.markRead(conversationId)
        }
        messages.size >= pageSize
    }

    suspend fun loadOlderMessages(conversationId: String): Result<Boolean> = runCatching {
        val oldestIso = db.messageDao().getOldestServerCreatedIso(conversationId) ?: return@runCatching false
        val pageSize = 40
        val older = api.listMessages(conversationId, limit = pageSize, before = oldestIso)
        if (older.isNotEmpty()) {
            db.messageDao().upsertAll(older.map { it.toEntity() })
        }
        older.size >= pageSize
    }

    suspend fun sendMessage(
        conversationId: String,
        body: String,
        attachmentUri: Uri? = null,
        replyTo: MessageEntity? = null,
    ): Result<Unit> = runCatching {
        val myId = sessionStore.current().userId
        val clientMsgId = UUID.randomUUID().toString()
        val nowIso = java.time.Instant.now().toString()
        val localMeta = attachmentUri?.let { PbHelpers.readAttachmentMeta(context, it) }
        val defaultBody = when {
            body.isNotBlank() -> body
            localMeta?.mimeType?.startsWith("image/") == true -> "[Photo]"
            localMeta?.mimeType?.startsWith("video/") == true -> "[Video]"
            localMeta != null -> localMeta.fileName
            else -> ""
        }
        val pending = MessageEntity(
            clientMsgId = clientMsgId,
            serverId = null,
            conversationId = conversationId,
            senderId = myId,
            body = defaultBody,
            attachmentUrl = "",
            attachmentMimeType = localMeta?.mimeType.orEmpty(),
            attachmentFileName = localMeta?.fileName.orEmpty(),
            attachmentSizeBytes = localMeta?.sizeBytes?.toInt() ?: 0,
            localAttachmentUri = attachmentUri?.toString(),
            replyToServerId = replyTo?.serverId,
            replyPreview = replyTo?.body?.take(80),
            status = "SENDING",
            createdIso = nowIso,
            createdMillis = System.currentTimeMillis(),
        )
        db.messageDao().upsert(pending)
        socketClient.emitTyping(conversationId, false)

        val sent = runCatching {
            if (attachmentUri != null) {
                val (part, _) = PbHelpers.uriToChatAttachmentPart(context, attachmentUri, "file")
                    .getOrThrow()
                api.sendAttachmentMessage(
                    conversationId = conversationId,
                    body = pending.body.toRequestBody("text/plain".toMediaType()),
                    clientMsgId = clientMsgId.toRequestBody("text/plain".toMediaType()),
                    file = part,
                    replyToId = pending.replyToServerId?.toRequestBody("text/plain".toMediaType()),
                )
            } else {
                api.sendTextMessage(
                    conversationId = conversationId,
                    body = SendMessageRequestDto(
                        body = pending.body,
                        clientMsgId = clientMsgId,
                        replyToId = pending.replyToServerId,
                    ),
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
        db.messageDao().updateStatus(message.clientMsgId, "SENDING")
        val sent = runCatching {
            if (uri != null) {
                val (part, _) = PbHelpers.uriToChatAttachmentPart(context, uri, "file")
                    .getOrThrow()
                api.sendAttachmentMessage(
                    conversationId = message.conversationId,
                    body = message.body.toRequestBody("text/plain".toMediaType()),
                    clientMsgId = message.clientMsgId.toRequestBody("text/plain".toMediaType()),
                    file = part,
                    replyToId = message.replyToServerId?.toRequestBody("text/plain".toMediaType()),
                )
            } else {
                api.sendTextMessage(
                    conversationId = message.conversationId,
                    body = SendMessageRequestDto(
                        body = message.body,
                        clientMsgId = message.clientMsgId,
                        replyToId = message.replyToServerId,
                    ),
                )
            }
        }
        sent.onSuccess { serverMsg ->
            upsertMessageFromServer(serverMsg)
            refreshConversations()
        }.onFailure {
            db.messageDao().updateStatus(message.clientMsgId, "FAILED")
        }
    }

    suspend fun markConversationRead(conversationId: String) {
        runCatching {
            api.markConversationRead(conversationId)
            socketClient.markRead(conversationId)
            db.conversationDao().markReadLocally(conversationId)
            ChatNotificationManager.cancelConversationNotification(context, conversationId)
            refreshConversations()
        }
    }

    suspend fun toggleConversationMute(
        conversationId: String,
        muted: Boolean,
        mutedUntil: String? = null,
    ): Result<Boolean> = runCatching {
        val resp = api.updateConversationMute(
            conversationId,
            MuteConversationRequestDto(isMuted = muted, mutedUntil = mutedUntil),
        )
        db.conversationDao().updateMute(conversationId, resp.isMuted, resp.mutedUntil)
        if (resp.isMuted) {
            ChatNotificationManager.cancelConversationNotification(context, conversationId)
        } else {
            ChatNotificationManager.refreshGroupSummary(context, useBackendFetchIfMissing = true)
        }
        resp.isMuted
    }

    suspend fun toggleConversationPin(conversationId: String, isPinned: Boolean): Result<Unit> = runCatching {
        api.updateConversationPin(conversationId, PinConversationRequestDto(isPinned))
        db.conversationDao().updatePin(conversationId, isPinned)
    }

    suspend fun toggleConversationArchive(conversationId: String, isArchived: Boolean): Result<Unit> = runCatching {
        api.updateConversationArchive(conversationId, ArchiveConversationRequestDto(isArchived))
        db.conversationDao().updateArchive(conversationId, isArchived)
    }

    suspend fun toggleConversationFavourite(conversationId: String, isFavourite: Boolean): Result<Unit> = runCatching {
        api.updateConversationFavourite(conversationId, FavouriteConversationRequestDto(isFavourite))
        db.conversationDao().updateFavourite(conversationId, isFavourite)
    }

    suspend fun updateConversationPreferences(
        conversationId: String,
        mediaVisibility: String? = null,
        wallpaperKey: String? = null,
        messageTone: String? = null,
        messageVibrate: Boolean? = null,
        callTone: String? = null,
        callVibrate: Boolean? = null,
    ): Result<Unit> = runCatching {
        val resp = api.updateConversationPreferences(
            conversationId,
            UpdateConversationPreferencesRequestDto(
                mediaVisibility = mediaVisibility,
                wallpaperKey = wallpaperKey,
                messageTone = messageTone,
                messageVibrate = messageVibrate,
                callTone = callTone,
                callVibrate = callVibrate,
            ),
        )
        db.conversationDao().updatePreferences(
            id = conversationId,
            mediaVisibility = resp.mediaVisibility,
            wallpaperKey = resp.wallpaperKey,
            messageTone = resp.messageTone,
            messageVibrate = resp.messageVibrate,
            callTone = resp.callTone,
            callVibrate = resp.callVibrate,
        )
    }

    suspend fun getConversationMedia(
        conversationId: String,
        category: String,
        query: String? = null,
    ): Result<ConversationMediaResponseDto> = runCatching {
        api.getConversationMedia(conversationId, category, query?.takeIf { it.isNotBlank() })
    }

    suspend fun getConversationStorage(conversationId: String): Result<ConversationStorageResponseDto> = runCatching {
        api.getConversationStorage(conversationId)
    }

    suspend fun listCustomFilters(): Result<List<CustomFilterDto>> = runCatching {
        api.listCustomFilters()
    }

    suspend fun createCustomFilter(name: String, conversationIds: List<String>): Result<CustomFilterDto> = runCatching {
        api.createCustomFilter(CreateCustomFilterRequestDto(name = name.trim(), conversationIds = conversationIds))
    }

    suspend fun deleteCustomFilter(filterId: String): Result<Unit> = runCatching {
        api.deleteCustomFilter(filterId)
    }

    suspend fun getLinkPreview(url: String): Result<LinkPreviewDto> = runCatching {
        api.getLinkPreview(url)
    }

    suspend fun listStickerPacks(): Result<StickerPacksResponseDto> = runCatching {
        api.listStickerPacks()
    }

    suspend fun getCallIceConfig(): Result<CallIceConfigResponseDto> = runCatching {
        api.getCallIceConfig()
    }

    suspend fun sendSticker(
        conversationId: String,
        stickerCode: String,
        replyTo: MessageEntity? = null,
    ): Result<Unit> = runCatching {
        val myId = sessionStore.current().userId
        val clientMsgId = UUID.randomUUID().toString()
        val nowIso = java.time.Instant.now().toString()
        val pending = MessageEntity(
            clientMsgId = clientMsgId,
            serverId = null,
            conversationId = conversationId,
            senderId = myId,
            body = stickerCode,
            attachmentUrl = "",
            attachmentMimeType = "image/png",
            attachmentFileName = "$stickerCode.png",
            attachmentSizeBytes = 0,
            localAttachmentUri = null,
            replyToServerId = replyTo?.serverId,
            replyPreview = replyTo?.body?.take(80),
            status = "SENDING",
            createdIso = nowIso,
            createdMillis = System.currentTimeMillis(),
            messageType = "STICKER",
        )
        db.messageDao().upsert(pending)
        runCatching {
            api.sendTextMessage(
                conversationId = conversationId,
                body = SendMessageRequestDto(
                    body = stickerCode,
                    clientMsgId = clientMsgId,
                    replyToId = replyTo?.serverId,
                    messageType = "STICKER",
                ),
            )
        }.onSuccess { serverMsg ->
            upsertMessageFromServer(serverMsg)
            refreshConversations()
        }.onFailure { err ->
            db.messageDao().updateStatus(clientMsgId, "FAILED")
            throw err
        }
    }

    suspend fun editMessage(serverId: String, newBody: String): Result<Unit> = runCatching {
        val updated = api.editMessage(serverId, EditMessageRequestDto(newBody.trim()))
        db.messageDao().updateEdited(serverId, updated.body, updated.editedAt ?: java.time.Instant.now().toString())
    }

    suspend fun deleteMessage(serverId: String): Result<Unit> = runCatching {
        api.deleteMessage(serverId)
        db.messageDao().markDeleted(serverId)
    }

    suspend fun toggleReaction(serverId: String, emoji: String): Result<Unit> = runCatching {
        val res = api.toggleReaction(serverId, ToggleReactionRequestDto(emoji))
        val encoded = chatJson.encodeToString(ListSerializer(ChatReactionDto.serializer()), res.reactions)
        db.messageDao().updateReactions(serverId, encoded)
    }

    suspend fun toggleStar(serverId: String): Result<Boolean> = runCatching {
        val res = api.toggleStar(serverId)
        db.messageDao().updateStarred(serverId, res.isStarred)
        res.isStarred
    }

    suspend fun forwardMessage(sourceServerId: String, targetConversationId: String): Result<Unit> = runCatching {
        val forwarded = api.forwardMessage(sourceServerId, ForwardMessageRequestDto(targetConversationId))
        upsertMessageFromServer(forwarded)
        refreshConversations()
    }

    suspend fun listStarredMessages(): Result<List<MessageEntity>> = runCatching {
        api.listStarredMessages().map { it.toEntity() }
    }

    suspend fun searchConversationMessages(conversationId: String, query: String): Result<List<MessageEntity>> = runCatching {
        api.searchConversationMessages(conversationId, query).map { it.toEntity() }
    }

    suspend fun setConversationBlocked(conversationId: String, blocked: Boolean) {
        db.conversationDao().updateBlocked(conversationId, blocked)
    }

    suspend fun syncPendingMessages() {
        val unsent = db.messageDao().getUnsentMessages()
        for (msg in unsent) {
            retryMessage(msg)
        }
    }

    private suspend fun upsertMessageFromServer(msg: ChatMessageDto) {
        db.messageDao().upsert(msg.toEntity())
    }

    private fun ChatConversationDto.toEntity(myId: String): ConversationEntity {
        val peer = participants.firstOrNull { it.userId != myId }?.user
        val displayName = when {
            type == "DIRECT" && peer != null -> peer.fullName
            !title.isNullOrBlank() && peer != null -> "$title · ${peer.fullName}"
            peer != null -> peer.fullName
            else -> title ?: "GoScrap Support"
        }
        return ConversationEntity(
            id = id,
            type = type,
            peerId = peer?.id.orEmpty(),
            peerGoScrapId = peer?.goScrapId.orEmpty(),
            peerName = displayName,
            peerAvatarUrl = peer?.avatarUrl.orEmpty(),
            peerOnline = peer?.isOnline ?: false,
            peerLastSeen = peer?.lastSeenAt.orEmpty(),
            lastMessage = lastMessage?.let {
                when {
                    it.messageType == "IMAGE" -> "Photo"
                    it.messageType == "STICKER" -> "Sticker"
                    it.attachments.firstOrNull()?.mimeType?.startsWith("audio/") == true -> "Voice message"
                    it.attachments.firstOrNull()?.mimeType?.startsWith("video/") == true -> "Video"
                    else -> it.body
                }
            } ?: "Tap to start chatting",
            lastMessageAt = lastMessageAt ?: lastMessage?.createdAt.orEmpty(),
            unreadCount = unreadCount,
            isPeerTyping = false,
            isParticipantA = true,
            isBlocked = isBlocked,
            isMuted = isMuted,
            mutedUntil = mutedUntil,
            isPinned = isPinned,
            isArchived = isArchived,
            isFavourite = isFavourite,
            mediaVisibility = mediaVisibility,
            wallpaperKey = wallpaperKey,
            messageTone = messageTone,
            messageVibrate = messageVibrate,
            callTone = callTone,
            callVibrate = callVibrate,
        )
    }

    private val chatJson = Json { ignoreUnknownKeys = true }

    private fun ChatMessageDto.toEntity(): MessageEntity {
        val key = clientMsgId ?: id
        val computedStatus = when {
            reads.size > 1 -> "READ"
            !deliveredAt.isNullOrBlank() -> "DELIVERED"
            else -> "SENT"
        }
        val firstAtt = attachments.firstOrNull()
        val reactionsEncoded = runCatching {
            chatJson.encodeToString(ListSerializer(ChatReactionDto.serializer()), reactions)
        }.getOrDefault("[]")
        return MessageEntity(
            clientMsgId = key,
            serverId = id,
            conversationId = conversationId,
            senderId = senderId,
            senderName = sender?.fullName.orEmpty(),
            senderAvatarUrl = sender?.avatarUrl.orEmpty(),
            body = if (!deletedAt.isNullOrBlank()) "" else body,
            attachmentUrl = firstAtt?.url.orEmpty(),
            attachmentMimeType = firstAtt?.mimeType.orEmpty(),
            attachmentFileName = firstAtt?.fileName.orEmpty(),
            attachmentSizeBytes = firstAtt?.sizeBytes ?: 0,
            localAttachmentUri = null,
            replyToServerId = replyTo?.id ?: replyToId,
            replyPreview = replyTo?.let { r ->
                val who = r.sender?.fullName?.takeIf { it.isNotBlank() }?.plus(": ") ?: ""
                "$who${r.body}".take(80)
            },
            status = computedStatus,
            createdIso = createdAt,
            createdMillis = PbHelpers.parseTimestampMillis(createdAt),
            editedAt = editedAt,
            isDeleted = !deletedAt.isNullOrBlank(),
            isStarred = isStarred,
            reactionsJson = reactionsEncoded,
            messageType = messageType,
        )
    }
}
