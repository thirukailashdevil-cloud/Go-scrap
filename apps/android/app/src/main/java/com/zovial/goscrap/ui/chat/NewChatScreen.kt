package com.zovial.goscrap.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.remote.dto.PublicCustomerProfileDto
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.StatusPill
import com.zovial.goscrap.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewChatScreen(
    myGoScrapId: String,
    uiState: ChatUiState,
    onBack: () -> Unit,
    onSearchById: (String) -> Unit,
    onStartDirectChat: (String) -> Unit,
    onStartSupportChat: () -> Unit,
    onToggleBlock: (userId: String, currentlyBlocked: Boolean) -> Unit,
    onReport: (userId: String, reason: String, details: String) -> Unit,
    onClearSearch: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }

    val customer = uiState.discoveredCustomer
    if (showProfileSheet && customer != null) {
        PublicProfileSheet(
            profile = customer,
            onDismiss = { showProfileSheet = false },
            onMessage = {
                showProfileSheet = false
                onStartDirectChat(customer.goScrapId)
            },
            onToggleBlock = {
                onToggleBlock(customer.id, customer.isBlocked)
            },
            onReport = {
                showProfileSheet = false
                showReportDialog = true
            },
        )
    }

    if (showReportDialog && customer != null) {
        val reasons = listOf("Spam", "Harassment", "Scam / Fraud", "Inappropriate content", "Other")
        var selectedReason by remember { mutableStateOf(reasons.first()) }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report ${customer.fullName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reasons.forEach { r ->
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
                        label = { Text("Details (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onReport(customer.id, selectedReason, details)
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
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        onClearSearch()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("New Chat") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (myGoScrapId.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = GoScrapColors.EcoGreenMutedBg,
                    border = BorderStroke(1.dp, GoScrapColors.EcoGreen.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("YOUR GOSCRAP ID", style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                            Text(myGoScrapId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "Share this ID to chat",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text(
                text = "Find Customer by GoScrap ID",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it.uppercase()
                    },
                    placeholder = { Text("Enter ID (e.g. GS-100002)") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = {
                                query = ""
                                onClearSearch()
                            }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = KeyboardActions(onSearch = { onSearchById(query) }),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                )
                Button(
                    onClick = { onSearchById(query) },
                    enabled = !uiState.isSearchingUsers && query.isNotBlank(),
                    modifier = Modifier.height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoScrapColors.EcoGreen,
                        contentColor = GoScrapColors.PureWhite,
                    ),
                ) {
                    Text("Search", fontWeight = FontWeight.Bold)
                }
            }

            if (uiState.isSearchingUsers) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen)
            }

            if (uiState.infoMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = GoScrapColors.EcoGreenMutedBg,
                ) {
                    Text(
                        text = uiState.infoMessage,
                        color = GoScrapColors.EcoGreen,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (uiState.searchError != null) {
                EmptyStateCard(
                    icon = Icons.Outlined.PersonSearch,
                    title = "No matching customer",
                    subtitle = uiState.searchError,
                )
            } else if (customer != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, GoScrapColors.EcoGreen.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UserAvatar(
                                name = customer.fullName,
                                avatarUrl = customer.avatarUrl.orEmpty(),
                                size = 56.dp,
                                isOnline = customer.isOnline,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = customer.fullName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusPill(label = customer.goScrapId, color = GoScrapColors.EcoGreen)
                                    val statusLabel = when {
                                        customer.isBlocked -> "Blocked"
                                        customer.isOnline -> "Online"
                                        !customer.lastSeenAt.isNullOrBlank() ->
                                            "Last seen ${PbHelpers.formatDateLabel(customer.lastSeenAt)}"
                                        else -> "Verified Member"
                                    }
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (customer.isOnline) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        if (customer.isSelf) {
                            Text(
                                text = "This is your own GoScrap ID.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (customer.hasBlockedMe) {
                            Text(
                                text = "You cannot start a conversation with this customer.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = GoScrapColors.ErrorCoral,
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = { onStartDirectChat(customer.goScrapId) },
                                    enabled = !customer.isBlocked && !uiState.isLoading,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = GoScrapColors.EcoGreen,
                                        contentColor = GoScrapColors.PureWhite,
                                    ),
                                ) {
                                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Message")
                                }
                                OutlinedButton(
                                    onClick = { showProfileSheet = true },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("View Profile")
                                }
                            }
                        }
                    }
                }
            } else if (!uiState.hasSearchedCustomer && !uiState.isSearchingUsers) {
                EmptyStateCard(
                    icon = Icons.Outlined.Badge,
                    title = "Search by GoScrap Customer ID",
                    subtitle = "Ask another customer for their GoScrap ID (e.g. GS-100002) and tap Search to view their public profile and start messaging.",
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onStartSupportChat),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.SupportAgent, contentDescription = null, tint = GoScrapColors.EcoGreen)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("GoScrap Support Desk", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Need help with pickups or account issues? Message official support.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublicProfileSheet(
    profile: PublicCustomerProfileDto,
    onDismiss: () -> Unit,
    onMessage: (() -> Unit)? = null,
    onToggleBlock: () -> Unit,
    onReport: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                UserAvatar(
                    name = profile.fullName,
                    avatarUrl = profile.avatarUrl.orEmpty(),
                    size = 64.dp,
                    isOnline = profile.isOnline,
                )
                Column {
                    Text(profile.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    StatusPill(label = profile.goScrapId, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            profile.isOnline -> "Active now"
                            !profile.lastSeenAt.isNullOrBlank() -> "Last seen ${PbHelpers.formatDateLabel(profile.lastSeenAt)}"
                            else -> "Public GoScrap Profile"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (onMessage != null && !profile.isBlocked && !profile.hasBlockedMe && !profile.isSelf) {
                Button(
                    onClick = onMessage,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoScrapColors.EcoGreen,
                        contentColor = GoScrapColors.PureWhite,
                    ),
                ) {
                    Text("Send Message", fontWeight = FontWeight.Bold)
                }
            }

            if (!profile.isSelf) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onToggleBlock,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            if (profile.isBlocked) "Unblock" else "Block User",
                            color = GoScrapColors.ErrorCoral,
                        )
                    }
                    OutlinedButton(
                        onClick = onReport,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Report User")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
