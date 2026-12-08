package com.zovial.goscrap.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.zovial.goscrap.core.theme.GoScrapColors

data class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
)

@Composable
fun MainScaffold(
    showBottomBar: Boolean,
    currentRoute: String?,
    unreadChats: Int,
    onNavigateTab: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    val tabs = listOf(
        BottomNavItem(Routes.HOME, "Home", Icons.Outlined.Home),
        BottomNavItem(Routes.MATERIALS, "Materials", Icons.Outlined.Recycling),
        BottomNavItem(Routes.PICKUP, "Pickups", Icons.Outlined.LocalShipping),
        BottomNavItem(Routes.CHAT, "Chat", Icons.Outlined.ChatBubbleOutline, badgeCount = unreadChats),
        BottomNavItem(Routes.PROFILE, "Profile", Icons.Outlined.PersonOutline),
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                tabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onNavigateTab(tab.route) },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (tab.badgeCount > 0) {
                                        Badge(
                                            containerColor = GoScrapColors.EcoGreen,
                                            contentColor = GoScrapColors.Carbon,
                                        ) {
                                            Text(tab.badgeCount.toString())
                                        }
                                    }
                                },
                            ) {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = GoScrapColors.EcoGreen,
                            selectedTextColor = GoScrapColors.EcoGreen,
                            indicatorColor = GoScrapColors.EcoGreenMutedBg,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            content()
        }
    }
}
