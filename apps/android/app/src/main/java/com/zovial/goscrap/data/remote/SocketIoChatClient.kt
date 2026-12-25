package com.zovial.goscrap.data.remote

import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.data.remote.dto.ChatConversationDto
import com.zovial.goscrap.data.remote.dto.ChatMessageDto
import io.socket.client.IO
import io.socket.client.Socket
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import org.json.JSONObject

data class SocketReadEvent(
    val conversationId: String,
    val userId: String,
    val readAt: String,
    val totalUnreadMessages: Int? = null,
    val unreadConversationsCount: Int? = null,
)

data class SocketMuteEvent(
    val conversationId: String,
    val isMuted: Boolean,
    val mutedUntil: String? = null,
)

data class SocketDeliveredEvent(
    val conversationId: String,
    val userId: String,
    val deliveredAt: String,
)

data class SocketTypingEvent(
    val conversationId: String,
    val userId: String,
    val isTyping: Boolean,
)

data class SocketPresenceEvent(
    val userId: String,
    val isOnline: Boolean,
    val lastSeenAt: String,
)

class SocketIoChatClient(private val json: Json) {
    private var socket: Socket? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<ChatMessageDto>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<ChatMessageDto> = _incomingMessages.asSharedFlow()

    private val _conversationUpdates = MutableSharedFlow<ChatConversationDto>(extraBufferCapacity = 32)
    val conversationUpdates: SharedFlow<ChatConversationDto> = _conversationUpdates.asSharedFlow()

    private val _readEvents = MutableSharedFlow<SocketReadEvent>(extraBufferCapacity = 32)
    val readEvents: SharedFlow<SocketReadEvent> = _readEvents.asSharedFlow()

    private val _conversationReadEvents = MutableSharedFlow<SocketReadEvent>(extraBufferCapacity = 32)
    val conversationReadEvents: SharedFlow<SocketReadEvent> = _conversationReadEvents.asSharedFlow()

    private val _muteEvents = MutableSharedFlow<SocketMuteEvent>(extraBufferCapacity = 32)
    val muteEvents: SharedFlow<SocketMuteEvent> = _muteEvents.asSharedFlow()

    private val _deliveredEvents = MutableSharedFlow<SocketDeliveredEvent>(extraBufferCapacity = 32)
    val deliveredEvents: SharedFlow<SocketDeliveredEvent> = _deliveredEvents.asSharedFlow()

    private val _typingEvents = MutableSharedFlow<SocketTypingEvent>(extraBufferCapacity = 32)
    val typingEvents: SharedFlow<SocketTypingEvent> = _typingEvents.asSharedFlow()

    private val _presenceEvents = MutableSharedFlow<SocketPresenceEvent>(extraBufferCapacity = 32)
    val presenceEvents: SharedFlow<SocketPresenceEvent> = _presenceEvents.asSharedFlow()

    private val _agentRequestEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val agentRequestEvents: SharedFlow<Unit> = _agentRequestEvents.asSharedFlow()

