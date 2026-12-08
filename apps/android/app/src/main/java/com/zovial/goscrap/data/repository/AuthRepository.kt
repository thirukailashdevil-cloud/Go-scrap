package com.zovial.goscrap.data.repository

import android.content.Context
import android.net.Uri
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.local.db.CachedUserEntity
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.remote.PocketBaseApi
import com.zovial.goscrap.data.remote.dto.AuthLoginRequest
import com.zovial.goscrap.data.remote.dto.AuthRegisterRequest
import com.zovial.goscrap.data.remote.dto.PasswordResetRequest
import com.zovial.goscrap.data.remote.dto.UserDto
import com.zovial.goscrap.data.remote.dto.UserProfilePatchRequest
import kotlinx.coroutines.flow.Flow
import java.time.Instant

class AuthRepository(
    private val context: Context,
    private val api: PocketBaseApi,
    private val sessionStore: SessionStore,
    private val db: GoScrapDatabase,
) {
    val sessionFlow: Flow<UserSession> = sessionStore.sessionFlow

    suspend fun checkHealth(): Result<String> = runCatching {
        val res = api.health()
        res.message.ifBlank { "Healthy" }
    }

    suspend fun login(email: String, password: String): Result<UserDto> = runCatching {
        val resp = api.login(AuthLoginRequest(identity = email.trim(), password = password))
        persistUserAuth(resp.token, resp.record)
        runCatching { setOnlineStatus(true) }
        resp.record
    }

    suspend fun register(
        name: String,
        email: String,
        phone: String,
        city: String,
        password: String,
    ): Result<UserDto> = runCatching {
        api.register(
            AuthRegisterRequest(
                email = email.trim(),
                password = password,
                passwordConfirm = password,
                name = name.trim(),
                phone = phone.trim(),
                city = city.trim().ifBlank { "Chennai" },
            )
        )
        val resp = api.login(AuthLoginRequest(identity = email.trim(), password = password))
        persistUserAuth(resp.token, resp.record)
        resp.record
    }

    suspend fun refreshSession(): Result<UserDto> = runCatching {
        val resp = api.refreshAuth()
        persistUserAuth(resp.token, resp.record)
        resp.record
    }

    suspend fun requestPasswordReset(email: String): Result<Unit> = runCatching {
        val res = api.requestPasswordReset(PasswordResetRequest(email.trim()))
        if (!res.isSuccessful) {
            error("HTTP ${res.code()}")
        }
    }

    suspend fun fetchProfile(): Result<UserDto> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn) { "Not signed in" }
        val user = api.getUser(session.userId)
        val avatarUrl = PbHelpers.fileUrl(user.collectionId.ifBlank { "_pb_users_auth_" }, user.id, user.avatar)
        sessionStore.updateProfile(
            name = user.name,
            avatar = avatarUrl,
            phone = user.phone,
            address = user.address,
            city = user.city,
        )
        user
    }

    suspend fun updateProfile(
        name: String,
        phone: String,
        address: String,
        city: String,
    ): Result<UserDto> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn) { "Not signed in" }
        val updated = api.updateUserProfile(
            session.userId,
            UserProfilePatchRequest(
                name = name.trim(),
                phone = phone.trim(),
                address = address.trim(),
                city = city.trim(),
            ),
        )
        val avatarUrl = PbHelpers.fileUrl(updated.collectionId.ifBlank { "_pb_users_auth_" }, updated.id, updated.avatar)
        sessionStore.updateProfile(
            name = updated.name,
            avatar = avatarUrl,
            phone = updated.phone,
            address = updated.address,
            city = updated.city,
        )
        updated
    }

    suspend fun uploadAvatar(uri: Uri): Result<UserDto> = runCatching {
        val session = sessionStore.current()
        require(session.isLoggedIn) { "Not signed in" }
        val part = PbHelpers.uriToMultipart(context, uri, "avatar", "avatar.jpg")
            ?: error("Could not read selected image")
        val updated = api.updateUserAvatar(session.userId, part)
        val avatarUrl = PbHelpers.fileUrl(updated.collectionId.ifBlank { "_pb_users_auth_" }, updated.id, updated.avatar)
        sessionStore.updateProfile(
            name = updated.name,
            avatar = avatarUrl,
            phone = updated.phone,
            address = updated.address,
            city = updated.city,
        )
        updated
    }

    suspend fun updateFcmToken(token: String) {
        val session = sessionStore.current()
        if (!session.isLoggedIn || token.isBlank()) return
        runCatching {
            api.updateUserProfile(session.userId, UserProfilePatchRequest(fcmToken = token))
        }
    }

    suspend fun setOnlineStatus(online: Boolean) {
        val session = sessionStore.current()
        if (!session.isLoggedIn) return
        runCatching {
            api.updateUserProfile(
                session.userId,
                UserProfilePatchRequest(
                    isOnline = online,
                    lastSeen = Instant.now().toString(),
                ),
            )
        }
    }

    suspend fun searchUsers(query: String): Result<List<CachedUserEntity>> = runCatching {
        val session = sessionStore.current()
        val filter = if (query.isBlank()) {
            "id != '${session.userId}'"
        } else {
            val safe = query.trim().replace("'", "")
            "id != '${session.userId}' && (name ~ '$safe' || city ~ '$safe')"
        }
        val list = api.listUsers(page = 1, perPage = 30, filter = filter)
        val entities = list.items.map { u ->
            CachedUserEntity(
                id = u.id,
                name = u.name.ifBlank { "GO SCRAP Member" },
                avatarUrl = PbHelpers.fileUrl(u.collectionId.ifBlank { "_pb_users_auth_" }, u.id, u.avatar),
                city = u.city,
                isOnline = u.isOnline,
                lastSeen = u.lastSeen,
                updatedAt = System.currentTimeMillis(),
            )
        }
        db.userDao().upsertAll(entities)
        entities
    }

    suspend fun completeOnboarding() = sessionStore.setOnboardingCompleted()

    suspend fun setDarkTheme(enabled: Boolean) = sessionStore.setDarkTheme(enabled)

    suspend fun setNotificationsEnabled(enabled: Boolean) = sessionStore.setNotificationsEnabled(enabled)

    suspend fun logout() {
        runCatching { setOnlineStatus(false) }
        sessionStore.clearAuth()
        db.pickupDao().clear()
        db.conversationDao().clear()
        db.messageDao().clear()
        db.notificationDao().clear()
        db.userDao().clear()
    }

    private suspend fun persistUserAuth(token: String, user: UserDto) {
        val avatarUrl = PbHelpers.fileUrl(user.collectionId.ifBlank { "_pb_users_auth_" }, user.id, user.avatar)
        sessionStore.saveAuth(
            token = token,
            userId = user.id,
            email = user.email,
            name = user.name,
            avatar = avatarUrl,
            phone = user.phone,
            address = user.address,
            city = user.city,
        )
    }
}
