package com.zovial.goscrap.shared.repositories

import com.zovial.goscrap.shared.authentication.AuthSession
import com.zovial.goscrap.shared.authentication.SecureTokenStore
import com.zovial.goscrap.shared.authentication.createPlatformTokenStore
import com.zovial.goscrap.shared.config.GoScrapConfig
import com.zovial.goscrap.shared.models.*
import com.zovial.goscrap.shared.networking.GoScrapHttpClient
import com.zovial.goscrap.shared.validation.AuthValidation

class GoScrapAuthRepository(private val http: GoScrapHttpClient) {

    fun currentSession(): AuthSession {
        val access = http.tokenStore.getAccessToken()
        val refresh = http.tokenStore.getRefreshToken()
        val userRaw = http.tokenStore.getUserJson()
        if (access.isBlank() || userRaw.isBlank()) return AuthSession()
        val user = runCatching { http.json.decodeFromString<UserDto>(userRaw) }.getOrNull()
            ?: return AuthSession()
        return AuthSession.from(access, refresh, user)
    }

    suspend fun getAuthConfig(): AuthConfigResponseDto = http.get("auth/config")

    suspend fun checkHealth(): HealthResponseDto = http.get("health")

    suspend fun sendOtp(
        email: String,
        purpose: String,
        fullName: String? = null,
        phone: String? = null,
        password: String? = null,
        confirmPassword: String? = null,
        resend: Boolean = false,
    ): SendOtpResponseDto = http.post(
        if (resend) "auth/resend-otp" else "auth/send-otp",
        SendOtpRequestDto(
            email = AuthValidation.normalizeEmail(email),
            purpose = purpose,
            fullName = fullName?.trim()?.takeIf { it.isNotBlank() },
            phone = phone?.trim()?.takeIf { it.isNotBlank() },
            password = password?.takeIf { it.isNotBlank() },
            confirmPassword = confirmPassword?.takeIf { it.isNotBlank() },
        ),
    )

    suspend fun verifyOtp(
        email: String,
        otp: String,
        purpose: String,
        fullName: String? = null,
        phone: String? = null,
        password: String? = null,
        confirmPassword: String? = null,
        fcmToken: String? = null,
        deviceName: String? = null,
        platform: String = "ios",
    ): AuthSession {
        val resp: OtpVerifyResponseDto = http.post(
            "auth/verify-otp",
            VerifyOtpRequestDto(
                email = AuthValidation.normalizeEmail(email),
                otp = otp.trim(),
                purpose = purpose,
                fullName = fullName?.trim()?.takeIf { it.isNotBlank() },
                phone = phone?.trim()?.takeIf { it.isNotBlank() },
                password = password?.takeIf { it.isNotBlank() },
                confirmPassword = confirmPassword?.takeIf { it.isNotBlank() },
                deviceId = http.tokenStore.getOrCreateDeviceId(),
                deviceName = deviceName,
                platform = platform,
                fcmToken = fcmToken,
                deviceInfo = deviceName,
            ),
        )
        return persist(resp.accessToken, resp.refreshToken, resp.user)
    }

    suspend fun register(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
        deviceName: String? = null,
        fcmToken: String? = null,
    ): RegisterResponseDto {
        val resp: RegisterResponseDto = http.post(
            "auth/register",
            RegisterRequestDto(
                email = AuthValidation.normalizeEmail(email),
                password = password,
                confirmPassword = confirmPassword,
                fullName = fullName.trim(),
                phone = phone.trim().ifBlank { null },
                termsAccepted = true,
                deviceId = http.tokenStore.getOrCreateDeviceId(),
                deviceName = deviceName,
                deviceInfo = deviceName,
                fcmToken = fcmToken,
            ),
        )
        if (!resp.requiresOtpVerification && resp.accessToken.isNotBlank()) {
            persist(resp.accessToken, resp.refreshToken, resp.user)
        }
        return resp
    }

    suspend fun login(
        identifier: String,
        password: String,
        deviceName: String? = null,
        fcmToken: String? = null,
    ): AuthSession {
        val cleaned = identifier.trim()
        val normalized = if (cleaned.contains("@")) AuthValidation.normalizeEmail(cleaned) else cleaned
        val resp: AuthResponseDto = http.post(
            "auth/login",
            LoginRequestDto(
                email = normalized,
                password = password,
                deviceId = http.tokenStore.getOrCreateDeviceId(),
                deviceName = deviceName,
                deviceInfo = deviceName,
                fcmToken = fcmToken,
            ),
        )
        return persist(resp.accessToken, resp.refreshToken, resp.user)
    }

