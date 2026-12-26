package com.example.ui.components

import androidx.compose.animation.core.Animatable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import kotlinx.coroutines.launch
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
    val icon: ImageVector,
    val matches: (StreamXNavTab) -> Boolean
)

/**
 * Clean, zero-shadow-artifact, zero-recomposition 120 FPS iOS floating Liquid Glass tab bar:
 * - Solid dark frosted capsule (`#F018181A`) with a single crisp specular rim — NO muddy box shadows
 * - Tap ANY tab OR hold & drag smoothly across the bar with zero clipping or harsh halo blobs
 * - All motion runs strictly on GPU [graphicsLayer] (0 recompositions per frame!)
 */
@Composable
fun StreamXPillNavigationBar(
    currentTab: StreamXNavTab,
    onTabSelected: (StreamXNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val items = remember {
        listOf(
            TabItemSpec(StreamXNavTab.HOME, "Home", Icons.Filled.Home) { it == StreamXNavTab.HOME },
            TabItemSpec(StreamXNavTab.SEARCH, "Search", Icons.Filled.Search) {
                it == StreamXNavTab.SEARCH || it == StreamXNavTab.DISCOVER
            },
            TabItemSpec(StreamXNavTab.BOOKMARKS, "Library", Icons.Filled.Bookmark) { it == StreamXNavTab.BOOKMARKS },
            TabItemSpec(StreamXNavTab.SETTINGS, "Settings", Icons.Filled.Settings) { it == StreamXNavTab.SETTINGS }
        )
    }

    val activeIndex = items.indexOfFirst { it.matches(currentTab) }.coerceAtLeast(0)
    val currentActiveIndex by rememberUpdatedState(activeIndex)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)
    val lastIndexF = (items.size - 1).toFloat()

    // Pure GPU-read Animatables (0 Compose recompositions during drag or spring settle)
    val lensAnim = remember { Animatable(activeIndex.toFloat()) }
    val swellAnim = remember { Animatable(0f) }
    val stretchAnim = remember { Animatable(0f) }
    val isDraggingRef = remember { booleanArrayOf(false) }

    LaunchedEffect(activeIndex) {
        if (!isDraggingRef[0]) {
            lensAnim.animateTo(
                targetValue = activeIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
            )
        }
    }

    val pillShape = remember { RoundedCornerShape(32.dp) }
    val lensShape = remember { RoundedCornerShape(28.dp) }
    val capsuleBorder = remember {
        Brush.verticalGradient(
            listOf(Color(0x47FFFFFF), Color(0x14FFFFFF), Color(0x26FFFFFF))
        )
    }
    val lensFill = remember {
        Brush.verticalGradient(
            listOf(Color(0x36FFFFFF), Color(0x1EFFFFFF))
        )
    }
    val lensBorder = remember {
        Brush.verticalGradient(
            listOf(Color(0x52FFFFFF), Color(0x12FFFFFF), Color(0x24FFFFFF))
        )
    }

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
                .height(62.dp)
                .clip(pillShape)
                .background(Color(0xF018181A))
                .border(0.75.dp, capsuleBorder, pillShape)
                .pointerInput(items.size) {
                    val padPx = with(density) { 4.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val innerW = (size.width - padPx * 2f).coerceAtLeast(1f)
                        val slotW = innerW / items.size

                        fun xToFraction(x: Float): Float =
                            (((x - padPx) / slotW) - 0.5f).coerceIn(0f, lastIndexF)

                        isDraggingRef[0] = true
                        var hasDragged = false
                        val startX = down.position.x
                        var lastSlot = xToFraction(startX).roundToInt().coerceIn(0, items.lastIndex)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                val targetSlot = if (hasDragged) {
                                    lensAnim.value.roundToInt().coerceIn(0, items.lastIndex)
                                } else {
                                    xToFraction(startX).roundToInt().coerceIn(0, items.lastIndex)
                                }
                                isDraggingRef[0] = false
                                if (targetSlot != currentActiveIndex) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnTabSelected(items[targetSlot].tab)
                                }
                                scope.launch {
                                    lensAnim.animateTo(
                                        targetSlot.toFloat(),
                                        spring(dampingRatio = 0.76f, stiffness = 460f)
                                    )
                                }
                                scope.launch { swellAnim.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 440f)) }
                                scope.launch { stretchAnim.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 440f)) }
                                break
                            }

                            val totalMove = abs(change.position.x - startX)
                            if (!hasDragged && totalMove > 8f) {
                                hasDragged = true
                                scope.launch { swellAnim.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 500f)) }
                            }
                            if (hasDragged) {
                                val dx = change.positionChange().x
                                val nextFrac = xToFraction(change.position.x)
                                val stretch = (abs(dx) / 70f).coerceIn(0f, 0.08f)
                                scope.launch { lensAnim.snapTo(nextFrac) }
                                scope.launch { stretchAnim.snapTo(stretch) }

                                val hovered = nextFrac.roundToInt().coerceIn(0, items.lastIndex)
                                if (hovered != lastSlot) {
                                    lastSlot = hovered
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                            }
                        }
                    }
                }
                .padding(4.dp)
        ) {
            val slotWidth = maxWidth / items.size
            val slotWidthPx = with(density) { slotWidth.toPx() }

            // Clean inner glass pill indicator — scaled conservatively so edges NEVER clip!
            Box(
                modifier = Modifier
                    .width(slotWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val sw = swellAnim.value
                        translationX = lensAnim.value * slotWidthPx
                        scaleX = 1f + sw * 0.02f + stretchAnim.value
                        scaleY = 1f + sw * 0.03f
                    }
                    .clip(lensShape)
                    .background(lensFill)
                    .border(0.6.dp, lensBorder, lensShape)
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, spec ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val proximity = (1f - abs(lensAnim.value - index)).coerceIn(0f, 1f)
                                val s = 0.96f + proximity * (0.06f + swellAnim.value * 0.04f)
                                scaleX = s
                                scaleY = s
                                alpha = 0.56f + proximity * 0.44f
                            }
                            .testTag("pill_tab_${spec.tab.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = spec.tab.title,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = spec.label,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.1).sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
