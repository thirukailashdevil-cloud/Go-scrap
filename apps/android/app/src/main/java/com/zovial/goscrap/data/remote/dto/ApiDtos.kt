package com.zovial.goscrap.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class HealthResponseDto(
    val status: String = "",
    val service: String = "",
    val timestamp: String = "",
)

@Serializable
data class AppVersionResponseDto(
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val apkUrl: String = "",
    val forceUpdate: Boolean = false,
    val releaseNotes: String = "",
    val sha256: String? = null,
)

@Serializable
data class UserDto(
    val id: String = "",
    val goScrapId: String = "",
    val username: String? = null,
    val email: String = "",
    val fullName: String = "",
    val phone: String? = null,
    val role: String = "CUSTOMER",
    val isEmailVerified: Boolean = false,
    val showOnlineStatus: Boolean = true,
    val showLastSeen: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val avatarUrl: String? = null,
    val isActive: Boolean = true,
    val isOnline: Boolean = false,
    val lastSeenAt: String? = null,
    val createdAt: String = "",
)

@Serializable
data class SavedAccountEntry(
    val email: String,
    val fullName: String,
    val goScrapId: String = "",
    val role: String = "CUSTOMER",
    val avatarUrl: String = "",
)

@Serializable
data class AuthResponseDto(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresIn: String = "",
    val user: UserDto = UserDto(),
)

@Serializable
data class SendOtpRequestDto(
    val email: String,
    val purpose: String,
    val fullName: String? = null,
    val phone: String? = null,
    val password: String? = null,
    val confirmPassword: String? = null,
)

@Serializable
data class OtpVerifyResponseDto(
    val ok: Boolean = true,
    val requiresApproval: Boolean = false,
    val email: String = "",
    val verificationToken: String? = null,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresIn: String = "",
    val user: UserDto = UserDto(),
)

@Serializable
data class SendOtpResponseDto(
    val ok: Boolean = true,
    val message: String = "",
    val expiresInSeconds: Int = 300,
    val resendCooldownSeconds: Int = 60,
)

@Serializable
data class VerifyOtpRequestDto(
    val email: String,
    val otp: String,
    val purpose: String,
    val fullName: String? = null,
    val phone: String? = null,
    val password: String? = null,
    val confirmPassword: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val platform: String = "android",
    val fcmToken: String? = null,
    val deviceInfo: String? = "Android",
)

@Serializable
data class AuthConfigResponseDto(
    val registrationOtpRequired: Boolean = false,
)

@Serializable
data class RegisterResponseDto(
    val requiresOtpVerification: Boolean = false,
    val ok: Boolean = true,
    val message: String = "",
    val expiresInSeconds: Int = 300,
    val resendCooldownSeconds: Int = 60,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresIn: String = "",
    val user: UserDto = UserDto(),
)

@Serializable
data class RegisterRequestDto(
    val email: String,
    val password: String,
    val fullName: String,
    val phone: String? = null,
    val deviceInfo: String? = "Android",
)

@Serializable
data class LoginRequestDto(
    val email: String,
    val password: String,
    val deviceInfo: String? = "Android",
    val deviceId: String? = null,
    val deviceName: String? = null,
    val fcmToken: String? = null,
)

@Serializable
data class AdminLoginRequestDto(
    val username: String? = null,
    val email: String? = null,
    val password: String,
    val deviceInfo: String? = "Android",
    val deviceId: String? = null,
    val deviceName: String? = null,
    val fcmToken: String? = null,
)

@Serializable
data class ForgotPasswordRequestDto(
    val email: String,
)

@Serializable
data class ResetPasswordRequestDto(
    val email: String,
    val code: String,
    val newPassword: String,
    val confirmPassword: String? = null,
)

@Serializable
data class MessageResponseDto(
    val ok: Boolean = true,
    val message: String = "",
)

@Serializable
data class AgentDocUploadResponseDto(
    val ok: Boolean = true,
    val docType: String = "",
    val storageKey: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0,
)

@Serializable
data class AgentSignedDocsResponseDto(
    val expiresInSeconds: Int = 300,
    val aadhaarMasked: String? = null,
    val profilePhotoUrl: String? = null,
    val aadhaarDocUrl: String? = null,
    val panDocUrl: String? = null,
    val drivingLicenseDocUrl: String? = null,
)

