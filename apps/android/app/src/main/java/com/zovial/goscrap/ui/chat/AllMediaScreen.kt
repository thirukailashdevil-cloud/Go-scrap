package com.zovial.goscrap.ui.chat

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import com.zovial.goscrap.core.util.MediaShareHelper
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.remote.dto.LinkPreviewDto
import com.zovial.goscrap.data.remote.dto.MediaItemDto
import com.zovial.goscrap.data.repository.ChatRepository
import com.zovial.goscrap.ui.components.EmptyStateCard
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class MediaTab(val apiKey: String, val label: String) {
    PHOTOS("PHOTOS", "Photos"),
    VIDEOS("VIDEOS", "Videos"),
    DOCS("DOCS", "Docs"),
    LINKS("LINKS", "Links"),
    STICKERS("STICKERS", "Stickers"),
}

private fun mediaMonthBucket(iso: String): String {
    return runCatching {
        val date = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
        val now = LocalDate.now()
        when {
            !date.isBefore(now.minusDays(7)) -> "Recent"
            date.year == now.year && date.monthValue == now.monthValue -> "This month"
            date.year == now.minusMonths(1).year && date.monthValue == now.minusMonths(1).monthValue -> "Last month"
            else -> date.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        }
    }.getOrDefault("Older history")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllMediaDialogScreen(
    conversationId: String,
    conversationName: String,
    repository: ChatRepository?,
    palette: ChatPalette,
    onJumpToMessage: (messageId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(MediaTab.PHOTOS) }
    var searchQuery by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<MediaItemDto>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var viewingImage by remember { mutableStateOf<MediaItemDto?>(null) }
    var viewingVideo by remember { mutableStateOf<MediaItemDto?>(null) }

    LaunchedEffect(conversationId, selectedTab, searchQuery) {
        if (repository == null) return@LaunchedEffect
        isLoading = true
        errorMessage = null
        repository.getConversationMedia(conversationId, selectedTab.apiKey, searchQuery)
            .onSuccess { resp -> items = resp.items }
            .onFailure { err -> errorMessage = PbHelpers.parseErrorMessage(err, "Unable to load media.") }
        isLoading = false
    }

    viewingImage?.let { media ->
        FullScreenImageDialog(
            imageUrl = media.url,
            fileName = media.fileName,
            mimeType = media.mimeType,
            onDismiss = { viewingImage = null },
            onFeedback = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
        )
    }

    viewingVideo?.let { media ->
        FullScreenVideoDialog(
            videoUrl = media.url,
            fileName = media.fileName,
            mimeType = media.mimeType,
            onDismiss = { viewingVideo = null },
            onFeedback = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
        )
    }

    val grouped = remember(items) {
        items.groupBy { mediaMonthBucket(it.createdAt) }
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
                        Column {
                            Text("All Media", color = palette.headerText, fontWeight = FontWeight.SemiBold)
                            Text(
                                conversationName,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.incomingMeta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.headerBg),
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search ${selectedTab.label.lowercase()}...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(MediaTab.entries) { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            label = { Text(tab.label) },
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
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                if (!isLoading && items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    ) {
                        val (icon, title, subtitle) = when (selectedTab) {
                            MediaTab.PHOTOS -> Triple(Icons.Outlined.PhotoLibrary, "No shared photos", "Photos shared in this conversation will appear here.")
                            MediaTab.VIDEOS -> Triple(Icons.Outlined.VideoLibrary, "No shared videos", "Videos shared in this conversation will appear here.")
                            MediaTab.DOCS -> Triple(Icons.Outlined.Description, "No shared documents", "PDFs, text files, and office documents will appear here.")
                            MediaTab.LINKS -> Triple(Icons.Outlined.Link, "No shared links", "Web links shared in messages will be listed here.")
                            MediaTab.STICKERS -> Triple(Icons.Outlined.EmojiEmotions, "No stickers yet", "Stickers sent in this conversation will appear here.")
                        }
                        EmptyStateCard(icon = icon, title = title, subtitle = subtitle)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        grouped.forEach { (bucket, bucketItems) ->
                            item(key = "hdr_$bucket") {
                                Text(
                                    text = bucket,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = palette.accent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                                )
                            }

                            when (selectedTab) {
                                MediaTab.PHOTOS, MediaTab.VIDEOS -> {
                                    items(bucketItems.chunked(3), key = { row -> row.joinToString(",") { it.id } }) { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            rowItems.forEach { media ->
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(palette.incomingBubble)
                                                        .clickable {
                                                            if (selectedTab == MediaTab.PHOTOS) viewingImage = media
                                                            else viewingVideo = media
                                                        },
                                                ) {
                                                    AsyncImage(
                                                        model = media.url,
                                                        contentDescription = media.fileName,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                    if (selectedTab == MediaTab.VIDEOS) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxSize()
                                                                .background(Color.Black.copy(alpha = 0.25f)),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Icon(
                                                                Icons.Outlined.PlayCircle,
                                                                contentDescription = "Play video",
                                                                tint = Color.White,
                                                                modifier = Modifier.size(34.dp),
                                                            )
                                                        }
                                                    }
                                                    Surface(
                                                        color = Color.Black.copy(alpha = 0.55f),
                                                        shape = RoundedCornerShape(topStart = 8.dp),
                                                        modifier = Modifier.align(Alignment.BottomEnd),
                                                    ) {
                                                        Text(
                                                            text = PbHelpers.formatFileSize(media.sizeBytes),
                                                            color = Color.White,
                                                            style = MaterialTheme.typography.labelSmall,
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
                                MediaTab.DOCS -> {
                                    items(bucketItems, key = { it.id }) { doc ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = palette.incomingBubble,
                                            border = BorderStroke(1.dp, palette.divider),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (doc.url.startsWith("http://") || doc.url.startsWith("https://")) {
                                                        MediaShareHelper.enqueueSystemDownload(
                                                            context = context,
                                                            url = doc.url,
                                                            fileName = doc.fileName.ifBlank { "document" },
                                                            mimeType = doc.mimeType,
                                                        ).onSuccess {
                                                            Toast.makeText(context, "Downloading ${doc.fileName}...", Toast.LENGTH_SHORT).show()
                                                        }.onFailure {
                                                            Toast.makeText(context, it.message ?: "Unable to download.", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                Icon(
                                                    Icons.Outlined.Description,
                                                    contentDescription = null,
                                                    tint = palette.accent,
                                                    modifier = Modifier.size(30.dp),
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = doc.fileName.ifBlank { "Document" },
                                                        color = palette.headerText,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = "${PbHelpers.formatFileSize(doc.sizeBytes)} · ${doc.senderName} · ${PbHelpers.formatDateLabel(doc.createdAt)}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = palette.incomingMeta,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                                IconButton(onClick = {
                                                    onDismiss()
                                                    onJumpToMessage(doc.messageId)
                                                }) {
                                                    Icon(Icons.Outlined.Forum, contentDescription = "Jump to message", tint = palette.incomingMeta)
                                                }
                                            }
                                        }
                                    }
                                }
                                MediaTab.LINKS -> {
                                    items(bucketItems, key = { it.id }) { link ->
                                        var preview by remember(link.url) { mutableStateOf<LinkPreviewDto?>(null) }
                                        LaunchedEffect(link.url) {
                                            repository?.getLinkPreview(link.url)
                                                ?.onSuccess { preview = it }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = palette.incomingBubble,
                                            border = BorderStroke(1.dp, palette.divider),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val parsed = runCatching { Uri.parse(link.url) }.getOrNull()
                                                    val scheme = parsed?.scheme?.lowercase()
                                                    if (scheme == "http" || scheme == "https") {
                                                        runCatching {
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, parsed))
                                                        }.onFailure {
                                                            Toast.makeText(context, "No app available to open this link.", Toast.LENGTH_SHORT).show()
                                                        }
                                                    } else {
                                                        Toast.makeText(context, "Blocked unsafe URL scheme.", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                        ) {
                                            Column {
                                                preview?.imageUrl?.takeIf { it.isNotBlank() }?.let { imgUrl ->
                                                    AsyncImage(
                                                        model = imgUrl,
                                                        contentDescription = preview?.title.orEmpty(),
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(140.dp),
                                                    )
                                                }
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Link,
                                                        contentDescription = null,
                                                        tint = palette.accent,
                                                        modifier = Modifier.size(26.dp),
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = preview?.title?.takeIf { it.isNotBlank() }
                                                                ?: link.domain.ifBlank { link.title.ifBlank { "Web link" } },
                                                            color = palette.headerText,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        preview?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                                                            Text(
                                                                text = desc,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = palette.incomingMeta,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                        Text(
                                                            text = link.url,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = palette.accent,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = "${link.senderName} · ${PbHelpers.formatDateLabel(link.createdAt)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = palette.incomingMeta,
                                                        )
                                                    }
                                                    IconButton(onClick = {
                                                        onDismiss()
                                                        onJumpToMessage(link.messageId)
                                                    }) {
                                                        Icon(Icons.Outlined.Forum, contentDescription = "Jump to message", tint = palette.incomingMeta)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                MediaTab.STICKERS -> {
                                    items(bucketItems.chunked(3), key = { row -> row.joinToString(",") { it.id } }) { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            rowItems.forEach { st ->
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = palette.incomingBubble,
                                                    border = BorderStroke(1.dp, palette.divider),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .aspectRatio(1f)
                                                        .clickable {
                                                            onDismiss()
                                                            onJumpToMessage(st.messageId)
                                                        },
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(8.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center,
                                                    ) {
                                                        AsyncImage(
                                                            model = st.url,
                                                            contentDescription = st.fileName,
                                                            contentScale = ContentScale.Fit,
                                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                                        )
                                                        Text(
                                                            text = st.fileName,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = palette.incomingMeta,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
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
        }
    }
}
