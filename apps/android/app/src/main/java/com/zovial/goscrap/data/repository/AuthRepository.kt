package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.*
import kotlinx.coroutines.flow.Flow

class AuthRepository(
    private val context: Context,
    private val api: GoScrapApi,
    private val sessionStore: SessionStore,
    private val db: GoScrapDatabase,
) {
    val sessionFlow: Flow<UserSession> = sessionStore.sessionFlow

    suspend fun checkHealth(): Result<String> = runCatching {
        val res = api.health()
        "${res.service} (${res.status})"
    }

    suspend fun login(email: String, password: String): Result<UserDto> = runCatching {
        val resp = api.login(LoginRequestDto(email = email.trim(), password = password))
        persistAuth(resp)
        resp.user
    }

    suspend fun register(
        name: String,
        email: String,
        phone: String,
        password: String,
    ): Result<UserDto> = runCatching {
        val resp = api.register(
            RegisterRequestDto(
                email = email.trim(),
                password = password,
                fullName = name.trim(),
                phone = phone.trim().ifBlank { null },
            ),
        )
        persistAuth(resp)
        resp.user
    }

    suspend fun fetchProfile(): Result<UserDto> = runCatching {
        val user = api.me()
        sessionStore.updateProfile(
            name = user.fullName,
            avatar = user.avatarUrl.orEmpty(),
            phone = user.phone.orEmpty(),
        )
        user
    }

    suspend fun updateProfile(name: String, phone: String): Result<UserDto> = runCatching {
        val user = api.updateProfile(
            UpdateProfileRequestDto(
                fullName = name.trim(),
                phone = phone.trim().ifBlank { null },
            ),
        )
        sessionStore.updateProfile(
            name = user.fullName,
            avatar = user.avatarUrl.orEmpty(),
            phone = user.phone.orEmpty(),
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
        )
        user
    }

    suspend fun updateFcmToken(token: String) {
        if (token.isBlank()) return
        val session = sessionStore.current()
        if (!session.isLoggedIn) return
        runCatching { api.updateFcmToken(UpdateFcmTokenRequestDto(token)) }
    }

    suspend fun completeOnboarding() {
        sessionStore.setOnboardingCompleted()
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        sessionStore.setDarkTheme(enabled)
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        sessionStore.setNotificationsEnabled(enabled)
    }

    suspend fun logout() {
        val refresh = sessionStore.fastRefreshToken()
        runCatching { api.logout(LogoutRequestDto(refreshToken = refresh.ifBlank { null })) }
        sessionStore.clearAuth()
        db.userDao().clear()
        db.pickupDao().clear()
        db.conversationDao().clear()
        db.messageDao().clear()
        db.notificationDao().clear()
        runCatching { NotificationManagerCompat.from(context).cancelAll() }
    }

    private suspend fun persistAuth(resp: AuthResponseDto) {
        sessionStore.saveAuth(
            token = resp.accessToken,
            refreshToken = resp.refreshToken,
            role = UserRole.fromApi(resp.user.role),
            userId = resp.user.id,
            email = resp.user.email,
            name = resp.user.fullName,
            avatar = resp.user.avatarUrl.orEmpty(),
            phone = resp.user.phone.orEmpty(),
        )
    }
}
