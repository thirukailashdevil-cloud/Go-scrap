package com.zovial.goscrap.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Recycling
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zovial.goscrap.core.theme.GoScrapColors
import com.zovial.goscrap.ui.components.GoScrapBrandMark
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val code: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

private val onboardingPages = listOf(
    OnboardingPage(
        code = "01 / DOORSTEP COLLECTION",
        title = "Recycle Today.\nBuild a Better Tomorrow.",
        subtitle = "Schedule 24/7 doorstep scrap collection for Paper, Plastic, Metal, E-Waste, Glass, Cardboard, and Textiles across Chennai.",
        icon = Icons.Outlined.LocalShipping,
    ),
    OnboardingPage(
        code = "02 / RESPONSIBLE RECOVERY",
        title = "Every material.\nA second life.",
        subtitle = "Follow clear preparation protocols for each recyclable stream and track your pickup status from pending to completed.",
        icon = Icons.Outlined.Recycling,
    ),
    OnboardingPage(
        code = "03 / DIRECT MESSAGING",
        title = "Stay connected.\nIn real time.",
        subtitle = "Message directly with coordinators and community members with image attachments, replies, and live delivery receipts.",
        icon = Icons.Outlined.ChatBubbleOutline,
    ),
)

@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { onboardingPages.size })
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GoScrapBrandMark()
            TextButton(onClick = onComplete) {
                Text("SKIP", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { index ->
            val page = onboardingPages[index]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    modifier = Modifier.size(84.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = GoScrapColors.EcoGreenMutedBg,
                    border = BorderStroke(1.dp, GoScrapColors.EcoGreen.copy(alpha = 0.5f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = page.icon,
                            contentDescription = null,
                            tint = GoScrapColors.EcoGreen,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
                Text(
                    text = page.code,
                    style = MaterialTheme.typography.labelMedium,
                    color = GoScrapColors.EcoGreen,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = page.subtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(onboardingPages.size) { i ->
                    val active = pagerState.currentPage == i
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (active) 24.dp else 8.dp)
                            .clip(CircleShape)
                            .background(if (active) GoScrapColors.EcoGreen else MaterialTheme.colorScheme.outline),
                    )
                }
            }

            Button(
                onClick = {
                    if (pagerState.currentPage < onboardingPages.lastIndex) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onComplete()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = GoScrapColors.EcoGreen,
                    contentColor = GoScrapColors.PureWhite,
                ),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            ) {
                val isLast = pagerState.currentPage == onboardingPages.lastIndex
                Text(
                    text = if (isLast) "GET STARTED" else "NEXT",
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}
