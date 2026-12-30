package com.zovial.goscrap.shared.networking

import com.zovial.goscrap.shared.authentication.GoScrapApiException
import com.zovial.goscrap.shared.authentication.SecureTokenStore
import com.zovial.goscrap.shared.config.GoScrapConfig
import com.zovial.goscrap.shared.models.ApiErrorDto
import com.zovial.goscrap.shared.models.AuthResponseDto
import com.zovial.goscrap.shared.models.RefreshRequestDto
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

expect fun createPlatformHttpEngine(): HttpClientEngineFactory<*>

class GoScrapHttpClient(
    val baseUrl: String = GoScrapConfig.DEFAULT_API_BASE_URL,
    val tokenStore: SecureTokenStore,
) {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val refreshMutex = Mutex()

    val client: HttpClient = HttpClient(createPlatformHttpEngine()) {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 30_000
            requestTimeoutMillis = 75_000
            socketTimeoutMillis = 75_000
        }
    }

    fun resolveUrl(path: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        val cleanPath = path.trimStart('/')
        return "$cleanBase/$cleanPath"
    }

    suspend inline fun <reified T> get(path: String, query: Map<String, String?> = emptyMap()): T =
        execute(HttpMethod.Get, path, query = query, body = null)

    suspend inline fun <reified T> post(path: String, body: Any? = null): T =
        execute(HttpMethod.Post, path, body = body)

    suspend inline fun <reified T> patch(path: String, body: Any? = null): T =
        execute(HttpMethod.Patch, path, body = body)

    suspend inline fun <reified T> delete(path: String, query: Map<String, String?> = emptyMap()): T =
        execute(HttpMethod.Delete, path, query = query, body = null)

    suspend inline fun <reified T> execute(
        httpMethod: HttpMethod,
        path: String,
        query: Map<String, String?> = emptyMap(),
        body: Any? = null,
        allowRefresh: Boolean = true,
    ): T {
        val response = performRequest(httpMethod, path, query, body, allowRefresh)
        val rawText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw parseApiError(response.status.value, rawText)
        }
        return json.decodeFromString(rawText)
    }

    suspend fun performRequest(
        httpMethod: HttpMethod,
        path: String,
        query: Map<String, String?>,
        body: Any?,
        allowRefresh: Boolean,
    ): HttpResponse {
        val makeCall: suspend () -> HttpResponse = {
            client.request(resolveUrl(path)) {
                method = httpMethod
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                val token = tokenStore.getAccessToken()
                if (token.isNotBlank()) {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
                url {
                    query.forEach { (k, v) ->
                        if (!v.isNullOrBlank()) parameters.append(k, v)
                    }
                }
                applyBody(body)
            }
        }

        var response = makeCall()

        // Safe single retry ONLY for idempotent GET/HEAD calls when Render is waking up (502/503/504).
        if ((httpMethod == HttpMethod.Get || httpMethod == HttpMethod.Head) &&
            response.status.value in setOf(502, 503, 504)
        ) {
            delay(2_000L)
            response = makeCall()
        }

        // Synchronized automatic refresh on 401 for authenticated endpoints.
        if (response.status.value == 401 && allowRefresh && !path.startsWith("auth/")) {
            val refreshed = tryRefreshToken()
            if (refreshed) {
                response = makeCall()
            }
        }
        return response
    }

    private fun HttpRequestBuilder.applyBody(body: Any?) {
        if (body != null) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    private suspend fun tryRefreshToken(): Boolean = refreshMutex.withLock {
        val refreshToken = tokenStore.getRefreshToken()
        if (refreshToken.isBlank()) return@withLock false
        val response = runCatching {
            client.post(resolveUrl("auth/refresh")) {
                header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                contentType(ContentType.Application.Json)
                setBody(
                    RefreshRequestDto(
                        refreshToken = refreshToken,
                        deviceId = tokenStore.getOrCreateDeviceId(),
                    ),
                )
            }
        }.getOrNull() ?: return@withLock false

        if (response.status.isSuccess()) {
            val text = response.bodyAsText()
            val auth = runCatching { json.decodeFromString<AuthResponseDto>(text) }.getOrNull()
                ?: return@withLock false
            tokenStore.saveTokens(auth.accessToken, auth.refreshToken)
            tokenStore.saveUserJson(json.encodeToString(auth.user))
            return@withLock true
        }
        if (response.status.value == 401 || response.status.value == 403) {
            tokenStore.clear()
        }
        false
    }

    fun parseApiError(statusCode: Int, rawBody: String): GoScrapApiException {
        val parsed = runCatching { json.decodeFromString<ApiErrorDto>(rawBody) }.getOrNull()
        val msg = parsed?.message?.takeIf { it.isNotBlank() }
            ?: when (statusCode) {
                502, 503, 504 -> "Server is waking up or temporarily unavailable ($statusCode). Please wait a few seconds and try again."
                429 -> "Too many requests. Please wait a moment and try again."
                else -> "Server error ($statusCode)"
            }
        return GoScrapApiException(
            statusCode = statusCode,
            errorCode = parsed?.code,
            message = msg,
        )
    }
}
