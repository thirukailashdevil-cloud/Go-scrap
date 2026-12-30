package com.zovial.goscrap.core.di

import android.content.Context
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.core.util.NetworkMonitor
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.SocketIoChatClient
import com.zovial.goscrap.data.remote.dto.RefreshRequestDto
import com.zovial.goscrap.data.repository.AdminRepository
import com.zovial.goscrap.data.repository.AuthRepository
import com.zovial.goscrap.data.repository.CatalogRepository
import com.zovial.goscrap.data.repository.ChatRepository
import com.zovial.goscrap.data.repository.NotificationRepository
import com.zovial.goscrap.data.repository.PickupRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val sessionStore = SessionStore(context)
    val database = GoScrapDatabase.build(context)
    val networkMonitor = NetworkMonitor(context)

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val refreshClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(75, TimeUnit.SECONDS)
        .build()

    private val refreshApi: GoScrapApi by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL)
            .client(refreshClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(GoScrapApi::class.java)
    }

    private val refreshLock = Any()

    private val tokenAuthenticator = Authenticator { _, response ->
        if (response.request.header("X-Refresh-Attempted") != null) return@Authenticator null
        val failedAuthHeader = response.request.header("Authorization")

        synchronized(refreshLock) {
            // If another concurrent request already refreshed the token, retry immediately with it.
            val currentToken = sessionStore.fastToken()
            if (currentToken.isNotBlank() && "Bearer $currentToken" != failedAuthHeader) {
                return@Authenticator response.request.newBuilder()
                    .header("Authorization", "Bearer $currentToken")
                    .header("X-Refresh-Attempted", "1")
                    .build()
            }

            val refreshToken = sessionStore.fastRefreshToken()
            if (refreshToken.isBlank()) return@Authenticator null

            val refreshed = runBlocking {
                runCatching {
                    val auth = refreshApi.refresh(RefreshRequestDto(refreshToken))
                    sessionStore.saveAuth(
                        token = auth.accessToken,
                        refreshToken = auth.refreshToken,
                        role = UserRole.fromApi(auth.user.role),
                        userId = auth.user.id,
                        goScrapId = auth.user.goScrapId,
                        email = auth.user.email,
                        name = auth.user.fullName,
                        avatar = auth.user.avatarUrl.orEmpty(),
                        phone = auth.user.phone.orEmpty(),
                        showOnlineStatus = auth.user.showOnlineStatus,
                        showLastSeen = auth.user.showLastSeen,
                        notificationsEnabled = auth.user.notificationsEnabled,
                    )
                    auth.accessToken
                }.getOrElse { err ->
                    // Clear stale session & chat cache only on definitive auth rejection (401/403),
                    // such as a revoked session, deleted user, or database reset.
                    if (err is HttpException && (err.code() == 401 || err.code() == 403)) {
                        runCatching {
                            socketClient.disconnect()
                            database.conversationDao().clear()
                            database.messageDao().clear()
                            sessionStore.clearAuth()
                        }
                    }
                    null
                }
            } ?: return@Authenticator null

            response.request.newBuilder()
                .header("Authorization", "Bearer $refreshed")
                .header("X-Refresh-Attempted", "1")
                .build()
        }
    }

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .writeTimeout(75, TimeUnit.SECONDS)
        .authenticator(tokenAuthenticator)
        .addInterceptor { chain ->
            val token = sessionStore.fastToken()
            val builder = chain.request().newBuilder()
                .header("Accept", "application/json")
            if (token.isNotBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            val req = builder.build()
            var response = chain.proceed(req)
            // Safe single retry ONLY for idempotent GET/HEAD requests when Render is waking up (502/503/504).
            val method = req.method.uppercase()
            if ((method == "GET" || method == "HEAD") && response.code in setOf(502, 503, 504)) {
                response.close()
                try {
                    Thread.sleep(2000L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                response = chain.proceed(req)
            }
            response
        }
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    },
                )
            }
        }
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    val api: GoScrapApi = retrofit.create(GoScrapApi::class.java)
    val socketClient = SocketIoChatClient(json)

    val authRepository = AuthRepository(context, api, sessionStore, database)
    val catalogRepository = CatalogRepository(api)
    val pickupRepository = PickupRepository(context, api, database, sessionStore)
    val chatRepository = ChatRepository(context, api, database, sessionStore, socketClient)
    val notificationRepository = NotificationRepository(api, database, sessionStore)
    val adminRepository = AdminRepository(api)
}
