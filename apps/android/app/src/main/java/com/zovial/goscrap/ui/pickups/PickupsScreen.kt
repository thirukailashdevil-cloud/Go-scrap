package com.zovial.goscrap.ui.pickups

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
import com.zovial.goscrap.core.util.PbHelpers
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.remote.dto.PickupDto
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
    uiState: PickupUiState,
    preselectedMaterial: String?,
    onConsumePreselectedMaterial: () -> Unit,
    onSubmit: (
        materialWeights: Map<String, Double>,
        selectedAddressId: String?,
        addressSnapshot: String,
        citySnapshot: String,
        pincodeSnapshot: String,
        slotId: String?,
        timeWindowLabel: String,
        preferredDate: String,
        notes: String,
        photoUris: List<Uri>,
    ) -> Unit,
    onRefresh: () -> Unit,
    onCancelPickup: (String) -> Unit,
    onSubmitReview: (pickupId: String, rating: Int, comment: String) -> Unit,
    onOpenPickupChat: (String) -> Unit,
    onClearMessages: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Request, 1 = History
    var selectedWeights by remember { mutableStateOf(mapOf<String, String>()) }
    var selectedAddressId by remember(uiState.addresses) {
        mutableStateOf(uiState.addresses.firstOrNull { it.isDefault }?.id ?: uiState.addresses.firstOrNull()?.id)
    }
    var customAddress by remember { mutableStateOf("") }
    var customCity by remember { mutableStateOf("Chennai") }
    var customPincode by remember { mutableStateOf("600021") }
    var preferredDate by remember { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
    var selectedSlotId by remember(uiState.slots) { mutableStateOf(uiState.slots.firstOrNull()?.id) }
    var notes by remember { mutableStateOf("") }
    var photoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showDatePicker by remember { mutableStateOf(false) }

    var reviewTarget by remember { mutableStateOf<PickupDto?>(null) }
    var reviewRating by remember { mutableIntStateOf(5) }
    var reviewComment by remember { mutableStateOf("") }

    LaunchedEffect(preselectedMaterial, uiState.materials) {
        if (!preselectedMaterial.isNullOrBlank() && uiState.materials.isNotEmpty()) {
            val matched = uiState.materials.firstOrNull {
                it.name.equals(preselectedMaterial, ignoreCase = true) ||
                    it.code.equals(preselectedMaterial, ignoreCase = true)
            }
            if (matched != null && !selectedWeights.containsKey(matched.id)) {
                selectedWeights = selectedWeights + (matched.id to matched.minWeightKg.toString())
            }
            selectedTab = 0
            onConsumePreselectedMaterial()
        }
    }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5),
    ) { uris ->
        if (uris.isNotEmpty()) photoUris = uris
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

    reviewTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text("Rate Pickup ${target.pickupCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { star ->
                            FilterChip(
                                selected = reviewRating == star,
                                onClick = { reviewRating = star },
                                label = { Text("$star★") },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = reviewComment,
                        onValueChange = { reviewComment = it },
                        label = { Text("Feedback (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSubmitReview(target.id, reviewRating, reviewComment)
                        reviewTarget = null
                        reviewComment = ""
                    },
                ) { Text("Submit", color = GoScrapColors.EcoGreen) }
            },
            dismissButton = {
                TextButton(onClick = { reviewTarget = null }) { Text("Cancel") }
            },
        )
    }

    val estimatedTotalKg = remember(selectedWeights) {
        selectedWeights.values.sumOf { it.toDoubleOrNull() ?: 0.0 }
    }
    val estimatedTotalInr = remember(selectedWeights, uiState.materials) {
        selectedWeights.entries.sumOf { (matId, raw) ->
            val kg = raw.toDoubleOrNull() ?: 0.0
            val rate = uiState.materials.firstOrNull { it.id == matId }?.baseRatePerUnit ?: 0.0
            kg * rate
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            SectionHeader(
                code = "02 / DOORSTEP DISPATCH",
                title = "Scrap Pickups",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
            Spacer(Modifier.height(10.dp))
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = GoScrapColors.EcoGreen,
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Book Pickup") })
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("My Pickups (${uiState.pickups.size})") },
                )
            }
        }

        if (uiState.isRefreshing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen)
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
                    Text("1. SELECT MATERIALS & EST. WEIGHT (KG)", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.materials.forEach { mat ->
                            val selected = selectedWeights.containsKey(mat.id)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedWeights = if (selected) {
                                        selectedWeights - mat.id
                                    } else {
                                        selectedWeights + (mat.id to mat.minWeightKg.toString())
                                    }
                                    onClearMessages()
                                },
                                label = { Text("${mat.name} (₹${mat.baseRatePerUnit.toInt()}/${mat.unit})") },
                            )
                        }
                    }
                }

                if (selectedWeights.isNotEmpty()) {
                    items(selectedWeights.keys.toList(), key = { it }) { matId ->
                        val mat = uiState.materials.firstOrNull { it.id == matId }
                        if (mat != null) {
                            OutlinedTextField(
                                value = selectedWeights[matId].orEmpty(),
                                onValueChange = { v ->
                                    selectedWeights = selectedWeights + (matId to v)
                                },
                                label = { Text("${mat.name} est. ${mat.unit} (₹${mat.baseRatePerUnit.toInt()}/${mat.unit})") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = GoScrapColors.EcoGreenMutedBg),
                            border = BorderStroke(1.dp, GoScrapColors.EcoGreen.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Est. ${String.format("%.1f", estimatedTotalKg)} kg", fontWeight = FontWeight.SemiBold)
                                Text("Est. Value: ₹${String.format("%.0f", estimatedTotalInr)}", color = GoScrapColors.EcoGreen, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                item {
                    Text("2. PICKUP ADDRESS", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(8.dp))
                    if (uiState.addresses.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.addresses.forEach { addr ->
                                val isSel = selectedAddressId == addr.id
                                Card(
                                    onClick = { selectedAddressId = addr.id },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSel) GoScrapColors.PanelSelected else MaterialTheme.colorScheme.surface,
                                    ),
                                    border = BorderStroke(1.dp, if (isSel) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.outline),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("${addr.label} • ${addr.city} ${addr.pincode}", fontWeight = FontWeight.SemiBold)
                                        Text(addr.addressLine1, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            TextButton(onClick = { selectedAddressId = null }) {
                                Text("Or enter a custom one-time address", color = GoScrapColors.EcoGreen)
                            }
                        }
                    }

                    if (selectedAddressId == null) {
                        OutlinedTextField(
                            value = customAddress,
                            onValueChange = { customAddress = it; onClearMessages() },
                            label = { Text("Street / Door No. / Landmark") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customCity,
                                onValueChange = { customCity = it },
                                label = { Text("City") },
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = customPincode,
                                onValueChange = { customPincode = it },
                                label = { Text("Pincode") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                item {
                    Text("3. PREFERRED DATE & SLOT", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Date: $preferredDate")
                    }
                    Spacer(Modifier.height(8.dp))
                    uiState.slots.forEach { slot ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = selectedSlotId == slot.id,
                                onClick = { selectedSlotId = slot.id },
                            )
                            Text(slot.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                item {
                    Text("4. NOTES & SCRAP PHOTOS (MULTI-PHOTO)", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Access instructions or bulk notes") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            multiPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (photoUris.isEmpty()) "Attach up to 5 scrap photos" else "${photoUris.size} photo(s) selected")
                    }
                    if (photoUris.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(photoUris) { uri ->
                                AsyncImage(
                                    model = uri,
                                    contentDescription = "Selected photo",
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                    }
                }

                if (uiState.error != null) {
                    item { Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium) }
                }
                if (uiState.successMessage != null) {
                    item { Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium) }
                }

                item {
                    val slotLabel = uiState.slots.firstOrNull { it.id == selectedSlotId }?.label ?: "Morning: 9am–12pm"
                    Button(
                        onClick = {
                            val parsedWeights = selectedWeights.mapValues { it.value.toDoubleOrNull() ?: 0.0 }
                            onSubmit(
                                parsedWeights,
                                selectedAddressId,
                                customAddress,
                                customCity,
                                customPincode,
                                selectedSlotId,
                                slotLabel,
                                preferredDate,
                                notes,
                                photoUris,
                            )
                        },
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoScrapColors.EcoGreen,
                            contentColor = GoScrapColors.PureWhite,
                        ),
                    ) {
                        if (uiState.isSubmitting) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = GoScrapColors.PureWhite)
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
                if (uiState.pickups.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Outlined.LocalShipping,
                            title = "No pickup requests yet",
                            subtitle = "Your scheduled pickups and status timeline will appear here.",
                            actionLabel = "Book a Pickup",
                            onAction = { selectedTab = 0 },
                        )
                    }
                } else {
                    items(uiState.pickups, key = { it.id }) { pickup ->
                        CustomerPickupCard(
                            pickup = pickup,
                            onCancel = { onCancelPickup(pickup.id) },
                            onReview = { reviewTarget = pickup },
                            onOpenChat = { onOpenPickupChat(pickup.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerPickupCard(
    pickup: PickupDto,
    onCancel: () -> Unit,
    onReview: () -> Unit,
    onOpenChat: () -> Unit,
) {
    val statusColor = when (pickup.status) {
        "COMPLETED" -> GoScrapColors.EcoGreen
        "CANCELLED" -> GoScrapColors.ErrorCoral
        "ASSIGNED", "ACCEPTED", "IN_PROGRESS", "VERIFIED" -> GoScrapColors.InfoBlue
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
                Text(pickup.pickupCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                StatusPill(label = pickup.status, color = statusColor)
            }

            Text(
                pickup.items.joinToString(", ") { "${it.material?.name ?: "Item"} (${it.verifiedWeightKg ?: it.estimatedWeightKg} kg)" },
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                "${pickup.addressSnapshot}, ${pickup.citySnapshot} - ${pickup.pincodeSnapshot}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${pickup.scheduledDate.take(10)} • ${pickup.timeWindowLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = GoScrapColors.EcoGreen,
            )

            val valueText = pickup.finalAssessedValueInr?.let { "Verified Value: ₹${it.toInt()}" }
                ?: "Estimated Value: ₹${pickup.estimatedValueInr.toInt()}"
            Text(valueText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)

            pickup.assignedAgent?.let { agent ->
                Text("Agent: ${agent.fullName} (${agent.phone ?: "GoScrap Team"})", style = MaterialTheme.typography.bodyMedium)
            }

            if (pickup.images.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pickup.images, key = { it.id }) { img ->
                        AsyncImage(
                            model = img.url,
                            contentDescription = img.category,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }

            if (pickup.statusHistory.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Text("STATUS TIMELINE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                pickup.statusHistory.forEach { step ->
                    Text(
                        "• ${step.toStatus}${step.note?.let { " — $it" } ?: ""} (${PbHelpers.formatDateLabel(step.createdAt)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pickup.assignedAgentId != null) {
                    OutlinedButton(onClick = onOpenChat) {
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Chat Agent")
                    }
                }
                if (pickup.status in listOf("PENDING", "ASSIGNED", "ACCEPTED")) {
                    TextButton(onClick = onCancel) {
                        Text("Cancel", color = GoScrapColors.ErrorCoral)
                    }
                }
                if (pickup.status == "COMPLETED" && pickup.review == null) {
                    Button(
                        onClick = onReview,
                        colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                    ) {
                        Text("Rate Pickup")
                    }
                }
            }

            pickup.review?.let { rev ->
                Text("Your Rating: ${"★".repeat(rev.rating)} ${rev.comment.orEmpty()}", style = MaterialTheme.typography.bodyMedium, color = GoScrapColors.EcoGreen)
            }
        }
    }
}
