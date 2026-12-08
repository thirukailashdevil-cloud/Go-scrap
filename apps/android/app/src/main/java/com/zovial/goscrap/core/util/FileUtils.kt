package com.zovial.goscrap.core.util

import android.content.Context
import android.net.Uri
import com.zovial.goscrap.BuildConfig
import kotlinx.serialization.json.Json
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

    fun fileUrl(collectionIdOrName: String, recordId: String, filename: String): String {
        if (filename.isBlank() || recordId.isBlank()) return ""
        val col = collectionIdOrName.ifBlank { "_pb_users_auth_" }
        return "${BuildConfig.POCKETBASE_BASE_URL}api/files/$col/$recordId/$filename"
    }

    fun parseErrorMessage(error: Throwable, fallback: String = "Request failed"): String {
        if (error is HttpException) {
            val raw = error.response()?.errorBody()?.string().orEmpty()
            if (error.code() == 404) {
                return "Backend collection not deployed yet on zovial.in (HTTP 404)."
            }
            if (raw.isNotBlank()) {
                runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val dataObj = obj["data"]?.jsonObject
                    if (dataObj != null && dataObj.isNotEmpty()) {
                        val firstField = dataObj.entries.first()
                        val fieldMsg = firstField.value.jsonObject["message"]?.jsonPrimitive?.content
                        if (!fieldMsg.isNullOrBlank()) {
                            return "${firstField.key}: $fieldMsg"
                        }
                    }
                    val msg = obj["message"]?.jsonPrimitive?.content
                    if (!msg.isNullOrBlank()) return msg
                }
            }
            return "Server error (${error.code()})"
        }
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }

    fun parseTimestampMillis(pbTimestamp: String): Long {
        if (pbTimestamp.isBlank()) return System.currentTimeMillis()
        val normalized = pbTimestamp.replace(" ", "T")
        return runCatching { Instant.parse(normalized).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(normalized).toInstant().toEpochMilli() }
            .getOrElse { System.currentTimeMillis() }
    }

    fun formatShortTime(pbTimestamp: String): String {
        if (pbTimestamp.isBlank()) return ""
        val millis = parseTimestampMillis(pbTimestamp)
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return dt.format(DateTimeFormatter.ofPattern("hh:mm a"))
    }

    fun formatDateLabel(pbTimestamp: String): String {
        if (pbTimestamp.isBlank()) return ""
        val millis = parseTimestampMillis(pbTimestamp)
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        return dt.format(DateTimeFormatter.ofPattern("dd MMM, hh:mm a"))
    }

    fun uriToMultipart(
        context: Context,
        uri: Uri,
        partName: String,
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
