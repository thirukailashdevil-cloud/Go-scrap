package com.zovial.goscrap.shared.authentication

import com.zovial.goscrap.shared.models.UserDto
import com.zovial.goscrap.shared.models.UserRole

data class AuthSession(
    val accessToken: String = "",
    val refreshToken: String = "",
    val userId: String = "",
    val goScrapId: String = "",
    val email: String = "",
    val fullName: String = "",
    val phone: String = "",
    val avatarUrl: String = "",
    val role: UserRole = UserRole.CUSTOMER,
    val isEmailVerified: Boolean = false,
) {
    val isLoggedIn: Boolean get() = accessToken.isNotBlank() && userId.isNotBlank()

    companion object {
        fun from(accessToken: String, refreshToken: String, user: UserDto): AuthSession = AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = user.id,
            goScrapId = user.goScrapId,
            email = user.email.trim().lowercase(),
            fullName = user.fullName,
            phone = user.phone.orEmpty(),
            avatarUrl = user.avatarUrl.orEmpty(),
            role = UserRole.fromApi(user.role),
            isEmailVerified = user.isEmailVerified,
        )
    }
}

/**
 * Platform-backed secure credential storage interface.
 * - iOS implementation uses Apple Keychain (Security.framework).
 * - Android continues using its existing SessionStore or Encrypted storage.
 */
interface SecureTokenStore {
    fun getAccessToken(): String
    fun getRefreshToken(): String
    fun saveTokens(accessToken: String, refreshToken: String)
    fun saveUserJson(json: String)
    fun getUserJson(): String
    fun getOrCreateDeviceId(): String
    fun clear()
}

class GoScrapApiException(
    val statusCode: Int,
    val errorCode: String?,
    override val message: String,
) : Exception(message)

expect fun createPlatformTokenStore(): SecureTokenStore
