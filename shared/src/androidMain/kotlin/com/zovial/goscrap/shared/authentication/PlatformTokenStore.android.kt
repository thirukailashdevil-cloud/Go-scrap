package com.zovial.goscrap.shared.authentication

import java.util.UUID

/**
 * Default in-memory token store used by Android unit tests.
 * The existing production Android app preserves its own DataStore SessionStore untouched.
 */
class InMemoryTokenStore : SecureTokenStore {
    private var access = ""
    private var refresh = ""
    private var userJson = ""
    private var deviceId = ""

    override fun getAccessToken(): String = access
    override fun getRefreshToken(): String = refresh
    override fun saveTokens(accessToken: String, refreshToken: String) {
        access = accessToken
        refresh = refreshToken
    }
    override fun saveUserJson(json: String) { userJson = json }
    override fun getUserJson(): String = userJson
    override fun getOrCreateDeviceId(): String {
        if (deviceId.isBlank()) deviceId = "android-${UUID.randomUUID()}"
        return deviceId
    }
    override fun clear() {
        access = ""
        refresh = ""
        userJson = ""
    }
}

actual fun createPlatformTokenStore(): SecureTokenStore = InMemoryTokenStore()
