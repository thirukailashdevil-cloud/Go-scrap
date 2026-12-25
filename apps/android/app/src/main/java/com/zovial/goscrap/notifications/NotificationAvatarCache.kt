package com.zovial.goscrap.notifications

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.LruCache
import androidx.core.graphics.drawable.IconCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object NotificationAvatarCache {
    private const val AVATAR_SIZE_PX = 160
    private val memoryCache = LruCache<String, Bitmap>(32)

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val fallbackColors = intArrayOf(
        Color.parseColor("#1B5E20"),
        Color.parseColor("#00695C"),
        Color.parseColor("#1565C0"),
        Color.parseColor("#4527A0"),
        Color.parseColor("#AD1457"),
        Color.parseColor("#E65100"),
        Color.parseColor("#2E7D32"),
    )

    suspend fun loadIcon(
        context: Context,
        avatarUrl: String?,
        displayName: String,
    ): IconCompat = withContext(Dispatchers.IO) {
        val bitmap = loadBitmap(context, avatarUrl, displayName)
        IconCompat.createWithBitmap(bitmap)
    }

    fun loadFallbackIcon(displayName: String): IconCompat =
        IconCompat.createWithBitmap(createInitialsBitmap(displayName))

    suspend fun loadBitmap(
        context: Context,
        avatarUrl: String?,
        displayName: String,
    ): Bitmap = withContext(Dispatchers.IO) {
        val url = avatarUrl?.trim().orEmpty()
        if (url.startsWith("http://") || url.startsWith("https://")) {
            memoryCache.get(url)?.let { return@withContext it }

            val diskFile = cacheFileFor(context, url)
            if (diskFile.exists() && diskFile.length() > 0L) {
                val cached = BitmapFactory.decodeFile(diskFile.absolutePath)
                if (cached != null) {
                    memoryCache.put(url, cached)
                    return@withContext cached
                }
            }

            val downloaded = runCatching {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val bytes = resp.body.bytes()
                    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@use null
                    val circle = cropToCircle(decoded, AVATAR_SIZE_PX)
                    if (decoded !== circle) decoded.recycle()
                    saveToDisk(diskFile, circle)
                    memoryCache.put(url, circle)
                    circle
                }
            }.getOrNull()

            if (downloaded != null) return@withContext downloaded
        }
        return@withContext createInitialsBitmap(displayName)
    }

    private fun cacheFileFor(context: Context, url: String): File {
        val dir = File(context.cacheDir, "notif_avatars")
        if (!dir.exists()) dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(dir, "$hex.png")
    }

    private fun saveToDisk(file: File, bitmap: Bitmap) {
        runCatching {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
        }
    }

    private fun cropToCircle(src: Bitmap, size: Int): Bitmap {
        val scaled = Bitmap.createScaledBitmap(src, size, size, true)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = size / 2f
        canvas.drawCircle(radius, radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, Rect(0, 0, size, size), Rect(0, 0, size, size), paint)
        if (scaled !== src && scaled !== output) scaled.recycle()
        return output
    }

    private fun createInitialsBitmap(displayName: String): Bitmap {
        val output = Bitmap.createBitmap(AVATAR_SIZE_PX, AVATAR_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val colorIdx = abs(displayName.lowercase().hashCode()) % fallbackColors.size
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fallbackColors[colorIdx]
        }
        val radius = AVATAR_SIZE_PX / 2f
        canvas.drawCircle(radius, radius, radius, bgPaint)

        val initials = displayName
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "G" }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (initials.length == 1) 66f else 56f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val textBounds = Rect()
        textPaint.getTextBounds(initials, 0, initials.length, textBounds)
        val y = radius - textBounds.exactCenterY()
        canvas.drawText(initials, radius, y, textPaint)
        return output
    }
}
