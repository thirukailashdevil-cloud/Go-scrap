package com.zovial.goscrap.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.remote.dto.AgentRegistrationRequestDto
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
                KpiCard("Total Users", uiState.dashboard.totalUsers.toString(), Modifier.weight(1f))
                KpiCard("Total Agents", uiState.dashboard.totalAgents.toString(), Modifier.weight(1f), GoScrapColors.InfoBlue)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Total Pickups", uiState.dashboard.totalPickups.toString(), Modifier.weight(1f))
                KpiCard("Pending", uiState.dashboard.pendingPickups.toString(), Modifier.weight(1f), GoScrapColors.WarningAmber)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Assigned", uiState.dashboard.assignedPickups.toString(), Modifier.weight(1f), GoScrapColors.InfoBlue)
                KpiCard("Completed", uiState.dashboard.completedPickups.toString(), Modifier.weight(1f), GoScrapColors.EcoGreen)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Pending Apps", uiState.dashboard.pendingAgentRequests.toString(), Modifier.weight(1f), GoScrapColors.WarningAmber)
                KpiCard("Rejected Apps", uiState.dashboard.rejectedAgentRequests.toString(), Modifier.weight(1f), GoScrapColors.ErrorCoral)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Verified kg", String.format("%.1f", uiState.dashboard.totalVerifiedWeightKg), Modifier.weight(1f), GoScrapColors.EcoGreen)
                KpiCard("Open Tickets", uiState.dashboard.openComplaints.toString(), Modifier.weight(1f), GoScrapColors.ErrorCoral)
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (uiState.dashboard.pendingAgentRequests > 0) GoScrapColors.WarningAmber else MaterialTheme.colorScheme.outline,
                ),
                onClick = onGoManage,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Agent Registration Requests", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${uiState.dashboard.pendingAgentRequests} pending approval(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StatusPill(
                        label = "${uiState.dashboard.pendingAgentRequests} PENDING",
                        color = if (uiState.dashboard.pendingAgentRequests > 0) GoScrapColors.WarningAmber else GoScrapColors.EcoGreen,
                    )
                }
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
                    Text("Agent Requests")
                }
            }
        }
    }
}

