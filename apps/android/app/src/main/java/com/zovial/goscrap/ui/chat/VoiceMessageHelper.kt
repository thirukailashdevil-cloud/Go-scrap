package com.zovial.goscrap.ui.chat

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class VoiceNoteRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun start(): Result<File> = runCatching {
        cancel()
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(64_000)
        mr.setAudioSamplingRate(44_100)
        mr.setMaxDuration(5 * 60 * 1000) // 5 minutes max
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outputFile = file
        startedAtMs = System.currentTimeMillis()
        file
    }.onFailure {
        cancel()
    }

    fun elapsedSeconds(): Int {
        if (startedAtMs == 0L) return 0
        return ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(0)
    }

    fun stopAndKeep(): Result<Pair<Uri, Int>> = runCatching {
        val mr = recorder ?: error("Not recording")
        val file = outputFile ?: error("Missing output file")
        val durationSec = elapsedSeconds().coerceAtLeast(1)
        try {
            mr.stop()
        } finally {
            mr.reset()
            mr.release()
            recorder = null
            startedAtMs = 0L
        }
        if (!file.exists() || file.length() < 128L) {
            file.delete()
            error("Voice note was too short.")
        }
        Uri.fromFile(file) to durationSec
    }.onFailure {
        outputFile?.delete()
        outputFile = null
    }

    fun cancel() {
        recorder?.let { mr ->
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        recorder = null
        outputFile?.let { runCatching { it.delete() } }
        outputFile = null
        startedAtMs = 0L
    }
}

data class VoicePlaybackState(
    val activeKey: String? = null,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val error: String? = null,
)

/**
 * Single shared voice-note player scoped to Chat so only one voice message plays at a time.
 */
object VoiceMessagePlayer {
    private var mediaPlayer: MediaPlayer? = null
    private val _state = MutableStateFlow(VoicePlaybackState())
    val state: StateFlow<VoicePlaybackState> = _state.asStateFlow()

    fun toggle(context: Context, key: String, source: String) {
        val current = _state.value
        val mp = mediaPlayer
        if (current.activeKey == key && mp != null) {
            if (current.isPlaying) {
                runCatching { mp.pause() }
                _state.value = current.copy(isPlaying = false, positionMs = runCatching { mp.currentPosition }.getOrDefault(0))
            } else if (!current.isPreparing) {
                runCatching { mp.start() }
                _state.value = current.copy(isPlaying = true)
            }
            return
        }
        stop()
        _state.value = VoicePlaybackState(activeKey = key, isPreparing = true)
        val player = MediaPlayer()
        mediaPlayer = player
        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            if (source.startsWith("http://") || source.startsWith("https://")) {
                player.setDataSource(source)
            } else {
                player.setDataSource(context, Uri.parse(source))
            }
            player.setOnPreparedListener { ready ->
                ready.start()
                _state.value = VoicePlaybackState(
                    activeKey = key,
                    isPlaying = true,
                    isPreparing = false,
                    positionMs = 0,
                    durationMs = ready.duration.coerceAtLeast(0),
                )
            }
            player.setOnCompletionListener {
                _state.value = _state.value.copy(isPlaying = false, positionMs = 0)
                runCatching { player.seekTo(0) }
            }
            player.setOnErrorListener { _, _, _ ->
                _state.value = VoicePlaybackState(activeKey = key, error = "Unable to play audio.")
                releaseInternal()
                true
            }
            player.prepareAsync()
        }.onFailure {
            _state.value = VoicePlaybackState(activeKey = key, error = "Unable to load voice note.")
            releaseInternal()
        }
    }

    fun pollPosition() {
        val mp = mediaPlayer ?: return
        val current = _state.value
        if (current.activeKey != null && current.isPlaying) {
            runCatching {
                _state.value = current.copy(
                    positionMs = mp.currentPosition.coerceAtLeast(0),
                    durationMs = mp.duration.coerceAtLeast(current.durationMs),
                )
            }
        }
    }

    fun seekTo(key: String, fraction: Float) {
        val mp = mediaPlayer ?: return
        val current = _state.value
        if (current.activeKey != key || current.durationMs <= 0) return
        val targetMs = (fraction.coerceIn(0f, 1f) * current.durationMs).toInt()
        runCatching {
            mp.seekTo(targetMs)
            _state.value = current.copy(positionMs = targetMs)
        }
    }

    fun stop() {
        releaseInternal()
        _state.value = VoicePlaybackState()
    }

    private fun releaseInternal() {
        mediaPlayer?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        mediaPlayer = null
    }
}

fun formatDurationSeconds(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val mins = s / 60
    val rem = s % 60
    return "%d:%02d".format(mins, rem)
}
