package com.zovial.goscrap.ui.chat

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zovial.goscrap.GoScrapApp
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.local.db.MessageEntity
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill
import com.zovial.goscrap.ui.components.UserAvatar
import kotlinx.coroutines.launch

@Composable
fun ChatInboxScreen(
    conversations: List<ConversationEntity>,
    uiState: ChatUiState,
    isSseConnected: Boolean,
    onRefresh: () -> Unit,
    onOpenNewChat: () -> Unit,
    onOpenConversation: (String) -> Unit,
    hasPendingSharedContent: Boolean = false,
    onDismissSharedContent: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = remember { context.applicationContext as? GoScrapApp }
    val prefsStore = remember { ChatPreferencesStore(context) }
    val prefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(initialValue = ChatPreferences())

    var searchQuery by remember { mutableStateOf("") }
    var showArchived by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showStarredDialog by remember { mutableStateOf(false) }
    var starredMessages by remember { mutableStateOf<List<MessageEntity>>(emptyList()) }
    var convActionTarget by remember { mutableStateOf<ConversationEntity?>(null) }

    ChatTheme(prefs = prefs) {
        val palette = LocalChatPalette.current

        val filteredAll = remember(conversations, searchQuery) {
            val q = searchQuery.trim().lowercase()
            if (q.isBlank()) conversations
            else conversations.filter {
                it.peerName.lowercase().contains(q) ||
                    it.peerGoScrapId.lowercase().contains(q) ||
                    it.lastMessage.lowercase().contains(q)
            }
        }
        val activeList = remember(filteredAll) {
            filteredAll.filterNot { it.isArchived }.sortedByDescending { it.isPinned }
        }
        val archivedList = remember(filteredAll) {
            filteredAll.filter { it.isArchived }
        }

        if (showSettingsDialog) {
            ChatSettingsDialog(
                prefs = prefs,
                onSelectTheme = { mode -> scope.launch { prefsStore.setThemeMode(mode) } },
                onSelectWallpaper = { wp -> scope.launch { prefsStore.setWallpaper(wp) } },
                onOpenStarred = {
                    scope.launch {
                        app?.container?.chatRepository?.listStarredMessages()
                            ?.onSuccess { starredMessages = it }
                        showStarredDialog = true
                    }
                },
                onDismiss = { showSettingsDialog = false },
            )
        }

        if (showStarredDialog) {
            StarredMessagesDialog(
                messages = starredMessages,
                onOpenConversation = onOpenConversation,
                onDismiss = { showStarredDialog = false },
            )
        }

        convActionTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { convActionTarget = null },
                title = { Text(target.peerName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                convActionTarget = null
                                scope.launch {
                                    app?.container?.chatRepository?.toggleConversationPin(target.id, !target.isPinned)
                                        ?.onSuccess {
                                            Toast.makeText(context, if (!target.isPinned) "Chat pinned" else "Chat unpinned", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.PushPin, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (target.isPinned) "Unpin Chat" else "Pin Chat", modifier = Modifier.weight(1f))
                        }
                        TextButton(
                            onClick = {
                                convActionTarget = null
                                scope.launch {
                                    app?.container?.chatRepository?.toggleConversationArchive(target.id, !target.isArchived)
                                        ?.onSuccess {
                                            Toast.makeText(context, if (!target.isArchived) "Chat archived" else "Chat unarchived", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Archive, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (target.isArchived) "Unarchive Chat" else "Archive Chat", modifier = Modifier.weight(1f))
                        }
                        TextButton(
                            onClick = {
                                convActionTarget = null
                                scope.launch {
                                    app?.container?.chatRepository?.toggleConversationMute(target.id, !target.isMuted)
                                        ?.onSuccess { muted ->
                                            Toast.makeText(context, if (muted) "Muted" else "Unmuted", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                if (target.isMuted) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff,
                                contentDescription = null,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (target.isMuted) "Unmute Notifications" else "Mute Notifications", modifier = Modifier.weight(1f))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { convActionTarget = null }) { Text("Close") }
                },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.headerBg),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        SectionHeader(
                            code = "03 / GO SCRAP CHAT",
                            title = if (showArchived) "Archived" else "Messages",
                        )
                    }
                    StatusPill(
                        label = if (isSseConnected) "ONLINE" else "SYNCING",
                        color = if (isSseConnected) palette.accent else Color(0xFFD97706),
                    )
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "Chat settings", tint = palette.accent)
                    }
                    IconButton(onClick = onOpenNewChat) {
                        Icon(Icons.Outlined.AddComment, contentDescription = "New Chat", tint = palette.accent)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search conversations...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
            }

            if (uiState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
            }

            if (hasPendingSharedContent) {
                Surface(
                    color = palette.accent.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Select a chat to send shared content",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.accent,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismissSharedContent, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel share", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (uiState.error != null) {
                Text(
                    text = uiState.error,
                    color = Color(0xFFDC2626),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (archivedList.isNotEmpty() || showArchived) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showArchived = !showArchived },
                            shape = RoundedCornerShape(12.dp),
                            color = palette.composerBg,
                            border = BorderStroke(1.dp, palette.divider),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    if (showArchived) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Archive,
                                    contentDescription = null,
                                    tint = palette.accent,
                                )
                                Text(
                                    text = if (showArchived) "Back to Active Chats" else "Archived (${archivedList.size})",
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.headerText,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                val listToShow = if (showArchived) archivedList else activeList
                if (listToShow.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.Forum,
                            title = if (showArchived) "No archived chats" else if (searchQuery.isBlank()) "No conversations yet" else "No matching chats",
                            subtitle = if (showArchived) {
                                "Long-press any chat to archive it here."
                            } else if (searchQuery.isBlank()) {
                                "Start a conversation with another authorized GO SCRAP member."
                            } else {
                                "No conversations matched \"$searchQuery\"."
                            },
                            actionLabel = if (showArchived) null else "Find Customer / New Chat",
                            onAction = if (showArchived) null else onOpenNewChat,
                        )
                    }
                } else {
                    items(listToShow, key = { it.id }) { conv ->
                        ConversationRow(
                            conversation = conv,
                            palette = palette,
                            onClick = { onOpenConversation(conv.id) },
                            onLongClick = { convActionTarget = conv },
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        TextButton(onClick = onRefresh) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh Inbox")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: ConversationEntity,
    palette: ChatPalette,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = palette.incomingBubble),
        border = BorderStroke(
            width = 1.dp,
            color = if (conversation.unreadCount > 0) palette.accent.copy(alpha = 0.6f) else palette.divider,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            UserAvatar(
                name = conversation.peerName,
                avatarUrl = conversation.peerAvatarUrl,
                size = 50.dp,
                isOnline = conversation.peerOnline,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (conversation.isPinned) {
                            Icon(
                                Icons.Outlined.PushPin,
                                contentDescription = "Pinned",
                                tint = palette.accent,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = conversation.peerName,
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.headerText,
                            fontWeight = if (conversation.unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (conversation.isMuted) {
                            Icon(
                                Icons.Outlined.NotificationsOff,
                                contentDescription = "Muted",
                                tint = palette.incomingMeta,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = PbHelpers.formatShortTime(conversation.lastMessageAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (conversation.unreadCount > 0) palette.accent else palette.incomingMeta,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val previewText = when {
                        conversation.isBlocked -> "Blocked conversation"
                        conversation.isPeerTyping -> "typing..."
                        conversation.lastMessage.isNotBlank() -> conversation.lastMessage
                        else -> "Tap to send a message"
                    }
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (conversation.isPeerTyping) palette.accent else palette.incomingMeta,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (conversation.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.accent)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = conversation.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
