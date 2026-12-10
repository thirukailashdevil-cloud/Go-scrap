package com.zovial.goscrap.ui.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.remote.dto.AddressDto
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.StatusPill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddressesScreen(
    addresses: List<AddressDto>,
    uiState: ProfileUiState,
    onBack: () -> Unit,
    onLoad: () -> Unit,
    onCreate: (label: String, line1: String, city: String, pincode: String) -> Unit,
    onSetDefault: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var label by remember { mutableStateOf("Home") }
    var line1 by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("Chennai") }
    var pincode by remember { mutableStateOf("600021") }

    LaunchedEffect(Unit) { onLoad() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Saved Addresses") },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ADD PICKUP ADDRESS", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                        OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label (Home / Office)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = line1, onValueChange = { line1 = it }, label = { Text("Street / Door No.") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = pincode, onValueChange = { pincode = it }, label = { Text("Pincode") }, modifier = Modifier.weight(1f))
                        }
                        if (uiState.error != null) {
                            Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (uiState.successMessage != null) {
                            Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium)
                        }
                        Button(
                            onClick = {
                                onCreate(label, line1, city, pincode)
                                line1 = ""
                            },
                            enabled = !uiState.isSaving,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = GoScrapColors.EcoGreen,
                                contentColor = GoScrapColors.PureWhite,
                            ),
                        ) {
                            Text("SAVE ADDRESS", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (addresses.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.LocationOn,
                        title = "No saved addresses",
                        subtitle = "Add your home or office address for faster pickup booking.",
                    )
                }
            } else {
                items(addresses, key = { it.id }) { addr ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.dp,
                            if (addr.isDefault) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.outline,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(addr.label, style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (addr.isDefault) {
                                        StatusPill("DEFAULT", GoScrapColors.EcoGreen)
                                    } else {
                                        TextButton(onClick = { onSetDefault(addr.id) }) {
                                            Text("Set Default", color = GoScrapColors.EcoGreen)
                                        }
                                    }
                                    IconButton(onClick = { onDelete(addr.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = GoScrapColors.ErrorCoral)
                                    }
                                }
                            }
                            Text(addr.addressLine1, style = MaterialTheme.typography.bodyLarge)
                            Text("${addr.city}, ${addr.state} - ${addr.pincode}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
