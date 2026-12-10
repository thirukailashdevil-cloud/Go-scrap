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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.remote.dto.PickupDto
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill

@Composable
fun AgentJobsScreen(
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

    val filtered = remember(uiState.pickups, filter) {
        when (filter) {
            "ACTIVE" -> uiState.pickups.filter { it.status in listOf("ASSIGNED", "ACCEPTED", "IN_PROGRESS", "VERIFIED") }
            "COMPLETED" -> uiState.pickups.filter { it.status == "COMPLETED" }
            else -> uiState.pickups
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeader(
                code = "AGENT CONSOLE / DISPATCH",
                title = "Assigned Pickups",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All", "ACTIVE" to "Active", "COMPLETED" to "Completed").forEach { (key, label) ->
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
