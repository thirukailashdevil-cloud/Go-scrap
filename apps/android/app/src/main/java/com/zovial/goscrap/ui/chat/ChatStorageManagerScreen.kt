package com.zovial.goscrap.ui.chat

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.db.ConversationEntity
import com.zovial.goscrap.data.remote.dto.MediaItemDto
import com.zovial.goscrap.data.repository.ChatRepository
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.UserAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class StorageFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    DOCS("Docs"),
}

private enum class StorageSort(val label: String) {
    LARGEST("Largest"),
    SMALLEST("Smallest"),
    NEWEST("Newest"),
    OLDEST("Oldest"),
}

private fun matchesStorageFilter(item: MediaItemDto, filter: StorageFilter): Boolean {
    val mime = item.mimeType.lowercase()
    return when (filter) {
        StorageFilter.ALL -> true
        StorageFilter.PHOTOS -> mime.startsWith("image/")
        StorageFilter.VIDEOS -> mime.startsWith("video/")
        StorageFilter.DOCS -> !mime.startsWith("image/") && !mime.startsWith("video/")
    }
}

private fun clearLocalCachedFiles(context: Context, selectedFileNames: Set<String>): Pair<Int, Long> {
    var removedCount = 0
    var freedBytes = 0L
    val targets = listOfNotNull(
        File(context.cacheDir, "shared_media"),
        File(context.cacheDir, "chat_media"),
        File(context.cacheDir, "image_cache"),
    )
    targets.forEach { dir ->
        if (!dir.exists()) return@forEach
        dir.walkBottomUp().forEach { file ->
            if (!file.isFile) return@forEach
            val shouldDelete = selectedFileNames.isEmpty() || selectedFileNames.any {
                it.isNotBlank() && file.name.contains(it, ignoreCase = true)
            }
            if (shouldDelete) {
                val size = file.length()
                if (file.delete()) {
                    removedCount++
                    freedBytes += size
                }
            }
        }
    }
    return removedCount to freedBytes
}