@Composable
fun AdminPickupsScreen(
    uiState: AdminUiState,
    onRefresh: () -> Unit,
    onAssignAgent: (pickupId: String, agentId: String, note: String?) -> Unit,
) {
    var assignTarget by remember { mutableStateOf<PickupDto?>(null) }
    var assignNote by remember { mutableStateOf("") }

    assignTarget?.let { pickup ->
        val isReassign = pickup.assignedAgentId != null
        AlertDialog(
            onDismissRequest = { assignTarget = null; assignNote = "" },
            title = { Text("${if (isReassign) "Reassign" else "Assign"} Agent • ${pickup.pickupCode}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isReassign) {
                        OutlinedTextField(
                            value = assignNote,
                            onValueChange = { assignNote = it },
                            label = { Text("Reassignment reason (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (uiState.agents.isEmpty()) {
                        Text("No active pickup agents found. Approve an agent request or create one in Manage > Agents.")
                    } else {
                        val workloadById = remember(uiState.agentsSummary) {
                            uiState.agentsSummary.associateBy { it.id }
                        }
                        uiState.agents.forEach { agent ->
                            val stats = workloadById[agent.id]
                            OutlinedButton(
                                onClick = {
                                    onAssignAgent(pickup.id, agent.id, assignNote.ifBlank { null })
                                    assignTarget = null
                                    assignNote = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "${agent.fullName} (${agent.goScrapId.ifBlank { agent.phone ?: agent.email }})",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Active: ${stats?.activeWorkload ?: 0} • Completed: ${stats?.completed ?: 0}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { assignTarget = null; assignNote = "" }) { Text("Close") }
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
    onSelectAgentRequest: (AgentRegistrationRequestDto?) -> Unit,
    onApproveAgentRequest: (requestId: String) -> Unit,
    onRejectAgentRequest: (requestId: String, reason: String) -> Unit,
    onRequestAgentCorrection: (requestId: String, notes: String) -> Unit = { _, _ -> },
    onLoadRequestDocs: (requestId: String) -> Unit = {},
    onClearRequestDocs: () -> Unit = {},
    onCreateAgent: (name: String, email: String, phone: String, password: String) -> Unit,
    onToggleUserStatus: (userId: String, isActive: Boolean) -> Unit,
    onUpdateMaterialRate: (MaterialDto, Double) -> Unit,
    onResolveComplaint: (id: String, resolution: String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    var tab by remember { mutableIntStateOf(0) } // 0=Requests, 1=Agents, 2=Users, 3=Rates, 4=Tickets, 5=Audit
    var requestFilter by remember { mutableStateOf("ALL") }
    var agentFilter by remember { mutableStateOf("ALL") }
    var userSearch by remember { mutableStateOf("") }
    var agentName by remember { mutableStateOf("") }
    var agentEmail by remember { mutableStateOf("") }
    var agentPhone by remember { mutableStateOf("") }
    var agentPass by remember { mutableStateOf("") }

    var editingMaterial by remember { mutableStateOf<MaterialDto?>(null) }
    var rateInput by remember { mutableStateOf("") }

    var resolvingComplaint by remember { mutableStateOf<ComplaintDto?>(null) }
    var resolutionInput by remember { mutableStateOf("") }

    var rejectTarget by remember { mutableStateOf<AgentRegistrationRequestDto?>(null) }
    var rejectionReasonInput by remember { mutableStateOf("") }
    var correctionTarget by remember { mutableStateOf<AgentRegistrationRequestDto?>(null) }
    var correctionNotesInput by remember { mutableStateOf("") }

    LaunchedEffect(uiState.selectedAgentRequest?.id) {
        if (uiState.selectedAgentRequest != null) {
            tab = 0
        }
    }

    correctionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { correctionTarget = null },
            title = { Text("Request Corrections: ${target.fullName}") },
            text = {
                OutlinedTextField(
                    value = correctionNotesInput,
                    onValueChange = { correctionNotesInput = it },
                    label = { Text("Correction instructions (required)") },
                    minLines = 3,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (correctionNotesInput.trim().length >= 3) {
                            onRequestAgentCorrection(target.id, correctionNotesInput)
                            correctionTarget = null
                            correctionNotesInput = ""
                        }
                    },
                ) { Text("Send Request", color = GoScrapColors.WarningAmber) }
            },
            dismissButton = { TextButton(onClick = { correctionTarget = null }) { Text("Cancel") } },
        )
    }

    rejectTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            title = { Text("Reject ${target.fullName}") },
            text = {
                OutlinedTextField(
                    value = rejectionReasonInput,
                    onValueChange = { rejectionReasonInput = it },
                    label = { Text("Rejection reason (required)") },
                    minLines = 2,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (rejectionReasonInput.trim().length >= 3) {
                            onRejectAgentRequest(target.id, rejectionReasonInput)
                            rejectTarget = null
                            rejectionReasonInput = ""
                        }
                    },
                ) { Text("Confirm Reject", color = GoScrapColors.ErrorCoral) }
            },
            dismissButton = { TextButton(onClick = { rejectTarget = null }) { Text("Cancel") } },
        )
    }

    uiState.selectedAgentRequest?.let { req ->
        AlertDialog(
            onDismissRequest = {
                onClearRequestDocs()
                onSelectAgentRequest(null)
            },
            title = { Text("Agent Application Details") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(req.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Email: ${req.email}")
                    Text("Phone: ${req.phone}")
                    req.dateOfBirth?.takeIf { it.isNotBlank() }?.let { Text("DOB: $it") }
                    Text("Email Verified: ${if (req.emailVerified) "Yes" else "No"}")
                    Text("Status: ${req.status}")
                    Text("Submitted: ${req.submittedAt.take(19)}")
                    val addrSummary = listOfNotNull(req.currentAddress ?: req.addressLine1, req.city, req.state, req.pincode)
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    if (addrSummary.isNotBlank()) Text("Current Address: $addrSummary")
                    req.aadhaarAddress?.takeIf { it.isNotBlank() }?.let { Text("Aadhaar Address: $it") }
                    req.aadhaarMasked?.takeIf { it.isNotBlank() }?.let { Text("Aadhaar: $it", fontWeight = FontWeight.SemiBold) }
                    req.vehicleInfo?.takeIf { it.isNotBlank() }?.let { Text("Vehicle: $it") }
                    req.governmentIdNumber?.takeIf { it.isNotBlank() }?.let { Text("Gov ID Ref: $it") }
                    req.applicationDetails?.takeIf { it.isNotBlank() }?.let { Text("Details: $it") }
                    req.correctionNotes?.takeIf { it.isNotBlank() }?.let { Text("Correction Notes: $it", color = GoScrapColors.WarningAmber) }
                    req.rejectionReason?.takeIf { it.isNotBlank() }?.let { Text("Rejection Reason: $it", color = GoScrapColors.ErrorCoral) }

                    val hasAnyDoc = req.hasProfilePhoto || req.hasAadhaarDoc || req.hasPanDoc || req.hasDrivingLicenseDoc
                    if (hasAnyDoc) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("PRIVATE KYC DOCUMENTS", style = MaterialTheme.typography.labelSmall, color = GoScrapColors.EcoGreen)
                        if (uiState.isLoadingDocs) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else if (uiState.selectedRequestDocs == null) {
                            OutlinedButton(
                                onClick = { onLoadRequestDocs(req.id) },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Load Secure Signed Links (5 min)") }
                        } else {
                            val docs = uiState.selectedRequestDocs
                            docs.profilePhotoUrl?.let { url ->
                                Text("Profile Photo:", style = MaterialTheme.typography.labelSmall)
                                AsyncImage(model = url, contentDescription = "Profile Photo", modifier = Modifier.size(72.dp))
                            }
                            listOf(
                                "Aadhaar Card" to docs.aadhaarDocUrl,
                                "PAN Card" to docs.panDocUrl,
                                "Driving Licence" to docs.drivingLicenseDocUrl,
                            ).forEach { (label, url) ->
                                if (!url.isNullOrBlank()) {
                                    TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) {
                                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Open $label (expires in 5m)", color = GoScrapColors.InfoBlue)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (req.status in listOf("PENDING", "SUBMITTED", "UNDER_REVIEW")) {
                    Button(
                        onClick = { onApproveAgentRequest(req.id) },
                        colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                    ) { Text("APPROVE") }
                } else {
                    TextButton(onClick = {
                        onClearRequestDocs()
                        onSelectAgentRequest(null)
                    }) { Text("Close") }
                }
            },
            dismissButton = {
                if (req.status in listOf("PENDING", "SUBMITTED", "UNDER_REVIEW")) {
                    TextButton(
                        onClick = {
                            onClearRequestDocs()
                            onSelectAgentRequest(null)
                            rejectTarget = req
                        },
                    ) { Text("REJECT", color = GoScrapColors.ErrorCoral) }
                }
            },
        )
    }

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
            ScrollableTabRow(
                selectedTabIndex = tab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = GoScrapColors.EcoGreen,
                edgePadding = 4.dp,
            ) {
                val reqLabel = if (uiState.pendingAgentRequestsCount > 0) "Requests (${uiState.pendingAgentRequestsCount})" else "Requests"
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(reqLabel) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Agents") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Users") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Rates") })
                Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Tickets") })
                Tab(selected = tab == 5, onClick = { tab = 5 }, text = { Text("Audit") })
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
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("ALL" to "All", "PENDING" to "Pending", "NEEDS_CORRECTION" to "Needs Fix", "APPROVED" to "Approved", "REJECTED" to "Rejected")) { (k, label) ->
                                FilterChip(selected = requestFilter == k, onClick = { requestFilter = k }, label = { Text(label) })
                            }
                        }
                    }
                    val filteredReqs = uiState.agentRequests.filter { req ->
                        when (requestFilter) {
                            "PENDING" -> req.status in listOf("PENDING", "SUBMITTED", "UNDER_REVIEW")
                            "ALL" -> true
                            else -> req.status == requestFilter
                        }
                    }
                    if (filteredReqs.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Outlined.Badge,
                                title = "No Agent registration requests",
                                subtitle = "Verified Pickup Agent applications awaiting Admin approval will appear here.",
                            )
                        }
                    } else {
                        items(filteredReqs, key = { it.id }) { req ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                onClick = { onSelectAgentRequest(req) },
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(req.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        val pillColor = when (req.status) {
                                            "APPROVED" -> GoScrapColors.EcoGreen
                                            "REJECTED" -> GoScrapColors.ErrorCoral
                                            else -> GoScrapColors.WarningAmber
                                        }
                                        StatusPill(req.status, pillColor)
                                    }
                                    Text("${req.email} • ${req.phone}", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "Email Verified: ${if (req.emailVerified) "Yes" else "No"} • ${req.submittedAt.take(10)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    val addressLine = listOfNotNull(req.addressLine1, req.city, req.state, req.pincode)
                                        .filter { it.isNotBlank() }
                                        .joinToString(", ")
                                    if (addressLine.isNotBlank()) {
                                        Text("Address: $addressLine", style = MaterialTheme.typography.bodySmall)
                                    }
                                    req.vehicleInfo?.takeIf { it.isNotBlank() }?.let {
                                        Text("Vehicle: $it", style = MaterialTheme.typography.bodySmall)
                                    }
                                    req.governmentIdNumber?.takeIf { it.isNotBlank() }?.let {
                                        Text("Gov ID Ref: $it", style = MaterialTheme.typography.bodySmall)
                                    }
                                    req.applicationDetails?.takeIf { it.isNotBlank() }?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (req.status == "PENDING" || req.status == "SUBMITTED" || req.status == "UNDER_REVIEW") {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                            Button(
                                                onClick = { onApproveAgentRequest(req.id) },
                                                modifier = Modifier.weight(1f),
                                                colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                            ) { Text("APPROVE", fontWeight = FontWeight.Bold) }
                                            OutlinedButton(
                                                onClick = {
                                                    correctionTarget = req
                                                    correctionNotesInput = ""
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) { Text("FIX", color = GoScrapColors.WarningAmber) }
                                            OutlinedButton(
                                                onClick = { rejectTarget = req },
                                                modifier = Modifier.weight(1f),
                                            ) { Text("REJECT", color = GoScrapColors.ErrorCoral) }
                                        }
                                    } else if (!req.correctionNotes.isNullOrBlank() && req.status == "NEEDS_CORRECTION") {
                                        Text("Corrections: ${req.correctionNotes}", color = GoScrapColors.WarningAmber, style = MaterialTheme.typography.bodySmall)
                                    } else if (!req.rejectionReason.isNullOrBlank()) {
                                        Text("Reason: ${req.rejectionReason}", color = GoScrapColors.ErrorCoral, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("ALL" to "All Agents", "ACTIVE" to "Active", "SUSPENDED" to "Suspended")) { (k, label) ->
                                FilterChip(selected = agentFilter == k, onClick = { agentFilter = k }, label = { Text(label) })
                            }
                        }
                    }
                    val filteredAgents = uiState.agentsSummary.filter {
                        when (agentFilter) {
                            "ACTIVE" -> it.isActive
                            "SUSPENDED" -> !it.isActive
                            else -> true
                        }
                    }
                    if (filteredAgents.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Outlined.TwoWheeler,
                                title = "No agents in this filter",
                                subtitle = "Approved Pickup Agents and their live workload stats appear here.",
                            )
                        }
                    } else {
                        items(filteredAgents, key = { it.id }) { agent ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(agent.fullName, fontWeight = FontWeight.Bold)
                                            Text("${agent.goScrapId} • ${agent.email}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Switch(checked = agent.isActive, onCheckedChange = { onToggleUserStatus(agent.id, it) })
                                    }
                                    Text(
                                        "Active: ${agent.activeWorkload} • Assigned: ${agent.assigned} • Completed: ${agent.completed} • Cancelled: ${agent.cancelled}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GoScrapColors.EcoGreen,
                                    )
                                }
                            }
                        }
                    }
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
                                OutlinedTextField(value = agentPass, onValueChange = { agentPass = it }, label = { Text("Initial Password (min 6 chars)") }, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        if (agentName.isNotBlank() && agentEmail.isNotBlank() && agentPass.length >= 6) {
                                            onCreateAgent(agentName, agentEmail, agentPhone, agentPass)
                                            agentName = ""
                                            agentEmail = ""
                                            agentPhone = ""
                                            agentPass = ""
                                        }
                                    },
                                    enabled = agentName.isNotBlank() && agentEmail.isNotBlank() && agentPass.length >= 6,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite),
                                ) { Text("CREATE AGENT") }
                            }
                        }
                    }
                }
                2 -> {
                    item {
                        OutlinedTextField(
                            value = userSearch,
                            onValueChange = { userSearch = it },
                            label = { Text("Search name, email, phone, or GoScrap ID") },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val filteredUsers = uiState.users.filter { u ->
                        val q = userSearch.trim().lowercase()
                        q.isBlank() ||
                            u.fullName.lowercase().contains(q) ||
                            u.email.lowercase().contains(q) ||
                            u.goScrapId.lowercase().contains(q) ||
                            (u.phone?.lowercase()?.contains(q) == true)
                    }
                    items(filteredUsers, key = { it.id }) { u ->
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
                                    Text("${u.goScrapId} • ${u.email}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = u.isActive, onCheckedChange = { onToggleUserStatus(u.id, it) })
                            }
                        }
                    }
                }
                3 -> {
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
                4 -> {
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
                5 -> {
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
