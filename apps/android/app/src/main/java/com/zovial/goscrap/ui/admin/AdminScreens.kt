package com.zovial.goscrap.ui.admin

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.remote.dto.ComplaintDto
import com.zovial.goscrap.data.remote.dto.MaterialDto
import com.zovial.goscrap.data.remote.dto.PickupDto
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader
import com.zovial.goscrap.ui.components.StatusPill

@Composable
fun AdminDashboardScreen(
    uiState: AdminUiState,
    onRefresh: () -> Unit,
    onGoPickups: () -> Unit,
    onGoManage: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                code = "ADMIN CONSOLE / OVERVIEW",
                title = "Operations Dashboard",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
        }

        if (uiState.isLoading) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = GoScrapColors.EcoGreen) }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Pending Pickups", uiState.dashboard.pendingPickups.toString(), Modifier.weight(1f), GoScrapColors.WarningAmber)
                KpiCard("Active Pickups", uiState.dashboard.activePickups.toString(), Modifier.weight(1f), GoScrapColors.InfoBlue)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Completed", uiState.dashboard.completedPickups.toString(), Modifier.weight(1f), GoScrapColors.EcoGreen)
                KpiCard("Verified kg", String.format("%.1f", uiState.dashboard.totalVerifiedWeightKg), Modifier.weight(1f), GoScrapColors.EcoGreen)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Customers", uiState.dashboard.totalCustomers.toString(), Modifier.weight(1f))
                KpiCard("Active Agents", uiState.dashboard.totalAgents.toString(), Modifier.weight(1f))
                KpiCard("Open Tickets", uiState.dashboard.openComplaints.toString(), Modifier.weight(1f), GoScrapColors.ErrorCoral)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onGoPickups,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                ) {
                    Text("Assign Pickups", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onGoManage, modifier = Modifier.weight(1f)) {
                    Text("Manage Ops")
                }
            }
        }
    }
}

