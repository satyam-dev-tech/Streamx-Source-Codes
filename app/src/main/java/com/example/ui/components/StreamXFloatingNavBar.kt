package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.motion.IosMotion
import com.example.ui.theme.IosGlassBorderBrush

enum class StreamXNavTab(val route: String, val title: String) {
    HOME("home", "Home"),
    SEARCH("search", "Search"),
    DISCOVER("discover", "Discover"),
    BOOKMARKS("bookmarks", "Library"),
    SETTINGS("settings", "Settings")
}

private data class TabItemSpec(
    val tab: StreamXNavTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val matches: (StreamXNavTab) -> Boolean
)

/**
 * iOS 26 Liquid Glass floating capsule navigation bar:
 * - Translucent layered frosted glass container with specular top-edge border
 * - Smooth 120 Hz spring-sliding active pill indicator
 * - Filled/outlined SF-style icon switching with micro-labels and subtle haptic click
 */
@Composable
fun StreamXPillNavigationBar(
    currentTab: StreamXNavTab,
    onTabSelected: (StreamXNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val items = remember {
        listOf(
            TabItemSpec(
                tab = StreamXNavTab.HOME,
                label = "Home",
                selectedIcon = Icons.Filled.Home,
                unselectedIcon = Icons.Outlined.Home,
                matches = { it == StreamXNavTab.HOME }
            ),
            TabItemSpec(
                tab = StreamXNavTab.SEARCH,
                label = "Search",
                selectedIcon = Icons.Filled.Search,
                unselectedIcon = Icons.Outlined.Search,
                matches = { it == StreamXNavTab.SEARCH || it == StreamXNavTab.DISCOVER }
            ),
            TabItemSpec(
                tab = StreamXNavTab.BOOKMARKS,
                label = "Library",
                selectedIcon = Icons.Filled.Bookmark,
                unselectedIcon = Icons.Outlined.BookmarkBorder,
                matches = { it == StreamXNavTab.BOOKMARKS }
            ),
            TabItemSpec(
                tab = StreamXNavTab.SETTINGS,
                label = "Settings",
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                matches = { it == StreamXNavTab.SETTINGS }
            )
        )
    }

    val activeIndex = items.indexOfFirst { it.matches(currentTab) }.coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = 24.dp,
                    shape = RoundedCornerShape(32.dp),
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
                .clip(RoundedCornerShape(32.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xEB222225),
                            Color(0xF0141416)
                        )
                    )
                )
                .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(32.dp))
                .padding(5.dp)
        ) {
            val pillWidth = maxWidth / items.size
            val pillOffset by animateDpAsState(
                targetValue = pillWidth * activeIndex,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 460f
                ),
                label = "ios_nav_pill_offset"
            )

            // Sliding Liquid Glass Active Indicator
            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(pillWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(27.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0x36FFFFFF),
                                Color(0x1EFFFFFF)
                            )
                        )
                    )
                    .border(
                        width = 0.5.dp,
                        color = Color(0x3DFFFFFF),
                        shape = RoundedCornerShape(27.dp)
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { spec ->
                    val isSelected = spec.matches(currentTab)
                    IosNavTabItem(
                        spec = spec,
                        isSelected = isSelected,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!isSelected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onTabSelected(spec.tab)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun IosNavTabItem(
    spec: TabItemSpec,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 0.96f,
        animationSpec = IosMotion.IconBounceSpring,
        label = "ios_nav_icon_scale"
    )

    val contentColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else Color(0x99EBEBF5),
        animationSpec = tween(180, easing = IosMotion.EaseOutIos),
        label = "ios_nav_icon_color"
    )

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(27.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag("pill_tab_${spec.tab.route}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isSelected) spec.selectedIcon else spec.unselectedIcon,
            contentDescription = spec.tab.title,
            tint = contentColor,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = spec.label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = (-0.1).sp,
            maxLines = 1
        )
    }
}
