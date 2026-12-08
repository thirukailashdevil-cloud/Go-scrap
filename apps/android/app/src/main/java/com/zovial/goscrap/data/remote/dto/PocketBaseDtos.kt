package com.zovial.goscrap.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class PocketBaseHealthDto(
    val code: Int = 200,
    val message: String = "",
)

@Serializable
data class PbListResponse<T>(
    val page: Int = 1,
    val perPage: Int = 30,
    val totalItems: Int = 0,
    val totalPages: Int = 1,
    val items: List<T> = emptyList(),
)

@Serializable
data class AuthLoginRequest(
    val identity: String,
    val password: String,
)

@Serializable
data class AuthRegisterRequest(
    val email: String,
    val password: String,
    val passwordConfirm: String,
    val name: String,
    val phone: String = "",
    val city: String = "Chennai",
)

@Serializable
data class PasswordResetRequest(
    val email: String,
)

@Serializable
data class UserDto(
    val id: String = "",
    val collectionId: String = "",
    val email: String = "",
    val name: String = "",
    val avatar: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    @SerialName("is_online") val isOnline: Boolean = false,
    @SerialName("last_seen") val lastSeen: String = "",
    val verified: Boolean = false,
    val created: String = "",
    val updated: String = "",
)

@Serializable
data class AuthResponseDto(
    val token: String = "",
    val record: UserDto = UserDto(),
)

@Serializable
data class UserProfilePatchRequest(
    val name: String? = null,
    val phone: String? = null,
    val address: String? = null,
    val city: String? = null,
    @SerialName("fcm_token") val fcmToken: String? = null,
    @SerialName("is_online") val isOnline: Boolean? = null,
    @SerialName("last_seen") val lastSeen: String? = null,
)

@Serializable
data class PickupRequestCreateDto(
    val user: String,
    @SerialName("material_types") val materialTypes: List<String>,
    val address: String,
    val city: String,
    val phone: String,
    @SerialName("preferred_date") val preferredDate: String,
    @SerialName("time_window") val timeWindow: String,
    val notes: String = "",
    val status: String = "pending",
)

@Serializable
data class PickupRequestPatchDto(
    val user: String,
    val status: String,
)

@Serializable
data class PickupRequestDto(
    val id: String = "",
    val collectionId: String = "",
    val user: String = "",
    @SerialName("material_types") val materialTypes: JsonElement? = null,
    val address: String = "",
    val city: String = "",
    val phone: String = "",
    @SerialName("preferred_date") val preferredDate: String = "",
    @SerialName("time_window") val timeWindow: String = "",
    val notes: String = "",
    val photo: String = "",
    val status: String = "pending",
    val created: String = "",
    val updated: String = "",
)

@Serializable
data class ConversationCreateDto(
    @SerialName("participant_a") val participantA: String,
    @SerialName("participant_b") val participantB: String,
)

@Serializable
data class ConversationTypingPatchDto(
    @SerialName("a_typing_at") val aTypingAt: String? = null,
    @SerialName("b_typing_at") val bTypingAt: String? = null,
    @SerialName("a_unread") val aUnread: Int? = null,
    @SerialName("b_unread") val bUnread: Int? = null,
)

@Serializable
data class ConversationExpandDto(
    @SerialName("participant_a") val participantA: UserDto? = null,
    @SerialName("participant_b") val participantB: UserDto? = null,
)

@Serializable
data class ConversationDto(
    val id: String = "",
    @SerialName("participant_a") val participantA: String = "",
    @SerialName("participant_b") val participantB: String = "",
    @SerialName("last_message") val lastMessage: String = "",
    @SerialName("last_message_at") val lastMessageAt: String = "",
    @SerialName("last_sender") val lastSender: String = "",
    @SerialName("a_unread") val aUnread: Int = 0,
    @SerialName("b_unread") val bUnread: Int = 0,
    @SerialName("a_typing_at") val aTypingAt: String = "",
    @SerialName("b_typing_at") val bTypingAt: String = "",
    val created: String = "",
    val updated: String = "",
    val expand: ConversationExpandDto? = null,
)

@Serializable
data class MessageCreateDto(
    val conversation: String,
    val sender: String,
    @SerialName("client_msg_id") val clientMsgId: String,
    val body: String,
    @SerialName("reply_to") val replyTo: String? = null,
    val status: String = "sent",
)

@Serializable
data class MessageStatusPatchDto(
    val status: String,
    @SerialName("delivered_at") val deliveredAt: String? = null,
    @SerialName("read_at") val readAt: String? = null,
)

@Serializable
data class MessageDto(
    val id: String = "",
    val collectionId: String = "",
    val conversation: String = "",
    val sender: String = "",
    @SerialName("client_msg_id") val clientMsgId: String = "",
    val body: String = "",
    val attachment: String = "",
    @SerialName("reply_to") val replyTo: String = "",
    val status: String = "sent",
    @SerialName("delivered_at") val deliveredAt: String = "",
    @SerialName("read_at") val readAt: String = "",
    val created: String = "",
    val updated: String = "",
)

@Serializable
data class UserBlockCreateDto(
    val blocker: String,
    val blocked: String,
)

@Serializable
data class UserBlockDto(
    val id: String = "",
    val blocker: String = "",
    val blocked: String = "",
    val created: String = "",
)

@Serializable
data class UserReportCreateDto(
    val reporter: String,
    @SerialName("reported_user") val reportedUser: String,
    val conversation: String? = null,
    val reason: String,
    val details: String = "",
)

@Serializable
data class NotificationDto(
    val id: String = "",
    val user: String = "",
    val title: String = "",
    val body: String = "",
    val type: String = "system",
    @SerialName("reference_id") val referenceId: String = "",
    @SerialName("is_read") val isRead: Boolean = false,
    val created: String = "",
)

@Serializable
data class NotificationReadPatchDto(
    @SerialName("is_read") val isRead: Boolean = true,
)

@Serializable
data class SupportTicketCreateDto(
    val user: String,
    val subject: String,
    val category: String,
    val message: String,
    val status: String = "open",
)

@Serializable
data class SupportTicketDto(
    val id: String = "",
    val user: String = "",
    val subject: String = "",
    val category: String = "",
    val message: String = "",
    val status: String = "open",
    val created: String = "",
)

@Serializable
data class RealtimeSubscribeRequest(
    val clientId: String,
    val subscriptions: List<String>,
)

@Serializable
data class RealtimeConnectPayload(
    val clientId: String = "",
)

@Serializable
data class RealtimeRecordEvent(
    val action: String = "",
    val record: JsonElement? = null,
)
