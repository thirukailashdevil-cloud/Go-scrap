package com.zovial.goscrap.shared.models

import kotlinx.serialization.Serializable

@Serializable
enum class UserRole(val apiValue: String, val label: String) {
    CUSTOMER("CUSTOMER", "Customer"),
    PICKUP_AGENT("PICKUP_AGENT", "Pickup Agent"),
    ADMIN("ADMIN", "Admin");

    companion object {
        fun fromApi(raw: String?): UserRole = entries.firstOrNull {
            it.apiValue.equals(raw, ignoreCase = true)
        } ?: CUSTOMER
    }
}

@Serializable
data class ApiErrorDto(
    val statusCode: Int = 0,
    val code: String? = null,
    val message: String? = null,
    val error: String? = null,
)

@Serializable
data class HealthResponseDto(
    val status: String = "",
    val service: String = "",
    val database: String? = null,
    val timestamp: String = "",
)

@Serializable
data class AuthConfigResponseDto(
    val registrationOtpRequired: Boolean = false,
)

@Serializable
data class MessageResponseDto(
    val ok: Boolean = true,
    val message: String = "",
)

@Serializable
data class OkResponseDto(val ok: Boolean = true)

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
    val platform: String = "ios",
    val fcmToken: String? = null,
    val deviceInfo: String? = null,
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
data class RegisterRequestDto(
    val email: String,
    val password: String,
    val confirmPassword: String? = null,
    val fullName: String,
    val phone: String? = null,
    val termsAccepted: Boolean? = null,
    val deviceInfo: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val fcmToken: String? = null,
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
data class LoginRequestDto(
    val email: String,
    val password: String,
    val deviceInfo: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val fcmToken: String? = null,
)

@Serializable
data class AdminLoginRequestDto(
    val username: String? = null,
    val email: String? = null,
    val password: String,
    val deviceInfo: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val fcmToken: String? = null,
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
data class ForgotPasswordRequestDto(val email: String)

@Serializable
data class ResetPasswordRequestDto(
    val email: String,
    val code: String,
    val newPassword: String,
    val confirmPassword: String? = null,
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
data class RegisterDeviceTokenRequestDto(
    val fcmToken: String,
    val deviceId: String,
    val deviceName: String? = null,
    val platform: String = "ios",
    val appVersion: String? = null,
    val supportsDataNotifications: Boolean = true,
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
    val vehicleInfo: String? = null,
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
data class AgentRegistrationRequestDto(
    val id: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val dateOfBirth: String? = null,
    val currentAddress: String? = null,
    val aadhaarAddress: String? = null,
    val aadhaarMasked: String? = null,
    val vehicleInfo: String? = null,
    val hasProfilePhoto: Boolean = false,
    val hasAadhaarDoc: Boolean = false,
    val hasPanDoc: Boolean = false,
    val hasDrivingLicenseDoc: Boolean = false,
    val status: String = "PENDING",
    val emailVerified: Boolean = false,
    val submittedAt: String = "",
    val rejectionReason: String? = null,
    val correctionNotes: String? = null,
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
data class AgentRegistrationStatusDto(
    val exists: Boolean = false,
    val id: String? = null,
    val status: String = "NONE",
    val emailVerified: Boolean = false,
    val rejectionReason: String? = null,
    val correctionNotes: String? = null,
    val goScrapId: String? = null,
    val message: String = "",
)

@Serializable
data class ApproveAgentResponseDto(
    val request: AgentRegistrationRequestDto = AgentRegistrationRequestDto(),
    val agentUser: UserDto = UserDto(),
)

@Serializable
data class RejectAgentRequestDto(val rejectionReason: String)

@Serializable
data class RequestAgentCorrectionDto(val correctionNotes: String)

@Serializable
data class AgentSummaryDto(
    val id: String = "",
    val goScrapId: String = "",
    val email: String = "",
    val fullName: String = "",
    val phone: String? = null,
    val avatarUrl: String? = null,
    val isActive: Boolean = true,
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
data class PickupSlotDto(
    val id: String = "",
    val code: String = "",
    val label: String = "",
    val startHour: Int = 9,
    val endHour: Int = 12,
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
    val materialId: String = "",
    val estimatedWeightKg: Double = 0.0,
    val verifiedWeightKg: Double? = null,
    val unitRateApplied: Double = 0.0,
    val estimatedAmountInr: Double = 0.0,
    val verifiedAmountInr: Double? = null,
    val material: MaterialDto? = null,
)

@Serializable
data class PickupImageDto(
    val id: String = "",
    val category: String = "",
    val url: String = "",
    val caption: String? = null,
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
)

@Serializable
data class AssignPickupRequestDto(val agentId: String, val note: String? = null)

@Serializable
data class CancelPickupRequestDto(val reason: String? = null)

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
data class ComplaintDto(
    val id: String = "",
    val ticketCode: String = "",
    val subject: String = "",
    val description: String = "",
    val status: String = "OPEN",
    val adminResolution: String? = null,
    val createdAt: String = "",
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
    val userId: String = "",
    val user: UserDto? = null,
)

@Serializable
data class ChatMessageDto(
    val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val body: String = "",
    val messageType: String = "TEXT",
    val createdAt: String = "",
    val sender: UserDto? = null,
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
    val isMuted: Boolean = false,
)

@Serializable
data class SendMessageRequestDto(
    val body: String,
    val clientMsgId: String? = null,
    val replyToId: String? = null,
    val messageType: String = "TEXT",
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
data class UpdateUserStatusRequestDto(val isActive: Boolean)
