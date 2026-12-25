package com.zovial.goscrap.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.emoji2.emojipicker.EmojiPickerView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.SubcomposeAsyncImage
import com.zovial.goscrap.core.util.MediaShareHelper
import kotlinx.coroutines.launch

@Composable
fun FullScreenImageDialog(
    imageUrl: String,
    fileName: String,
    mimeType: String,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            SubcomposeAsyncImage(
                model = imageUrl,
                contentDescription = fileName.ifBlank { "Image preview" },
                contentScale = ContentScale.Fit,
                loading = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
                },
                error = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Unable to load image.", color = Color.White)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.5f
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = nextScale
                            if (nextScale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY,
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                }
                Row {
                    IconButton(
                        onClick = {
                            scope.launch {
                                MediaShareHelper.shareMediaFromUrlOrUri(
                                    context = context,
                                    urlOrUri = imageUrl,
                                    mimeType = mimeType.ifBlank { "image/jpeg" },
                                    fileName = fileName.ifBlank { "goscrap_photo.jpg" },
                                ).onFailure {
                                    onFeedback(it.message ?: "Unable to share image.")
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share image", tint = Color.White)
                    }
                    if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) {
                        IconButton(
                            onClick = {
                                MediaShareHelper.enqueueSystemDownload(
                                    context = context,
                                    url = imageUrl,
                                    fileName = fileName.ifBlank { "goscrap_photo.jpg" },
                                    mimeType = mimeType.ifBlank { "image/jpeg" },
                                ).onSuccess {
                                    onFeedback("Downloading image...")
                                }.onFailure {
                                    onFeedback(it.message ?: "Unable to download image.")
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download image", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FullScreenVideoDialog(
    videoUrl: String,
    fileName: String,
    mimeType: String,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = error.localizedMessage ?: "Unable to play video."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            if (isBuffering) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            playbackError?.let { err ->
                Text(
                    text = err,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(12.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
                }
                Row {
                    IconButton(
                        onClick = {
                            scope.launch {
                                MediaShareHelper.shareMediaFromUrlOrUri(
                                    context = context,
                                    urlOrUri = videoUrl,
                                    mimeType = mimeType.ifBlank { "video/mp4" },
                                    fileName = fileName.ifBlank { "goscrap_video.mp4" },
                                ).onFailure {
                                    onFeedback(it.message ?: "Unable to share video.")
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share video", tint = Color.White)
                    }
                    if (videoUrl.startsWith("http://") || videoUrl.startsWith("https://")) {
                        IconButton(
                            onClick = {
                                MediaShareHelper.enqueueSystemDownload(
                                    context = context,
                                    url = videoUrl,
                                    fileName = fileName.ifBlank { "goscrap_video.mp4" },
                                    mimeType = mimeType.ifBlank { "video/mp4" },
                                ).onSuccess {
                                    onFeedback("Downloading video...")
                                }.onFailure {
                                    onFeedback(it.message ?: "Unable to download video.")
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = "Download video", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NativeEmojiPickerPanel(
    onEmojiSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { ctx ->
            EmojiPickerView(ctx).apply {
                setOnEmojiPickedListener { item ->
                    onEmojiSelected(item.emoji)
                }
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp),
    )
}
