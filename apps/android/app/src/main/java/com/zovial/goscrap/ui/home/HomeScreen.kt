package com.zovial.goscrap.ui.home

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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.data.local.UserSession
import com.zovial.goscrap.data.model.MaterialsCatalog
import com.zovial.goscrap.data.model.ScrapMaterial
import com.zovial.goscrap.data.remote.dto.PickupDto
import com.zovial.goscrap.ui.components.*

@Composable
fun HomeScreen(
    session: UserSession,
    isOnline: Boolean,
    recentPickups: List<PickupDto>,
    unreadNotifications: Int,
    unreadChats: Int,
    onRequestPickup: () -> Unit,
    onSelectMaterial: (ScrapMaterial) -> Unit,
    onOpenMaterials: () -> Unit,
    onOpenChat: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSupport: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GoScrapBrandMark()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = onOpenChat) {
                        BadgedBox(
                            badge = {
                                if (unreadChats > 0) {
                                    Badge(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite) {
                                        Text(unreadChats.toString())
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Chat")
                        }
                    }
                    IconButton(onClick = onOpenNotifications) {
                        BadgedBox(
                            badge = {
                                if (unreadNotifications > 0) {
                                    Badge(containerColor = GoScrapColors.EcoGreen, contentColor = GoScrapColors.PureWhite) {
                                        Text(unreadNotifications.toString())
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Outlined.Notifications, contentDescription = "Notifications")
                        }
                    }
                }
            }
        }

        item {
            OfflineBanner(isOnline = isOnline)
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    UserAvatar(
                        name = session.name.ifBlank { session.email },
                        avatarUrl = session.avatar,
                        size = 52.dp,
                        isOnline = isOnline,
                        onClick = onOpenProfile,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "24/7 DOORSTEP PICKUP // ${session.city.ifBlank { "CHENNAI" }.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoScrapColors.EcoGreen,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Hello, ${session.name.ifBlank { "Recycler" }}",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = session.email,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = GoScrapColors.EcoGreen),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "UNIVERSAL RECYCLING SOLUTIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = GoScrapColors.EcoGreenMutedBg,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Recycle Today.\nBuild a Better Tomorrow.",
                        style = MaterialTheme.typography.headlineMedium,
                        color = GoScrapColors.PureWhite,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Schedule a doorstep scrap pickup or coordinate bulk collection with our Chennai operations team.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = GoScrapColors.PureWhite.copy(alpha = 0.9f),
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onRequestPickup,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GoScrapColors.PureWhite,
                            contentColor = GoScrapColors.EcoGreen,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Outlined.LocalShipping, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("SCHEDULE DOORSTEP PICKUP", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        item {
            SectionHeader(
                code = "01 / MATERIAL RECOVERY INDEX",
                title = "Accepted Materials",
                actionLabel = "View all",
                onAction = onOpenMaterials,
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(MaterialsCatalog.items, key = { it.code }) { material ->
                    MaterialMiniCard(
                        material = material,
                        onClick = { onSelectMaterial(material) },
                    )
                }
            }
        }

        item {
            SectionHeader(
                code = "02 / PLATFORM SERVICES",
                title = "Core Services",
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ServiceTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.LocalShipping,
                    title = "Pickup",
                    subtitle = "Book a slot",
                    onClick = onRequestPickup,
                )
                ServiceTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.ChatBubbleOutline,
                    title = "Direct Chat",
                    subtitle = if (unreadChats > 0) "$unreadChats unread" else "Live chat",
                    onClick = onOpenChat,
                )
                ServiceTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Outlined.SupportAgent,
                    title = "Support",
                    subtitle = "Help desk",
                    onClick = onOpenSupport,
                )
            }
        }

        item {
            SectionHeader(
                code = "03 / RECENT ACTIVITY",
                title = "Latest Pickups",
                actionLabel = "History",
                onAction = onRequestPickup,
            )
            Spacer(Modifier.height(10.dp))
            if (recentPickups.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Outlined.Inventory2,
                    title = "No pickup requests yet",
                    subtitle = "Once you request a doorstep scrap pickup, its real-time status will appear here.",
                    actionLabel = "Request Pickup",
                    onAction = onRequestPickup,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    recentPickups.take(3).forEach { pickup ->
                        RecentPickupCard(pickup = pickup, onClick = onRequestPickup)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialMiniCard(
    material: ScrapMaterial,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .width(150.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = material.code,
                style = MaterialTheme.typography.labelSmall,
                color = GoScrapColors.EcoGreen,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = material.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = material.note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ServiceTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Icon(icon, contentDescription = null, tint = GoScrapColors.EcoGreen, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentPickupCard(
    pickup: PickupDto,
    onClick: () -> Unit,
) {
    val statusColor = when (pickup.status) {
        "COMPLETED" -> GoScrapColors.EcoGreen
        "ASSIGNED", "ACCEPTED", "IN_PROGRESS", "VERIFIED" -> GoScrapColors.InfoBlue
        "CANCELLED" -> GoScrapColors.ErrorCoral
        else -> GoScrapColors.WarningAmber
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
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
                Text(
                    text = "${pickup.pickupCode} • ${pickup.items.joinToString(", ") { it.material?.name ?: "Scrap" }}",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${pickup.scheduledDate.take(10)} \u2022 ${pickup.timeWindowLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            StatusPill(
                label = pickup.status.replace("_", " "),
                color = statusColor,
            )
        }
    }
}