@Serializable
data class AgentApprovalHistoryEntryDto(
    val action: String = "",
    val actorId: String? = null,
    val reason: String? = null,
    val at: String = "",
)

@Serializable
data class AgentSummaryDto(
    val id: String = "",
    val goScrapId: String = "",
    val email: String = "",
    val fullName: String = "",
    val phone: String? = null,
    val avatarUrl: String? = null,
    val isActive: Boolean = true,
    val isOnline: Boolean = false,
    val lastSeenAt: String? = null,
    val createdAt: String = "",
    val activeWorkload: Int = 0,
    val total: Int = 0,
    val assigned: Int = 0,
    val accepted: Int = 0,
    val inProgress: Int = 0,
    val verified: Int = 0,
    val completed: Int = 0,
    val cancelled: Int = 0,
)

@Serializable
data class CreateAgentRequestDto(
    val fullName: String,
    val email: String,
    val phone: String,
    val password: String,
    val confirmPassword: String? = null,
    val dateOfBirth: String? = null,
    val addressLine1: String? = null,
    val currentAddress: String? = null,
    val aadhaarAddress: String? = null,
    val aadhaarNumber: String? = null,
    val city: String? = null,
    val state: String? = null,
    val pincode: String? = null,
    val vehicleInfo: String? = null,
    val governmentIdNumber: String? = null,
    val profilePhotoKey: String? = null,
    val aadhaarDocKey: String? = null,
    val panDocKey: String? = null,
    val drivingLicenseDocKey: String? = null,
    val fcmToken: String? = null,
    val applicationDetails: String? = null,
    val verificationToken: String? = null,
    val otp: String? = null,
    val termsAccepted: Boolean = true,
)

@Serializable
data class AgentReviewedByDto(
    val id: String = "",
    val fullName: String = "",
    val username: String? = null,
)

@Serializable
data class AgentCreatedUserSummaryDto(
    val id: String = "",
    val goScrapId: String = "",
    val email: String = "",
    val role: String = "PICKUP_AGENT",
    val isActive: Boolean = true,
)

@Serializable
data class AgentRegistrationRequestDto(
    val id: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val dateOfBirth: String? = null,
    val addressLine1: String? = null,
    val currentAddress: String? = null,
    val aadhaarAddress: String? = null,
    val aadhaarMasked: String? = null,
    val city: String? = null,
    val state: String? = null,
    val pincode: String? = null,
    val vehicleInfo: String? = null,
    val governmentIdNumber: String? = null,
    val hasProfilePhoto: Boolean = false,
    val hasAadhaarDoc: Boolean = false,
    val hasPanDoc: Boolean = false,
    val hasDrivingLicenseDoc: Boolean = false,
    val approvalHistory: List<AgentApprovalHistoryEntryDto> = emptyList(),
    val documentUrls: List<String> = emptyList(),
    val applicationDetails: String? = null,
    val status: String = "PENDING",
    val emailVerified: Boolean = false,
    val submittedAt: String = "",
    val reviewedAt: String? = null,
    val reviewedById: String? = null,
    val reviewedBy: AgentReviewedByDto? = null,
    val rejectionReason: String? = null,
    val correctionNotes: String? = null,
    val createdUserId: String? = null,
    val createdUser: AgentCreatedUserSummaryDto? = null,
)

@Serializable
data class AgentRegistrationStatusDto(
    val exists: Boolean = false,
    val id: String? = null,
    val status: String = "NONE",
    val emailVerified: Boolean = false,
    val submittedAt: String? = null,
    val reviewedAt: String? = null,
    val rejectionReason: String? = null,
    val correctionNotes: String? = null,
    val goScrapId: String? = null,
    val message: String = "",
)

@Serializable
data class RequestAgentCorrectionDto(
    val correctionNotes: String,
)

@Serializable
data class ApproveAgentResponseDto(
    val request: AgentRegistrationRequestDto = AgentRegistrationRequestDto(),
    val agentUser: UserDto = UserDto(),
)