    suspend fun adminLogin(
        usernameOrEmail: String,
        password: String,
        deviceName: String? = null,
        fcmToken: String? = null,
    ): AuthSession {
        val cleaned = usernameOrEmail.trim()
        val resp: AuthResponseDto = http.post(
            "auth/admin/login",
            AdminLoginRequestDto(
                username = if (cleaned.contains("@")) null else cleaned,
                email = if (cleaned.contains("@")) AuthValidation.normalizeEmail(cleaned) else null,
                password = password,
                deviceId = http.tokenStore.getOrCreateDeviceId(),
                deviceName = deviceName,
                deviceInfo = deviceName,
                fcmToken = fcmToken,
            ),
        )
        return persist(resp.accessToken, resp.refreshToken, resp.user)
    }

    suspend fun forgotPassword(email: String): MessageResponseDto =
        http.post("auth/forgot-password", ForgotPasswordRequestDto(AuthValidation.normalizeEmail(email)))

    suspend fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
        confirmPassword: String,
    ): MessageResponseDto = http.post(
        "auth/reset-password",
        ResetPasswordRequestDto(
            email = AuthValidation.normalizeEmail(email),
            code = code.trim(),
            newPassword = newPassword,
            confirmPassword = confirmPassword,
        ),
    )

    suspend fun submitAgentApplication(request: CreateAgentRequestDto): AgentRegistrationRequestDto =
        http.post(
            "agent-registration/request",
            request.copy(
                email = AuthValidation.normalizeEmail(request.email),
                fullName = request.fullName.trim(),
                phone = request.phone.trim(),
            ),
        )

    suspend fun getAgentApplicationStatus(email: String): AgentRegistrationStatusDto =
        http.get("agent-registration/status", mapOf("email" to AuthValidation.normalizeEmail(email)))

    suspend fun registerPushDevice(
        fcmToken: String,
        deviceName: String? = null,
        appVersion: String? = null,
        platform: String = "ios",
    ): OkResponseDto = http.post(
        "notifications/devices/register",
        RegisterDeviceTokenRequestDto(
            fcmToken = fcmToken,
            deviceId = http.tokenStore.getOrCreateDeviceId(),
            deviceName = deviceName,
            platform = platform,
            appVersion = appVersion,
            supportsDataNotifications = true,
        ),
    )

    suspend fun me(): UserDto {
        val user: UserDto = http.get("users/me")
        http.tokenStore.saveUserJson(http.json.encodeToString(user))
        return user
    }

    suspend fun updateProfile(fullName: String, phone: String): UserDto {
        val user: UserDto = http.patch(
            "users/me",
            UpdateProfileRequestDto(
                fullName = fullName.trim(),
                phone = phone.trim().ifBlank { null },
            ),
        )
        http.tokenStore.saveUserJson(http.json.encodeToString(user))
        return user
    }

    suspend fun logout() {
        val refresh = http.tokenStore.getRefreshToken()
        val deviceId = http.tokenStore.getOrCreateDeviceId()
        runCatching {
            http.delete<OkResponseDto>("notifications/devices/current", mapOf("deviceId" to deviceId))
        }
        runCatching {
            http.post<OkResponseDto>(
                "auth/logout",
                LogoutRequestDto(
                    refreshToken = refresh.ifBlank { null },
                    deviceId = deviceId,
                ),
            )
        }
        http.tokenStore.clear()
    }

    private fun persist(accessToken: String, refreshToken: String, user: UserDto): AuthSession {
        http.tokenStore.saveTokens(accessToken, refreshToken)
        http.tokenStore.saveUserJson(http.json.encodeToString(user))
        return AuthSession.from(accessToken, refreshToken, user)
    }
}

class GoScrapCatalogRepository(private val http: GoScrapHttpClient) {
    suspend fun materials(all: Boolean = false): List<MaterialDto> =
        http.get("catalog/materials", mapOf("all" to if (all) "true" else null))

    suspend fun slots(): List<PickupSlotDto> = http.get("catalog/slots")

    suspend fun serviceAreas(): List<ServiceAreaDto> = http.get("catalog/service-areas")

    suspend fun addresses(): List<AddressDto> = http.get("addresses")

    suspend fun createAddress(request: CreateAddressRequestDto): AddressDto =
        http.post("addresses", request)
}

class GoScrapPickupRepository(private val http: GoScrapHttpClient) {
    suspend fun createPickup(request: CreatePickupRequestDto): PickupDto =
        http.post("pickups", request)

    suspend fun myPickups(): List<PickupDto> = http.get("pickups/my")

    suspend fun assignedPickups(status: String? = null): List<PickupDto> =
        http.get("pickups/assigned", mapOf("status" to status))

    suspend fun allPickups(status: String? = null): List<PickupDto> =
        http.get("pickups", mapOf("status" to status))