private fun measureLocalCacheBytes(context: Context): Long {
    val dirs = listOf(
        File(context.cacheDir, "shared_media"),
        File(context.cacheDir, "chat_media"),
        File(context.cacheDir, "image_cache"),
    )
    return dirs.sumOf { dir ->
        if (!dir.exists()) 0L
        else dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatStorageManagerDialogScreen(
    conversation: ConversationEntity,
    myUserId: String,
    repository: ChatRepository?,
    palette: ChatPalette,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var totalBytes by remember { mutableLongStateOf(0L) }
    var localCacheBytes by remember { mutableLongStateOf(0L) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var filter by remember { mutableStateOf(StorageFilter.ALL) }
    var sort by remember { mutableStateOf(StorageSort.LARGEST) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCleanupConfirm by remember { mutableStateOf(false) }
    var showDeleteOwnConfirm by remember { mutableStateOf(false) }

    val reloadStorage: () -> Unit = {
        scope.launch {
            isLoading = true
            errorMessage = null
            localCacheBytes = withContext(Dispatchers.IO) { measureLocalCacheBytes(context) }
            repository?.getConversationStorage(conversation.id)
                ?.onSuccess { resp ->
                    items = resp.items
                    totalBytes = resp.totalBytes
                }
                ?.onFailure { err ->
                    errorMessage = PbHelpers.parseErrorMessage(err, "Unable to calculate chat storage.")
                }
            isLoading = false
        }
    }

    LaunchedEffect(conversation.id) {
        reloadStorage()
    }

    val filteredItems = remember(items, filter, sort) {
        val base = items.filter { matchesStorageFilter(it, filter) }
        when (sort) {
            StorageSort.LARGEST -> base.sortedByDescending { it.sizeBytes }
            StorageSort.SMALLEST -> base.sortedBy { it.sizeBytes }
            StorageSort.NEWEST -> base.sortedByDescending { it.createdAt }
            StorageSort.OLDEST -> base.sortedBy { it.createdAt }
        }
    }

    val selectedItems = remember(filteredItems, selectedIds) {
        filteredItems.filter { it.id in selectedIds }
    }
    val selectedTotalBytes = remember(selectedItems) {
        selectedItems.sumOf { it.sizeBytes }
    }
    val selectedOwnItems = remember(selectedItems, myUserId) {
        selectedItems.filter { it.senderId == myUserId }
    }

    if (showCleanupConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanupConfirm = false },
            title = { Text("Clean Local Media Cache?") },
            text = {
                Text(
                    "This safely deletes matching locally cached files from this device to free space. Original messages and server copies remain intact for you and other participants.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCleanupConfirm = false
                        val names = selectedItems.map { it.fileName }.toSet()
                        scope.launch {
                            val (count, freed) = withContext(Dispatchers.IO) {
                                clearLocalCachedFiles(context, names)
                            }
                            localCacheBytes = withContext(Dispatchers.IO) { measureLocalCacheBytes(context) }
                            selectedIds = emptySet()
                            Toast.makeText(
                                context,
                                if (count > 0) "Cleaned $count cached files (${PbHelpers.formatFileSize(freed)} freed)." else "No matching local cached files found.",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                ) { Text("Clean Cache", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showCleanupConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showDeleteOwnConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteOwnConfirm = false },
            title = { Text("Delete ${selectedOwnItems.size} Own Message(s)?") },
            text = {
                Text(
                    "This permanently marks your selected message(s) as deleted for everyone in this conversation. Messages sent by other users will not be removed.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteOwnConfirm = false
                        val msgIds = selectedOwnItems.map { it.messageId }.distinct()
                        scope.launch {
                            var deleted = 0
                            msgIds.forEach { msgId ->
                                repository?.deleteMessage(msgId)?.onSuccess { deleted++ }
                            }
                            selectedIds = emptySet()
                            Toast.makeText(context, "Deleted $deleted message(s).", Toast.LENGTH_SHORT).show()
                            reloadStorage()
                        }
                    },
                ) { Text("Delete", color = Color(0xFFDC2626)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteOwnConfirm = false }) { Text("Cancel") }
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
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            UserAvatar(
                                name = conversation.peerName,
                                avatarUrl = conversation.peerAvatarUrl,
                                size = 34.dp,
                                isOnline = false,
                            )
                            Column {
                                Text(
                                    "Manage Storage",
                                    color = palette.headerText,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "${conversation.peerName} · ${PbHelpers.formatFileSize(totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.incomingMeta,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                selectedIds = if (selectedIds.size == filteredItems.size && filteredItems.isNotEmpty()) {
                                    emptySet()
                                } else {
                                    filteredItems.map { it.id }.toSet()
                                }
                            },
                        ) {
                            Text(
                                if (selectedIds.size == filteredItems.size && filteredItems.isNotEmpty()) "None" else "All",
                                color = palette.accent,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.headerBg),
                )
            },
            bottomBar = {
                Surface(
                    color = palette.headerBg,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (selectedIds.isEmpty()) {
                                    "Local cache: ${PbHelpers.formatFileSize(localCacheBytes)}"
                                } else {
                                    "${selectedItems.size} selected · ${PbHelpers.formatFileSize(selectedTotalBytes)}"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.headerText,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "${items.size} files",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.incomingMeta,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { showCleanupConfirm = true },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clean Cache")
                            }
                            if (selectedOwnItems.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showDeleteOwnConfirm = true },
                                    border = BorderStroke(1.dp, Color(0xFFDC2626)),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = Color(0xFFDC2626),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete Mine", color = Color(0xFFDC2626))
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
                    .padding(innerPadding),
            ) {
                Surface(
                    color = palette.incomingBubble,
                    border = BorderStroke(1.dp, palette.divider),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Conversation Media Usage", style = MaterialTheme.typography.labelMedium, color = palette.incomingMeta)
                            Text(
                                text = PbHelpers.formatFileSize(totalBytes).ifBlank { "0 B" },
                                style = MaterialTheme.typography.headlineSmall,
                                color = palette.accent,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Device Cache", style = MaterialTheme.typography.labelMedium, color = palette.incomingMeta)
                            Text(
                                text = PbHelpers.formatFileSize(localCacheBytes).ifBlank { "0 B" },
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.headerText,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(StorageFilter.entries) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.label) },
                        )
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(StorageSort.entries) { s ->
                        AssistChip(
                            onClick = { sort = s },
                            label = {
                                Text(
                                    s.label,
                                    color = if (sort == s) palette.accent else palette.incomingMeta,
                                    fontWeight = if (sort == s) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                            border = BorderStroke(
                                1.dp,
                                if (sort == s) palette.accent else palette.divider,
                            ),
                        )
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
                }

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = Color(0xFFDC2626),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                if (!isLoading && filteredItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    ) {
                        EmptyStateCard(
                            icon = Icons.Outlined.Storage,
                            title = "No media files found",
                            subtitle = "Shared photos, videos, and documents in this chat will be tallied here using real file sizes.",
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filteredItems.chunked(3), key = { row -> row.joinToString(",") { it.id } }) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { item ->
                                    val isSelected = item.id in selectedIds
                                    val isImage = item.mimeType.startsWith("image/")
                                    val isVideo = item.mimeType.startsWith("video/")
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.incomingBubble)
                                            .border(
                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                color = if (isSelected) palette.accent else palette.divider,
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .clickable {
                                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                            },
                                    ) {
                                        if (isImage || isVideo) {
                                            AsyncImage(
                                                model = item.url,
                                                contentDescription = item.fileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(8.dp),
                                                verticalArrangement = Arrangement.Center,
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Description,
                                                    contentDescription = null,
                                                    tint = palette.accent,
                                                    modifier = Modifier.size(30.dp),
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = item.fileName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = palette.headerText,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }

                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isSelected) palette.accent else Color.Black.copy(alpha = 0.45f),
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                if (isSelected) Icons.Outlined.Check else Icons.Outlined.RadioButtonUnchecked,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }

                                        Surface(
                                            color = Color.Black.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(topEnd = 8.dp),
                                            modifier = Modifier.align(Alignment.BottomStart),
                                        ) {
                                            Text(
                                                text = PbHelpers.formatFileSize(item.sizeBytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