    fun connect(token: String) {
        if (token.isBlank()) return
        disconnect()

        val options = IO.Options.builder()
            .setAuth(mapOf("token" to token))
            .setReconnection(true)
            .setReconnectionAttempts(Int.MAX_VALUE)
            .setReconnectionDelay(2000)
            .build()

        val client = IO.socket(BuildConfig.SOCKET_URL, options)

        client.on(Socket.EVENT_CONNECT) {
            _isConnected.value = true
        }
        client.on(Socket.EVENT_DISCONNECT) {
            _isConnected.value = false
        }
        client.on(Socket.EVENT_CONNECT_ERROR) {
            _isConnected.value = false
        }
        client.on("message_new") { args ->
            val raw = args.firstOrNull()?.toString() ?: return@on
            runCatching {
                val msg = json.decodeFromString(ChatMessageDto.serializer(), raw)
                _incomingMessages.tryEmit(msg)
            }
        }
        client.on("conversation_updated") { args ->
            val raw = args.firstOrNull()?.toString() ?: return@on
            runCatching {
                val conv = json.decodeFromString(ChatConversationDto.serializer(), raw)
                _conversationUpdates.tryEmit(conv)
            }
        }
        client.on("message_delivered") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val convId = obj.optString("conversationId")
            val userId = obj.optString("userId")
            val deliveredAt = obj.optString("deliveredAt")
            if (convId.isNotBlank() && userId.isNotBlank()) {
                _deliveredEvents.tryEmit(SocketDeliveredEvent(convId, userId, deliveredAt))
            }
        }
        client.on("message_read") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val convId = obj.optString("conversationId")
            val userId = obj.optString("userId")
            val readAt = obj.optString("readAt")
            val totalUnread = if (obj.has("totalUnreadMessages")) obj.optInt("totalUnreadMessages") else null
            val unreadConvs = if (obj.has("unreadConversationsCount")) obj.optInt("unreadConversationsCount") else null
            if (convId.isNotBlank() && userId.isNotBlank()) {
                _readEvents.tryEmit(SocketReadEvent(convId, userId, readAt, totalUnread, unreadConvs))
            }
        }
        client.on("conversation_read") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val convId = obj.optString("conversationId")
            val userId = obj.optString("userId")
            val readAt = obj.optString("readAt")
            val totalUnread = if (obj.has("totalUnreadMessages")) obj.optInt("totalUnreadMessages") else null
            val unreadConvs = if (obj.has("unreadConversationsCount")) obj.optInt("unreadConversationsCount") else null
            if (convId.isNotBlank()) {
                _conversationReadEvents.tryEmit(SocketReadEvent(convId, userId, readAt, totalUnread, unreadConvs))
            }
        }
        client.on("conversation_mute_updated") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val convId = obj.optString("conversationId")
            val isMuted = obj.optBoolean("isMuted", false)
            val mutedUntil = obj.optString("mutedUntil").takeIf { it.isNotBlank() && it != "null" }
            if (convId.isNotBlank()) {
                _muteEvents.tryEmit(SocketMuteEvent(convId, isMuted, mutedUntil))
            }
        }
        client.on("typing_update") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val convId = obj.optString("conversationId")
            val userId = obj.optString("userId")
            val isTyping = obj.optBoolean("isTyping", true)
            if (convId.isNotBlank() && userId.isNotBlank()) {
                _typingEvents.tryEmit(SocketTypingEvent(convId, userId, isTyping))
            }
        }
        client.on("presence_update") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val userId = obj.optString("userId")
            val isOnline = obj.optBoolean("isOnline", false)
            val lastSeenAt = obj.optString("lastSeenAt")
            if (userId.isNotBlank()) {
                _presenceEvents.tryEmit(SocketPresenceEvent(userId, isOnline, lastSeenAt))
            }
        }
        client.on("agent_request_created") {
            _agentRequestEvents.tryEmit(Unit)
        }

        socket = client
        client.connect()
    }

    fun joinConversation(conversationId: String) {
        val payload = JSONObject().put("conversationId", conversationId)
        socket?.emit("join_conversation", payload)
    }

    fun sendMessage(
        conversationId: String,
        body: String,
        clientMsgId: String,
        replyToId: String? = null,
    ) {
        val payload = JSONObject()
            .put("conversationId", conversationId)
            .put("body", body)
            .put("clientMsgId", clientMsgId)
        if (!replyToId.isNullOrBlank()) {
            payload.put("replyToId", replyToId)
        }
        socket?.emit("send_message", payload)
    }

    fun emitTyping(conversationId: String, isTyping: Boolean) {
        val payload = JSONObject()
            .put("conversationId", conversationId)
            .put("isTyping", isTyping)
        socket?.emit("typing", payload)
    }

    fun markDelivered(conversationId: String) {
        val payload = JSONObject().put("conversationId", conversationId)
        socket?.emit("mark_delivered", payload)
    }

    fun markRead(conversationId: String) {
        val payload = JSONObject().put("conversationId", conversationId)
        socket?.emit("mark_read", payload)
    }

    fun disconnect() {
        socket?.off()
        socket?.disconnect()
        socket = null
        _isConnected.value = false
    }
}
