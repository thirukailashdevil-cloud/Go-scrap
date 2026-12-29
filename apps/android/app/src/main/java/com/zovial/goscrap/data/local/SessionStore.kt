package com.zovial.goscrap.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.data.remote.dto.SavedAccountEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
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
    val goScrapId: String = "",
    val email: String = "",
    val name: String = "",
    val avatar: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    val onboardingCompleted: Boolean = false,
    val darkTheme: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val showOnlineStatus: Boolean = true,
    val showLastSeen: Boolean = true,
    val deviceId: String = "",
    val savedAccounts: List<SavedAccountEntry> = emptyList(),
    val apiBaseUrl: String = BuildConfig.API_BASE_URL,
) {
    val isLoggedIn: Boolean get() = token.isNotBlank() && userId.isNotBlank()
}

class SessionStore(private val context: Context) {
    private val cachedToken = AtomicReference<String?>(null)
    private val cachedRefreshToken = AtomicReference<String?>(null)
    private val cachedDeviceId = AtomicReference<String?>(null)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val TOKEN = stringPreferencesKey("auth_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val ROLE = stringPreferencesKey("user_role")
        val USER_ID = stringPreferencesKey("user_id")
        val GOSCRAP_ID = stringPreferencesKey("go_scrap_id")
        val EMAIL = stringPreferencesKey("user_email")
        val NAME = stringPreferencesKey("user_name")
        val AVATAR = stringPreferencesKey("user_avatar")
        val PHONE = stringPreferencesKey("user_phone")
        val ADDRESS = stringPreferencesKey("user_address")
        val CITY = stringPreferencesKey("user_city")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val DARK_THEME = booleanPreferencesKey("use_dark_theme")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val SHOW_ONLINE_STATUS = booleanPreferencesKey("show_online_status")
        val SHOW_LAST_SEEN = booleanPreferencesKey("show_last_seen")
        val DEVICE_ID = stringPreferencesKey("device_installation_id")
        val SAVED_ACCOUNTS = stringPreferencesKey("saved_accounts_json")
        val API_BASE_URL = stringPreferencesKey("api_base_url")
    }

