package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.data.remote.PocketBaseApi
import com.zovial.goscrap.data.remote.RealtimeEvent
import com.zovial.goscrap.data.remote.RealtimeSseClient
import com.zovial.goscrap.data.remote.dto.*
import com.zovial.goscrap.worker.MessageSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.time.Instant
import java.util.UUID

class ChatRepository(
    private val context: Context,
    private val api: PocketBaseApi,
    private val db: GoScrapDatabase,
    private val sessionStore: SessionStore,
    private val sseClient: RealtimeSseClient,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var blockedUserIds: Map<String, String> = emptyMap() // blockedUserId -> blockRecordId

    init {
        scope.launch {
            sseClient.events.collect { event ->
                if (event is RealtimeEvent.RecordChanged) {
                    handleRealtimeEvent(event)
                }
            }
        }
    }

    fun observeConversations(): Flow<List<ConversationEntity>> = db.conversationDao().observeAll()

    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        db.conversationDao().observeById(conversationId)

    fun observeTotalUnread(): Flow<Int> = db.conversationDao().observeTotalUnread().map { it ?: 0 }

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeConversation(conversationId)

    suspend fun refreshConversations(): Result<Unit> = runCatching {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return@runCatching
        val blocksResp = runCatching { api.listBlocks() }.getOrNull()
        blockedUserIds = blocksResp?.items?.associate { it.blocked to it.id }.orEmpty()

        val resp = api.listConversations(page = 1, perPage = 40)
        val entities = resp.items.map { it.toEntity(session.userId) }
        db.conversationDao().upsertAll(entities)
    }

    suspend fun getOrCreateConversation(peerId: String): Result<ConversationEntity> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn) { "Please sign in first" }
        val (a, b) = if (session.userId < peerId) session.userId to peerId else peerId to session.userId
        val existing = api.listConversations(
            page = 1,
            perPage = 1,
            filter = "participant_a = '$a' && participant_b = '$b'",
        ).items.firstOrNull()
        val dto = existing ?: api.createConversation(
            ConversationCreateDto(participantA = a, participantB = b)
        )
        val entity = dto.toEntity(session.userId)
        db.conversationDao().upsert(entity)
        entity
    }

    suspend fun loadMessagesPage(conversationId: String, page: Int = 1, perPage: Int = 30): Result<Int> = runCatching {
        val resp = api.listMessages(
            page = page,
            perPage = perPage,
            filter = "conversation = '$conversationId'",
        )
        val entities = resp.items.map { it.toEntity() }
        db.messageDao().upsertAll(entities)
        resp.totalPages
    }

    suspend fun sendMessage(
        conversationId: String,
        bodyText: String,
        attachmentUri: Uri?,
        replyToServerId: String?,
        replyPreview: String?,
    ): Result<MessageEntity> {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return Result.failure(IllegalStateException("Not signed in"))
        val cleanBody = bodyText.trim()
        if (cleanBody.isBlank() && attachmentUri == null) {
            return Result.failure(IllegalArgumentException("Empty message"))
        }

        val clientMsgId = UUID.randomUUID().toString()
        val nowIso = Instant.now().toString()
        val pendingEntity = MessageEntity(
            clientMsgId = clientMsgId,
            serverId = null,
            conversationId = conversationId,
            senderId = session.userId,
            body = cleanBody,
            attachmentUrl = "",
            localAttachmentUri = attachmentUri?.toString(),
            replyToServerId = replyToServerId,
            replyPreview = replyPreview,
            status = "PENDING",
            createdIso = nowIso,
            createdMillis = System.currentTimeMillis(),
        )
        db.messageDao().upsert(pendingEntity)

        return sendEntityToServer(pendingEntity)
    }

    suspend fun retryMessage(clientMsgId: String) {
        val unsent = db.messageDao().getUnsentMessages().firstOrNull { it.clientMsgId == clientMsgId } ?: return
        sendEntityToServer(unsent)
    }

    suspend fun syncPendingMessages() {
        val unsent = db.messageDao().getUnsentMessages()
        for (msg in unsent) {
            sendEntityToServer(msg)
        }
    }

    private suspend fun sendEntityToServer(entity: MessageEntity): Result<MessageEntity> {
        db.messageDao().updateStatus(entity.clientMsgId, "SENDING")
        return runCatching {
            val dto = if (entity.localAttachmentUri != null) {
                val uri = Uri.parse(entity.localAttachmentUri)
                val part = PbHelpers.uriToMultipart(context, uri, "attachment", "chat_image.jpg")
                    ?: error("Unable to read image")
                val plain = "text/plain".toMediaType()
                api.createMessageWithAttachment(
                    conversation = entity.conversationId.toRequestBody(plain),
                    sender = entity.senderId.toRequestBody(plain),
                    clientMsgId = entity.clientMsgId.toRequestBody(plain),
                    body = entity.body.toRequestBody(plain),
                    status = "sent".toRequestBody(plain),
                    replyTo = entity.replyToServerId?.toRequestBody(plain),
                    attachment = part,
                )
            } else {
                api.createMessage(
                    MessageCreateDto(
                        conversation = entity.conversationId,
                        sender = entity.senderId,
                        clientMsgId = entity.clientMsgId,
                        body = entity.body,
                        replyTo = entity.replyToServerId,
                        status = "sent",
                    )
                )
            }
            val confirmed = dto.toEntity(replyPreviewOverride = entity.replyPreview)
            db.messageDao().upsert(confirmed)
            confirmed
        }.recoverCatching { err ->
            if (err is HttpException && (err.code() == 400 || err.code() == 403)) {
                // e.g., blocked by recipient or duplicate client_msg_id
                db.messageDao().updateStatus(entity.clientMsgId, "FAILED")
                throw err
            }
            db.messageDao().updateStatus(entity.clientMsgId, "PENDING")
            enqueueMessageSync()
            entity
        }
    }

    suspend fun markConversationRead(conversation: ConversationEntity) {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return
        runCatching {
            val patch = if (conversation.isParticipantA) {
                ConversationTypingPatchDto(aUnread = 0)
            } else {
                ConversationTypingPatchDto(bUnread = 0)
            }
            api.patchConversation(conversation.id, patch)
            db.conversationDao().upsert(conversation.copy(unreadCount = 0))
        }
    }

    suspend fun markMessageStatus(serverId: String, status: String) {
        if (serverId.isBlank()) return
        runCatching {
            val now = Instant.now().toString()
            val updated = api.patchMessageStatus(
                serverId,
                MessageStatusPatchDto(
                    status = status,
                    deliveredAt = if (status == "delivered") now else null,
                    readAt = if (status == "read") now else null,
                ),
            )
            db.messageDao().upsert(updated.toEntity())
        }
    }

    suspend fun sendTypingHeartbeat(conversation: ConversationEntity) {
        val now = Instant.now().toString()
        runCatching {
            val patch = if (conversation.isParticipantA) {
                ConversationTypingPatchDto(aTypingAt = now)
            } else {
                ConversationTypingPatchDto(bTypingAt = now)
            }
            api.patchConversation(conversation.id, patch)
        }
    }

    suspend fun toggleBlockUser(peerId: String): Result<Boolean> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn)
        val existingBlockId = blockedUserIds[peerId]
        if (existingBlockId != null) {
            api.unblockUser(existingBlockId)
            blockedUserIds = blockedUserIds - peerId
            refreshConversations()
            false
        } else {
            val created = api.blockUser(UserBlockCreateDto(blocker = session.userId, blocked = peerId))
            blockedUserIds = blockedUserIds + (peerId to created.id)
            refreshConversations()
            true
        }
    }

    suspend fun reportUser(
        reportedUserId: String,
        conversationId: String?,
        reason: String,
        details: String,
    ): Result<Unit> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn)
        api.reportUser(
            UserReportCreateDto(
                reporter = session.userId,
                reportedUser = reportedUserId,
                conversation = conversationId,
                reason = reason,
                details = details.trim(),
            )
        )
    }

    private suspend fun handleRealtimeEvent(event: RealtimeEvent.RecordChanged) {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return
        when (event.topic) {
            "messages" -> {
                runCatching {
                    val dto = json.decodeFromJsonElement<MessageDto>(event.recordJson)
                    val entity = dto.toEntity()
                    db.messageDao().upsert(entity)
                    if (dto.sender != session.userId && dto.status == "sent") {
                        markMessageStatus(dto.id, "delivered")
                    }
                }
            }
            "conversations" -> {
                runCatching {
                    refreshConversations()
                }
            }
        }
    }

    private fun enqueueMessageSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<MessageSyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "goscrap_message_sync",
            ExistingWorkPolicy.REPLACE,
            req,
        )
    }

    private fun ConversationDto.toEntity(myUserId: String): ConversationEntity {
        val isA = participantA == myUserId
        val peer = if (isA) expand?.participantB else expand?.participantA
        val peerId = if (isA) participantB else participantA
        val typingRaw = if (isA) bTypingAt else aTypingAt
        val isTypingRecent = typingRaw.isNotBlank() &&
            (System.currentTimeMillis() - PbHelpers.parseTimestampMillis(typingRaw)) < 6_000L

        return ConversationEntity(
            id = id,
            peerId = peerId,
            peerName = peer?.name?.ifBlank { "GO SCRAP Member" } ?: "GO SCRAP Member",
            peerAvatarUrl = peer?.let {
                PbHelpers.fileUrl(it.collectionId.ifBlank { "_pb_users_auth_" }, it.id, it.avatar)
            }.orEmpty(),
            peerOnline = peer?.isOnline ?: false,
            peerLastSeen = peer?.lastSeen.orEmpty(),
            lastMessage = lastMessage,
            lastMessageAt = lastMessageAt.ifBlank { updated },
            unreadCount = if (isA) aUnread else bUnread,
            isPeerTyping = isTypingRecent,
            isParticipantA = isA,
            isBlocked = blockedUserIds.containsKey(peerId),
        )
    }

    private fun MessageDto.toEntity(replyPreviewOverride: String? = null): MessageEntity {
        val mappedStatus = when (status.lowercase()) {
            "read" -> "READ"
            "delivered" -> "DELIVERED"
            else -> "SENT"
        }
        return MessageEntity(
            clientMsgId = clientMsgId.ifBlank { id },
            serverId = id,
            conversationId = conversation,
            senderId = sender,
            body = body,
            attachmentUrl = PbHelpers.fileUrl(collectionId.ifBlank { "messages" }, id, attachment),
            localAttachmentUri = null,
            replyToServerId = replyTo.ifBlank { null },
            replyPreview = replyPreviewOverride,
            status = mappedStatus,
            createdIso = created,
            createdMillis = PbHelpers.parseTimestampMillis(created),
        )
    }
}
