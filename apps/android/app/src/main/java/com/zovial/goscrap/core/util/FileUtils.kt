package com.zovial.goscrap.core.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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

    data class ApiErrorInfo(
        val statusCode: Int,
        val code: String?,
        val message: String,
    )

    fun parseApiError(error: Throwable, fallback: String = "Request failed"): ApiErrorInfo {
        if (error is HttpException) {
            val statusCode = error.code()
            val raw = error.response()?.errorBody()?.string().orEmpty()
            if (raw.isNotBlank()) {
                runCatching {
                    val obj = json.parseToJsonElement(raw).jsonObject
                    val errorCode = (obj["code"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                    val msgEl = obj["message"]
                    val parsedMessage = when (msgEl) {
                        is JsonArray -> msgEl.mapNotNull { (it as? JsonPrimitive)?.content }.joinToString("; ")
                        is JsonPrimitive -> msgEl.content
                        else -> ""
                    }
                    if (parsedMessage.isNotBlank()) {
                        val finalMsg = if (statusCode == 404 && parsedMessage.startsWith("Cannot ")) {
                            "Server route missing ($statusCode: $parsedMessage). Please redeploy the backend service."
                        } else {
                            parsedMessage
                        }
                        return ApiErrorInfo(statusCode, errorCode, finalMsg)
                    }
                    val err = (obj["error"] as? JsonPrimitive)?.content
                    if (!err.isNullOrBlank()) {
                        return ApiErrorInfo(statusCode, errorCode, err)
                    }
                }
            }
            val friendly = when (statusCode) {
                502, 503, 504 -> "Server is waking up or temporarily unavailable ($statusCode). Please wait a few seconds and try again."
                429 -> "Too many requests. Please wait a moment and try again."
                else -> "Server error ($statusCode)"
            }
            return ApiErrorInfo(statusCode, null, friendly)
        }
        val msg = when (error) {
            is java.net.SocketTimeoutException -> "Connection timed out while contacting the server. It may be waking up — please try again."
            is java.net.UnknownHostException -> "No internet connection or server unreachable. Please check your network."
            is java.io.IOException -> error.message?.takeIf { it.isNotBlank() } ?: "Network connection error. Please try again."
            else -> error.message?.takeIf { it.isNotBlank() } ?: fallback
        }
        return ApiErrorInfo(0, null, msg)
    }

    fun parseErrorMessage(error: Throwable, fallback: String = "Request failed"): String =
        parseApiError(error, fallback).message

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

    const val MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024L

    data class AttachmentMeta(
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
    )

    fun readAttachmentMeta(context: Context, uri: Uri): AttachmentMeta {
        val resolver = context.contentResolver
        val inferredFromExt = when (uri.path?.substringAfterLast('.', "")?.lowercase()) {
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "webm" -> "video/webm"
            "mp4" -> "video/mp4"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            else -> null
        }
        val mime = (resolver.getType(uri) ?: inferredFromExt ?: "application/octet-stream")
            .substringBefore(';')
            .trim()
            .lowercase()
        var displayName = if (uri.scheme == "file") uri.lastPathSegment.orEmpty() else ""
        var size = if (uri.scheme == "file") {
            runCatching { java.io.File(uri.path.orEmpty()).length() }.getOrDefault(0L)
        } else 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        }
        val safeName = displayName
            .replace(Regex("[^\\w.\\- ()]"), "_")
            .take(100)
            .ifBlank { defaultFileNameForMime(mime) }
        return AttachmentMeta(fileName = safeName, mimeType = mime, sizeBytes = size)
    }

    private fun defaultFileNameForMime(mime: String): String = when {
        mime.startsWith("image/png") -> "image.png"
        mime.startsWith("image/webp") -> "image.webp"
        mime.startsWith("image/gif") -> "image.gif"
        mime.startsWith("image/") -> "photo.jpg"
        mime.startsWith("video/mp4") -> "video.mp4"
        mime.startsWith("video/webm") -> "video.webm"
        mime.startsWith("video/") -> "video.mp4"
        mime == "application/pdf" -> "document.pdf"
        mime.startsWith("text/") -> "document.txt"
        else -> "attachment.bin"
    }

    fun formatFileSize(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }

    fun uriToChatAttachmentPart(
        context: Context,
        uri: Uri,
        partName: String = "file",
    ): Result<Pair<MultipartBody.Part, AttachmentMeta>> = runCatching {
        val resolver = context.contentResolver
        val meta = readAttachmentMeta(context, uri)
        if (meta.sizeBytes > MAX_ATTACHMENT_BYTES) {
            error("File exceeds the 10 MB limit (${formatFileSize(meta.sizeBytes)}).")
        }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected file.")
        if (bytes.isEmpty()) error("Selected file is empty.")
        if (bytes.size.toLong() > MAX_ATTACHMENT_BYTES) {
            error("File exceeds the 10 MB limit.")
        }
        val body = bytes.toRequestBody(meta.mimeType.toMediaTypeOrNull())
        val part = MultipartBody.Part.createFormData(partName, meta.fileName, body)
        part to meta.copy(sizeBytes = bytes.size.toLong())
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
