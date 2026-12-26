package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.IosGlassBorderBrush
import kotlin.math.abs
import kotlin.math.roundToInt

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
 * iOS 26 Liquid Glass Floating Navigation Bar (120 FPS GPU-composited):
 * - Tap ANY tab OR **press, hold & drag** across the bar like iPhone's Liquid Glass tab switcher
 * - Watery droplet lens swells and stretches elastically with horizontal drag velocity
 * - Live moving caustic sheen / specular light refraction follows the finger inside the capsule
 * - Continuous optical magnification brightens & scales the icon beneath the liquid lens
 * - Crisp haptic tick each time the lens crosses a tab boundary, snapping cleanly on release
 */
@Composable
fun StreamXPillNavigationBar(
    currentTab: StreamXNavTab,
    onTabSelected: (StreamXNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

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
    val lastIndexF = (items.size - 1).toFloat()

    // Interactive Liquid Glass state
    var isTouching by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(activeIndex.toFloat()) }
    var dragStretch by remember { mutableFloatStateOf(0f) }
    var lastHapticSlot by remember { mutableIntStateOf(activeIndex) }

    // Continuous 120 Hz liquid position: instant tracking while dragging, lush elastic spring on release
    val lensFraction by animateFloatAsState(
        targetValue = if (isTouching) dragFraction else activeIndex.toFloat(),
        animationSpec = if (isTouching) {
            spring(dampingRatio = 0.85f, stiffness = 1400f)
        } else {
            spring(dampingRatio = 0.62f, stiffness = 360f)
        },
        label = "liquid_lens_pos"
    )

    // Watery droplet swell when finger holds/drags
    val lensScaleY by animateFloatAsState(
        targetValue = if (isTouching) 1.18f else 1.0f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 420f),
        label = "liquid_lens_scale_y"
    )

    val lensScaleX by animateFloatAsState(
        targetValue = if (isTouching) (1.10f + dragStretch) else 1.0f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 400f),
        label = "liquid_lens_scale_x"
    )

    // Whole capsule subtly swells on touch for realistic liquid buoyancy
    val capsuleScale by animateFloatAsState(
        targetValue = if (isTouching) 1.028f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 380f),
        label = "liquid_capsule_scale"
    )

    // Specular rim glow intensity during hold-drag
    val glowAlpha by animateFloatAsState(
        targetValue = if (isTouching) 0.55f else 0.16f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 350f),
        label = "liquid_glow_alpha"
    )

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
                .graphicsLayer {
                    scaleX = capsuleScale
                    scaleY = capsuleScale
                }
                .shadow(
                    elevation = if (isTouching) 28.dp else 22.dp,
                    shape = RoundedCornerShape(32.dp),
                    ambientColor = Color.Black,
                    spotColor = Color.Black
                )
                .clip(RoundedCornerShape(32.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xE0262629),
                            Color(0xEA121215)
                        )
                    )
                )
                // Dynamic caustic light sheen tracking the exact liquid lens center
                .drawBehind {
                    val slotW = size.width / items.size
                    val cx = (lensFraction + 0.5f) * slotW
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = glowAlpha * 0.42f),
                                Color(0xFF0A84FF).copy(alpha = glowAlpha * 0.16f),
                                Color.Transparent
                            ),
                            center = Offset(cx, size.height * 0.5f),
                            radius = size.height * 1.35f
                        ),
                        radius = size.height * 1.35f,
                        center = Offset(cx, size.height * 0.5f)
                    )
                }
                .border(0.85.dp, IosGlassBorderBrush, RoundedCornerShape(32.dp))
                .pointerInput(items, activeIndex) {
                    val padPx = with(density) { 5.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val innerW = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val slotW = innerW / items.size

                        fun xToFraction(x: Float): Float {
                            return (((x - padPx) / slotW) - 0.5f).coerceIn(0f, lastIndexF)
                        }

                        isTouching = true
                        dragFraction = xToFraction(down.position.x)
                        dragStretch = 0.04f
                        lastHapticSlot = dragFraction.roundToInt().coerceIn(0, items.lastIndex)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                // Release: snap cleanly onto nearest tab
                                val targetSlot = dragFraction.roundToInt().coerceIn(0, items.lastIndex)
                                isTouching = false
                                dragStretch = 0f
                                val targetTab = items[targetSlot].tab
                                if (targetSlot != activeIndex) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onTabSelected(targetTab)
                                break
                            }

                            val dx = change.positionChange().x
                            dragFraction = xToFraction(change.position.x)
                            // Velocity-responsive watery stretch (clamped for natural feel)
                            dragStretch = (abs(dx) / 48f).coerceIn(0f, 0.24f)

                            val hoveredSlot = dragFraction.roundToInt().coerceIn(0, items.lastIndex)
                            if (hoveredSlot != lastHapticSlot) {
                                lastHapticSlot = hoveredSlot
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            change.consume()
                        }
                    }
                }
                .padding(5.dp)
        ) {
            val slotWidth = maxWidth / items.size
            val slotWidthPx = with(density) { slotWidth.toPx() }

            // Watery Liquid Glass Lens Pill (pure GPU translationX / scaleX / scaleY -> locked 120 FPS)
            Box(
                modifier = Modifier
                    .width(slotWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = lensFraction * slotWidthPx
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    }
                    .clip(RoundedCornerShape(27.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (isTouching) 0.36f else 0.24f),
                                Color.White.copy(alpha = if (isTouching) 0.16f else 0.10f)
                            )
                        )
                    )
                    .border(
                        width = if (isTouching) 1.0.dp else 0.6.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (isTouching) 0.72f else 0.42f),
                                Color.White.copy(alpha = 0.10f),
                                Color.White.copy(alpha = if (isTouching) 0.36f else 0.20f)
                            )
                        ),
                        shape = RoundedCornerShape(27.dp)
                    )
            )

            // Tab Icons with Continuous Optical Lens Magnification
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, spec ->
                    // 1.0 when lens sits squarely on this tab, fading smoothly to 0.0 one tab away
                    val focusFactor = (1f - abs(lensFraction - index)).coerceIn(0f, 1f)
                    val isSelected = focusFactor > 0.5f
                    val iconScale = 0.94f + (focusFactor * (if (isTouching) 0.28f else 0.14f))
                    val contentColor = lerp(Color(0x99EBEBF5), Color.White, focusFactor)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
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
                                    translationY = -focusFactor * (if (isTouching) 2.5f else 0f)
                                }
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = spec.label,
                            color = contentColor,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            letterSpacing = (-0.1).sp,
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer {
                                scaleX = 0.96f + focusFactor * 0.06f
                                scaleY = 0.96f + focusFactor * 0.06f
                            }
                        )
                    }
                }
            }
        }
    }
}
