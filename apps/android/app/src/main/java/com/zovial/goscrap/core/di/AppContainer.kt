package com.zovial.goscrap.core.di

import android.content.Context
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.core.util.NetworkMonitor
import com.zovial.goscrap.data.local.SessionStore
import com.zovial.goscrap.data.local.db.GoScrapDatabase
import com.zovial.goscrap.data.remote.PocketBaseApi
import com.zovial.goscrap.data.remote.RealtimeSseClient
import com.zovial.goscrap.data.repository.AuthRepository
import com.zovial.goscrap.data.repository.ChatRepository
import com.zovial.goscrap.data.repository.NotificationRepository
import com.zovial.goscrap.data.repository.PickupRepository
import com.zovial.goscrap.data.repository.SupportRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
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

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val token = sessionStore.fastToken()
            val builder = chain.request().newBuilder()
                .header("Accept", "application/json")
            if (token.isNotBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    }
                )
            }
        }
        .build()

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.POCKETBASE_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    val api: PocketBaseApi = retrofit.create(PocketBaseApi::class.java)
    val sseClient = RealtimeSseClient(okHttpClient, api, json)

    val authRepository = AuthRepository(context, api, sessionStore, database)
    val pickupRepository = PickupRepository(context, api, database, sessionStore)
    val chatRepository = ChatRepository(context, api, database, sessionStore, sseClient, json)
    val notificationRepository = NotificationRepository(api, database, sessionStore)
    val supportRepository = SupportRepository(api, sessionStore)
}
