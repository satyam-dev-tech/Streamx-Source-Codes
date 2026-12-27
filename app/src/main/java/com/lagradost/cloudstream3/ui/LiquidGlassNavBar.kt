package com.lagradost.cloudstream3.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class GlassNavItem(
    val destinationId: Int,
    val label: String,
    val iconRes: Int,
    val selectedIconRes: Int = iconRes
)

private val LiquidGlassNavItems = listOf(
    GlassNavItem(R.id.navigation_home, "Home", R.drawable.home_icon_outline_24, R.drawable.home_icon_filled_24),
    GlassNavItem(R.id.navigation_search, "Search", R.drawable.search_icon),
    GlassNavItem(R.id.navigation_library, "Library", R.drawable.library_icon, R.drawable.library_icon_filled),
    GlassNavItem(R.id.navigation_downloads, "Downloads", R.drawable.netflix_download),
    GlassNavItem(R.id.navigation_settings, "Settings", R.drawable.settings_icon_outline, R.drawable.settings_icon_filled)
)

/**
 * Floating iOS Liquid Glass bottom navigation pill wired directly to CloudStream's NavController.
 *
 * Features:
 * - Zero muddy outer shadows — crisp translucent dark glass with specular rim border.
 * - 120 Hz spring-physics sliding liquid glass indicator capsule.
 * - Tap OR hold-to-drag smoothly between tabs with haptic feedback on crossing tab boundaries.
 */
@Composable
fun LiquidGlassBottomNavBar(
    visible: Boolean,
    selectedDestinationId: Int,
    onSelectDestination: (Int) -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(tween(240)) { it } + fadeIn(tween(180)),
        exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(130))
    ) {
        val selectedIndex = LiquidGlassNavItems
            .indexOfFirst { it.destinationId == selectedDestinationId }
            .coerceAtLeast(0)
        val count = LiquidGlassNavItems.size

        val haptics = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val currentOnSelect by rememberUpdatedState(onSelectDestination)

        var indicatorPos by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
        var isDragging by remember { mutableStateOf(false) }
        var stretchAmount by remember { mutableFloatStateOf(0f) }
        var animJob by remember { mutableStateOf<Job?>(null) }

        LaunchedEffect(selectedIndex, isDragging) {
            if (!isDragging) {
                animJob?.cancel()
                animJob = launch {
                    val start = indicatorPos
                    val target = selectedIndex.toFloat()
                    if (abs(target - start) < 0.001f) {
                        indicatorPos = target
                        stretchAmount = 0f
                        return@launch
                    }
                    animate(
                        initialValue = start,
                        targetValue = target,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                    ) { value, velocity ->
                        indicatorPos = value
                        stretchAmount = (abs(velocity) * 0.035f).coerceIn(0f, 0.22f)
                    }
                    stretchAmount = 0f
                }
            }
        }

        val pillShape = RoundedCornerShape(32.dp)
        val capsuleShape = RoundedCornerShape(26.dp)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .clip(pillShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xCC242428),
                                Color(0xD8141417)
                            )
                        )
                    )
                    .border(
                        width = 0.85.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color(0x66FFFFFF),
                                Color(0x1EFFFFFF),
                                Color(0x40FFFFFF)
                            )
                        ),
                        shape = pillShape
                    )
                    .padding(horizontal = 6.dp, vertical = 5.dp)
                    .pointerInput(count) {
                        var lastHapticIdx = selectedIndex
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val slotW = w / count.toFloat()

                            animJob?.cancel()
                            isDragging = true
                            val startIdx = (down.position.x / slotW).toInt().coerceIn(0, count - 1)
                            lastHapticIdx = startIdx
                            indicatorPos = startIdx.toFloat()

                            var totalMoved = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                totalMoved += abs(change.positionChange().x)
                                val frac = ((change.position.x - slotW * 0.5f) / slotW).coerceIn(0f, (count - 1).toFloat())
                                indicatorPos = frac
                                stretchAmount = if (totalMoved > 6f) 0.14f else 0f
                                val hoveredIdx = frac.roundToInt().coerceIn(0, count - 1)
                                if (hoveredIdx != lastHapticIdx) {
                                    lastHapticIdx = hoveredIdx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(LiquidGlassNavItems[hoveredIdx].destinationId)
                                }
                                change.consume()
                            }

                            val finalIdx = indicatorPos.roundToInt().coerceIn(0, count - 1)
                            isDragging = false
                            currentOnSelect(LiquidGlassNavItems[finalIdx].destinationId)
                            animJob = scope.launch {
                                animate(
                                    initialValue = indicatorPos,
                                    targetValue = finalIdx.toFloat(),
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
                                ) { value, _ ->
                                    indicatorPos = value
                                }
                                stretchAmount = 0f
                            }
                        }
                    }
            ) {
                val innerW = maxWidth
                val slotW = innerW / count.toFloat()
                val slotWPx = with(density) { slotW.toPx() }

                // Sliding Liquid Glass Active Capsule
                Box(
                    modifier = Modifier
                        .width(slotW)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = indicatorPos * slotWPx
                            scaleX = 1f + stretchAmount
                            scaleY = 1f - (stretchAmount * 0.25f)
                        }
                        .clip(capsuleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x46FFFFFF),
                                    Color(0x20FFFFFF)
                                )
                            )
                        )
                        .border(
                            width = 0.7.dp,
                            brush = Brush.verticalGradient(
                                listOf(Color(0x88FFFFFF), Color(0x18FFFFFF))
                            ),
                            shape = capsuleShape
                        )
                )

                // Crisp Icon Row
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassNavItems.forEachIndexed { idx, item ->
                        val active = idx == selectedIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    role = Role.Tab
                                    selected = active
                                    contentDescription = item.label
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(if (active) item.selectedIconRes else item.iconRes),
                                contentDescription = null,
                                tint = if (active) Color(0xFF0A84FF) else Color(0xCCFFFFFF),
                                modifier = Modifier
                                    .size(23.dp)
                                    .graphicsLayer {
                                        val s = if (active) 1.08f else 1.0f
                                        scaleX = s
                                        scaleY = s
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}
