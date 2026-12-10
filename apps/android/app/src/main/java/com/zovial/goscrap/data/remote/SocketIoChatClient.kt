package com.zovial.goscrap.data.remote

import com.zovial.goscrap.BuildConfig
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
)

class SocketIoChatClient(private val json: Json) {
    private var socket: Socket? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<ChatMessageDto>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<ChatMessageDto> = _incomingMessages.asSharedFlow()

    private val _readEvents = MutableSharedFlow<SocketReadEvent>(extraBufferCapacity = 32)
    val readEvents: SharedFlow<SocketReadEvent> = _readEvents.asSharedFlow()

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
        client.on("message_read") { args ->
            val obj = args.firstOrNull() as? JSONObject ?: return@on
            val convId = obj.optString("conversationId")
            val userId = obj.optString("userId")
            val readAt = obj.optString("readAt")
            if (convId.isNotBlank() && userId.isNotBlank()) {
                _readEvents.tryEmit(SocketReadEvent(convId, userId, readAt))
            }
        }

        socket = client
        client.connect()
    }

    fun joinConversation(conversationId: String) {
        val payload = JSONObject().put("conversationId", conversationId)
        socket?.emit("join_conversation", payload)
    }

    fun sendMessage(conversationId: String, body: String, clientMsgId: String) {
        val payload = JSONObject()
            .put("conversationId", conversationId)
            .put("body", body)
            .put("clientMsgId", clientMsgId)
        socket?.emit("send_message", payload)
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