@Serializable
data class RejectAgentRequestDto(
    val rejectionReason: String,
)

@Serializable
data class RefreshRequestDto(
    val refreshToken: String,
    val deviceId: String? = null,
)

@Serializable
data class LogoutRequestDto(
    val refreshToken: String? = null,
    val deviceId: String? = null,
    val fcmToken: String? = null,
)

@Serializable
data class UpdateProfileRequestDto(
    val fullName: String? = null,
    val phone: String? = null,
    val showOnlineStatus: Boolean? = null,
    val showLastSeen: Boolean? = null,
    val notificationsEnabled: Boolean? = null,
)

@Serializable
data class UpdateFcmTokenRequestDto(
    val fcmToken: String,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val platform: String = "android",
    val appVersion: String? = null,
    val supportsDataNotifications: Boolean = true,
)

@Serializable
data class RegisterDeviceTokenRequestDto(
    val fcmToken: String,
    val deviceId: String,
    val deviceName: String? = null,
    val platform: String = "android",
    val appVersion: String? = null,
    val supportsDataNotifications: Boolean = true,
)

@Serializable
data class PublicCustomerProfileDto(
    val id: String = "",
    val goScrapId: String = "",
    val fullName: String = "",
    val avatarUrl: String? = null,
    val isOnline: Boolean = false,
    val lastSeenAt: String? = null,
    val isSelf: Boolean = false,
    val isBlocked: Boolean = false,
    val hasBlockedMe: Boolean = false,
)

@Serializable
data class BlockedUserEntryDto(
    val blockedAt: String = "",
    val user: PublicCustomerProfileDto = PublicCustomerProfileDto(),
)

@Serializable
data class ReportUserRequestDto(
    val reason: String,
    val details: String? = null,
    val conversationId: String? = null,
)

@Serializable
data class AddressDto(
    val id: String = "",
    val userId: String = "",
    val label: String = "Home",
    val addressLine1: String = "",
    val addressLine2: String? = null,
    val landmark: String? = null,
    val city: String = "",
    val state: String = "Tamil Nadu",
    val pincode: String = "",
    val isDefault: Boolean = false,
)

@Serializable
data class CreateAddressRequestDto(
    val label: String = "Home",
    val addressLine1: String,
    val addressLine2: String? = null,
    val landmark: String? = null,
    val city: String,
    val state: String = "Tamil Nadu",
    val pincode: String,
    val isDefault: Boolean = true,
)

@Serializable
data class MaterialCategoryDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val description: String? = null,
)

@Serializable
data class MaterialDto(
    val id: String = "",
    val categoryId: String = "",
    val code: String = "",
    val name: String = "",
    val unit: String = "KG",
    val shortNote: String = "",
    val preparationDetail: String = "",
    val baseRatePerUnit: Double = 0.0,
    val minWeightKg: Double = 1.0,
    val isActive: Boolean = true,
    val category: MaterialCategoryDto? = null,
)

@Serializable
data class UpsertMaterialRequestDto(
    val categoryId: String,
    val code: String,
    val name: String,
    val unit: String = "KG",
    val shortNote: String,
    val preparationDetail: String,
    val baseRatePerUnit: Double,
    val minWeightKg: Double = 1.0,
    val isActive: Boolean = true,
)

@Serializable
data class PickupSlotDto(
    val id: String = "",
    val code: String = "",
    val label: String = "",
    val startHour: Int = 9,
    val endHour: Int = 12,
    val maxCapacity: Int = 25,
    val isActive: Boolean = true,
)

@Serializable
data class ServiceAreaDto(
    val id: String = "",
    val name: String = "",
    val city: String = "",
    val pincode: String = "",
    val isActive: Boolean = true,
)

@Serializable
data class EstimateItemRequestDto(
    val materialId: String,
    val estimatedWeightKg: Double,
)

@Serializable
data class EstimateRequestDto(
    val items: List<EstimateItemRequestDto>,
    val pincode: String? = null,
)

@Serializable
data class EstimateResponseDto(
    val totalWeightKg: Double = 0.0,
    val totalEstimatedInr: Double = 0.0,
)

