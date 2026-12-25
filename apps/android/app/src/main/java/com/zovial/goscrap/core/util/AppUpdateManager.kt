package com.zovial.goscrap.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.data.remote.GoScrapApi
import com.zovial.goscrap.data.remote.dto.AppVersionResponseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data class Available(val info: AppVersionResponseDto) : AppUpdateState()
    data class Downloading(val info: AppVersionResponseDto, val progress: Float) : AppUpdateState()
    data class NeedsInstallPermission(val info: AppVersionResponseDto, val apkFile: File) : AppUpdateState()
    data class ReadyToInstall(val info: AppVersionResponseDto, val apkFile: File) : AppUpdateState()
    data class Failed(val info: AppVersionResponseDto, val message: String) : AppUpdateState()
}

object AppUpdateManager {
    private const val UPDATE_DIR = "updates"
    private const val UPDATE_FILE_NAME = "goscrap-update.apk"

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun checkForUpdate(api: GoScrapApi): AppVersionResponseDto? = withContext(Dispatchers.IO) {
        val remote = runCatching { api.getAppVersion() }.getOrNull() ?: return@withContext null
        if (remote.latestVersionCode > BuildConfig.VERSION_CODE &&
            remote.apkUrl.startsWith("https://")
        ) {
            remote
        } else {
            null
        }
    }

    suspend fun downloadApk(
        context: Context,
        info: AppVersionResponseDto,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(info.apkUrl.startsWith("https://")) {
                "Update download URL must use HTTPS."
            }
            val updatesDir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
            val tempFile = File(updatesDir, "$UPDATE_FILE_NAME.part")
            val finalFile = File(updatesDir, UPDATE_FILE_NAME)
            if (tempFile.exists()) tempFile.delete()

            val request = Request.Builder()
                .url(info.apkUrl)
                .header("Cache-Control", "no-cache")
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed (HTTP ${response.code})")
                }
                val body = response.body
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                val digest = MessageDigest.getInstance("SHA-256")

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val pct = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                        output.flush()
                    }
                }

                if (tempFile.length() < 100_000L) {
                    tempFile.delete()
                    error("Downloaded file is incomplete or invalid.")
                }

                val expectedSha = info.sha256?.trim()?.lowercase().orEmpty()
                if (expectedSha.isNotBlank()) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha) {
                        tempFile.delete()
                        error("APK checksum verification failed. Please retry.")
                    }
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tempFile.renameTo(finalFile)) {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
            }
            withContext(Dispatchers.Main) { onProgress(1f) }
            finalFile
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun launchInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
