package com.zovial.goscrap.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zovial.goscrap.ui.components.UserAvatar
import org.webrtc.EglBase
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun ChatCallDialogScreen(
    callManager: WebRtcCallManager,
    onDismiss: () -> Unit,
) {
    val state by callManager.state.collectAsStateWithLifecycle()
    val localTrack by callManager.localTrackFlow.collectAsStateWithLifecycle()
    val remoteTrack by callManager.remoteTrackFlow.collectAsStateWithLifecycle()

    if (state.phase == CallPhase.IDLE) return

    Dialog(
        onDismissRequest = { /* Require explicit Accept/Decline/HangUp */ },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B141A)),
        ) {
            if (state.isVideo && remoteTrack != null) {
                WebRtcVideoSurface(
                    track = remoteTrack,
                    eglBase = callManager.eglBase,
                    mirror = false,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    UserAvatar(
                        name = state.peerName.ifBlank { "Member" },
                        avatarUrl = state.peerAvatarUrl,
                        size = 110.dp,
                        isOnline = state.phase == CallPhase.CONNECTED,
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = state.peerName.ifBlank { "GoScrap Member" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (state.phase == CallPhase.CONNECTED) {
                            formatDurationSeconds(state.elapsedSeconds)
                        } else {
                            state.statusText
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color(0xFFAEBAC1),
                    )
                    if (!state.hasTurnServer && state.phase != CallPhase.INCOMING_RINGING && state.phase != CallPhase.CONNECTED) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = Color(0x33D97706),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = "STUN-only mode (TURN relay not set in Render env).",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFCD34D),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            if (state.isVideo && localTrack != null && state.isVideoEnabled) {
                WebRtcVideoSurface(
                    track = localTrack,
                    eglBase = callManager.eglBase,
                    mirror = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .size(width = 110.dp, height = 154.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
            }

            // Bottom Controls
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 36.dp, start = 20.dp, end = 20.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.phase == CallPhase.INCOMING_RINGING) {
                    FloatingActionButton(
                        onClick = {
                            callManager.rejectIncomingCall()
                            onDismiss()
                        },
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White,
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Outlined.CallEnd, contentDescription = "Decline")
                    }
                    FloatingActionButton(
                        onClick = { callManager.acceptIncomingCall() },
                        containerColor = Color(0xFF00A884),
                        contentColor = Color.White,
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Outlined.Call, contentDescription = "Accept")
                    }
                } else {
                    IconButton(
                        onClick = { callManager.toggleMute() },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (state.isMuted) Color.White else Color(0xFF202C33)),
                    ) {
                        Icon(
                            if (state.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                            contentDescription = "Mute",
                            tint = if (state.isMuted) Color.Black else Color.White,
                        )
                    }
                    IconButton(
                        onClick = { callManager.toggleSpeaker() },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(if (state.isSpeakerOn) Color.White else Color(0xFF202C33)),
                    ) {
                        Icon(
                            if (state.isSpeakerOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeDown,
                            contentDescription = "Speaker",
                            tint = if (state.isSpeakerOn) Color.Black else Color.White,
                        )
                    }
                    if (state.isVideo) {
                        IconButton(
                            onClick = { callManager.toggleVideo() },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(if (!state.isVideoEnabled) Color.White else Color(0xFF202C33)),
                        ) {
                            Icon(
                                if (state.isVideoEnabled) Icons.Outlined.Videocam else Icons.Outlined.VideocamOff,
                                contentDescription = "Toggle camera",
                                tint = if (!state.isVideoEnabled) Color.Black else Color.White,
                            )
                        }
                        IconButton(
                            onClick = { callManager.switchCamera() },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF202C33)),
                        ) {
                            Icon(
                                Icons.Outlined.Cameraswitch,
                                contentDescription = "Switch camera",
                                tint = Color.White,
                            )
                        }
                    }
                    FloatingActionButton(
                        onClick = {
                            callManager.hangUp()
                            onDismiss()
                        },
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White,
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Outlined.CallEnd, contentDescription = "End call")
                    }
                }
            }
        }
    }
}

@Composable
private fun WebRtcVideoSurface(
    track: VideoTrack?,
    eglBase: EglBase,
    mirror: Boolean,
    modifier: Modifier = Modifier,
) {
    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    DisposableEffect(track) {
        onDispose {
            rendererRef?.let { r -> runCatching { track?.removeSink(r) } }
        }
    }

    AndroidView(
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglBase.eglBaseContext, null)
                setMirror(mirror)
                setEnableHardwareScaler(true)
                rendererRef = this
                track?.addSink(this)
            }
        },
        update = { view ->
            view.setMirror(mirror)
        },
        modifier = modifier,
    )
}