@Serializable
data class PickupItemRequestDto(
    val materialId: String,
    val estimatedWeightKg: Double,
    val notes: String? = null,
)

@Serializable
data class CreatePickupRequestDto(
    val addressId: String? = null,
    val addressSnapshot: String? = null,
    val citySnapshot: String? = null,
    val pincodeSnapshot: String? = null,
    val slotId: String? = null,
    val timeWindowLabel: String? = null,
    val scheduledDate: String,
    val customerNotes: String? = null,
    val items: List<PickupItemRequestDto>,
)

@Serializable
data class PickupItemDto(
    val id: String = "",
    val pickupId: String = "",
    val materialId: String = "",
    val estimatedWeightKg: Double = 0.0,
    val verifiedWeightKg: Double? = null,
    val unitRateApplied: Double = 0.0,
    val estimatedAmountInr: Double = 0.0,
    val verifiedAmountInr: Double? = null,
    val notes: String? = null,
    val material: MaterialDto? = null,
)

@Serializable
data class PickupImageDto(
    val id: String = "",
    val pickupId: String = "",
    val category: String = "",
    val url: String = "",
    val caption: String? = null,
    val createdAt: String = "",
)

@Serializable
data class PickupStatusHistoryDto(
    val id: String = "",
    val fromStatus: String? = null,
    val toStatus: String = "",
    val note: String? = null,
    val createdAt: String = "",
)

@Serializable
data class ReviewDto(
    val id: String = "",
    val pickupId: String = "",
    val rating: Int = 5,
    val comment: String? = null,
    val createdAt: String = "",
)

@Serializable
data class PickupDto(
    val id: String = "",
    val pickupCode: String = "",
    val customerId: String = "",
    val assignedAgentId: String? = null,
    val addressSnapshot: String = "",
    val citySnapshot: String = "",
    val pincodeSnapshot: String = "",
    val scheduledDate: String = "",
    val timeWindowLabel: String = "",
    val status: String = "PENDING",
    val estimatedTotalWeightKg: Double = 0.0,
    val estimatedValueInr: Double = 0.0,
    val verifiedTotalWeightKg: Double? = null,
    val finalAssessedValueInr: Double? = null,
    val customerNotes: String? = null,
    val agentNotes: String? = null,
    val cancelReason: String? = null,
    val createdAt: String = "",
    val customer: UserDto? = null,
    val assignedAgent: UserDto? = null,
    val items: List<PickupItemDto> = emptyList(),
    val images: List<PickupImageDto> = emptyList(),
    val statusHistory: List<PickupStatusHistoryDto> = emptyList(),
    val review: ReviewDto? = null,
)

@Serializable
data class CancelPickupRequestDto(val reason: String? = null)

@Serializable
data class AssignPickupRequestDto(val agentId: String, val note: String? = null)

@Serializable
data class VerifyItemRequestDto(
    val pickupItemId: String,
    val verifiedWeightKg: Double,
    val notes: String? = null,
)

@Serializable
data class VerifyPickupRequestDto(
    val items: List<VerifyItemRequestDto>,
    val agentNotes: String? = null,
)

@Serializable
data class CreateReviewRequestDto(
    val rating: Int,
    val comment: String? = null,
)

@Serializable
data class ComplaintDto(
    val id: String = "",
    val ticketCode: String = "",
    val userId: String = "",
    val pickupId: String? = null,
    val subject: String = "",
    val description: String = "",
    val status: String = "OPEN",
    val adminResolution: String? = null,
    val createdAt: String = "",
    val user: UserDto? = null,
    val pickup: PickupDto? = null,
)

@Serializable
data class CreateComplaintRequestDto(
    val pickupId: String? = null,
    val subject: String,
    val description: String,
)

@Serializable
data class ResolveComplaintRequestDto(
    val adminResolution: String,
    val status: String = "RESOLVED",
)

@Serializable
data class NotificationDto(
    val id: String = "",
    val userId: String = "",
    val type: String = "",
    val title: String = "",
    val body: String = "",
    val isRead: Boolean = false,
    val createdAt: String = "",
)

@Serializable
data class ChatParticipantDto(
    val id: String = "",
    val conversationId: String = "",
    val userId: String = "",
    val roleInChat: String = "MEMBER",
    val lastReadAt: String? = null,
    val user: UserDto? = null,
)

