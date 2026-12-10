package com.zovial.goscrap.ui.materials

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.model.MaterialsCatalog
import com.zovial.goscrap.data.model.ScrapMaterial
import com.zovial.goscrap.ui.components.EmptyStateCard
import com.zovial.goscrap.ui.components.SectionHeader

private enum class MaterialFilter(val label: String) {
    ALL("All (8)"),
    HOUSEHOLD("Household"),
    TECH_METAL("Metal & E-Waste"),
    BULK("Bulk"),
}

@Composable
fun MaterialsScreen(
    initialSelectedCode: String?,
    onScheduleWithMaterial: (ScrapMaterial) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(MaterialFilter.ALL) }
    var expandedCode by remember(initialSelectedCode) { mutableStateOf(initialSelectedCode) }

    val filtered = remember(query, filter) {
        MaterialsCatalog.items.filter { item ->
            val matchesFilter = when (filter) {
                MaterialFilter.ALL -> true
                MaterialFilter.HOUSEHOLD -> item.code in setOf("PAP", "PET", "GLS", "PAP_20", "TEX")
                MaterialFilter.TECH_METAL -> item.code in setOf("MET", "EEE")
                MaterialFilter.BULK -> item.code == "BLK"
            }
            val q = query.trim().lowercase()
            val matchesQuery = q.isBlank() ||
                item.name.lowercase().contains(q) ||
                item.code.lowercase().contains(q) ||
                item.note.lowercase().contains(q) ||
                item.detail.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionHeader(
                code = "01 / MATERIAL RECOVERY INDEX",
                title = "Recyclable Streams",
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tap any category to view preparation protocols before requesting a doorstep pickup.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search paper, plastic, e-waste, metal...") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotBlank()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MaterialFilter.entries) { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = GoScrapColors.EcoGreenMutedBg,
                            selectedLabelColor = GoScrapColors.EcoGreen,
                        ),
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.SearchOff,
                    title = "No matching material",
                    subtitle = "Try another keyword or reset the category filter.",
                    actionLabel = "Reset Filter",
                    onAction = {
                        query = ""
                        filter = MaterialFilter.ALL
                    },
                )
            }
        } else {
            items(filtered, key = { it.code }) { material ->
                val isExpanded = expandedCode == material.code
                MaterialCard(
                    material = material,
                    icon = materialIcon(material.code),
                    expanded = isExpanded,
                    onClick = { expandedCode = if (isExpanded) null else material.code },
                    onSchedule = { onScheduleWithMaterial(material) },
                )
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = GoScrapColors.EcoGreen)
                        Text("CORPORATE & DPIIT REGISTRY", style = MaterialTheme.typography.labelMedium, color = GoScrapColors.EcoGreen)
                    }
                    MaterialsCatalog.corporateRegistry.forEach { (key, value) ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialCard(
    material: ScrapMaterial,
    icon: ImageVector,
    expanded: Boolean,
    onClick: () -> Unit,
    onSchedule: () -> Unit,
) {
    val isBulk = material.code == "BLK"
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (expanded) GoScrapColors.PanelSelected else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded || isBulk) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = GoScrapColors.EcoGreenMutedBg,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = GoScrapColors.EcoGreen, modifier = Modifier.size(24.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PROTOCOL // ${material.code}",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoScrapColors.EcoGreen,
                    )
                    Text(material.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        material.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))
                Text(
                    text = material.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onSchedule,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = GoScrapColors.EcoGreen,
                        contentColor = GoScrapColors.PureWhite,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Arrange ${material.name} Pickup", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun materialIcon(code: String): ImageVector = when (code) {
    "PAP" -> Icons.Outlined.Newspaper
    "PET" -> Icons.Outlined.LocalDrink
    "MET" -> Icons.Outlined.Build
    "EEE" -> Icons.Outlined.Memory
    "GLS" -> Icons.Outlined.WineBar
    "PAP_20" -> Icons.Outlined.Inventory2
    "TEX" -> Icons.Outlined.Checkroom
    else -> Icons.Outlined.AllInbox
}
