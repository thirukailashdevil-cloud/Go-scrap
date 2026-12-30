package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class AuthRepository(
    private val context: Context,
    private val api: GoScrapApi,
    private val sessionStore: SessionStore,
    private val db: GoScrapDatabase,
) {
    val sessionFlow: Flow<UserSession> = sessionStore.sessionFlow

    private fun deviceName(): String =
        listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Android Device" }

    private suspend fun fetchFcmTokenOrNull(): String? = runCatching {
        FirebaseMessaging.getInstance().token.await()
    }.getOrNull()?.takeIf { it.isNotBlank() }

    suspend fun checkHealth(): Result<String> = runCatching {
        val res = api.health()
        "${res.service} (${res.status})"
    }

    suspend fun isRegistrationOtpRequired(): Boolean = runCatching {
        api.authConfig().registrationOtpRequired
    }.recoverCatching {
        kotlinx.coroutines.delay(1500)
        api.authConfig().registrationOtpRequired
    }.getOrDefault(false)

    suspend fun sendOtp(
        email: String,
        purpose: String,
        fullName: String? = null,
        phone: String? = null,
        password: String? = null,
        confirmPassword: String? = null,
        useResendEndpoint: Boolean = false,
    ): Result<SendOtpResponseDto> = runCatching {
        val body = SendOtpRequestDto(
            email = email.trim().lowercase(),
            purpose = purpose,
            fullName = fullName?.trim()?.takeIf { it.isNotBlank() },
            phone = phone?.trim()?.takeIf { it.isNotBlank() },
            password = password?.takeIf { it.isNotBlank() },
            confirmPassword = confirmPassword?.takeIf { it.isNotBlank() },
        )
        if (useResendEndpoint) api.resendOtp(body) else api.sendOtp(body)
    }

    suspend fun verifyOtp(
        email: String,
        otp: String,
        purpose: String,
        fullName: String? = null,
        phone: String? = null,
        password: String? = null,
        confirmPassword: String? = null,
    ): Result<UserDto> = runCatching {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val fcmToken = fetchFcmTokenOrNull()
        val resp = api.verifyOtp(
            VerifyOtpRequestDto(
                email = email.trim().lowercase(),
                otp = otp.trim(),
                purpose = purpose,
                fullName = fullName?.trim()?.takeIf { it.isNotBlank() },
                phone = phone?.trim()?.takeIf { it.isNotBlank() },
                password = password?.takeIf { it.isNotBlank() },
                confirmPassword = confirmPassword?.takeIf { it.isNotBlank() },
                deviceId = deviceId,
                deviceName = deviceName(),
                fcmToken = fcmToken,
                deviceInfo = deviceName(),
            ),
        )
        if (resp.accessToken.isBlank()) {
            error("Verification did not return an authenticated session.")
        }
        val auth = AuthResponseDto(
            accessToken = resp.accessToken,
            refreshToken = resp.refreshToken,
            expiresIn = resp.expiresIn,
            user = resp.user,
        )
        persistAuth(auth)
        registerAuthenticatedDevice()
        resp.user
    }

    suspend fun forgotPassword(email: String): Result<MessageResponseDto> = runCatching {
        api.forgotPassword(ForgotPasswordRequestDto(email = email.trim().lowercase()))
    }

    suspend fun resetPassword(
        email: String,
        code: String,
        newPassword: String,
        confirmPassword: String,
    ): Result<MessageResponseDto> = runCatching {
        api.resetPassword(
            ResetPasswordRequestDto(
                email = email.trim().lowercase(),
                code = code.trim(),
                newPassword = newPassword,
                confirmPassword = confirmPassword,
            ),
        )
    }

    suspend fun uploadAgentDocument(uri: Uri, docType: String): Result<AgentDocUploadResponseDto> =
        runCatching {
            val part = PbHelpers.uriToMultipart(context, uri, "file", "${docType}.jpg")
                ?: error("Could not read selected document.")
            val typeBody = docType.toRequestBody("text/plain".toMediaType())
            api.uploadAgentDocument(part, typeBody)
        }

    suspend fun verifyAgentAndSubmitRequest(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
        applicationDetails: String?,
        otp: String,
        dateOfBirth: String? = null,
        currentAddress: String? = null,
        aadhaarAddress: String? = null,
        aadhaarNumber: String? = null,
        vehicleInfo: String? = null,
        profilePhotoKey: String? = null,
        aadhaarDocKey: String? = null,
        panDocKey: String? = null,
        drivingLicenseDocKey: String? = null,
    ): Result<AgentRegistrationRequestDto> = runCatching {
        if (password != confirmPassword) {
            error("Password and Confirm Password do not match.")
        }
        val otpResp = api.verifyOtp(
            VerifyOtpRequestDto(
                email = email.trim(),
                otp = otp.trim(),
                purpose = "AGENT_REGISTER",
                fullName = fullName.trim(),
                phone = phone.trim(),
                password = password,
                confirmPassword = confirmPassword,
            ),
        )
        val token = otpResp.verificationToken?.takeIf { it.isNotBlank() }
            ?: error("OTP verification did not produce an agent verification token.")
        val fcmToken = fetchFcmTokenOrNull()
        api.submitAgentRegistrationRequest(
            CreateAgentRequestDto(
                fullName = fullName.trim(),
                email = email.trim(),
                phone = phone.trim(),
                password = password,
                confirmPassword = confirmPassword,
                dateOfBirth = dateOfBirth?.trim()?.takeIf { it.isNotBlank() },
                addressLine1 = currentAddress?.trim()?.takeIf { it.isNotBlank() },
                currentAddress = currentAddress?.trim()?.takeIf { it.isNotBlank() },
                aadhaarAddress = aadhaarAddress?.trim()?.takeIf { it.isNotBlank() },
                aadhaarNumber = aadhaarNumber?.trim()?.takeIf { it.isNotBlank() },
                vehicleInfo = vehicleInfo?.trim()?.takeIf { it.isNotBlank() },
                profilePhotoKey = profilePhotoKey?.takeIf { it.isNotBlank() },
                aadhaarDocKey = aadhaarDocKey?.takeIf { it.isNotBlank() },
                panDocKey = panDocKey?.takeIf { it.isNotBlank() },
                drivingLicenseDocKey = drivingLicenseDocKey?.takeIf { it.isNotBlank() },
                fcmToken = fcmToken,
                applicationDetails = applicationDetails?.trim()?.takeIf { it.isNotBlank() },
                verificationToken = token,
                termsAccepted = true,
            ),
        )
    }

    suspend fun submitAgentRequestWithoutOtp(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
        applicationDetails: String?,
        dateOfBirth: String? = null,
        currentAddress: String? = null,
        aadhaarAddress: String? = null,
        aadhaarNumber: String? = null,
        vehicleInfo: String? = null,
        profilePhotoKey: String? = null,
        aadhaarDocKey: String? = null,
        panDocKey: String? = null,
        drivingLicenseDocKey: String? = null,
    ): Result<AgentRegistrationRequestDto> = runCatching {
        if (password != confirmPassword) {
            error("Password and Confirm Password do not match.")
        }
        val fcmToken = fetchFcmTokenOrNull()
        api.submitAgentRegistrationRequest(
            CreateAgentRequestDto(
                fullName = fullName.trim(),
                email = email.trim(),
                phone = phone.trim(),
                password = password,
                confirmPassword = confirmPassword,
                dateOfBirth = dateOfBirth?.trim()?.takeIf { it.isNotBlank() },
                addressLine1 = currentAddress?.trim()?.takeIf { it.isNotBlank() },
                currentAddress = currentAddress?.trim()?.takeIf { it.isNotBlank() },
                aadhaarAddress = aadhaarAddress?.trim()?.takeIf { it.isNotBlank() },
                aadhaarNumber = aadhaarNumber?.trim()?.takeIf { it.isNotBlank() },
                vehicleInfo = vehicleInfo?.trim()?.takeIf { it.isNotBlank() },
                profilePhotoKey = profilePhotoKey?.takeIf { it.isNotBlank() },
                aadhaarDocKey = aadhaarDocKey?.takeIf { it.isNotBlank() },
                panDocKey = panDocKey?.takeIf { it.isNotBlank() },
                drivingLicenseDocKey = drivingLicenseDocKey?.takeIf { it.isNotBlank() },
                fcmToken = fcmToken,
                applicationDetails = applicationDetails?.trim()?.takeIf { it.isNotBlank() },
                termsAccepted = true,
            ),
        )
    }

    suspend fun checkAgentRegistrationStatus(email: String): Result<AgentRegistrationStatusDto> =
        runCatching { api.getAgentRegistrationStatus(email.trim()) }

    suspend fun login(email: String, password: String): Result<UserDto> = runCatching {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val fcmToken = fetchFcmTokenOrNull()
        val rawId = email.trim()
        val normalizedId = if (rawId.contains("@")) rawId.lowercase() else rawId
        val resp = api.login(
            LoginRequestDto(
                email = normalizedId,
                password = password,
                deviceInfo = deviceName(),
                deviceId = deviceId,
                deviceName = deviceName(),
                fcmToken = fcmToken,
            ),
        )
        persistAuth(resp)
        registerAuthenticatedDevice()
        resp.user
    }

    suspend fun adminLogin(usernameOrEmail: String, password: String): Result<UserDto> = runCatching {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val fcmToken = fetchFcmTokenOrNull()
        val cleaned = usernameOrEmail.trim()
        val resp = api.adminLogin(
            AdminLoginRequestDto(
                username = if (cleaned.contains("@")) null else cleaned,
                email = if (cleaned.contains("@")) cleaned else null,
                password = password,
                deviceInfo = deviceName(),
                deviceId = deviceId,
                deviceName = deviceName(),
                fcmToken = fcmToken,
            ),
        )
        if (UserRole.fromApi(resp.user.role) != UserRole.ADMIN) {
            error("Administrator privileges are required.")
        }
        persistAuth(resp)
        registerAuthenticatedDevice()
        resp.user
    }

    suspend fun register(
        name: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String = password,
    ): Result<RegisterResponseDto> = runCatching {
        if (password != confirmPassword) {
            error("Password and Confirm Password do not match.")
        }
        val resp = api.register(
            RegisterRequestDto(
                email = email.trim().lowercase(),
                password = password,
                fullName = name.trim(),
                phone = phone.trim().ifBlank { null },
                deviceInfo = deviceName(),
            ),
        )
        if (!resp.requiresOtpVerification && resp.accessToken.isNotBlank()) {
            persistAuth(
                AuthResponseDto(
                    accessToken = resp.accessToken,
                    refreshToken = resp.refreshToken,
                    expiresIn = resp.expiresIn,
                    user = resp.user,
                ),
            )
            registerAuthenticatedDevice()
        }
        resp
    }

    suspend fun fetchProfile(): Result<UserDto> = runCatching {
        val user = api.usersMe()
        sessionStore.updateProfile(
            name = user.fullName,
            avatar = user.avatarUrl.orEmpty(),
            phone = user.phone.orEmpty(),
            goScrapId = user.goScrapId,
            showOnlineStatus = user.showOnlineStatus,
            showLastSeen = user.showLastSeen,
            notificationsEnabled = user.notificationsEnabled,
        )
        user
    }

    suspend fun updateProfile(name: String, phone: String): Result<UserDto> = runCatching {
        val user = api.updateUserSettings(
            UpdateProfileRequestDto(
                fullName = name.trim(),
                phone = phone.trim().ifBlank { null },
            ),
        )
        sessionStore.updateProfile(
            name = user.fullName,
            avatar = user.avatarUrl.orEmpty(),
            phone = user.phone.orEmpty(),
            goScrapId = user.goScrapId,
        )
        user
    }

    suspend fun updatePrivacyAndNotifications(
        showOnlineStatus: Boolean? = null,
        showLastSeen: Boolean? = null,
        notificationsEnabled: Boolean? = null,
    ): Result<UserDto> = runCatching {
        val user = api.updateUserSettings(
            UpdateProfileRequestDto(
                showOnlineStatus = showOnlineStatus,
                showLastSeen = showLastSeen,
                notificationsEnabled = notificationsEnabled,
            ),
        )
        sessionStore.updateProfile(
            name = user.fullName,
            avatar = user.avatarUrl.orEmpty(),
            phone = user.phone.orEmpty(),
            goScrapId = user.goScrapId,
            showOnlineStatus = user.showOnlineStatus,
            showLastSeen = user.showLastSeen,
            notificationsEnabled = user.notificationsEnabled,
        )
        user
    }

    suspend fun uploadAvatar(uri: Uri): Result<UserDto> = runCatching {
        val part = PbHelpers.uriToMultipart(context, uri, "file", "avatar.jpg")
            ?: error("Could not read selected image")
        val user = api.uploadAvatar(part)
        sessionStore.updateProfile(
            name = user.fullName,
            avatar = user.avatarUrl.orEmpty(),
            phone = user.phone.orEmpty(),
            goScrapId = user.goScrapId,
        )
        user
    }

    private suspend fun registerAuthenticatedDevice() {
        val token = fetchFcmTokenOrNull() ?: return
        updateFcmToken(token)
    }

    suspend fun updateFcmToken(token: String) {
        if (token.isBlank()) return
        val session = sessionStore.current()
        if (!session.isLoggedIn) return
        val deviceId = sessionStore.getOrCreateDeviceId()
        val payload = RegisterDeviceTokenRequestDto(
            fcmToken = token,
            deviceId = deviceId,
            deviceName = deviceName(),
            appVersion = com.zovial.goscrap.BuildConfig.VERSION_NAME,
            supportsDataNotifications = true,
        )
        runCatching {
            api.registerNotificationDevice(payload)
        }.onFailure {
            runCatching {
                api.registerDeviceToken(payload)
            }.onFailure {
                runCatching {
                    api.updateFcmToken(
                        UpdateFcmTokenRequestDto(
                            fcmToken = token,
                            deviceId = deviceId,
                            deviceName = deviceName(),
                            appVersion = com.zovial.goscrap.BuildConfig.VERSION_NAME,
                            supportsDataNotifications = true,
                        ),
                    )
                }
            }
        }
    }

    suspend fun searchCustomerByGoScrapId(goScrapId: String): Result<PublicCustomerProfileDto> =
        runCatching { api.searchCustomerByGoScrapId(goScrapId.trim()) }

    suspend fun getPublicProfile(userId: String): Result<PublicCustomerProfileDto> =
        runCatching { api.getPublicProfile(userId) }

    suspend fun listBlockedUsers(): Result<List<BlockedUserEntryDto>> =
        runCatching { api.listBlockedUsers() }

    suspend fun blockUser(userId: String): Result<Unit> = runCatching {
        api.blockUser(userId)
    }

    suspend fun unblockUser(userId: String): Result<Unit> = runCatching {
        api.unblockUser(userId)
    }

    suspend fun reportUser(
        userId: String,
        reason: String,
        details: String?,
        conversationId: String?,
    ): Result<Unit> = runCatching {
        api.reportUser(
            userId,
            ReportUserRequestDto(
                reason = reason,
                details = details?.takeIf { it.isNotBlank() },
                conversationId = conversationId,
            ),
        )
    }

    suspend fun completeOnboarding() {
        sessionStore.setOnboardingCompleted()
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        sessionStore.setDarkTheme(enabled)
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        sessionStore.setNotificationsEnabled(enabled)
        runCatching {
            if (sessionStore.current().isLoggedIn) {
                api.updateUserSettings(UpdateProfileRequestDto(notificationsEnabled = enabled))
            }
        }
    }

    suspend fun removeSavedAccount(email: String) {
        sessionStore.removeSavedAccount(email)
    }

    suspend fun logout() {
        val refresh = sessionStore.fastRefreshToken()
        val deviceId = sessionStore.getOrCreateDeviceId()
        runCatching { api.unregisterNotificationDevice(deviceId) }
        runCatching { api.unregisterCurrentDeviceToken(deviceId) }
        runCatching {
            api.logout(
                LogoutRequestDto(
                    refreshToken = refresh.ifBlank { null },
                    deviceId = deviceId,
                ),
            )
        }
        clearLocalCachedData()
        sessionStore.clearAuth()
    }

    suspend fun logoutAllDevices(): Result<Unit> = runCatching {
        api.logoutAll()
        clearLocalCachedData()
        sessionStore.clearAuth()
    }

    suspend fun clearLocalCachedData() {
        db.userDao().clear()
        db.pickupDao().clear()
        db.conversationDao().clear()
        db.messageDao().clear()
        db.notificationDao().clear()
        runCatching { NotificationManagerCompat.from(context).cancelAll() }
    }

    private suspend fun persistAuth(resp: AuthResponseDto) {
        val existingUserId = sessionStore.current().userId
        if (existingUserId.isNotBlank() && existingUserId != resp.user.id) {
            clearLocalCachedData()
        }
        sessionStore.saveAuth(
            token = resp.accessToken,
            refreshToken = resp.refreshToken,
            role = UserRole.fromApi(resp.user.role),
            userId = resp.user.id,
            goScrapId = resp.user.goScrapId,
            email = resp.user.email,
            name = resp.user.fullName,
            avatar = resp.user.avatarUrl.orEmpty(),
            phone = resp.user.phone.orEmpty(),
            showOnlineStatus = resp.user.showOnlineStatus,
            showLastSeen = resp.user.showLastSeen,
            notificationsEnabled = resp.user.notificationsEnabled,
        )
    }
}
