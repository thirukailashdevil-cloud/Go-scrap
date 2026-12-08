package com.zovial.goscrap.data.remote

import android.util.Log
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.data.remote.dto.RealtimeSubscribeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit

sealed class RealtimeEvent {
    data class RecordChanged(
        val topic: String,
        val action: String,
        val recordJson: JsonObject,
    ) : RealtimeEvent()
}

class RealtimeSseClient(
    baseClient: OkHttpClient,
    private val api: PocketBaseApi,
    private val json: Json,
) {
    private val sseClient = baseClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var eventSource: EventSource? = null
    private var reconnectJob: Job? = null
    private var shouldRun = false
    private var retryAttempt = 0
    private var currentTopics: List<String> = emptyList()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RealtimeEvent> = _events.asSharedFlow()

    fun start(topics: List<String>) {
        currentTopics = topics
        shouldRun = true
        connectNow()
    }

    fun stop() {
        shouldRun = false
        reconnectJob?.cancel()
        eventSource?.cancel()
        eventSource = null
        _isConnected.value = false
    }

    private fun connectNow() {
        eventSource?.cancel()
        val url = "${BuildConfig.POCKETBASE_BASE_URL}api/realtime"
        val request = Request.Builder().url(url).build()

        eventSource = EventSources.createFactory(sseClient).newEventSource(
            request,
            object : EventSourceListener() {
                override fun onOpen(eventSource: EventSource, response: Response) {
                    retryAttempt = 0
                    Log.d("GoScrapSSE", "SSE opened")
                }

                override fun onEvent(
                    eventSource: EventSource,
                    id: String?,
                    type: String?,
                    data: String,
                ) {
                    val eventName = type.orEmpty()
                    if (eventName == "PB_CONNECT") {
                        runCatching {
                            val obj = json.parseToJsonElement(data).jsonObject
                            val clientId = obj["clientId"]?.jsonPrimitive?.content.orEmpty()
                            if (clientId.isNotBlank()) {
                                scope.launch {
                                    runCatching {
                                        api.registerRealtime(
                                            RealtimeSubscribeRequest(
                                                clientId = clientId,
                                                subscriptions = currentTopics,
                                            )
                                        )
                                        _isConnected.value = true
                                    }.onFailure {
                                        Log.w("GoScrapSSE", "Realtime subscribe failed: ${it.message}")
                                    }
                                }
                            }
                        }
                    } else if (eventName.isNotBlank()) {
                        runCatching {
                            val obj = json.parseToJsonElement(data).jsonObject
                            val action = obj["action"]?.jsonPrimitive?.content.orEmpty()
                            val recordObj = obj["record"]?.jsonObject
                            if (action.isNotBlank() && recordObj != null) {
                                _events.tryEmit(
                                    RealtimeEvent.RecordChanged(
                                        topic = eventName,
                                        action = action,
                                        recordJson = recordObj,
                                    )
                                )
                            }
                        }
                    }
                }

                override fun onClosed(eventSource: EventSource) {
                    _isConnected.value = false
                    scheduleReconnect()
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    _isConnected.value = false
                    Log.w("GoScrapSSE", "SSE failure: ${t?.message ?: response?.code}")
                    scheduleReconnect()
                }
            },
        )
    }

    private fun scheduleReconnect() {
        if (!shouldRun) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffMs = (1000L shl retryAttempt.coerceAtMost(5)).coerceAtMost(30_000L)
            retryAttempt++
            delay(backoffMs)
            if (shouldRun) {
                connectNow()
            }
        }
    }
}
