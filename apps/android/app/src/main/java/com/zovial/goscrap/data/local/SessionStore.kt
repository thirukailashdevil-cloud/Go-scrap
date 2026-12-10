package com.zovial.goscrap.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zovial.goscrap.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicReference

private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "goscrap_session")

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

data class UserSession(
    val token: String = "",
    val refreshToken: String = "",
    val role: UserRole = UserRole.CUSTOMER,
    val userId: String = "",
    val email: String = "",
    val name: String = "",
    val avatar: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    val onboardingCompleted: Boolean = false,
    val darkTheme: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val apiBaseUrl: String = BuildConfig.API_BASE_URL,
) {
    val isLoggedIn: Boolean get() = token.isNotBlank() && userId.isNotBlank()
}

class SessionStore(private val context: Context) {
    private val cachedToken = AtomicReference<String?>(null)
    private val cachedRefreshToken = AtomicReference<String?>(null)

    private object Keys {
        val TOKEN = stringPreferencesKey("auth_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val ROLE = stringPreferencesKey("user_role")
        val USER_ID = stringPreferencesKey("user_id")
        val EMAIL = stringPreferencesKey("user_email")
        val NAME = stringPreferencesKey("user_name")
        val AVATAR = stringPreferencesKey("user_avatar")
        val PHONE = stringPreferencesKey("user_phone")
        val ADDRESS = stringPreferencesKey("user_address")
        val CITY = stringPreferencesKey("user_city")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val DARK_THEME = booleanPreferencesKey("use_dark_theme")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val API_BASE_URL = stringPreferencesKey("api_base_url")
    }

    val sessionFlow: Flow<UserSession> = context.sessionDataStore.data.map { prefs ->
        val token = prefs[Keys.TOKEN].orEmpty()
        val refresh = prefs[Keys.REFRESH_TOKEN].orEmpty()
        cachedToken.set(token)
        cachedRefreshToken.set(refresh)
        UserSession(
            token = token,
            refreshToken = refresh,
            role = UserRole.fromApi(prefs[Keys.ROLE]),
            userId = prefs[Keys.USER_ID].orEmpty(),
            email = prefs[Keys.EMAIL].orEmpty(),
            name = prefs[Keys.NAME].orEmpty(),
            avatar = prefs[Keys.AVATAR].orEmpty(),
            phone = prefs[Keys.PHONE].orEmpty(),
            address = prefs[Keys.ADDRESS].orEmpty(),
            city = prefs[Keys.CITY].orEmpty(),
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            darkTheme = prefs[Keys.DARK_THEME] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            apiBaseUrl = prefs[Keys.API_BASE_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.API_BASE_URL,
        )
    }

    suspend fun current(): UserSession = sessionFlow.first()

    fun fastToken(): String {
        val current = cachedToken.get()
        if (current != null) return current
        return runBlocking { sessionFlow.first().token }
    }

    fun fastRefreshToken(): String {
        val current = cachedRefreshToken.get()
        if (current != null) return current
        return runBlocking { sessionFlow.first().refreshToken }
    }

    suspend fun saveAuth(
        token: String,
        refreshToken: String,
        role: UserRole,
        userId: String,
        email: String,
        name: String,
        avatar: String,
        phone: String,
        address: String = "",
        city: String = "",
    ) {
        cachedToken.set(token)
        cachedRefreshToken.set(refreshToken)
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = token
            prefs[Keys.REFRESH_TOKEN] = refreshToken
            prefs[Keys.ROLE] = role.apiValue
            prefs[Keys.USER_ID] = userId
            prefs[Keys.EMAIL] = email
            prefs[Keys.NAME] = name
            prefs[Keys.AVATAR] = avatar
            prefs[Keys.PHONE] = phone
            if (address.isNotBlank()) prefs[Keys.ADDRESS] = address
            if (city.isNotBlank()) prefs[Keys.CITY] = city
        }
    }

    suspend fun updateProfile(
        name: String,
        avatar: String,
        phone: String,
        address: String = "",
        city: String = "",
    ) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.NAME] = name
            prefs[Keys.AVATAR] = avatar
            prefs[Keys.PHONE] = phone
            if (address.isNotBlank()) prefs[Keys.ADDRESS] = address
            if (city.isNotBlank()) prefs[Keys.CITY] = city
        }
    }

    suspend fun setOnboardingCompleted() {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_DONE] = true
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = enabled
        }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun clearAuth() {
        cachedToken.set("")
        cachedRefreshToken.set("")
        context.sessionDataStore.edit { prefs ->
            prefs.remove(Keys.TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
            prefs.remove(Keys.ROLE)
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.EMAIL)
            prefs.remove(Keys.NAME)
            prefs.remove(Keys.AVATAR)
            prefs.remove(Keys.PHONE)
            prefs.remove(Keys.ADDRESS)
            prefs.remove(Keys.CITY)
        }
    }
}
