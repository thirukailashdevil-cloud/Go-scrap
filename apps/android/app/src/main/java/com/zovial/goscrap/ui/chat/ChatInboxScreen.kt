package com.zovial.goscrap.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.CachedUserEntity
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill
import com.zovial.goscrap.ui.components.UserAvatar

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
    var searchQuery by remember { mutableStateOf("") }

    val filteredConversations = remember(conversations, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) conversations
        else conversations.filter {
            it.peerName.lowercase().contains(q) ||
                it.peerGoScrapId.lowercase().contains(q) ||
                it.lastMessage.lowercase().contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SectionHeader(
                        code = "03 / REALTIME MESSAGING",
                        title = "Messages",
                    )
                }
                StatusPill(
                    label = if (isSseConnected) "SOCKET.IO" else "CONNECTING",
                    color = if (isSseConnected) GoScrapColors.EcoGreen else GoScrapColors.WarningAmber,
                )
                IconButton(onClick = onOpenNewChat) {
                    Icon(Icons.Outlined.AddComment, contentDescription = "New Chat", tint = GoScrapColors.EcoGreen)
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
                shape = RoundedCornerShape(12.dp),
            )
        }

        if (uiState.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen)
        }

        if (hasPendingSharedContent) {
            Surface(
                color = GoScrapColors.EcoGreen.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, tint = GoScrapColors.EcoGreen, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Select a chat to send shared content",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GoScrapColors.EcoGreen,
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
                color = GoScrapColors.ErrorCoral,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (filteredConversations.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.Forum,
                        title = if (searchQuery.isBlank()) "No conversations yet" else "No matching chats",
                        subtitle = if (searchQuery.isBlank()) {
                            "Start a 1-to-1 conversation with another verified GO SCRAP member or coordinator."
                        } else {
                            "No conversations matched \"$searchQuery\"."
                        },
                        actionLabel = "Find Customer / New Chat",
                        onAction = onOpenNewChat,
                    )
                }
            } else {
                items(filteredConversations, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        onClick = { onOpenConversation(conv.id) },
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

@Composable
private fun ConversationRow(
    conversation: ConversationEntity,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = if (conversation.unreadCount > 0) GoScrapColors.EcoGreen.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline,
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = conversation.peerName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (conversation.unreadCount > 0) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (conversation.type == "DIRECT" && conversation.peerGoScrapId.isNotBlank()) {
                            Text(
                                text = conversation.peerGoScrapId,
                                style = MaterialTheme.typography.labelSmall,
                                color = GoScrapColors.EcoGreen,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = PbHelpers.formatShortTime(conversation.lastMessageAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (conversation.unreadCount > 0) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.onSurfaceVariant,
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
                        color = if (conversation.isPeerTyping) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (conversation.unreadCount > 0) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(GoScrapColors.EcoGreen)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = conversation.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = GoScrapColors.PureWhite,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModalBottomSheetCompat(
    members: List<CachedUserEntity>,
    isSearching: Boolean,
    onSearch: (String) -> Unit,
    onSelectMember: (CachedUserEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text("Start a Conversation", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onSearch(it)
                },
                placeholder = { Text("Search member by name or city...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.height(10.dp))
            if (isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen)
                Spacer(Modifier.height(8.dp))
            }
            if (members.isEmpty() && !isSearching) {
                Text(
                    text = "No other registered members found yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(members, key = { it.id }) { member ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMember(member) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UserAvatar(
                                name = member.name,
                                avatarUrl = member.avatarUrl,
                                size = 44.dp,
                                isOnline = member.isOnline,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    member.city.ifBlank { "GO SCRAP Member" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = GoScrapColors.EcoGreen)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
