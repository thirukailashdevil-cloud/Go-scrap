package com.zovial.goscrap.ui.pickups

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.local.db.PickupEntity
import com.zovial.goscrap.data.model.MaterialsCatalog
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PickupsScreen(
    session: UserSession,
    pickups: List<PickupEntity>,
    uiState: PickupUiState,
    preselectedMaterial: String?,
    onConsumePreselectedMaterial: () -> Unit,
    onSubmit: (
        materials: List<String>,
        address: String,
        city: String,
        phone: String,
        preferredDate: String,
        timeWindow: String,
        notes: String,
        photoUri: Uri?,
    ) -> Unit,
    onRefresh: () -> Unit,
    onCancelPickup: (String) -> Unit,
    onClearMessages: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Request, 1 = History

    var selectedMaterials by remember { mutableStateOf(setOf<String>()) }
    var address by remember(session.address) { mutableStateOf(session.address) }
    var city by remember(session.city) { mutableStateOf(session.city.ifBlank { "Chennai" }) }
    var phone by remember(session.phone) { mutableStateOf(session.phone) }
    var preferredDate by remember { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
    var timeWindow by remember { mutableStateOf(MaterialsCatalog.timeWindows.first()) }
    var notes by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(preselectedMaterial) {
        if (!preselectedMaterial.isNullOrBlank()) {
            selectedMaterials = selectedMaterials + preselectedMaterial
            selectedTab = 0
            onConsumePreselectedMaterial()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        photoUri = uri
    }

    if (showDatePicker) {
        val todayMillis = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.parse(preferredDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            preferredDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showDatePicker = false
                    },
                ) { Text("OK", color = GoScrapColors.EcoGreen) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            SectionHeader(
                code = "02 / DOORSTEP PICKUPS",
                title = "Collection Portal",
                actionLabel = if (selectedTab == 1) "Refresh" else null,
                onAction = if (selectedTab == 1) onRefresh else null,
            )
            Spacer(Modifier.height(12.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0; onClearMessages() },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) {
                    Text("Request Pickup")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1; onRefresh() },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) {
                    Text("History (${pickups.size})")
                }
            }
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    Text("SELECT MATERIALS", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MaterialsCatalog.items.forEach { mat ->
                            val picked = selectedMaterials.contains(mat.name)
                            FilterChip(
                                selected = picked,
                                onClick = {
                                    selectedMaterials = if (picked) selectedMaterials - mat.name else selectedMaterials + mat.name
                                    onClearMessages()
                                },
                                label = { Text(mat.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = GoScrapColors.EcoGreenMutedBg,
                                    selectedLabelColor = GoScrapColors.EcoGreen,
                                ),
                            )
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it; onClearMessages() },
                        label = { Text("Doorstep pickup address") },
                        leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = city,
                            onValueChange = { city = it; onClearMessages() },
                            label = { Text("City") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it; onClearMessages() },
                            label = { Text("Phone") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                item {
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = GoScrapColors.EcoGreen)
                        Spacer(Modifier.width(10.dp))
                        Text("Preferred Date: $preferredDate")
                    }
                }

                item {
                    Text("TIME WINDOW", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MaterialsCatalog.timeWindows.forEach { win ->
                            val selected = timeWindow == win
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) GoScrapColors.EcoGreenMutedBg else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.outline,
                                ),
                                onClick = { timeWindow = win },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(win, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Additional details (optional)") },
                        placeholder = { Text("Landmark, access details, estimated items...") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }

                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.AddAPhoto, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (photoUri == null) "Add Scrap Photo" else "Change Photo")
                        }
                        if (photoUri != null) {
                            AsyncImage(
                                model = photoUri,
                                contentDescription = "Selected scrap photo",
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            IconButton(onClick = { photoUri = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove photo")
                            }
                        }
                    }
                }

                if (uiState.error != null) {
                    item {
                        Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (uiState.successMessage != null) {
                    item {
                        Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                item {
                    Button(
                        onClick = {
                            onSubmit(
                                selectedMaterials.toList(),
                                address,
                                city,
                                phone,
                                preferredDate,
                                timeWindow,
                                notes,
                                photoUri,
                            )
                        },
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoScrapColors.EcoGreen,
                            contentColor = GoScrapColors.Carbon,
                        ),
                    ) {
                        if (uiState.isSubmitting) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = GoScrapColors.Carbon)
                        } else {
                            Text("SUBMIT PICKUP REQUEST", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.isRefreshing) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = GoScrapColors.EcoGreen,
                        )
                    }
                }
                if (uiState.error != null) {
                    item {
                        Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (pickups.isEmpty() && !uiState.isRefreshing) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.LocalShipping,
                            title = "No pickup history",
                            subtitle = "Your submitted doorstep scrap pickup requests will appear here with real status tracking.",
                            actionLabel = "Request Pickup",
                            onAction = { selectedTab = 0 },
                        )
                    }
                } else {
                    items(pickups, key = { it.id }) { item ->
                        PickupHistoryCard(
                            pickup = item,
                            onCancel = { onCancelPickup(item.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickupHistoryCard(
    pickup: PickupEntity,
    onCancel: () -> Unit,
) {
    val statusColor = when (pickup.status) {
        "completed" -> GoScrapColors.EcoGreen
        "scheduled", "in_progress" -> GoScrapColors.InfoBlue
        "cancelled" -> GoScrapColors.ErrorCoral
        else -> GoScrapColors.WarningAmber
    }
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
                Text(pickup.materialsCsv, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    label = if (pickup.syncPending) "QUEUED" else pickup.status.replace("_", " "),
                    color = statusColor,
                )
            }
            Text("${pickup.preferredDate} \u2022 ${pickup.timeWindow}", style = MaterialTheme.typography.bodyMedium, color = GoScrapColors.EcoGreen)
            Text("${pickup.address}, ${pickup.city}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (pickup.notes.isNotBlank()) {
                Text(pickup.notes, style = MaterialTheme.typography.bodyMedium)
            }
            if (pickup.photoUrl.isNotBlank()) {
                AsyncImage(
                    model = pickup.photoUrl,
                    contentDescription = "Pickup attachment",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            if (pickup.status == "pending") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) {
                        Text("Cancel Request", color = GoScrapColors.ErrorCoral)
                    }
                }
            }
        }
    }
}