@Composable
fun AdminPickupsScreen(
    uiState: AdminUiState,
    onRefresh: () -> Unit,
    onAssignAgent: (pickupId: String, agentId: String) -> Unit,
) {
    var assignTarget by remember { mutableStateOf<PickupDto?>(null) }

    assignTarget?.let { pickup ->
        AlertDialog(
            onDismissRequest = { assignTarget = null },
            title = { Text("Assign Agent to ${pickup.pickupCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.agents.isEmpty()) {
                        Text("No active pickup agents found. Create one in Manage > Agents.")
                    } else {
                        uiState.agents.forEach { agent ->
                            OutlinedButton(
                                onClick = {
                                    onAssignAgent(pickup.id, agent.id)
                                    assignTarget = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("${agent.fullName} (${agent.phone ?: agent.email})")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { assignTarget = null }) { Text("Close") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SectionHeader(
                code = "ADMIN / DISPATCH QUEUE",
                title = "All Pickups (${uiState.pickups.size})",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
            if (uiState.error != null) {
                Text(uiState.error, color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodyMedium)
            }
            if (uiState.successMessage != null) {
                Text(uiState.successMessage, color = GoScrapColors.EcoGreen, style = MaterialTheme.typography.bodyMedium)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.pickups.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Outlined.Assignment,
                        title = "No pickups yet",
                        subtitle = "Customer pickup requests will appear here for dispatch.",
                    )
                }
            } else {
                items(uiState.pickups, key = { it.id }) { pickup ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(pickup.pickupCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                StatusPill(label = pickup.status, color = GoScrapColors.EcoGreen)
                            }
                            Text("Customer: ${pickup.customer?.fullName ?: pickup.customerId}")
                            Text("${pickup.addressSnapshot}, ${pickup.citySnapshot} - ${pickup.pincodeSnapshot}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Agent: ${pickup.assignedAgent?.fullName ?: "Unassigned"}", color = GoScrapColors.InfoBlue)
                            if (pickup.status !in listOf("COMPLETED", "CANCELLED")) {
                                Button(
                                    onClick = { assignTarget = pickup },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                ) {
                                    Text(if (pickup.assignedAgentId == null) "Assign Agent" else "Reassign Agent")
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
fun AdminManageScreen(
    uiState: AdminUiState,
    onRefresh: () -> Unit,
    onCreateAgent: (name: String, email: String, phone: String, password: String) -> Unit,
    onToggleUserStatus: (userId: String, isActive: Boolean) -> Unit,
    onUpdateMaterialRate: (MaterialDto, Double) -> Unit,
    onResolveComplaint: (id: String, resolution: String) -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) } // 0=Agents, 1=Rates, 2=Complaints, 3=Audit
    var agentName by remember { mutableStateOf("") }
    var agentEmail by remember { mutableStateOf("") }
    var agentPhone by remember { mutableStateOf("") }
    var agentPass by remember { mutableStateOf("GoScrap@2026") }

    var editingMaterial by remember { mutableStateOf<MaterialDto?>(null) }
    var rateInput by remember { mutableStateOf("") }

    var resolvingComplaint by remember { mutableStateOf<ComplaintDto?>(null) }
    var resolutionInput by remember { mutableStateOf("") }

    editingMaterial?.let { mat ->
        AlertDialog(
            onDismissRequest = { editingMaterial = null },
            title = { Text("Update ${mat.name} Rate") },
            text = {
                OutlinedTextField(
                    value = rateInput,
                    onValueChange = { rateInput = it },
                    label = { Text("Rate (₹/${mat.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        rateInput.toDoubleOrNull()?.let { onUpdateMaterialRate(mat, it) }
                        editingMaterial = null
                    },
                ) { Text("Save", color = GoScrapColors.EcoGreen) }
            },
            dismissButton = { TextButton(onClick = { editingMaterial = null }) { Text("Cancel") } },
        )
    }

    resolvingComplaint?.let { ticket ->
        AlertDialog(
            onDismissRequest = { resolvingComplaint = null },
            title = { Text("Resolve ${ticket.ticketCode}") },
            text = {
                OutlinedTextField(
                    value = resolutionInput,
                    onValueChange = { resolutionInput = it },
                    label = { Text("Resolution note") },
                    minLines = 3,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (resolutionInput.isNotBlank()) {
                            onResolveComplaint(ticket.id, resolutionInput)
                            resolvingComplaint = null
                            resolutionInput = ""
                        }
                    },
                ) { Text("Resolve", color = GoScrapColors.EcoGreen) }
            },
            dismissButton = { TextButton(onClick = { resolvingComplaint = null }) { Text("Cancel") } },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(
                code = "ADMIN / CONFIGURATION",
                title = "Manage GoScrap",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
            TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.surface, contentColor = GoScrapColors.EcoGreen) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Users") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Rates") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Tickets") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Audit") })
            }
            if (uiState.error != null) Text(uiState.error, color = GoScrapColors.ErrorCoral)
            if (uiState.successMessage != null) Text(uiState.successMessage, color = GoScrapColors.EcoGreen)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (tab) {
                0 -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("CREATE PICKUP AGENT", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                                OutlinedTextField(value = agentName, onValueChange = { agentName = it }, label = { Text("Agent Name") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = agentEmail, onValueChange = { agentEmail = it }, label = { Text("Agent Email") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = agentPhone, onValueChange = { agentPhone = it }, label = { Text("Phone") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = agentPass, onValueChange = { agentPass = it }, label = { Text("Initial Password") }, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        onCreateAgent(agentName, agentEmail, agentPhone, agentPass)
                                        agentName = ""
                                        agentEmail = ""
                                        agentPhone = ""
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                ) { Text("CREATE AGENT") }
                            }
                        }
                    }
                    items(uiState.users, key = { it.id }) { u ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${u.fullName} (${u.role})", fontWeight = FontWeight.SemiBold)
                                    Text(u.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = u.isActive, onCheckedChange = { onToggleUserStatus(u.id, it) })
                            }
                        }
                    }
                }
                1 -> {
                    items(uiState.materials, key = { it.id }) { mat ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${mat.name} (${mat.code})", fontWeight = FontWeight.SemiBold)
                                    Text("₹${mat.baseRatePerUnit} / ${mat.unit}", color = GoScrapColors.EcoGreen)
                                }
                                OutlinedButton(onClick = {
                                    editingMaterial = mat
                                    rateInput = mat.baseRatePerUnit.toString()
                                }) { Text("Edit Rate") }
                            }
                        }
                    }
                }
                2 -> {
                    items(uiState.complaints, key = { it.id }) { ticket ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${ticket.ticketCode}: ${ticket.subject}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                    StatusPill(ticket.status, GoScrapColors.EcoGreen)
                                }
                                Text(ticket.description, style = MaterialTheme.typography.bodyMedium)
                                if (ticket.status != "RESOLVED" && ticket.status != "CLOSED") {
                                    Button(
                                        onClick = { resolvingComplaint = ticket },
                                        colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                    ) { Text("Resolve") }
                                } else if (!ticket.adminResolution.isNullOrBlank()) {
                                    Text("Resolution: ${ticket.adminResolution}", color = GoScrapColors.EcoGreen)
                                }
                            }
                        }
                    }
                }
                3 -> {
                    items(uiState.auditLogs, key = { it.id }) { log ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("${log.action} • ${log.entityType}", fontWeight = FontWeight.SemiBold)
                                Text("By ${log.actor?.fullName ?: "System"} • ${log.createdAt.take(19)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.headlineMedium, color = accent, fontWeight = FontWeight.Bold)
        }
    }
}
