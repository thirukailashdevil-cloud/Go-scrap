package com.zovial.goscrap.ui.agent

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.remote.dto.PickupDto
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill

@Composable
fun AgentJobsScreen(
    session: UserSession = UserSession(),
    uiState: AgentUiState,
    onRefresh: () -> Unit,
    onAccept: (String) -> Unit,
    onStart: (String) -> Unit,
    onVerify: (pickupId: String, weights: Map<String, Double>, notes: String) -> Unit,
    onUploadWastePhoto: (pickupId: String, uri: Uri) -> Unit,
    onComplete: (String) -> Unit,
    onOpenChat: (String) -> Unit,
) {
    var filter by remember { mutableStateOf("ALL") }
    var verifyTarget by remember { mutableStateOf<PickupDto?>(null) }
    var photoTargetId by remember { mutableStateOf<String?>(null) }

    val wastePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val id = photoTargetId
        if (uri != null && id != null) {
            onUploadWastePhoto(id, uri)
        }
        photoTargetId = null
    }

    verifyTarget?.let { target ->
        val weights = remember(target.id) {
            mutableStateMapOf<String, String>().apply {
                target.items.forEach { item ->
                    put(item.id, (item.verifiedWeightKg ?: item.estimatedWeightKg).toString())
                }
            }
        }
        var agentNotes by remember(target.id) { mutableStateOf(target.agentNotes.orEmpty()) }

        AlertDialog(
            onDismissRequest = { verifyTarget = null },
            title = { Text("Verify ${target.pickupCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    target.items.forEach { item ->
                        OutlinedTextField(
                            value = weights[item.id].orEmpty(),
                            onValueChange = { weights[item.id] = it },
                            label = { Text("${item.material?.name ?: "Material"} verified kg (est ${item.estimatedWeightKg})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        value = agentNotes,
                        onValueChange = { agentNotes = it },
                        label = { Text("Agent inspection notes") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val parsed = weights.mapValues { it.value.toDoubleOrNull() ?: 0.0 }
                        onVerify(target.id, parsed, agentNotes)
                        verifyTarget = null
                    },
                ) { Text("Save Verification", color = GoScrapColors.EcoGreen) }
            },
            dismissButton = {
                TextButton(onClick = { verifyTarget = null }) { Text("Cancel") }
            },
        )
    }

    val assignedCount = remember(uiState.pickups) { uiState.pickups.size }
    val pendingCount = remember(uiState.pickups) { uiState.pickups.count { it.status == "ASSIGNED" } }
    val acceptedCount = remember(uiState.pickups) { uiState.pickups.count { it.status == "ACCEPTED" } }
    val inProgressCount = remember(uiState.pickups) { uiState.pickups.count { it.status in listOf("IN_PROGRESS", "VERIFIED") } }
    val completedCount = remember(uiState.pickups) { uiState.pickups.count { it.status == "COMPLETED" } }
    val cancelledCount = remember(uiState.pickups) { uiState.pickups.count { it.status == "CANCELLED" } }

    val filtered = remember(uiState.pickups, filter) {
        when (filter) {
            "PENDING" -> uiState.pickups.filter { it.status == "ASSIGNED" }
            "ACCEPTED" -> uiState.pickups.filter { it.status == "ACCEPTED" }
            "IN_PROGRESS" -> uiState.pickups.filter { it.status in listOf("IN_PROGRESS", "VERIFIED") }
            "COMPLETED" -> uiState.pickups.filter { it.status == "COMPLETED" }
            "CANCELLED" -> uiState.pickups.filter { it.status == "CANCELLED" }
            else -> uiState.pickups
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                code = "AGENT CONSOLE / DISPATCH",
                title = "Assigned Pickups",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )

            // Agent Profile Header
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (session.avatar.isNotBlank()) {
                        AsyncImage(
                            model = session.avatar,
                            contentDescription = "Agent Avatar",
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = CircleShape,
                            color = GoScrapColors.EcoGreen.copy(alpha = 0.16f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = session.name.trim().take(1).uppercase().ifBlank { "A" },
                                    fontWeight = FontWeight.Bold,
                                    color = GoScrapColors.EcoGreen,
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.name.ifBlank { "Pickup Agent" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = listOfNotNull(
                                session.goScrapId.takeIf { it.isNotBlank() }?.let { "ID: $it" },
                                session.email.takeIf { it.isNotBlank() },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(label = "ACTIVE", color = GoScrapColors.EcoGreen)
                }
            }

            // Live Count Cards
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AgentStatTile("Assigned", assignedCount, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                AgentStatTile("Pending", pendingCount, GoScrapColors.WarningAmber, Modifier.weight(1f))
                AgentStatTile("Accepted", acceptedCount, GoScrapColors.InfoBlue, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AgentStatTile("In Progress", inProgressCount, GoScrapColors.InfoBlue, Modifier.weight(1f))
                AgentStatTile("Completed", completedCount, GoScrapColors.EcoGreen, Modifier.weight(1f))
                AgentStatTile("Cancelled", cancelledCount, GoScrapColors.ErrorCoral, Modifier.weight(1f))
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    listOf(
                        "ALL" to "All ($assignedCount)",
                        "PENDING" to "Pending ($pendingCount)",
                        "ACCEPTED" to "Accepted ($acceptedCount)",
                        "IN_PROGRESS" to "Active ($inProgressCount)",
                        "COMPLETED" to "Completed ($completedCount)",
                        "CANCELLED" to "Cancelled ($cancelledCount)",
                    ),
                ) { (key, label) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(label) },
                    )
                }
            }
            if (uiState.error != null) {
                Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
            }
            if (uiState.successMessage != null) {
                Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (uiState.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.LocalShipping,
                        title = "No assigned pickups",
                        subtitle = "Pickups assigned by GoScrap Admin will appear here.",
                    )
                }
            } else {
                items(filtered, key = { it.id }) { pickup ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(pickup.pickupCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                StatusPill(
                                    label = pickup.status,
                                    color = if (pickup.status == "COMPLETED") GoScrapColors.EcoGreen else GoScrapColors.InfoBlue,
                                )
                            }

                            pickup.customer?.let { cust ->
                                Text("Customer: ${cust.fullName} (${cust.phone ?: "No phone"})", style = MaterialTheme.typography.bodyMedium)
                            }
                            Text("${pickup.addressSnapshot}, ${pickup.citySnapshot} - ${pickup.pincodeSnapshot}", style = MaterialTheme.typography.bodyLarge)
                            Text("${pickup.scheduledDate.take(10)} • ${pickup.timeWindowLabel}", style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)

                            pickup.items.forEach { item ->
                                Text(
                                    "• ${item.material?.name ?: "Material"}: est ${item.estimatedWeightKg} kg" +
                                        (item.verifiedWeightKg?.let { " → verified $it kg" } ?: ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }

                            if (pickup.images.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(pickup.images, key = { it.id }) { img ->
                                        AsyncImage(
                                            model = img.url,
                                            contentDescription = img.category,
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(onClick = { onOpenChat(pickup.id) }) {
                                    Text("Chat")
                                }
                                OutlinedButton(
                                    onClick = {
                                        photoTargetId = pickup.id
                                        wastePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    enabled = !uiState.isActing,
                                ) {
                                    Text("Photo")
                                }
                                when (pickup.status) {
                                    "ASSIGNED" -> Button(
                                        onClick = { onAccept(pickup.id) },
                                        enabled = !uiState.isActing,
                                        colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                    ) { Text("Accept") }
                                    "ACCEPTED" -> Button(
                                        onClick = { onStart(pickup.id) },
                                        enabled = !uiState.isActing,
                                        colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                    ) { Text("Start") }
                                    "IN_PROGRESS" -> {
                                        Button(
                                            onClick = { verifyTarget = pickup },
                                            enabled = !uiState.isActing,
                                            colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                        ) { Text("Verify") }
                                    }
                                    "VERIFIED" -> Button(
                                        onClick = { onComplete(pickup.id) },
                                        enabled = !uiState.isActing,
                                        colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                    ) { Text("Complete") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentStatTile(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
