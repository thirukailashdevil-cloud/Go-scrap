package com.zovial.goscrap.ui.profile

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.BuildConfig
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.UserRole
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.local.db.NotificationEntity
import com.zovial.goscrap.data.remote.dto.AddressDto
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill
import com.zovial.goscrap.ui.components.UserAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    session: UserSession,
    uiState: ProfileUiState,
    unreadNotifications: Int,
    onUpdateProfile: (name: String, phone: String) -> Unit,
    onUploadAvatar: (Uri) -> Unit,
    onOpenAddresses: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSupport: () -> Unit,
    onSwitchAccount: (targetEmail: String) -> Unit,
    onRemoveSavedAccount: (email: String) -> Unit,
    onLogout: () -> Unit,
    onLogoutAllDevices: () -> Unit,
    onClearMessages: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var editing by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showLogoutAllDialog by remember { mutableStateOf(false) }
    var showSwitchSheet by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }
    var name by remember(session.name) { mutableStateOf(session.name) }
    var phone by remember(session.phone) { mutableStateOf(session.phone) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) onUploadAvatar(uri)
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Sign out of this device?") },
            text = { Text("Active session tokens, device notification registration, and cached chats on this phone will be cleared.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                    },
                ) { Text("Sign out", color = GoScrapColors.ErrorCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showLogoutAllDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutAllDialog = false },
            title = { Text("Sign out of ALL devices?") },
            text = { Text("Every active session and notification token for this GoScrap account across all phones will be revoked.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutAllDialog = false
                        onLogoutAllDevices()
                    },
                ) { Text("Log out all", color = GoScrapColors.ErrorCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutAllDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showSwitchSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSwitchSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Switch or Add Account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "Switching clears cached conversations on this device and requires Email OTP verification for the target account.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                session.savedAccounts.forEach { acc ->
                    val isCurrent = acc.email.equals(session.email, ignoreCase = true)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isCurrent) {
                                showSwitchSheet = false
                                onSwitchAccount(acc.email)
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) GoScrapColors.EcoGreenMutedBg else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isCurrent) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.outline,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            UserAvatar(name = acc.fullName.ifBlank { acc.email }, avatarUrl = acc.avatarUrl, size = 40.dp, isOnline = isCurrent)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(acc.fullName.ifBlank { acc.email }, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    listOf(acc.goScrapId, acc.email).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isCurrent) {
                                StatusPill(label = "ACTIVE", color = GoScrapColors.EcoGreen)
                            } else {
                                IconButton(onClick = { onRemoveSavedAccount(acc.email) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove saved account")
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        showSwitchSheet = false
                        onSwitchAccount("")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoScrapColors.EcoGreen,
                        contentColor = GoScrapColors.PureWhite,
                    ),
                ) {
                    Icon(Icons.Outlined.PersonAddAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add / Sign in to Another Account (OTP)", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                code = "04 / MEMBER ACCOUNT",
                title = "Profile",
                actionLabel = if (editing) "Cancel" else "Edit",
                onAction = { editing = !editing; onClearMessages() },
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        UserAvatar(
                            name = session.name.ifBlank { session.email },
                            avatarUrl = session.avatar,
                            size = 64.dp,
                            isOnline = true,
                            onClick = {
                                avatarPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.name.ifBlank { "GO SCRAP Member" }, style = MaterialTheme.typography.titleLarge)
                            Text(session.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Tap avatar to update photo",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoScrapColors.EcoGreen,
                            )
                        }
                    }

                    if (editing) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                onUpdateProfile(name, phone)
                                editing = false
                            },
                            enabled = !uiState.isSaving,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoScrapColors.EcoGreen,
                                contentColor = GoScrapColors.PureWhite,
                            ),
                        ) {
                            Text("SAVE PROFILE", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        InfoLine("Role", session.role.label)
                        InfoLine("Phone", session.phone.ifBlank { "Not set" })
                        InfoLine("Saved Addresses", "${uiState.addresses.size} saved")
                    }

                    if (session.goScrapId.isNotBlank()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = GoScrapColors.EcoGreenMutedBg,
                            border = BorderStroke(1.dp, GoScrapColors.EcoGreen.copy(alpha = 0.4f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("MY GOSCRAP ID", style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                                Text(
                                    text = session.goScrapId,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(session.goScrapId))
                                            copiedNotice = true
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (copiedNotice) "Copied!" else "Copy ID")
                                    }
                                    Button(
                                        onClick = {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    "Connect with me on GoScrap! My GoScrap ID is: ${session.goScrapId}",
                                                )
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Share GoScrap ID"))
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GoScrapColors.EcoGreen,
                                            contentColor = GoScrapColors.PureWhite,
                                        ),
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Share ID")
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.error != null) {
                        Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (uiState.successMessage != null) {
                        Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column {
                    if (session.role == UserRole.CUSTOMER) {
                        ProfileMenuRow(
                            icon = Icons.Outlined.LocationOn,
                            title = "Saved Addresses",
                            subtitle = "${uiState.addresses.size} pickup addresses",
                            onClick = onOpenAddresses,
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    }
                    ProfileMenuRow(
                        icon = Icons.Outlined.Notifications,
                        title = "Notifications",
                        subtitle = if (unreadNotifications > 0) "$unreadNotifications unread alerts" else "Pickup & chat alerts",
                        onClick = onOpenNotifications,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    ProfileMenuRow(
                        icon = Icons.Outlined.Settings,
                        title = "Settings",
                        subtitle = "Theme, privacy & notification controls",
                        onClick = onOpenSettings,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    ProfileMenuRow(
                        icon = Icons.Outlined.SwapHoriz,
                        title = "Switch / Add Account",
                        subtitle = "${session.savedAccounts.size.coerceAtLeast(1)} account(s) on this device",
                        onClick = { showSwitchSheet = true },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    ProfileMenuRow(
                        icon = Icons.Outlined.SupportAgent,
                        title = "Help & Support",
                        subtitle = "Hotlines, FAQ & support tickets",
                        onClick = onOpenSupport,
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showLogoutDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, GoScrapColors.ErrorCoral.copy(alpha = 0.6f)),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, tint = GoScrapColors.ErrorCoral)
                    Spacer(Modifier.width(8.dp))
                    Text("SIGN OUT (THIS DEVICE)", color = GoScrapColors.ErrorCoral, fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = { showLogoutAllDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Log out from all devices", color = GoScrapColors.ErrorCoral)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    notifications: List<NotificationEntity>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onMarkRead: (String) -> Unit,
) {
    LaunchedEffect(Unit) { onRefresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Notifications") },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (notifications.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.NotificationsNone,
                        title = "No notifications yet",
                        subtitle = "Pickup updates and incoming message alerts will appear here.",
                    )
                }
            } else {
                items(notifications, key = { it.id }) { n ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onMarkRead(n.id) },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (n.isRead) MaterialTheme.colorScheme.surface else GoScrapColors.PanelSelected,
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (n.isRead) MaterialTheme.colorScheme.outline else GoScrapColors.EcoGreen,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(n.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    PbHelpers.formatDateLabel(n.createdIso),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(n.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: UserSession,
    onBack: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleShowOnlineStatus: (Boolean) -> Unit,
    onToggleShowLastSeen: (Boolean) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Settings") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("PREFERENCES", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Carbon Dark Theme", style = MaterialTheme.typography.titleMedium)
                                Text("Signature GO SCRAP dark interface", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = session.darkTheme, onCheckedChange = onToggleDarkTheme)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Push & Alert Preferences", style = MaterialTheme.typography.titleMedium)
                                Text("Receive pickup and chat alerts", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = session.notificationsEnabled, onCheckedChange = onToggleNotifications)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Show Online Status", style = MaterialTheme.typography.titleMedium)
                                Text("Allow other customers to see when you are active", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = session.showOnlineStatus, onCheckedChange = onToggleShowOnlineStatus)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Show Last Seen", style = MaterialTheme.typography.titleMedium)
                                Text("Share your last seen timestamp in direct chats", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = session.showLastSeen, onCheckedChange = onToggleShowLastSeen)
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("BACKEND & TRANSPORT", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                        InfoLine("REST API", BuildConfig.API_BASE_URL)
                        InfoLine("Socket.IO", BuildConfig.SOCKET_URL)
                        InfoLine("Transport", if (BuildConfig.DEBUG) "Debug HTTP LAN allowed (Release uses HTTPS)" else "HTTPS TLS enforced")
                        InfoLine("Local Cache", "Room SQLite + DataStore Preferences (cleared on sign-out)")
                        InfoLine("App Package", BuildConfig.APPLICATION_ID)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(
    uiState: ProfileUiState,
    onBack: () -> Unit,
    onLoadTickets: () -> Unit,
    onSubmitTicket: (subject: String, category: String, message: String) -> Unit,
) {
    val context = LocalContext.current
    var subject by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Pickup issue") }
    var message by remember { mutableStateOf("") }
    val categories = listOf("Pickup issue", "Account & App", "Partnership", "Safety / Report", "Other")

    LaunchedEffect(Unit) { onLoadTickets() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Help & Support") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("DIRECT CHENNAI SUPPORT", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                        OutlinedButton(
                            onClick = {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${BuildConfig.PICKUP_HOTLINE}")))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Call, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Pickup Hotline: 70926 16326")
                        }
                        OutlinedButton(
                            onClick = {
                                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${BuildConfig.CONTACT_PHONE}")))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Phone, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Office Contact: 70926 29836")
                        }
                        OutlinedButton(
                            onClick = {
                                context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${BuildConfig.SUPPORT_EMAIL}")))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Email, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(BuildConfig.SUPPORT_EMAIL)
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("CREATE SUPPORT TICKET", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text("Subject") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            categories.take(3).forEach { cat ->
                                FilterChip(
                                    selected = category == cat,
                                    onClick = { category = cat },
                                    label = { Text(cat, maxLines = 1) },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            label = { Text("Describe your issue") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                        )
                        if (uiState.supportError != null) {
                            Text(uiState.supportError, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (uiState.successMessage != null) {
                            Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium)
                        }
                        Button(
                            onClick = {
                                onSubmitTicket(subject, category, message)
                                subject = ""
                                message = ""
                            },
                            enabled = !uiState.isSaving,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoScrapColors.EcoGreen,
                                contentColor = GoScrapColors.PureWhite,
                            ),
                        ) {
                            Text("SUBMIT TICKET", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (uiState.tickets.isNotEmpty()) {
                item {
                    Text("YOUR SUPPORT TICKETS", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                }
                items(uiState.tickets, key = { it.id }) { ticket ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(ticket.subject, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                StatusPill(label = ticket.status, color = GoScrapColors.EcoGreen)
                            }
                            Text(ticket.ticketCode, style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                            Text(ticket.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!ticket.adminResolution.isNullOrBlank()) {
                                Text("Resolution: ${ticket.adminResolution}", style = MaterialTheme.typography.bodyMedium, color = GoScrapColors.EcoGreen)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = GoScrapColors.EcoGreen)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
