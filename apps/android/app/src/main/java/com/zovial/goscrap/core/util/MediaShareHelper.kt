package com.zovial.goscrap.core.util

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object MediaShareHelper {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .build()
    }

    fun createCameraPhotoUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "photo_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun createCameraVideoUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "video_${System.currentTimeMillis()}.mp4")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun shareText(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share message"))
    }

    suspend fun shareMediaFromUrlOrUri(
        context: Context,
        urlOrUri: String,
        mimeType: String,
        fileName: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val contentUri = if (urlOrUri.startsWith("http://") || urlOrUri.startsWith("https://")) {
                val file = downloadToCache(context, urlOrUri, fileName.ifBlank { "goscrap_media" })
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            } else {
                Uri.parse(urlOrUri)
            }
            val safeMime = mimeType.ifBlank { "*/*" }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = safeMime
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(Intent.createChooser(intent, "Share attachment"))
            }
        }
    }

    fun enqueueSystemDownload(
        context: Context,
        url: String,
        fileName: String,
        mimeType: String,
    ): Result<Long> = runCatching {
        val safeName = fileName.replace(Regex("[^\\w.\\- ()]"), "_").ifBlank { "goscrap_download" }
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(safeName)
            .setDescription("Downloading from GO SCRAP")
            .setMimeType(mimeType.ifBlank { null })
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "GoScrap/$safeName")
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(request)
    }

    private fun downloadToCache(context: Context, url: String, fileName: String): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val safeName = fileName.replace(Regex("[^\\w.\\- ()]"), "_").ifBlank { "media" }
        val target = File(dir, safeName)
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Unable to fetch file (HTTP ${resp.code})")
            resp.body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            }
        }
        return target
    }
}