@Serializable
data class ChatAttachmentDto(
    val id: String = "",
    val messageId: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Int = 0,
    val url: String = "",
)

@Serializable
data class ChatMessageReadDto(
    val id: String = "",
    val messageId: String = "",
    val userId: String = "",
    val readAt: String = "",
)

@Serializable
data class ChatReplySenderDto(
    val id: String = "",
    val fullName: String = "",
)

@Serializable
data class ChatReplyPreviewDto(
    val id: String = "",
    val body: String = "",
    val messageType: String = "TEXT",
    val sender: ChatReplySenderDto? = null,
)

@Serializable
data class ChatReactionDto(
    val id: String = "",
    val messageId: String = "",
    val userId: String = "",
    val emoji: String = "",
)

@Serializable
data class ChatMessageDto(
    val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val clientMsgId: String? = null,
    val replyToId: String? = null,
    val replyTo: ChatReplyPreviewDto? = null,
    val body: String = "",
    val messageType: String = "TEXT",
    val deliveredAt: String? = null,
    val editedAt: String? = null,
    val deletedAt: String? = null,
    val isStarred: Boolean = false,
    val createdAt: String = "",
    val sender: UserDto? = null,
    val attachments: List<ChatAttachmentDto> = emptyList(),
    val reads: List<ChatMessageReadDto> = emptyList(),
    val reactions: List<ChatReactionDto> = emptyList(),
)

@Serializable
data class ChatConversationDto(
    val id: String = "",
    val pickupId: String? = null,
    val type: String = "PICKUP_CHAT",
    val title: String? = null,
    val lastMessageAt: String? = null,
    val participants: List<ChatParticipantDto> = emptyList(),
    val lastMessage: ChatMessageDto? = null,
    val unreadCount: Int = 0,
    val isBlocked: Boolean = false,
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
    val pickup: PickupDto? = null,
)

@Serializable
data class PinConversationRequestDto(val isPinned: Boolean)

@Serializable
data class ArchiveConversationRequestDto(val isArchived: Boolean)

@Serializable
data class FavouriteConversationRequestDto(val isFavourite: Boolean)

@Serializable
data class UpdateConversationPreferencesRequestDto(
    val mediaVisibility: String? = null,
    val wallpaperKey: String? = null,
    val messageTone: String? = null,
    val messageVibrate: Boolean? = null,
    val callTone: String? = null,
    val callVibrate: Boolean? = null,
)

@Serializable
data class UpdateConversationPreferencesResponseDto(
    val ok: Boolean = true,
    val conversationId: String = "",
    val isFavourite: Boolean = false,
    val mediaVisibility: String = "DEFAULT",
    val wallpaperKey: String = "DEFAULT",
    val messageTone: String? = null,
    val messageVibrate: Boolean = true,
    val callTone: String? = null,
    val callVibrate: Boolean = true,
)

@Serializable
data class MediaItemDto(
    val id: String = "",
    val messageId: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0,
    val url: String = "",
    val domain: String = "",
    val title: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val createdAt: String = "",
)

@Serializable
data class ConversationMediaResponseDto(
    val category: String = "PHOTOS",
    val items: List<MediaItemDto> = emptyList(),
)

@Serializable
data class ConversationStorageResponseDto(
    val conversationId: String = "",
    val totalBytes: Long = 0,
    val itemCount: Int = 0,
    val items: List<MediaItemDto> = emptyList(),
)

@Serializable
data class CustomFilterDto(
    val id: String = "",
    val name: String = "",
    val conversationIds: List<String> = emptyList(),
    val createdAt: String = "",
)

@Serializable
data class CreateCustomFilterRequestDto(
    val name: String,
    val conversationIds: List<String> = emptyList(),
)

@Serializable
data class LinkPreviewDto(
    val url: String = "",
    val domain: String = "",
    val title: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val siteName: String = "",
)

@Serializable
data class StickerItemDto(
    val id: String = "",
    val code: String = "",
    val label: String = "",
    val mimeType: String = "image/png",
    val url: String = "",
)

