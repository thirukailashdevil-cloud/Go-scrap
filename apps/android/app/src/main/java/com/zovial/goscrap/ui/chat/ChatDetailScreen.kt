package com.zovial.goscrap.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.data.remote.dto.ChatReactionDto
import com.zovial.goscrap.data.remote.dto.LinkPreviewDto
import com.zovial.goscrap.data.remote.dto.StickerPackDto
import kotlinx.coroutines.delay
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Forward
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.core.util.MediaShareHelper
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.UserAvatar
import kotlinx.coroutines.launch

private val quickEmojis = listOf("👍", "♻️", "✅", "🙏", "📦", "🚛", "💚", "😊")
private val reportReasons = listOf("Spam", "Harassment", "Scam / Fraud", "Inappropriate content", "Other")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    myUserId: String,
    conversation: ConversationEntity?,
    messages: List<MessageEntity>,
    uiState: ChatUiState,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    onSend: (body: String, attachment: Uri?, replyTo: MessageEntity?) -> Unit,
    onRetry: (String) -> Unit,
    onTyping: () -> Unit,
    onMarkMessageRead: (MessageEntity) -> Unit,
    onToggleMute: (conversationId: String, currentlyMuted: Boolean) -> Unit = { _, _ -> },
    onToggleBlock: (peerId: String, currentlyBlocked: Boolean) -> Unit,
    onViewPublicProfile: (peerId: String) -> Unit,
    onDismissPublicProfile: () -> Unit,
    onReport: (peerId: String, reason: String, details: String) -> Unit,
    onClearMessages: () -> Unit,
    initialSharedText: String? = null,
    initialSharedUri: Uri? = null,
    onConsumeSharedContent: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    var draft by remember { mutableStateOf("") }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }
    var replyTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var viewingImage by remember { mutableStateOf<MessageEntity?>(null) }
    var viewingVideo by remember { mutableStateOf<MessageEntity?>(null) }
    var messageActionTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var pendingCameraPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraVideoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraMode by remember { mutableStateOf<String?>(null) }
    var showSearchBar by remember { mutableStateOf(false) }
    var messageSearchQuery by remember { mutableStateOf("") }
    var editingTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var forwardingTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var showChatSettings by remember { mutableStateOf(false) }
    var showStarredDialog by remember { mutableStateOf(false) }
    var starredMessages by remember { mutableStateOf<List<MessageEntity>>(emptyList()) }
    var showChatInfoScreen by remember { mutableStateOf(false) }
    var showAllMediaScreen by remember { mutableStateOf(false) }
    var showStorageScreen by remember { mutableStateOf(false) }
    var emojiPanelTab by remember { mutableIntStateOf(0) } // 0=Emoji, 1=Stickers
    var stickerPacks by remember { mutableStateOf<List<StickerPackDto>>(emptyList()) }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var voiceSeconds by remember { mutableIntStateOf(0) }
    var pendingCallIsVideo by remember { mutableStateOf<Boolean?>(null) }

    val app = remember { context.applicationContext as? GoScrapApp }
    val chatRepo = app?.container?.chatRepository
    val voiceRecorder = remember { VoiceNoteRecorder(context) }
    val voicePlayback by VoiceMessagePlayer.state.collectAsStateWithLifecycle()

    val callManager = remember(chatRepo) {
        chatRepo?.let { repo ->
            WebRtcCallManager(
                context = context,
                socketClient = repo.realtimeSocket,
                fetchIceConfig = { repo.getCallIceConfig() },
            )
        }
    }
    DisposableEffect(callManager) {
        onDispose {
            voiceRecorder.cancel()
            VoiceMessagePlayer.stop()
            callManager?.release()
        }
    }
    LaunchedEffect(voicePlayback.isPlaying) {
        while (voicePlayback.isPlaying) {
            VoiceMessagePlayer.pollPosition()
            delay(250)
        }
    }
    LaunchedEffect(isRecordingVoice) {
        while (isRecordingVoice) {
            voiceSeconds = voiceRecorder.elapsedSeconds()
            delay(500)
        }
    }
    LaunchedEffect(callManager, conversation?.id) {
        val repo = chatRepo ?: return@LaunchedEffect
        val mgr = callManager ?: return@LaunchedEffect
        repo.realtimeSocket.callInvites.collect { evt ->
            if (evt.conversationId == conversation?.id) {
                mgr.showIncomingCall(
                    conversationId = evt.conversationId,
                    callId = evt.callId,
                    callerName = evt.callerName,
                    callerAvatarUrl = evt.callerAvatarUrl,
                    isVideo = evt.callType.equals("VIDEO", ignoreCase = true),
                    customRingtoneUri = conversation.callTone,
                )
            }
        }
    }
    LaunchedEffect(showEmojiPicker, emojiPanelTab) {
        if (showEmojiPicker && emojiPanelTab == 1 && stickerPacks.isEmpty()) {
            chatRepo?.listStickerPacks()?.onSuccess { resp ->
                stickerPacks = resp.packs
            }
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            val callVideo = pendingCallIsVideo
            pendingCallIsVideo = null
            if (callVideo != null && conversation != null) {
                callManager?.startOutgoingCall(
                    conversationId = conversation.id,
                    peerName = conversation.peerName,
                    peerAvatarUrl = conversation.peerAvatarUrl,
                    isVideo = callVideo,
                )
            } else {
                voiceRecorder.start()
                    .onSuccess {
                        isRecordingVoice = true
                        voiceSeconds = 0
                    }
                    .onFailure {
                        Toast.makeText(context, it.message ?: "Unable to start recording.", Toast.LENGTH_SHORT).show()
                    }
            }
        } else {
            pendingCallIsVideo = null
            Toast.makeText(context, "Microphone permission is required for voice notes and calls.", Toast.LENGTH_SHORT).show()
        }
    }

    val startVoiceRecording: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voiceRecorder.start()
                .onSuccess {
                    isRecordingVoice = true
                    voiceSeconds = 0
                }
                .onFailure {
                    Toast.makeText(context, it.message ?: "Unable to start recording.", Toast.LENGTH_SHORT).show()
                }
        } else {
            pendingCallIsVideo = null
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val startCall: (Boolean) -> Unit = { isVideo ->
        val conv = conversation
        if (conv != null && callManager != null) {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                callManager.startOutgoingCall(
                    conversationId = conv.id,
                    peerName = conv.peerName,
                    peerAvatarUrl = conv.peerAvatarUrl,
                    isVideo = isVideo,
                )
            } else {
                pendingCallIsVideo = isVideo
                recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val prefsStore = remember { ChatPreferencesStore(context) }
    val chatPrefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(initialValue = ChatPreferences())
    val convWallpaperUri by remember(conversation?.id) {
        val cid = conversation?.id.orEmpty()
        if (cid.isBlank()) kotlinx.coroutines.flow.flowOf(null)
        else prefsStore.observeConversationWallpaperUri(cid)
    }.collectAsStateWithLifecycle(initialValue = null)
    val effectiveChatPrefs = remember(chatPrefs, conversation?.wallpaperKey) {
        val key = conversation?.wallpaperKey
        if (!key.isNullOrBlank() && !key.equals("DEFAULT", ignoreCase = true)) {
            chatPrefs.copy(wallpaper = ChatWallpaper.fromRaw(key))
        } else {
            chatPrefs
        }
    }
    val allConversations by (app?.container?.chatRepository?.observeConversations()
        ?: remember { kotlinx.coroutines.flow.flowOf(emptyList()) })
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                val meta = PbHelpers.readAttachmentMeta(context, uri)
                if (meta.sizeBytes > PbHelpers.MAX_ATTACHMENT_BYTES) {
                    Toast.makeText(context, "Audio exceeds 10 MB limit.", Toast.LENGTH_LONG).show()
                } else {
                    attachmentUri = uri
                }
            }
        },
    )

    LaunchedEffect(initialSharedText, initialSharedUri) {
        if (!initialSharedText.isNullOrBlank() || initialSharedUri != null) {
            if (!initialSharedText.isNullOrBlank() && draft.isBlank()) {
                draft = initialSharedText
            }
            if (initialSharedUri != null) {
                attachmentUri = initialSharedUri
            }
            onConsumeSharedContent()
        }
    }

    val listState = rememberLazyListState()
    val handlePickedUri: (Uri?) -> Unit = { uri ->
        if (uri != null) {
            val meta = PbHelpers.readAttachmentMeta(context, uri)
            if (meta.sizeBytes > PbHelpers.MAX_ATTACHMENT_BYTES) {
                Toast.makeText(
                    context,
                    "File exceeds 10 MB limit (${PbHelpers.formatFileSize(meta.sizeBytes)}).",
                    Toast.LENGTH_LONG,
                ).show()
            } else {
                attachmentUri = uri
            }
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = handlePickedUri,
    )

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = handlePickedUri,
    )

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        if (saved && pendingCameraPhotoUri != null) {
            attachmentUri = pendingCameraPhotoUri
        }
        pendingCameraPhotoUri = null
    }

    val captureVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo(),
    ) { saved ->
        if (saved && pendingCameraVideoUri != null) {
            handlePickedUri(pendingCameraVideoUri)
        }
        pendingCameraVideoUri = null
    }

    val launchCameraPhoto: () -> Unit = {
        runCatching {
            val uri = MediaShareHelper.createCameraPhotoUri(context)
            pendingCameraPhotoUri = uri
            takePictureLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(context, "Camera unavailable on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    val launchCameraVideo: () -> Unit = {
        runCatching {
            val uri = MediaShareHelper.createCameraVideoUri(context)
            pendingCameraVideoUri = uri
            captureVideoLauncher.launch(uri)
        }.onFailure {
            Toast.makeText(context, "Video camera unavailable on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            when (pendingCameraMode) {
                "photo" -> launchCameraPhoto()
                "video" -> launchCameraVideo()
            }
        } else {
            Toast.makeText(context, "Camera permission is required to capture media.", Toast.LENGTH_SHORT).show()
        }
        pendingCameraMode = null
    }

    val requestCamera: (String) -> Unit = { mode ->
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            if (mode == "photo") launchCameraPhoto() else launchCameraVideo()
        } else {
            pendingCameraMode = mode
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(conversation?.id) {
        val id = conversation?.id
        com.zovial.goscrap.notifications.ChatNotificationManager.setActiveConversation(id)
        onDispose {
            if (com.zovial.goscrap.notifications.ChatNotificationManager.getActiveConversationId() == id) {
                com.zovial.goscrap.notifications.ChatNotificationManager.setActiveConversation(null)
            }
        }
    }
    LaunchedEffect(conversation?.id) {
        val id = conversation?.id ?: return@LaunchedEffect
        com.zovial.goscrap.notifications.ChatNotificationManager.cancelConversationNotification(context, id)
    }

    var prevMessageCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            if (prevMessageCount == 0 || messages.size > prevMessageCount && listState.firstVisibleItemIndex > 1) {
                listState.animateScrollToItem(messages.lastIndex)
            }
            prevMessageCount = messages.size
            messages.forEach { msg ->
                if (msg.senderId != myUserId && msg.status != "READ") {
                    onMarkMessageRead(msg)
                }
            }
        }
    }

    LaunchedEffect(listState, uiState.hasMorePages, uiState.isLoadingMore) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.isScrollInProgress }
            .collect { (firstIdx, _) ->
                if (firstIdx == 0 && uiState.hasMorePages && !uiState.isLoadingMore && messages.isNotEmpty()) {
                    onLoadMore()
                }
            }
    }

    uiState.inspectedProfile?.let { profile ->
        PublicProfileSheet(
            profile = profile,
            onDismiss = onDismissPublicProfile,
            onToggleBlock = {
                onToggleBlock(profile.id, profile.isBlocked)
            },
            onReport = {
                onDismissPublicProfile()
                showReportDialog = true
            },
        )
    }

    viewingImage?.let { imgMsg ->
        val url = imgMsg.attachmentUrl.ifBlank { imgMsg.localAttachmentUri.orEmpty() }
        if (url.isNotBlank()) {
            FullScreenImageDialog(
                imageUrl = url,
                fileName = imgMsg.attachmentFileName,
                mimeType = imgMsg.attachmentMimeType,
                onDismiss = { viewingImage = null },
                onFeedback = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() },
            )
        }
    }

    viewingVideo?.let { vidMsg ->
        val url = vidMsg.attachmentUrl.ifBlank { vidMsg.localAttachmentUri.orEmpty() }
        if (url.isNotBlank()) {
            FullScreenVideoDialog(
                videoUrl = url,
                fileName = vidMsg.attachmentFileName,
                mimeType = vidMsg.attachmentMimeType,
                onDismiss = { viewingVideo = null },
                onFeedback = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() },
            )
        }
    }

    messageActionTarget?.let { target ->
        val isMine = target.senderId == myUserId
        val serverId = target.serverId
        AlertDialog(
            onDismissRequest = { messageActionTarget = null },
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!target.isDeleted && !serverId.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            quickReactionEmojis.forEach { emoji ->
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.clickable {
                                        messageActionTarget = null
                                        scope.launch {
                                            app?.container?.chatRepository?.toggleReaction(serverId, emoji)
                                        }
                                    },
                                ) {
                                    Text(emoji, modifier = Modifier.padding(8.dp))
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    if (!target.isDeleted) {
                        TextButton(
                            onClick = {
                                replyTarget = target
                                messageActionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Reply", modifier = Modifier.weight(1f))
                        }
                    }
                    if (!target.isDeleted && target.body.isNotBlank()) {
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("message", target.body))
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                messageActionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Copy", modifier = Modifier.weight(1f))
                        }
                    }
                    if (!target.isDeleted && !serverId.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                messageActionTarget = null
                                scope.launch {
                                    app?.container?.chatRepository?.toggleStar(serverId)
                                        ?.onSuccess { starred ->
                                            Toast.makeText(context, if (starred) "Starred" else "Unstarred", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(if (target.isStarred) Icons.Outlined.Star else Icons.Outlined.StarOutline, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (target.isStarred) "Unstar" else "Star", modifier = Modifier.weight(1f))
                        }
                        TextButton(
                            onClick = {
                                forwardingTarget = target
                                messageActionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Forward, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Forward", modifier = Modifier.weight(1f))
                        }
                    }
                    if (isMine && !target.isDeleted && !serverId.isNullOrBlank() && target.body.isNotBlank()) {
                        TextButton(
                            onClick = {
                                editingTarget = target
                                messageActionTarget = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Edit", modifier = Modifier.weight(1f))
                        }
                    }
                    if (isMine && !target.isDeleted && !serverId.isNullOrBlank()) {
                        TextButton(
                            onClick = {
                                messageActionTarget = null
                                scope.launch {
                                    app?.container?.chatRepository?.deleteMessage(serverId)
                                        ?.onSuccess { Toast.makeText(context, "Message deleted", Toast.LENGTH_SHORT).show() }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = GoScrapColors.ErrorCoral)
                            Spacer(Modifier.width(8.dp))
                            Text("Delete", color = GoScrapColors.ErrorCoral, modifier = Modifier.weight(1f))
                        }
                    }
                    if (!target.isDeleted) {
                        TextButton(
                            onClick = {
                                messageActionTarget = null
                                val attUrl = target.attachmentUrl.ifBlank { target.localAttachmentUri.orEmpty() }
                                if (attUrl.isNotBlank()) {
                                    scope.launch {
                                        MediaShareHelper.shareMediaFromUrlOrUri(
                                            context = context,
                                            urlOrUri = attUrl,
                                            mimeType = target.attachmentMimeType,
                                            fileName = target.attachmentFileName,
                                        ).onFailure {
                                            Toast.makeText(context, it.message ?: "Unable to share attachment.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else if (target.body.isNotBlank()) {
                                    MediaShareHelper.shareText(context, target.body)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Share", modifier = Modifier.weight(1f))
                        }
                    }
                    if (!target.isDeleted && target.attachmentUrl.startsWith("http")) {
                        TextButton(
                            onClick = {
                                messageActionTarget = null
                                MediaShareHelper.enqueueSystemDownload(
                                    context = context,
                                    url = target.attachmentUrl,
                                    fileName = target.attachmentFileName.ifBlank { "attachment" },
                                    mimeType = target.attachmentMimeType,
                                ).onSuccess {
                                    Toast.makeText(context, "Downloading attachment...", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, it.message ?: "Unable to download.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Download", modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { messageActionTarget = null }) { Text("Close") }
            },
        )
    }

    editingTarget?.let { target ->
        val sid = target.serverId
        if (!sid.isNullOrBlank()) {
            EditMessageDialog(
                initialText = target.body,
                onSave = { updatedBody ->
                    editingTarget = null
                    scope.launch {
                        app?.container?.chatRepository?.editMessage(sid, updatedBody)
                            ?.onSuccess { Toast.makeText(context, "Edited", Toast.LENGTH_SHORT).show() }
                            ?.onFailure { Toast.makeText(context, it.message ?: "Edit failed", Toast.LENGTH_SHORT).show() }
                    }
                },
                onDismiss = { editingTarget = null },
            )
        }
    }

    forwardingTarget?.let { target ->
        val sid = target.serverId
        if (!sid.isNullOrBlank()) {
            ForwardMessageDialog(
                conversations = allConversations.filter { it.id != conversation?.id },
                onSelectTarget = { targetConvId ->
                    forwardingTarget = null
                    scope.launch {
                        app?.container?.chatRepository?.forwardMessage(sid, targetConvId)
                            ?.onSuccess { Toast.makeText(context, "Forwarded", Toast.LENGTH_SHORT).show() }
                            ?.onFailure { Toast.makeText(context, it.message ?: "Forward failed", Toast.LENGTH_SHORT).show() }
                    }
                },
                onDismiss = { forwardingTarget = null },
            )
        }
    }

    if (showChatSettings) {
        ChatSettingsDialog(
            prefs = chatPrefs,
            onSelectTheme = { mode -> scope.launch { prefsStore.setThemeMode(mode) } },
            onSelectWallpaper = { wp -> scope.launch { prefsStore.setWallpaper(wp) } },
            onOpenStarred = {
                scope.launch {
                    app?.container?.chatRepository?.listStarredMessages()
                        ?.onSuccess { starredMessages = it }
                    showStarredDialog = true
                }
            },
            onDismiss = { showChatSettings = false },
        )
    }

    if (showStarredDialog) {
        StarredMessagesDialog(
            messages = starredMessages,
            onOpenConversation = { },
            onDismiss = { showStarredDialog = false },
        )
    }

    if (showReportDialog && conversation != null) {
        var selectedReason by remember { mutableStateOf(reportReasons.first()) }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report ${conversation.peerName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reportReasons.forEach { r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedReason = r },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedReason == r, onClick = { selectedReason = r })
                            Text(r)
                        }
                    }
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it },
                        label = { Text("Additional details (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onReport(conversation.peerId, selectedReason, details)
                        showReportDialog = false
                    },
                ) { Text("Submit Report", color = GoScrapColors.ErrorCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
            },
        )
    }

    callManager?.let { mgr ->
        ChatCallDialogScreen(callManager = mgr, onDismiss = {})
    }

    ChatTheme(prefs = effectiveChatPrefs) {
    val chatPalette = LocalChatPalette.current
    if (showChatInfoScreen && conversation != null) {
        ChatInfoAndSettingsDialogScreen(
            conversation = conversation,
            repository = app?.container?.chatRepository,
            prefsStore = prefsStore,
            palette = chatPalette,
            onOpenAllMedia = { showAllMediaScreen = true },
            onOpenStorageManager = { showStorageScreen = true },
            onOpenSearch = { showSearchBar = true },
            onToggleBlock = { onToggleBlock(conversation.peerId, conversation.isBlocked) },
            onReport = { showReportDialog = true },
            onDismiss = { showChatInfoScreen = false },
        )
    }
    if (showAllMediaScreen && conversation != null) {
        AllMediaDialogScreen(
            conversationId = conversation.id,
            conversationName = conversation.peerName,
            repository = app?.container?.chatRepository,
            palette = chatPalette,
            onJumpToMessage = { targetServerId ->
                val idx = messages.indexOfFirst { it.serverId == targetServerId }
                if (idx >= 0) {
                    scope.launch { listState.animateScrollToItem(idx) }
                } else {
                    Toast.makeText(context, "Load earlier messages to view that item.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showAllMediaScreen = false },
        )
    }
    if (showStorageScreen && conversation != null) {
        ChatStorageManagerDialogScreen(
            conversation = conversation,
            myUserId = myUserId,
            repository = app?.container?.chatRepository,
            palette = chatPalette,
            onDismiss = { showStorageScreen = false },
        )
    }
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    if (conversation != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.clickable { showChatInfoScreen = true },
                        ) {
                            UserAvatar(
                                name = conversation.peerName,
                                avatarUrl = conversation.peerAvatarUrl,
                                size = 38.dp,
                                isOnline = conversation.peerOnline,
                            )
                            Column {
                                Text(
                                    text = conversation.peerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val statusPart = when {
                                    conversation.isBlocked -> "Blocked"
                                    conversation.isPeerTyping -> "typing..."
                                    conversation.peerOnline -> "Online"
                                    conversation.peerLastSeen.isNotBlank() ->
                                        "Last seen ${PbHelpers.formatDateLabel(conversation.peerLastSeen)}"
                                    else -> "GO SCRAP Member"
                                }
                                val subtitle = if (conversation.peerGoScrapId.isNotBlank()) {
                                    "${conversation.peerGoScrapId} · $statusPart"
                                } else {
                                    statusPart
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (conversation.isPeerTyping || conversation.peerOnline) {
                                        GoScrapColors.EcoGreen
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    } else {
                        Text("Conversation")
                    }
                },
                actions = {
                    if (conversation != null) {
                        IconButton(onClick = { startCall(false) }) {
                            Icon(Icons.Outlined.Call, contentDescription = "Voice call")
                        }
                        IconButton(onClick = { startCall(true) }) {
                            Icon(Icons.Outlined.Videocam, contentDescription = "Video call")
                        }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Options")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Chat Info & Settings") },
                                    leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showChatInfoScreen = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("All Media, Docs & Links") },
                                    leadingIcon = { Icon(Icons.Outlined.PermMedia, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showAllMediaScreen = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Manage Storage") },
                                    leadingIcon = { Icon(Icons.Outlined.Storage, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showStorageScreen = true
                                    },
                                )
                                if (conversation.peerId.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("View Public Profile") },
                                        leadingIcon = { Icon(Icons.Outlined.PersonOutline, contentDescription = null) },
                                        onClick = {
                                            showMenu = false
                                            onViewPublicProfile(conversation.peerId)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (conversation.isMuted) "Unmute Notifications" else "Mute Notifications") },
                                    leadingIcon = {
                                        Icon(
                                            if (conversation.isMuted) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showMenu = false
                                        onToggleMute(conversation.id, conversation.isMuted)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Search Messages") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showSearchBar = !showSearchBar
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Chat Theme & Wallpaper") },
                                    leadingIcon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showChatSettings = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (conversation.isBlocked) "Unblock User" else "Block User") },
                                    leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        onToggleBlock(conversation.peerId, conversation.isBlocked)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Report User") },
                                    leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
                                    onClick = {
                                        showMenu = false
                                        showReportDialog = true
                                    },
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if (conversation?.isBlocked == true) {
                    Text(
                        text = "You blocked this user. Unblock from the menu to send messages.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GoScrapColors.ErrorCoral,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    if (replyTarget != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = null, tint = GoScrapColors.EcoGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = replyTarget?.body?.ifBlank { "Image attachment" }.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    if (attachmentUri != null) {
                        val pendingMeta = remember(attachmentUri) {
                            attachmentUri?.let { PbHelpers.readAttachmentMeta(context, it) }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (pendingMeta?.mimeType?.startsWith("image/") == true) {
                                    AsyncImage(
                                        model = attachmentUri,
                                        contentDescription = "Pending image",
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (pendingMeta?.mimeType?.startsWith("video/") == true) {
                                            Icons.Outlined.Videocam
                                        } else {
                                            Icons.Outlined.Description
                                        },
                                        contentDescription = null,
                                        tint = GoScrapColors.EcoGreen,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pendingMeta?.fileName.orEmpty().ifBlank { "Attachment" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sizeLabel = PbHelpers.formatFileSize(pendingMeta?.sizeBytes ?: 0L)
                                    if (sizeLabel.isNotBlank()) {
                                        Text(
                                            text = sizeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                IconButton(onClick = { attachmentUri = null }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove attachment", tint = GoScrapColors.ErrorCoral)
                                }
                            }
                        }
                    }

                    if (isRecordingVoice) {
                        Surface(
                            color = chatPalette.composerBg,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, chatPalette.accent),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                IconButton(
                                    onClick = {
                                        voiceRecorder.cancel()
                                        isRecordingVoice = false
                                        voiceSeconds = 0
                                    },
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Cancel recording", tint = GoScrapColors.ErrorCoral)
                                }
                                Icon(Icons.Outlined.Mic, contentDescription = null, tint = GoScrapColors.ErrorCoral)
                                Text(
                                    text = "Recording ${formatDurationSeconds(voiceSeconds)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = chatPalette.headerText,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                FilledIconButton(
                                    onClick = {
                                        isRecordingVoice = false
                                        voiceRecorder.stopAndKeep()
                                            .onSuccess { (uri, durSec) ->
                                                onSend("Voice message (${formatDurationSeconds(durSec)})", uri, replyTarget)
                                                replyTarget = null
                                            }
                                            .onFailure {
                                                Toast.makeText(context, it.message ?: "Voice note discarded.", Toast.LENGTH_SHORT).show()
                                            }
                                        voiceSeconds = 0
                                    },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = chatPalette.accent,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send voice message")
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = { showEmojiPicker = !showEmojiPicker }) {
                                Icon(
                                    imageVector = if (showEmojiPicker) Icons.Outlined.Keyboard else Icons.Outlined.EmojiEmotions,
                                    contentDescription = if (showEmojiPicker) "Hide emoji picker" else "Open emoji & sticker picker",
                                    tint = GoScrapColors.EcoGreen,
                                )
                            }
                            Box {
                                IconButton(onClick = { showAttachMenu = true }) {
                                    Icon(Icons.Outlined.AttachFile, contentDescription = "Attach media or file", tint = GoScrapColors.EcoGreen)
                                }
                                DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Photo / Video Gallery") },
                                        leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            mediaPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                            )
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Take Photo") },
                                        leadingIcon = { Icon(Icons.Outlined.CameraAlt, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            requestCamera("photo")
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Record Video") },
                                        leadingIcon = { Icon(Icons.Outlined.Videocam, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            requestCamera("video")
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Audio Attachment") },
                                        leadingIcon = { Icon(Icons.Outlined.AudioFile, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            audioPicker.launch(arrayOf("audio/*"))
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Document / File (max 10 MB)") },
                                        leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                                        onClick = {
                                            showAttachMenu = false
                                            documentPicker.launch(
                                                arrayOf("application/pdf", "text/plain", "application/msword", "application/vnd.openxmlformats-officedocument.*"),
                                            )
                                        },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = draft,
                                onValueChange = {
                                    draft = it
                                    onTyping()
                                    onClearMessages()
                                },
                                placeholder = { Text("Message...") },
                                modifier = Modifier.weight(1f),
                                maxLines = 4,
                                shape = RoundedCornerShape(22.dp),
                            )
                            if (draft.isBlank() && attachmentUri == null) {
                                FilledIconButton(
                                    onClick = startVoiceRecording,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = GoScrapColors.EcoGreen,
                                        contentColor = GoScrapColors.PureWhite,
                                    ),
                                ) {
                                    Icon(Icons.Outlined.Mic, contentDescription = "Record voice message")
                                }
                            } else {
                                FilledIconButton(
                                    onClick = {
                                        onSend(draft, attachmentUri, replyTarget)
                                        draft = ""
                                        attachmentUri = null
                                        replyTarget = null
                                        showEmojiPicker = false
                                    },
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = GoScrapColors.EcoGreen,
                                        contentColor = GoScrapColors.PureWhite,
                                    ),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send")
                                }
                            }
                        }
                    }

                    if (showEmojiPicker) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 4.dp),
                        ) {
                            FilterChip(
                                selected = emojiPanelTab == 0,
                                onClick = { emojiPanelTab = 0 },
                                label = { Text("Emoji") },
                            )
                            FilterChip(
                                selected = emojiPanelTab == 1,
                                onClick = { emojiPanelTab = 1 },
                                label = { Text("Stickers") },
                            )
                        }
                        if (emojiPanelTab == 0) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(bottom = 4.dp),
                            ) {
                                items(quickEmojis) { emoji ->
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.clickable {
                                            draft += emoji
                                            onTyping()
                                        },
                                    ) {
                                        Text(emoji, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                    }
                                }
                            }
                            NativeEmojiPickerPanel(
                                onEmojiSelected = { emoji ->
                                    draft += emoji
                                    onTyping()
                                },
                            )
                        } else {
                            if (stickerPacks.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Loading sticker packs...",
                                        color = chatPalette.incomingMeta,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(260.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    stickerPacks.forEach { pack ->
                                        item(key = "pack_${pack.id}") {
                                            Text(
                                                text = pack.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = chatPalette.accent,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(vertical = 2.dp),
                                            )
                                        }
                                        items(pack.stickers.chunked(3), key = { r -> r.joinToString(",") { it.code } }) { row ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                row.forEach { sticker ->
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = chatPalette.incomingBubble.copy(alpha = 0.6f),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .aspectRatio(1f)
                                                            .clickable {
                                                                val convId = conversation?.id ?: return@clickable
                                                                scope.launch {
                                                                    chatRepo?.sendSticker(convId, sticker.code, replyTarget)
                                                                        ?.onFailure {
                                                                            Toast.makeText(context, it.message ?: "Sticker failed.", Toast.LENGTH_SHORT).show()
                                                                        }
                                                                    replyTarget = null
                                                                    showEmojiPicker = false
                                                                }
                                                            },
                                                    ) {
                                                        AsyncImage(
                                                            model = sticker.url,
                                                            contentDescription = sticker.label,
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.padding(6.dp).fillMaxSize(),
                                                        )
                                                    }
                                                }
                                                repeat(3 - row.size) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
        ) {
            if (uiState.error != null) {
                Surface(
                    color = GoScrapColors.ErrorCoral.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.error,
                        color = GoScrapColors.ErrorCoral,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            if (uiState.infoMessage != null) {
                Surface(
                    color = GoScrapColors.EcoGreen.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = uiState.infoMessage,
                        color = GoScrapColors.EcoGreen,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (showSearchBar) {
                OutlinedTextField(
                    value = messageSearchQuery,
                    onValueChange = { messageSearchQuery = it },
                    placeholder = { Text("Search in conversation...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            messageSearchQuery = ""
                            showSearchBar = false
                        }) { Icon(Icons.Outlined.Close, contentDescription = "Close search") }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            val displayedMessages = remember(messages, messageSearchQuery) {
                val q = messageSearchQuery.trim().lowercase()
                if (q.isBlank()) messages
                else messages.filter { !it.isDeleted && it.body.lowercase().contains(q) }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(chatPalette.background),
            ) {
                if (!convWallpaperUri.isNullOrBlank()) {
                    AsyncImage(
                        model = convWallpaperUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (chatPalette.isDark) Color.Black.copy(alpha = 0.45f)
                                else Color.White.copy(alpha = 0.18f),
                            ),
                    )
                }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (uiState.hasMorePages) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = onLoadMore, enabled = !uiState.isLoadingMore) {
                                Text(if (uiState.isLoadingMore) "Loading..." else "Load earlier messages")
                            }
                        }
                    }
                }

                if (displayedMessages.isEmpty() && !uiState.isLoading) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            title = if (messageSearchQuery.isBlank()) "No messages yet" else "No matching messages",
                            subtitle = if (messageSearchQuery.isBlank()) "Send a text, emoji, or attachment to start the conversation." else "No messages matched \"$messageSearchQuery\".",
                        )
                    }
                } else {
                    items(
                        count = displayedMessages.size,
                        key = { idx -> displayedMessages[idx].clientMsgId },
                    ) { idx ->
                        val message = displayedMessages[idx]
                        val currDay = messageDayBucket(message.createdIso)
                        val prevDay = if (idx > 0) messageDayBucket(displayedMessages[idx - 1].createdIso) else null
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (currDay != null && currDay != prevDay) {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = chatPalette.headerBg.copy(alpha = 0.9f),
                                        border = BorderStroke(1.dp, chatPalette.divider),
                                    ) {
                                        Text(
                                            text = currDay,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = chatPalette.incomingMeta,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                            MessageBubble(
                                message = message,
                                isMine = message.senderId == myUserId,
                                palette = chatPalette,
                                voicePlayback = voicePlayback,
                                onToggleVoice = { source ->
                                    VoiceMessagePlayer.toggle(context, message.clientMsgId, source)
                                },
                                onSeekVoice = { fraction ->
                                    VoiceMessagePlayer.seekTo(message.clientMsgId, fraction)
                                },
                                onFetchLinkPreview = { url -> chatRepo?.getLinkPreview(url) },
                                onReply = { if (!message.isDeleted) replyTarget = message },
                                onLongPress = { messageActionTarget = message },
                                onReact = { emoji ->
                                    message.serverId?.let { sid ->
                                        scope.launch { app?.container?.chatRepository?.toggleReaction(sid, emoji) }
                                    }
                                },
                                onOpenImage = { viewingImage = message },
                                onOpenVideo = { viewingVideo = message },
                                onDownloadFile = {
                                    if (message.attachmentUrl.startsWith("http")) {
                                        MediaShareHelper.enqueueSystemDownload(
                                            context = context,
                                            url = message.attachmentUrl,
                                            fileName = message.attachmentFileName.ifBlank { "attachment" },
                                            mimeType = message.attachmentMimeType,
                                        ).onSuccess {
                                            Toast.makeText(context, "Downloading attachment...", Toast.LENGTH_SHORT).show()
                                        }.onFailure {
                                            Toast.makeText(context, it.message ?: "Unable to download.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onRetry = { onRetry(message.clientMsgId) },
                            )
                        }
                    }
                }
            }
            }
        }
    }
    }
}

private fun messageDayBucket(iso: String): String? {
    return runCatching {
        val date = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
        val today = LocalDate.now()
        when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
        }
    }.getOrNull()
}

private val reactionJson = Json { ignoreUnknownKeys = true }

private val bubbleUrlRegex = Regex("https?://[^\\s<>\"')]+", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: MessageEntity,
    isMine: Boolean,
    palette: ChatPalette,
    voicePlayback: VoicePlaybackState,
    onToggleVoice: (String) -> Unit,
    onSeekVoice: (Float) -> Unit,
    onFetchLinkPreview: suspend (String) -> Result<LinkPreviewDto>?,
    onReply: () -> Unit,
    onLongPress: () -> Unit,
    onReact: (String) -> Unit,
    onOpenImage: () -> Unit,
    onOpenVideo: () -> Unit,
    onDownloadFile: () -> Unit,
    onRetry: () -> Unit,
) {
    val bg = if (isMine) palette.outgoingBubble else palette.incomingBubble
    val contentColor = if (isMine) palette.outgoingText else palette.incomingText
    val metaColor = if (isMine) palette.outgoingMeta else palette.incomingMeta
    val accentColor = if (isMine) palette.outgoingTickRead else palette.accent
    val replyBg = if (isMine) palette.outgoingQuoteBg else palette.incomingQuoteBg
    val replyTextColor = if (isMine) palette.outgoingQuoteText else palette.incomingQuoteText
    val borderColor = palette.divider
    val errorColor = if (isMine && palette.isDark) Color(0xFFFCA5A5) else GoScrapColors.ErrorCoral
    val reactions = remember(message.reactionsJson) {
        runCatching {
            reactionJson.decodeFromString(ListSerializer(ChatReactionDto.serializer()), message.reactionsJson)
        }.getOrDefault(emptyList())
    }
    val groupedReactions = remember(reactions) {
        reactions.groupBy { it.emoji }.mapValues { it.value.size }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val imageModel = message.attachmentUrl.ifBlank { message.localAttachmentUri }
    val resolvedMime = message.attachmentMimeType.lowercase()
    val isSticker = message.messageType.equals("STICKER", ignoreCase = true) && !message.isDeleted
    val isAudio = !isSticker && (
        resolvedMime.startsWith("audio/") ||
            imageModel?.endsWith(".m4a", ignoreCase = true) == true ||
            imageModel?.endsWith(".aac", ignoreCase = true) == true ||
            imageModel?.endsWith(".mp3", ignoreCase = true) == true ||
            imageModel?.endsWith(".ogg", ignoreCase = true) == true ||
            imageModel?.endsWith(".wav", ignoreCase = true) == true
        )
    val isVideo = !isSticker && !isAudio && (
        resolvedMime.startsWith("video/") ||
            imageModel?.endsWith(".mp4", ignoreCase = true) == true ||
            imageModel?.endsWith(".webm", ignoreCase = true) == true
        )
    val isImage = !isSticker && !isAudio && !isVideo && (
        resolvedMime.startsWith("image/") ||
            (!imageModel.isNullOrBlank() && resolvedMime.isBlank() &&
                !imageModel.endsWith(".pdf", ignoreCase = true) &&
                !imageModel.endsWith(".txt", ignoreCase = true) &&
                !imageModel.endsWith(".doc", ignoreCase = true) &&
                !imageModel.endsWith(".docx", ignoreCase = true))
        )
    val firstUrl = remember(message.body, message.isDeleted, isSticker) {
        if (message.isDeleted || isSticker) null
        else bubbleUrlRegex.find(message.body)?.value
    }
    var linkPreview by remember(firstUrl) { mutableStateOf<LinkPreviewDto?>(null) }
    LaunchedEffect(firstUrl) {
        if (!firstUrl.isNullOrBlank()) {
            onFetchLinkPreview(firstUrl)?.onSuccess { linkPreview = it }
        }
    }

    if (isSticker) {
        val stickerUrl = "${BuildConfig.API_BASE_URL.trimEnd('/')}/chat/stickers/asset/${message.body.trim()}.png"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        ) {
            Column(
                horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                modifier = Modifier.combinedClickable(
                    onClick = onReply,
                    onLongClick = onLongPress,
                ),
            ) {
                AsyncImage(
                    model = stickerUrl,
                    contentDescription = message.body,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(144.dp),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = palette.headerBg.copy(alpha = 0.85f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = PbHelpers.formatShortTime(message.createdIso),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.incomingMeta,
                        )
                        if (isMine && message.status == "READ") {
                            Icon(Icons.Outlined.DoneAll, contentDescription = "Read", tint = palette.outgoingTickRead, modifier = Modifier.size(13.dp))
                        } else if (isMine && message.status == "SENT") {
                            Icon(Icons.Outlined.Done, contentDescription = "Sent", tint = palette.incomingMeta, modifier = Modifier.size(13.dp))
                        }
                    }
                }
            }
        }
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .combinedClickable(
                    onClick = onReply,
                    onLongClick = onLongPress,
                ),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 16.dp else 4.dp,
                bottomEnd = if (isMine) 4.dp else 16.dp,
            ),
            colors = CardDefaults.cardColors(
                containerColor = bg,
                contentColor = contentColor,
            ),
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!message.replyPreview.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = replyBg,
                    ) {
                        Text(
                            text = "↩ ${message.replyPreview}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = replyTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (!imageModel.isNullOrBlank()) {
                    when {
                        isImage -> AsyncImage(
                            model = imageModel,
                            contentDescription = "Message image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 210.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenImage),
                            contentScale = ContentScale.Crop,
                        )
                        isAudio -> {
                            val isActive = voicePlayback.activeKey == message.clientMsgId
                            val isPlaying = isActive && voicePlayback.isPlaying
                            val progress = if (isActive && voicePlayback.durationMs > 0) {
                                (voicePlayback.positionMs.toFloat() / voicePlayback.durationMs).coerceIn(0f, 1f)
                            } else 0f
                            val durLabel = if (isActive && voicePlayback.durationMs > 0) {
                                "${formatDurationSeconds(voicePlayback.positionMs / 1000)} / ${formatDurationSeconds(voicePlayback.durationMs / 1000)}"
                            } else {
                                PbHelpers.formatFileSize(message.attachmentSizeBytes.toLong()).ifBlank { "Voice note" }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = replyBg,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    IconButton(
                                        onClick = { onToggleVoice(imageModel) },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        if (isActive && voicePlayback.isPreparing) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accentColor)
                                        } else {
                                            Icon(
                                                if (isPlaying) Icons.Outlined.PauseCircle else Icons.Outlined.PlayCircle,
                                                contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                                                tint = accentColor,
                                                modifier = Modifier.size(32.dp),
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Slider(
                                            value = progress,
                                            onValueChange = { onSeekVoice(it) },
                                            enabled = isActive && voicePlayback.durationMs > 0,
                                            modifier = Modifier.height(22.dp),
                                        )
                                        Text(
                                            text = if (isActive && voicePlayback.error != null) voicePlayback.error else durLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                        isVideo -> Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = replyBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenVideo),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.PlayCircle,
                                    contentDescription = "Play video",
                                    tint = accentColor,
                                    modifier = Modifier.size(34.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.attachmentFileName.ifBlank { "Video" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = contentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sizeLabel = PbHelpers.formatFileSize(message.attachmentSizeBytes.toLong())
                                    Text(
                                        text = if (sizeLabel.isNotBlank()) "Tap to play · $sizeLabel" else "Tap to play video",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaColor,
                                    )
                                }
                            }
                        }
                        else -> Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = replyBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onDownloadFile),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Description,
                                    contentDescription = "File attachment",
                                    tint = accentColor,
                                    modifier = Modifier.size(30.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = message.attachmentFileName.ifBlank { "Attachment" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = contentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sizeLabel = PbHelpers.formatFileSize(message.attachmentSizeBytes.toLong())
                                    if (sizeLabel.isNotBlank()) {
                                        Text(
                                            text = sizeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaColor,
                                        )
                                    }
                                }
                                Icon(
                                    Icons.Outlined.Download,
                                    contentDescription = "Download file",
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                if (message.isDeleted) {
                    Text(
                        text = "This message was deleted",
                        style = MaterialTheme.typography.bodyMedium,
                        color = metaColor,
                    )
                } else if (message.body.isNotBlank()) {
                    linkPreview?.let { lp ->
                        if (lp.title.isNotBlank() || lp.description.isNotBlank() || !lp.imageUrl.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = replyBg,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val parsed = runCatching { Uri.parse(lp.url) }.getOrNull()
                                        val scheme = parsed?.scheme?.lowercase()
                                        if (scheme == "http" || scheme == "https") {
                                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, parsed)) }
                                        }
                                    },
                            ) {
                                Column {
                                    lp.imageUrl?.takeIf { it.isNotBlank() }?.let { imgUrl ->
                                        AsyncImage(
                                            model = imgUrl,
                                            contentDescription = lp.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(110.dp)
                                                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)),
                                        )
                                    }
                                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                        Text(
                                            text = lp.title.ifBlank { lp.domain },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = contentColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (lp.description.isNotBlank()) {
                                            Text(
                                                text = lp.description,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = metaColor,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = lp.domain,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accentColor,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = message.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = contentColor,
                    )
                }
                if (groupedReactions.isNotEmpty() && !message.isDeleted) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(groupedReactions.entries.toList()) { (emoji, count) ->
                            Surface(
                                shape = CircleShape,
                                color = replyBg,
                                modifier = Modifier.clickable { onReact(emoji) },
                            ) {
                                Text(
                                    text = if (count > 1) "$emoji $count" else emoji,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (message.isStarred && !message.isDeleted) {
                        Icon(
                            Icons.Outlined.Star,
                            contentDescription = "Starred",
                            tint = metaColor,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    if (!message.editedAt.isNullOrBlank() && !message.isDeleted) {
                        Text(
                            text = "edited",
                            style = MaterialTheme.typography.labelSmall,
                            color = metaColor,
                        )
                    }
                    Text(
                        text = PbHelpers.formatShortTime(message.createdIso),
                        style = MaterialTheme.typography.labelSmall,
                        color = metaColor,
                    )
                    if (isMine) {
                        when (message.status) {
                            "PENDING" -> Icon(
                                Icons.Outlined.Schedule,
                                contentDescription = "Pending",
                                tint = GoScrapColors.WarningAmber,
                                modifier = Modifier.size(14.dp),
                            )
                            "SENDING" -> CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.5.dp,
                                color = accentColor,
                            )
                            "SENT" -> Icon(
                                Icons.Outlined.Done,
                                contentDescription = "Sent",
                                tint = metaColor,
                                modifier = Modifier.size(14.dp),
                            )
                            "DELIVERED" -> Icon(
                                Icons.Outlined.DoneAll,
                                contentDescription = "Delivered",
                                tint = metaColor,
                                modifier = Modifier.size(14.dp),
                            )
                            "READ" -> Icon(
                                Icons.Outlined.DoneAll,
                                contentDescription = "Read",
                                tint = accentColor,
                                modifier = Modifier.size(14.dp),
                            )
                            "FAILED" -> Row(
                                modifier = Modifier.clickable(onClick = onRetry),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.ErrorOutline,
                                    contentDescription = "Failed - tap to retry",
                                    tint = errorColor,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(2.dp))
                                Text("Retry", style = MaterialTheme.typography.labelSmall, color = errorColor)
                            }
                        }
                    }
                }
            }
        }
    }
}