    val sessionFlow: Flow<UserSession> = context.sessionDataStore.data.map { prefs ->
        val token = prefs[Keys.TOKEN].orEmpty()
        val refresh = prefs[Keys.REFRESH_TOKEN].orEmpty()
        val deviceId = prefs[Keys.DEVICE_ID].orEmpty()
        if (deviceId.isNotBlank()) cachedDeviceId.set(deviceId)
        cachedToken.set(token)
        cachedRefreshToken.set(refresh)
        val savedAccountsRaw = prefs[Keys.SAVED_ACCOUNTS].orEmpty()
        val accounts = if (savedAccountsRaw.isNotBlank()) {
            runCatching {
                json.decodeFromString(ListSerializer(SavedAccountEntry.serializer()), savedAccountsRaw)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        UserSession(
            token = token,
            refreshToken = refresh,
            role = UserRole.fromApi(prefs[Keys.ROLE]),
            userId = prefs[Keys.USER_ID].orEmpty(),
            goScrapId = prefs[Keys.GOSCRAP_ID].orEmpty(),
            email = prefs[Keys.EMAIL].orEmpty(),
            name = prefs[Keys.NAME].orEmpty(),
            avatar = prefs[Keys.AVATAR].orEmpty(),
            phone = prefs[Keys.PHONE].orEmpty(),
            address = prefs[Keys.ADDRESS].orEmpty(),
            city = prefs[Keys.CITY].orEmpty(),
            onboardingCompleted = prefs[Keys.ONBOARDING_DONE] ?: false,
            darkTheme = prefs[Keys.DARK_THEME] ?: false,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            showOnlineStatus = prefs[Keys.SHOW_ONLINE_STATUS] ?: true,
            showLastSeen = prefs[Keys.SHOW_LAST_SEEN] ?: true,
            deviceId = deviceId,
            savedAccounts = accounts,
            apiBaseUrl = prefs[Keys.API_BASE_URL]?.takeIf { it.isNotBlank() } ?: BuildConfig.API_BASE_URL,
        )
    }

    suspend fun current(): UserSession = sessionFlow.first()

    suspend fun getOrCreateDeviceId(): String {
        cachedDeviceId.get()?.takeIf { it.isNotBlank() }?.let { return it }
        val existing = current().deviceId
        if (existing.isNotBlank()) {
            cachedDeviceId.set(existing)
            return existing
        }
        val created = "android-${UUID.randomUUID()}"
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = created
        }
        cachedDeviceId.set(created)
        return created
    }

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
        goScrapId: String = "",
        email: String,
        name: String,
        avatar: String,
        phone: String,
        showOnlineStatus: Boolean = true,
        showLastSeen: Boolean = true,
        notificationsEnabled: Boolean = true,
        address: String = "",
        city: String = "",
    ) {
        val normalizedEmail = email.trim().lowercase()
        cachedToken.set(token)
        cachedRefreshToken.set(refreshToken)
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = token
            prefs[Keys.REFRESH_TOKEN] = refreshToken
            prefs[Keys.ROLE] = role.apiValue
            prefs[Keys.USER_ID] = userId
            if (goScrapId.isNotBlank()) prefs[Keys.GOSCRAP_ID] = goScrapId
            prefs[Keys.EMAIL] = normalizedEmail
            prefs[Keys.NAME] = name
            prefs[Keys.AVATAR] = avatar
            prefs[Keys.PHONE] = phone
            prefs[Keys.SHOW_ONLINE_STATUS] = showOnlineStatus
            prefs[Keys.SHOW_LAST_SEEN] = showLastSeen
            prefs[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
            if (address.isNotBlank()) prefs[Keys.ADDRESS] = address
            if (city.isNotBlank()) prefs[Keys.CITY] = city

            val currentRaw = prefs[Keys.SAVED_ACCOUNTS].orEmpty()
            val list = if (currentRaw.isNotBlank()) {
                runCatching {
                    json.decodeFromString(ListSerializer(SavedAccountEntry.serializer()), currentRaw)
                }.getOrDefault(emptyList()).toMutableList()
            } else {
                mutableListOf()
            }
            list.removeAll { it.email.trim().equals(normalizedEmail, ignoreCase = true) }
            list.add(
                0,
                SavedAccountEntry(
                    email = normalizedEmail,
                    fullName = name,
                    goScrapId = goScrapId,
                    role = role.apiValue,
                    avatarUrl = avatar,
                ),
            )
            prefs[Keys.SAVED_ACCOUNTS] = json.encodeToString(
                ListSerializer(SavedAccountEntry.serializer()),
                list.take(6),
            )
        }
    }

    suspend fun updateProfile(
        name: String,
        avatar: String,
        phone: String,
        goScrapId: String = "",
        showOnlineStatus: Boolean? = null,
        showLastSeen: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        address: String = "",
        city: String = "",
    ) {
        context.sessionDataStore.edit { prefs ->
            prefs[Keys.NAME] = name
            prefs[Keys.AVATAR] = avatar
            prefs[Keys.PHONE] = phone
            if (goScrapId.isNotBlank()) prefs[Keys.GOSCRAP_ID] = goScrapId
            if (showOnlineStatus != null) prefs[Keys.SHOW_ONLINE_STATUS] = showOnlineStatus
            if (showLastSeen != null) prefs[Keys.SHOW_LAST_SEEN] = showLastSeen
            if (notificationsEnabled != null) prefs[Keys.NOTIFICATIONS_ENABLED] = notificationsEnabled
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

    suspend fun removeSavedAccount(email: String) {
        context.sessionDataStore.edit { prefs ->
            val currentRaw = prefs[Keys.SAVED_ACCOUNTS].orEmpty()
            if (currentRaw.isNotBlank()) {
                val list = runCatching {
                    json.decodeFromString(ListSerializer(SavedAccountEntry.serializer()), currentRaw)
                }.getOrDefault(emptyList()).filterNot { it.email.equals(email, ignoreCase = true) }
                prefs[Keys.SAVED_ACCOUNTS] = json.encodeToString(
                    ListSerializer(SavedAccountEntry.serializer()),
                    list,
                )
            }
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
            prefs.remove(Keys.GOSCRAP_ID)
            prefs.remove(Keys.EMAIL)
            prefs.remove(Keys.NAME)
            prefs.remove(Keys.AVATAR)
            prefs.remove(Keys.PHONE)
            prefs.remove(Keys.ADDRESS)
            prefs.remove(Keys.CITY)
        }
    }
}
