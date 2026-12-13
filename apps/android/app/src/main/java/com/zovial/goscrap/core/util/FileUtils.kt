package com.zovial.goscrap.core.util

import android.content.Context
import android.net.Uri
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object PbHelpers {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseErrorMessage(error: Throwable, fallback: String = "Request failed"): String {
        if (error is HttpException) {
            val raw = error.response()?.errorBody()?.string().orEmpty()
            if (raw.isNotBlank()) {
                runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val msgEl = obj["message"]
                    when (msgEl) {
                        is JsonArray -> {
                            val joined = msgEl.mapNotNull { (it as? JsonPrimitive)?.content }.joinToString("; ")
                            if (joined.isNotBlank()) return joined
                        }
                        is JsonPrimitive -> {
                            if (msgEl.content.isNotBlank()) {
                                val msg = msgEl.content
                                if (error.code() == 404 && msg.startsWith("Cannot ")) {
                                    return "Server route missing (${error.code()}: $msg). Please redeploy the backend service."
                                }
                                return msg
                            }
                        }
                        else -> Unit
                    }
                    val err = obj["error"]?.jsonPrimitive?.content
                    if (!err.isNullOrBlank()) return err
                }
            }
            return "Server error (${error.code()})"
        }
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun parseTimestampMillis(isoTimestamp: String): Long {
        if (isoTimestamp.isBlank()) return System.currentTimeMillis()
        val normalized = isoTimestamp.replace(" ", "T")
        return runCatching { Instant.parse(normalized).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(normalized).toInstant().toEpochMilli() }
            .getOrElse { System.currentTimeMillis() }
    }

    fun formatShortTime(isoTimestamp: String): String {
        if (isoTimestamp.isBlank()) return ""
        val millis = parseTimestampMillis(isoTimestamp)
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return dt.format(DateTimeFormatter.ofPattern("hh:mm a"))
    }

    fun formatDateLabel(isoTimestamp: String): String {
        if (isoTimestamp.isBlank()) return ""
        val millis = parseTimestampMillis(isoTimestamp)
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return dt.format(DateTimeFormatter.ofPattern("dd MMM, hh:mm a"))
    }

    fun uriToMultipart(
        context: Context,
        uri: Uri,
        partName: String = "file",
        defaultFileName: String = "upload.jpg",
    ): MultipartBody.Part? {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "image/jpeg"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val ext = when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            else -> "jpg"
        }
        val fileName = "${defaultFileName.substringBeforeLast('.')}.$ext"
        val body = bytes.toRequestBody(mime.toMediaTypeOrNull())
        return MultipartBody.Part.createFormData(partName, fileName, body)
    }
}