@Serializable
data class StickerPackDto(
    val id: String = "",
    val slug: String = "",
    val title: String = "",
    val stickers: List<StickerItemDto> = emptyList(),
)

@Serializable
data class StickerPacksResponseDto(
    val packs: List<StickerPackDto> = emptyList(),
)

@Serializable
data class IceServerDto(
    val urls: List<String> = emptyList(),
    val username: String? = null,
    val credential: String? = null,
)

@Serializable
data class CallIceConfigResponseDto(
    val iceServers: List<IceServerDto> = emptyList(),
    val hasTurnServer: Boolean = false,
)

@Serializable
data class EditMessageRequestDto(val body: String)

@Serializable
data class ToggleReactionRequestDto(val emoji: String)

@Serializable
data class ToggleReactionResponseDto(
    val ok: Boolean = true,
    val conversationId: String = "",
    val messageId: String = "",
    val reactions: List<ChatReactionDto> = emptyList(),
)

@Serializable
data class ToggleStarResponseDto(
    val ok: Boolean = true,
    val messageId: String = "",
    val isStarred: Boolean = false,
)

@Serializable
data class ForwardMessageRequestDto(val targetConversationId: String)

@Serializable
data class MuteConversationRequestDto(
    val isMuted: Boolean,
    val mutedUntil: String? = null,
)

@Serializable
data class MuteConversationResponseDto(
    val ok: Boolean = true,
    val conversationId: String = "",
    val isMuted: Boolean = false,
    val mutedUntil: String? = null,
)

@Serializable
data class UnreadConversationSummaryDto(
    val conversationId: String = "",
    val type: String = "DIRECT",
    val title: String = "",
    val isGroup: Boolean = false,
    val unreadCount: Int = 0,
    val isMuted: Boolean = false,
    val mutedUntil: String? = null,
    val lastMessageBody: String = "",
    val lastMessageType: String? = null,
    val lastMessageAt: String? = null,
    val lastSenderId: String? = null,
    val lastSenderName: String? = null,
    val lastSenderAvatarUrl: String? = null,
    val conversationAvatarUrl: String? = null,
)

@Serializable
data class UnreadSummaryResponseDto(
    val totalUnreadMessages: Int = 0,
    val unreadConversationsCount: Int = 0,
    val conversations: List<UnreadConversationSummaryDto> = emptyList(),
)

@Serializable
data class CreateConversationRequestDto(
    val pickupId: String? = null,
    val recipientUserId: String? = null,
    val goScrapId: String? = null,
    val type: String? = null,
    val title: String? = null,
)

@Serializable
data class CreateDirectConversationRequestDto(
    val recipientUserId: String? = null,
    val goScrapId: String? = null,
)

@Serializable
data class SendMessageRequestDto(
    val body: String,
    val clientMsgId: String? = null,
    val replyToId: String? = null,
    val messageType: String? = "TEXT",
)

@Serializable
data class AdminDashboardDto(
    val totalUsers: Int = 0,
    val totalCustomers: Int = 0,
    val totalAgents: Int = 0,
    val totalPickups: Int = 0,
    val pendingPickups: Int = 0,
    val assignedPickups: Int = 0,
    val activePickups: Int = 0,
    val completedPickups: Int = 0,
    val cancelledPickups: Int = 0,
    val openComplaints: Int = 0,
    val pendingAgentRequests: Int = 0,
    val approvedAgentRequests: Int = 0,
    val rejectedAgentRequests: Int = 0,
    val totalVerifiedWeightKg: Double = 0.0,
    val totalAssessedValueInr: Double = 0.0,
)

@Serializable
data class CreateStaffUserRequestDto(
    val email: String,
    val password: String,
    val fullName: String,
    val phone: String? = null,
    val role: String = "PICKUP_AGENT",
)

@Serializable
data class UpdateUserStatusRequestDto(
    val isActive: Boolean,
)

@Serializable
data class AuditLogDto(
    val id: String = "",
    val action: String = "",
    val entityType: String = "",
    val entityId: String? = null,
    val createdAt: String = "",
    val actor: UserDto? = null,
)

@Serializable
data class OkResponseDto(val ok: Boolean = true)
