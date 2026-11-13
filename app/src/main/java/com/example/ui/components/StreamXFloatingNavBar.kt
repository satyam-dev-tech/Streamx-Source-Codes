package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

enum class StreamXNavTab(val route: String, val title: String) {
    HOME("home", "Home"),
    SEARCH("search", "Search"),
    DISCOVER("discover", "Discover"),
    BOOKMARKS("bookmarks", "Saved"),
    SETTINGS("settings", "Profile")
}

/**
 * Exact Futuristic Floating Navigation Bar matching user reference image:
 * - Floating dark slate pill capsule (`Color(0xFF1B222C)`)
 * - 4 solid icons: Home (House), Search (Magnifying Glass), Saved (Heart), Profile (Person)
 * - Active item is pure bright white (`Color.White`) with smooth spring scale
 * - Inactive items are slate grey (`Color(0xFF8A94A6)`)
 */
@Composable
fun StreamXPillNavigationBar(
    currentTab: StreamXNavTab,
    onTabSelected: (StreamXNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xFF1B222C),
            shape = RoundedCornerShape(32.dp),
            border = BorderStroke(1.dp, Color(0x1AFFFFFF)),
            shadowElevation = 20.dp,
            modifier = Modifier
                .height(58.dp)
                .fillMaxWidth(0.85f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Home
                FuturisticNavTabItem(
                    tab = StreamXNavTab.HOME,
                    isSelected = currentTab == StreamXNavTab.HOME,
                    icon = Icons.Filled.Home,
                    onClick = { onTabSelected(StreamXNavTab.HOME) }
                )

                // 2. Search / Discover
                FuturisticNavTabItem(
                    tab = StreamXNavTab.SEARCH,
                    isSelected = currentTab == StreamXNavTab.SEARCH || currentTab == StreamXNavTab.DISCOVER,
                    icon = Icons.Filled.Search,
                    onClick = { onTabSelected(StreamXNavTab.SEARCH) }
                )

                // 3. Saved / Favorites (Heart)
                FuturisticNavTabItem(
                    tab = StreamXNavTab.BOOKMARKS,
                    isSelected = currentTab == StreamXNavTab.BOOKMARKS,
                    icon = Icons.Filled.Favorite,
                    onClick = { onTabSelected(StreamXNavTab.BOOKMARKS) }
                )

                // 4. Profile / Settings
                FuturisticNavTabItem(
                    tab = StreamXNavTab.SETTINGS,
                    isSelected = currentTab == StreamXNavTab.SETTINGS,
                    icon = Icons.Filled.Person,
                    onClick = { onTabSelected(StreamXNavTab.SETTINGS) }
                )
            }
        }
    }
}

@Composable
private fun FuturisticNavTabItem(
    tab: StreamXNavTab,
    isSelected: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) 1.2f else 1.0f,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioLowBouncy
        ),
        label = "icon_scale"
    )

    val iconColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else Color(0xFF8A94A6),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "icon_color"
    )

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .testTag("pill_tab_${tab.route}"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tab.title,
            tint = iconColor,
            modifier = Modifier
                .size(24.dp)
                .scale(iconScale)
        )
    }
}
