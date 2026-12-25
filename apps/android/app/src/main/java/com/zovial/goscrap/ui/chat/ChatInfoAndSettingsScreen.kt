package com.zovial.goscrap.ui.chat

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.repository.ChatRepository
import com.zovial.goscrap.ui.components.UserAvatar
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.temporal.ChronoUnit

private fun resolveToneName(context: android.content.Context, uriStr: String?): String {
    if (uriStr.isNullOrBlank()) return "Default"
    return runCatching {
        val ringtone = RingtoneManager.getRingtone(context, Uri.parse(uriStr))
        ringtone?.getTitle(context)?.takeIf { it.isNotBlank() } ?: "Custom tone"
    }.getOrDefault("Custom tone")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInfoAndSettingsDialogScreen(
    conversation: ConversationEntity,
    repository: ChatRepository?,
    prefsStore: ChatPreferencesStore,
    palette: ChatPalette,
    onOpenAllMedia: () -> Unit,
    onOpenStorageManager: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleBlock: () -> Unit,
    onReport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val localWallpaperUri by prefsStore.observeConversationWallpaperUri(conversation.id)
        .collectAsStateWithLifecycle(initialValue = null)

    var showMuteDialog by remember { mutableStateOf(false) }
    var showMediaVisibilityDialog by remember { mutableStateOf(false) }
    var pickingToneFor by remember { mutableStateOf<String?>(null) } // "message" or "call"

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            scope.launch {
                prefsStore.setConversationWallpaperUri(conversation.id, uri.toString())
                Toast.makeText(context, "Custom wallpaper set for this chat.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val pickedUri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val toneValue = pickedUri?.toString()
            val target = pickingToneFor
            pickingToneFor = null
            if (target == "message") {
                scope.launch {
                    repository?.updateConversationPreferences(conversation.id, messageTone = toneValue ?: "")
                        ?.onSuccess { Toast.makeText(context, "Message tone updated.", Toast.LENGTH_SHORT).show() }
                }
            } else if (target == "call") {
                scope.launch {
                    repository?.updateConversationPreferences(conversation.id, callTone = toneValue ?: "")
                        ?.onSuccess { Toast.makeText(context, "Call ringtone updated.", Toast.LENGTH_SHORT).show() }
                }
            }
        } else {
            pickingToneFor = null
        }
    }

    val launchRingtonePicker: (String, Int, String?) -> Unit = { target, type, currentUri ->
        pickingToneFor = target
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_TITLE,
                if (target == "message") "Message Notification Tone" else "Call Ringtone",
            )
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            if (!currentUri.isNullOrBlank()) {
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(currentUri))
            }
        }
        runCatching { ringtoneLauncher.launch(intent) }.onFailure {
            pickingToneFor = null
            Toast.makeText(context, "No ringtone picker available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    if (showMuteDialog) {
        AlertDialog(
            onDismissRequest = { showMuteDialog = false },
            title = { Text("Mute Notifications") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val options = listOf(
                        "8 hours" to Instant.now().plus(8, ChronoUnit.HOURS).toString(),
                        "1 week" to Instant.now().plus(7, ChronoUnit.DAYS).toString(),
                        "Always" to null,
                    )
                    options.forEach { (label, untilIso) ->
                        TextButton(
                            onClick = {
                                showMuteDialog = false
                                scope.launch {
                                    repository?.toggleConversationMute(conversation.id, true, untilIso)
                                        ?.onSuccess { Toast.makeText(context, "Muted ($label)", Toast.LENGTH_SHORT).show() }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(label, modifier = Modifier.weight(1f))
                        }
                    }
                    if (conversation.isMuted) {
                        HorizontalDivider()
                        TextButton(
                            onClick = {
                                showMuteDialog = false
                                scope.launch {
                                    repository?.toggleConversationMute(conversation.id, false, null)
                                        ?.onSuccess { Toast.makeText(context, "Notifications unmuted", Toast.LENGTH_SHORT).show() }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Unmute", color = palette.accent, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMuteDialog = false }) { Text("Close") }
            },
        )
    }

    if (showMediaVisibilityDialog) {
        AlertDialog(
            onDismissRequest = { showMediaVisibilityDialog = false },
            title = { Text("Media Visibility") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Show newly downloaded media from this chat in your device's gallery?",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val choices = listOf("DEFAULT" to "Default", "YES" to "Yes", "NO" to "No")
                    choices.forEach { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showMediaVisibilityDialog = false
                                    scope.launch {
                                        repository?.updateConversationPreferences(
                                            conversation.id,
                                            mediaVisibility = value,
                                        )?.onSuccess {
                                            Toast.makeText(context, "Media visibility: $label", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = conversation.mediaVisibility.equals(value, ignoreCase = true),
                                onClick = {
                                    showMediaVisibilityDialog = false
                                    scope.launch {
                                        repository?.updateConversationPreferences(
                                            conversation.id,
                                            mediaVisibility = value,
                                        )
                                    }
                                },
                            )
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMediaVisibilityDialog = false }) { Text("Close") }
            },
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = palette.background,
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = palette.headerText)
                        }
                    },
                    title = { Text("Chat Info & Settings", color = palette.headerText, fontWeight = FontWeight.SemiBold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.headerBg),
                )
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Surface(
                        color = palette.incomingBubble,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, palette.divider),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            UserAvatar(
                                name = conversation.peerName,
                                avatarUrl = conversation.peerAvatarUrl,
                                size = 76.dp,
                                isOnline = conversation.peerOnline,
                            )
                            Text(
                                text = conversation.peerName,
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.headerText,
                                fontWeight = FontWeight.Bold,
                            )
                            if (conversation.peerGoScrapId.isNotBlank()) {
                                Text(
                                    text = conversation.peerGoScrapId,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                QuickActionPill(Icons.Outlined.PermMedia, "Media", palette) {
                                    onDismiss()
                                    onOpenAllMedia()
                                }
                                QuickActionPill(Icons.Outlined.Storage, "Storage", palette) {
                                    onDismiss()
                                    onOpenStorageManager()
                                }
                                QuickActionPill(Icons.Outlined.Search, "Search", palette) {
                                    onDismiss()
                                    onOpenSearch()
                                }
                                QuickActionPill(
                                    if (conversation.isFavourite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                                    if (conversation.isFavourite) "Fav'd" else "Favourite",
                                    palette,
                                ) {
                                    scope.launch {
                                        repository?.toggleConversationFavourite(conversation.id, !conversation.isFavourite)
                                            ?.onSuccess {
                                                Toast.makeText(
                                                    context,
                                                    if (!conversation.isFavourite) "Added to Favourites" else "Removed from Favourites",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsSectionCard("Media & Storage", palette) {
                        SettingsRow(
                            icon = Icons.Outlined.PermMedia,
                            title = "All Media, Docs & Links",
                            subtitle = "Photos, videos, documents, links, and stickers",
                            palette = palette,
                            onClick = {
                                onDismiss()
                                onOpenAllMedia()
                            },
                        )
                        SettingsRow(
                            icon = Icons.Outlined.Storage,
                            title = "Manage Storage",
                            subtitle = "Inspect real file sizes & clean local cache",
                            palette = palette,
                            onClick = {
                                onDismiss()
                                onOpenStorageManager()
                            },
                        )
                        SettingsRow(
                            icon = Icons.Outlined.PhotoLibrary,
                            title = "Media Visibility",
                            subtitle = when (conversation.mediaVisibility.uppercase()) {
                                "YES" -> "Yes (show new downloads in gallery)"
                                "NO" -> "No (keep inside GoScrap app)"
                                else -> "Default"
                            },
                            palette = palette,
                            onClick = { showMediaVisibilityDialog = true },
                        )
                    }
                }

                item {
                    SettingsSectionCard("Chat Notifications", palette) {
                        SettingsRow(
                            icon = if (conversation.isMuted) Icons.Outlined.NotificationsOff else Icons.Outlined.NotificationsActive,
                            title = "Mute Notifications",
                            subtitle = if (conversation.isMuted) {
                                conversation.mutedUntil?.takeIf { it.isNotBlank() }?.let { "Muted until $it" } ?: "Muted (Always)"
                            } else {
                                "Notifications active"
                            },
                            palette = palette,
                            onClick = { showMuteDialog = true },
                        )
                        SettingsRow(
                            icon = Icons.Outlined.MusicNote,
                            title = "Message Notification Tone",
                            subtitle = resolveToneName(context, conversation.messageTone),
                            palette = palette,
                            onClick = {
                                launchRingtonePicker("message", RingtoneManager.TYPE_NOTIFICATION, conversation.messageTone)
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Vibration, contentDescription = null, tint = palette.accent)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Message Vibration", color = palette.headerText, fontWeight = FontWeight.Medium)
                                Text("Vibrate on new messages in this chat", style = MaterialTheme.typography.labelSmall, color = palette.incomingMeta)
                            }
                            Switch(
                                checked = conversation.messageVibrate,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        repository?.updateConversationPreferences(conversation.id, messageVibrate = enabled)
                                    }
                                },
                            )
                        }
                        HorizontalDivider(color = palette.divider)
                        SettingsRow(
                            icon = Icons.Outlined.Call,
                            title = "Call Ringtone",
                            subtitle = resolveToneName(context, conversation.callTone),
                            palette = palette,
                            onClick = {
                                launchRingtonePicker("call", RingtoneManager.TYPE_RINGTONE, conversation.callTone)
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.PhoneInTalk, contentDescription = null, tint = palette.accent)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Call Vibration", color = palette.headerText, fontWeight = FontWeight.Medium)
                                Text("Saved preference for incoming calls", style = MaterialTheme.typography.labelSmall, color = palette.incomingMeta)
                            }
                            Switch(
                                checked = conversation.callVibrate,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        repository?.updateConversationPreferences(conversation.id, callVibrate = enabled)
                                    }
                                },
                            )
                        }
                    }
                }

                item {
                    SettingsSectionCard("Chat Wallpaper", palette) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ChatWallpaper.entries) { wp ->
                                    val selected = localWallpaperUri == null &&
                                        conversation.wallpaperKey.equals(wp.name, ignoreCase = true)
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            scope.launch {
                                                prefsStore.setConversationWallpaperUri(conversation.id, null)
                                                repository?.updateConversationPreferences(conversation.id, wallpaperKey = wp.name)
                                                    ?.onSuccess {
                                                        Toast.makeText(context, "Wallpaper: ${wp.label}", Toast.LENGTH_SHORT).show()
                                                    }
                                            }
                                        },
                                        label = { Text(wp.label) },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        wallpaperPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Choose Photo")
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            prefsStore.setConversationWallpaperUri(conversation.id, null)
                                            repository?.updateConversationPreferences(conversation.id, wallpaperKey = "DEFAULT")
                                            Toast.makeText(context, "Wallpaper reset to Default", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                ) { Text("Reset") }
                            }
                        }
                    }
                }

                item {
                    SettingsSectionCard("Safety & Privacy", palette) {
                        SettingsRow(
                            icon = Icons.Outlined.Block,
                            title = if (conversation.isBlocked) "Unblock ${conversation.peerName}" else "Block ${conversation.peerName}",
                            subtitle = if (conversation.isBlocked) "Tap to allow messages again" else "Stop receiving messages from this user",
                            palette = palette,
                            tint = Color(0xFFDC2626),
                            onClick = {
                                onDismiss()
                                onToggleBlock()
                            },
                        )
                        SettingsRow(
                            icon = Icons.Outlined.Flag,
                            title = "Report User",
                            subtitle = "Submit a confidential report to GoScrap",
                            palette = palette,
                            tint = Color(0xFFDC2626),
                            onClick = {
                                onDismiss()
                                onReport()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    palette: ChatPalette,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(icon, contentDescription = label, tint = palette.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.headerText)
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    palette: ChatPalette,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = palette.incomingBubble,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, palette.divider),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = palette.accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
            )
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    palette: ChatPalette,
    tint: Color = palette.accent,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (tint == Color(0xFFDC2626)) tint else palette.headerText, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.incomingMeta)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = palette.incomingMeta)
    }
}
