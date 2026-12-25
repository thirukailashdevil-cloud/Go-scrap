package com.zovial.goscrap.ui.chat

import android.content.Context
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import com.zovial.goscrap.data.remote.SocketIoChatClient
import com.zovial.goscrap.data.remote.dto.CallIceConfigResponseDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.UUID

enum class CallPhase {
    IDLE,
    OUTGOING_RINGING,
    INCOMING_RINGING,
    CONNECTING,
    CONNECTED,
    ENDED,
    FAILED,
}

data class ActiveCallState(
    val phase: CallPhase = CallPhase.IDLE,
    val callId: String = "",
    val conversationId: String = "",
    val peerName: String = "",
    val peerAvatarUrl: String = "",
    val isVideo: Boolean = false,
    val isOutgoing: Boolean = true,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isVideoEnabled: Boolean = true,
    val hasTurnServer: Boolean = false,
    val elapsedSeconds: Int = 0,
    val statusText: String = "",
)

/**
 * Self-contained WebRTC call controller for GoScrap Chat.
 * Uses the authenticated Socket.IO ChatGateway strictly for signalling.
 */
class WebRtcCallManager(
    private val context: Context,
    private val socketClient: SocketIoChatClient,
    private val fetchIceConfig: suspend () -> Result<CallIceConfigResponseDto>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val eglBase: EglBase by lazy { EglBase.create() }
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var ringtone: Ringtone? = null
    private var timerJob: Job? = null
    private var pendingIce = mutableListOf<IceCandidate>()
    private var remoteDescriptionSet = false

    private val _state = MutableStateFlow(ActiveCallState())
    val state: StateFlow<ActiveCallState> = _state.asStateFlow()

    private val _localTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val localTrackFlow: StateFlow<VideoTrack?> = _localTrackFlow.asStateFlow()

    private val _remoteTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val remoteTrackFlow: StateFlow<VideoTrack?> = _remoteTrackFlow.asStateFlow()

    init {
        scope.launch {
            socketClient.callAccepts.collect { evt ->
                val cur = _state.value
                if (cur.callId == evt.callId && cur.isOutgoing && cur.phase == CallPhase.OUTGOING_RINGING) {
                    _state.value = cur.copy(phase = CallPhase.CONNECTING, statusText = "Connecting...")
                    createOffer()
                }
            }
        }
        scope.launch {
            socketClient.callRejects.collect { evt ->
                val cur = _state.value
                if (cur.callId == evt.callId) {
                    finishCall(CallPhase.ENDED, "Call declined")
                }
            }
        }
        scope.launch {
            socketClient.callEnds.collect { evt ->
                val cur = _state.value
                if (cur.callId == evt.callId) {
                    finishCall(CallPhase.ENDED, "Call ended")
                }
            }
        }
        scope.launch {
            socketClient.callOffers.collect { evt ->
                val cur = _state.value
                if (cur.callId == evt.callId && !cur.isOutgoing) {
                    handleRemoteOffer(evt.sdp)
                }
            }
        }
        scope.launch {
            socketClient.callAnswers.collect { evt ->
                val cur = _state.value
                if (cur.callId == evt.callId && cur.isOutgoing) {
                    handleRemoteAnswer(evt.sdp)
                }
            }
        }
        scope.launch {
            socketClient.callIceCandidates.collect { evt ->
                val cur = _state.value
                if (cur.callId == evt.callId) {
                    val candidate = IceCandidate(evt.sdpMid, evt.sdpMLineIndex, evt.candidate)
                    if (remoteDescriptionSet) {
                        peerConnection?.addIceCandidate(candidate)
                    } else {
                        pendingIce.add(candidate)
                    }
                }
            }
        }
    }

    fun startOutgoingCall(
        conversationId: String,
        peerName: String,
        peerAvatarUrl: String,
        isVideo: Boolean,
    ) {
        val callId = UUID.randomUUID().toString()
        _state.value = ActiveCallState(
            phase = CallPhase.OUTGOING_RINGING,
            callId = callId,
            conversationId = conversationId,
            peerName = peerName,
            peerAvatarUrl = peerAvatarUrl,
            isVideo = isVideo,
            isOutgoing = true,
            isVideoEnabled = isVideo,
            isSpeakerOn = isVideo,
            statusText = "Calling...",
        )
        scope.launch {
            preparePeerConnection(isVideo)
            socketClient.emitCallInvite(conversationId, callId, if (isVideo) "VIDEO" else "VOICE")
        }
    }

    fun showIncomingCall(
        conversationId: String,
        callId: String,
        callerName: String,
        callerAvatarUrl: String,
        isVideo: Boolean,
        customRingtoneUri: String? = null,
    ) {
        if (_state.value.phase != CallPhase.IDLE) {
            socketClient.emitCallReject(conversationId, callId, "busy")
            return
        }
        _state.value = ActiveCallState(
            phase = CallPhase.INCOMING_RINGING,
            callId = callId,
            conversationId = conversationId,
            peerName = callerName,
            peerAvatarUrl = callerAvatarUrl,
            isVideo = isVideo,
            isOutgoing = false,
            isVideoEnabled = isVideo,
            isSpeakerOn = isVideo,
            statusText = if (isVideo) "Incoming video call" else "Incoming voice call",
        )
        startRingtone(customRingtoneUri)
    }

    fun acceptIncomingCall() {
        val cur = _state.value
        if (cur.phase != CallPhase.INCOMING_RINGING) return
        stopRingtone()
        _state.value = cur.copy(phase = CallPhase.CONNECTING, statusText = "Connecting...")
        scope.launch {
            preparePeerConnection(cur.isVideo)
            socketClient.emitCallAccept(cur.conversationId, cur.callId)
        }
    }

    fun rejectIncomingCall() {
        val cur = _state.value
        stopRingtone()
        if (cur.callId.isNotBlank()) {
            socketClient.emitCallReject(cur.conversationId, cur.callId, "declined")
        }
        cleanup()
        _state.value = ActiveCallState()
    }

    fun hangUp() {
        val cur = _state.value
        stopRingtone()
        if (cur.callId.isNotBlank()) {
            socketClient.emitCallEnd(cur.conversationId, cur.callId, cur.elapsedSeconds)
        }
        cleanup()
        _state.value = ActiveCallState()
    }

    fun toggleMute() {
        val next = !_state.value.isMuted
        localAudioTrack?.setEnabled(!next)
        _state.value = _state.value.copy(isMuted = next)
    }

    fun toggleSpeaker() {
        val next = !_state.value.isSpeakerOn
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = next
        }
        _state.value = _state.value.copy(isSpeakerOn = next)
    }

    fun toggleVideo() {
        val next = !_state.value.isVideoEnabled
        localVideoTrack?.setEnabled(next)
        _state.value = _state.value.copy(isVideoEnabled = next)
    }

    fun switchCamera() {
        runCatching { videoCapturer?.switchCamera(null) }
    }

    private suspend fun preparePeerConnection(isVideo: Boolean) {
        ensureFactory()
        val iceCfg = fetchIceConfig().getOrNull()
        val rtcServers = mutableListOf<PeerConnection.IceServer>()
        if (iceCfg != null && iceCfg.iceServers.isNotEmpty()) {
            iceCfg.iceServers.forEach { srv ->
                val builder = PeerConnection.IceServer.builder(srv.urls)
                if (!srv.username.isNullOrBlank()) builder.setUsername(srv.username)
                if (!srv.credential.isNullOrBlank()) builder.setPassword(srv.credential)
                rtcServers.add(builder.createIceServer())
            }
        } else {
            rtcServers.add(
                PeerConnection.IceServer.builder(listOf("stun:stun.l.google.com:19302")).createIceServer(),
            )
        }
        _state.value = _state.value.copy(hasTurnServer = iceCfg?.hasTurnServer == true)

        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = isVideo
        }

        val config = PeerConnection.RTCConfiguration(rtcServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        remoteDescriptionSet = false
        pendingIce.clear()

        val pc = peerConnectionFactory?.createPeerConnection(
            config,
            object : PeerConnection.Observer {
                override fun onIceCandidate(candidate: IceCandidate) {
                    val cur = _state.value
                    socketClient.emitCallIceCandidate(
                        cur.conversationId,
                        cur.callId,
                        candidate.sdpMid,
                        candidate.sdpMLineIndex,
                        candidate.sdp,
                    )
                }

                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
                override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit
                override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit
                override fun onAddStream(stream: MediaStream?) = Unit
                override fun onRemoveStream(stream: MediaStream?) = Unit
                override fun onDataChannel(dc: DataChannel?) = Unit
                override fun onRenegotiationNeeded() = Unit

                override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                    val track = receiver?.track()
                    if (track is VideoTrack) {
                        remoteVideoTrack = track
                        _remoteTrackFlow.value = track
                    }
                }

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                    scope.launch {
                        when (newState) {
                            PeerConnection.IceConnectionState.CONNECTED,
                            PeerConnection.IceConnectionState.COMPLETED,
                            -> {
                                _state.value = _state.value.copy(phase = CallPhase.CONNECTED, statusText = "Connected")
                                startTimer()
                            }
                            PeerConnection.IceConnectionState.DISCONNECTED -> {
                                _state.value = _state.value.copy(statusText = "Reconnecting...")
                            }
                            PeerConnection.IceConnectionState.FAILED -> {
                                finishCall(
                                    CallPhase.FAILED,
                                    if (_state.value.hasTurnServer) "Connection failed." else "Connection failed (TURN relay not configured for this network).",
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            },
        ) ?: run {
            finishCall(CallPhase.FAILED, "WebRTC initialization failed.")
            return
        }
        peerConnection = pc

        val factory = peerConnectionFactory ?: return
        val aSource = factory.createAudioSource(MediaConstraints())
        audioSource = aSource
        val aTrack = factory.createAudioTrack("goscrap_audio", aSource)
        localAudioTrack = aTrack
        pc.addTrack(aTrack, listOf("goscrap_stream"))

        if (isVideo) {
            val capturer = createCameraCapturer()
            if (capturer != null) {
                videoCapturer = capturer
                val helper = SurfaceTextureHelper.create("GoScrapCaptureThread", eglBase.eglBaseContext)
                surfaceTextureHelper = helper
                val vSource = factory.createVideoSource(capturer.isScreencast)
                videoSource = vSource
                capturer.initialize(helper, context, vSource.capturerObserver)
                runCatching { capturer.startCapture(640, 480, 24) }
                val vTrack = factory.createVideoTrack("goscrap_video", vSource)
                localVideoTrack = vTrack
                _localTrackFlow.value = vTrack
                pc.addTrack(vTrack, listOf("goscrap_stream"))
            }
        }
    }

    private fun createOffer() {
        val pc = peerConnection ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", _state.value.isVideo.toString()))
        }
        pc.createOffer(
            object : SimpleSdpObserver() {
                override fun onCreateSuccess(desc: SessionDescription) {
                    pc.setLocalDescription(SimpleSdpObserver(), desc)
                    val cur = _state.value
                    socketClient.emitCallOffer(cur.conversationId, cur.callId, desc.description)
                }
            },
            constraints,
        )
    }

    private fun handleRemoteOffer(sdp: String) {
        val pc = peerConnection ?: return
        pc.setRemoteDescription(
            object : SimpleSdpObserver() {
                override fun onSetSuccess() {
                    remoteDescriptionSet = true
                    flushPendingIce()
                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", _state.value.isVideo.toString()))
                    }
                    pc.createAnswer(
                        object : SimpleSdpObserver() {
                            override fun onCreateSuccess(desc: SessionDescription) {
                                pc.setLocalDescription(SimpleSdpObserver(), desc)
                                val cur = _state.value
                                socketClient.emitCallAnswer(cur.conversationId, cur.callId, desc.description)
                            }
                        },
                        constraints,
                    )
                }
            },
            SessionDescription(SessionDescription.Type.OFFER, sdp),
        )
    }

    private fun handleRemoteAnswer(sdp: String) {
        val pc = peerConnection ?: return
        pc.setRemoteDescription(
            object : SimpleSdpObserver() {
                override fun onSetSuccess() {
                    remoteDescriptionSet = true
                    flushPendingIce()
                }
            },
            SessionDescription(SessionDescription.Type.ANSWER, sdp),
        )
    }

    private fun flushPendingIce() {
        val pc = peerConnection ?: return
        pendingIce.forEach { pc.addIceCandidate(it) }
        pendingIce.clear()
    }

    private fun ensureFactory() {
        if (peerConnectionFactory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .createInitializationOptions(),
        )
        peerConnectionFactory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context)
        val front = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
        val chosen = front ?: enumerator.deviceNames.firstOrNull() ?: return null
        return enumerator.createCapturer(chosen, null)
    }

    private fun startRingtone(customUri: String?) {
        stopRingtone()
        runCatching {
            val uri = customUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(context, uri)?.also { it.play() }
        }
    }

    private fun stopRingtone() {
        runCatching { ringtone?.stop() }
        ringtone = null
    }

    private fun startTimer() {
        if (timerJob != null) return
        timerJob = scope.launch {
            while (_state.value.phase == CallPhase.CONNECTED) {
                delay(1000)
                _state.value = _state.value.copy(elapsedSeconds = _state.value.elapsedSeconds + 1)
            }
        }
    }

    private fun finishCall(phase: CallPhase, message: String) {
        stopRingtone()
        cleanup()
        _state.value = _state.value.copy(phase = phase, statusText = message)
        scope.launch {
            delay(1600)
            if (_state.value.phase == phase) {
                _state.value = ActiveCallState()
            }
        }
    }

    fun cleanup() {
        timerJob?.cancel()
        timerJob = null
        remoteDescriptionSet = false
        pendingIce.clear()
        runCatching { videoCapturer?.stopCapture() }
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        _localTrackFlow.value = null
        remoteVideoTrack = null
        _remoteTrackFlow.value = null
        runCatching { videoSource?.dispose() }
        videoSource = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { audioSource?.dispose() }
        audioSource = null
        runCatching { peerConnection?.close() }
        runCatching { peerConnection?.dispose() }
        peerConnection = null
        runCatching {
            audioManager.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
        }
    }

    fun release() {
        hangUp()
        runCatching { peerConnectionFactory?.dispose() }
        peerConnectionFactory = null
        runCatching { eglBase.release() }
    }
}

private open class SimpleSdpObserver : SdpObserver {
    override fun onCreateSuccess(desc: SessionDescription) = Unit
    override fun onSetSuccess() = Unit
    override fun onCreateFailure(error: String?) = Unit
    override fun onSetFailure(error: String?) = Unit
}
