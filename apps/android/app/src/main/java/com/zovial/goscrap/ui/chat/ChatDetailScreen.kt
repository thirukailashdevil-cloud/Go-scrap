package com.zovial.goscrap.ui.chat

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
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
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.UserAvatar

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
) {
    var draft by remember { mutableStateOf("") }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }
    var replyTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> attachmentUri = uri }

    val context = androidx.compose.ui.platform.LocalContext.current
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
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Options")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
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
                        Row(
                            modifier = Modifier.padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AsyncImage(
                                model = attachmentUri,
                                contentDescription = "Pending image",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            TextButton(onClick = { attachmentUri = null }) {
                                Text("Remove image", color = GoScrapColors.ErrorCoral)
                            }
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 6.dp),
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = "Attach image", tint = GoScrapColors.EcoGreen)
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
                        FilledIconButton(
                            onClick = {
                                if (draft.isNotBlank() || attachmentUri != null) {
                                    onSend(draft, attachmentUri, replyTarget)
                                    draft = ""
                                    attachmentUri = null
                                    replyTarget = null
                                }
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

                if (messages.isEmpty() && !uiState.isLoading) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.ChatBubbleOutline,
                            title = "No messages yet",
                            subtitle = "Send a text, emoji, or image to start the conversation.",
                        )
                    }
                } else {
                    items(messages, key = { it.clientMsgId }) { message ->
                        MessageBubble(
                            message = message,
                            isMine = message.senderId == myUserId,
                            onReply = { replyTarget = message },
                            onRetry = { onRetry(message.clientMsgId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: MessageEntity,
    isMine: Boolean,
    onReply: () -> Unit,
    onRetry: () -> Unit,
) {
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    // Use theme-aware Material 3 surface pair for outgoing bubbles so light mode
    // stays light mint-green with dark text and dark mode uses deep botanical green
    // with crisp light text (never white-on-mint). Incoming styling stays unchanged.
    val bg = if (isMine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    val contentColor = if (isMine) {
        if (isDarkTheme) GoScrapColors.White else GoScrapColors.LightText
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val metaColor = if (isMine) {
        if (isDarkTheme) GoScrapColors.SubtleText else GoScrapColors.LightMuted
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val accentColor = if (isMine) {
        if (isDarkTheme) GoScrapColors.EcoGreenBright else GoScrapColors.EcoGreenDark
    } else {
        GoScrapColors.EcoGreen
    }
    val replyBg = if (isMine) {
        if (isDarkTheme) Color.Black.copy(alpha = 0.25f) else GoScrapColors.EcoGreenDark.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.background.copy(alpha = 0.6f)
    }
    val replyTextColor = if (isMine) {
        if (isDarkTheme) GoScrapColors.White.copy(alpha = 0.92f) else GoScrapColors.EcoGreenDark
    } else {
        GoScrapColors.EcoGreen
    }
    val borderColor = if (isMine) {
        if (isDarkTheme) GoScrapColors.EcoGreenBright.copy(alpha = 0.35f) else GoScrapColors.EcoGreen.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outline
    }
    val errorColor = if (isMine && isDarkTheme) Color(0xFFFCA5A5) else GoScrapColors.ErrorCoral
    val imageModel = message.attachmentUrl.ifBlank { message.localAttachmentUri }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clickable(onClick = onReply),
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
                    AsyncImage(
                        model = imageModel,
                        contentDescription = "Message attachment",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .clip(RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop,
                    )
                }
                if (message.body.isNotBlank()) {
                    Text(
                        text = message.body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = contentColor,
                    )
                }
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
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