    suspend fun detail(pickupId: String): PickupDto = http.get("pickups/$pickupId")

    suspend fun cancel(pickupId: String, reason: String? = null): PickupDto =
        http.patch("pickups/$pickupId/cancel", CancelPickupRequestDto(reason))

    suspend fun assign(pickupId: String, agentId: String, note: String? = null): PickupDto =
        http.patch("pickups/$pickupId/assign", AssignPickupRequestDto(agentId, note))

    suspend fun accept(pickupId: String): PickupDto = http.patch("pickups/$pickupId/accept")

    suspend fun start(pickupId: String): PickupDto = http.patch("pickups/$pickupId/start")

    suspend fun verify(pickupId: String, request: VerifyPickupRequestDto): PickupDto =
        http.patch("pickups/$pickupId/verify", request)

    suspend fun complete(pickupId: String): PickupDto = http.patch("pickups/$pickupId/complete")

    suspend fun myComplaints(): List<ComplaintDto> = http.get("complaints/my")

    suspend fun allComplaints(): List<ComplaintDto> = http.get("complaints")

    suspend fun createComplaint(request: CreateComplaintRequestDto): ComplaintDto =
        http.post("complaints", request)

    suspend fun resolveComplaint(id: String, resolution: String): ComplaintDto =
        http.patch("complaints/$id/resolve", ResolveComplaintRequestDto(resolution))
}

class GoScrapAdminRepository(private val http: GoScrapHttpClient) {
    suspend fun dashboard(): AdminDashboardDto = http.get("admin/dashboard")

    suspend fun users(role: String? = null, query: String? = null): List<UserDto> =
        http.get("admin/users", mapOf("role" to role, "q" to query))

    suspend fun agentsSummary(): List<AgentSummaryDto> = http.get("admin/agents/summary")

    suspend fun createStaffUser(request: CreateStaffUserRequestDto): UserDto =
        http.post("admin/users", request)

    suspend fun updateUserStatus(userId: String, isActive: Boolean): UserDto =
        http.patch("admin/users/$userId/status", UpdateUserStatusRequestDto(isActive))

    suspend fun agentRequests(status: String? = null): List<AgentRegistrationRequestDto> =
        http.get("admin/agent-requests", mapOf("status" to status))

    suspend fun agentRequestDocuments(requestId: String): AgentSignedDocsResponseDto =
        http.get("admin/agent-requests/$requestId/documents")

    suspend fun approveAgentRequest(requestId: String): ApproveAgentResponseDto =
        http.post("admin/agent-requests/$requestId/approve")

    suspend fun rejectAgentRequest(requestId: String, reason: String): AgentRegistrationRequestDto =
        http.post("admin/agent-requests/$requestId/reject", RejectAgentRequestDto(reason))

    suspend fun requestAgentCorrection(requestId: String, notes: String): AgentRegistrationRequestDto =
        http.post("admin/agent-requests/$requestId/request-correction", RequestAgentCorrectionDto(notes))
}

class GoScrapChatRepository(private val http: GoScrapHttpClient) {
    suspend fun conversations(): List<ChatConversationDto> = http.get("chat/conversations")

    suspend fun messages(conversationId: String, limit: Int = 50): List<ChatMessageDto> =
        http.get("chat/conversations/$conversationId/messages", mapOf("limit" to limit.toString()))

    suspend fun sendMessage(conversationId: String, body: String): ChatMessageDto =
        http.post(
            "chat/conversations/$conversationId/messages",
            SendMessageRequestDto(body = body.trim()),
        )

    suspend fun markRead(conversationId: String): OkResponseDto =
        http.post("chat/conversations/$conversationId/read")
}

class GoScrapNotificationRepository(private val http: GoScrapHttpClient) {
    suspend fun list(): List<NotificationDto> = http.get("notifications")

    suspend fun markRead(id: String): OkResponseDto = http.patch("notifications/$id/read")

    suspend fun markAllRead(): OkResponseDto = http.patch("notifications/read-all")
}

/**
 * Single cross-platform entry point exposed to iOS (SwiftUI) and future shared Android screens.
 */
class GoScrapSdk(
    baseUrl: String = GoScrapConfig.DEFAULT_API_BASE_URL,
    tokenStore: SecureTokenStore = createPlatformTokenStore(),
) {
    val http = GoScrapHttpClient(baseUrl = baseUrl, tokenStore = tokenStore)
    val auth = GoScrapAuthRepository(http)
    val catalog = GoScrapCatalogRepository(http)
    val pickups = GoScrapPickupRepository(http)
    val admin = GoScrapAdminRepository(http)
    val chat = GoScrapChatRepository(http)
    val notifications = GoScrapNotificationRepository(http)
}
