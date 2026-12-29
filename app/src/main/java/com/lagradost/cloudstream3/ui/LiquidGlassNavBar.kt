package com.lagradost.cloudstream3.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagradost.cloudstream3.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private data class GlassNavItem(
    val destinationId: Int,
    val label: String,
    val iconRes: Int
)

// 5 crisp outline tabs matching the user's crystal-clear Liquid Glass reference bar.
private val LiquidGlassNavItems = listOf(
    GlassNavItem(R.id.navigation_home, "Home", R.drawable.home_icon_outline_24),
    GlassNavItem(R.id.navigation_search, "Search", R.drawable.search_icon),
    GlassNavItem(R.id.navigation_library, "Library", R.drawable.library_icon),
    GlassNavItem(R.id.navigation_downloads, "Downloads", R.drawable.netflix_download),
    GlassNavItem(R.id.navigation_settings, "Settings", R.drawable.settings_icon_outline)
)

/**
 * Crystal-clear translucent Liquid Glass floating bottom navigation bar.
 * Designed for zero-jank 120 Hz smoothness:
 * - All drag/spring motion runs strictly inside graphicsLayer (no layout/recomposition churn).
 * - Navigation commits once on finger release (never mid-drag), eliminating fragment-swap stutter.
 * - Refractive specular curved-edge border & ultra-sheer glass sheen with zero muddy shadows.
 */
@Composable
fun LiquidGlassBottomNavBar(
    visible: Boolean,
    selectedDestinationId: Int,
    onSelectDestination: (Int) -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            spring(dampingRatio = 0.86f, stiffness = 420f)
        ) { it / 2 } + fadeIn(tween(150)),
        exit = slideOutVertically(tween(140)) { it / 2 } + fadeOut(tween(110))
    ) {
        val selectedIndex = LiquidGlassNavItems
            .indexOfFirst { it.destinationId == selectedDestinationId }
            .coerceAtLeast(0)
        val count = LiquidGlassNavItems.size

        val haptics = LocalHapticFeedback.current
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val currentOnSelect by rememberUpdatedState(onSelectDestination)

        val indicatorAnim = remember { Animatable(selectedIndex.toFloat()) }
        val dragPos = remember { mutableFloatStateOf(selectedIndex.toFloat()) }
        val barScaleAnim = remember { Animatable(1f) }
        var stretchAmount by remember { mutableFloatStateOf(0f) }
        var isDragging by remember { mutableStateOf(false) }
        var useDirectDrag by remember { mutableStateOf(false) }
        var snapJob by remember { mutableStateOf<Job?>(null) }

        // Keep glass lens synchronized when destination changes externally (e.g. back button or top bar).
        LaunchedEffect(selectedIndex) {
            if (!isDragging) {
                snapJob?.cancel()
                useDirectDrag = false
                val start = indicatorAnim.value
                val target = selectedIndex.toFloat()
                if (abs(target - start) < 0.002f) {
                    indicatorAnim.snapTo(target)
                    dragPos.floatValue = target
                    stretchAmount = 0f
                    return@LaunchedEffect
                }
                indicatorAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 540f
                    )
                ) {
                    dragPos.floatValue = value
                    stretchAmount = (abs(velocity) * 0.022f).coerceIn(0f, 0.14f)
                }
                stretchAmount = 0f
            }
        }

        val pillShape = remember { RoundedCornerShape(percent = 50) }
        val outerFill = remember {
            Brush.verticalGradient(
                0.0f to Color(0x2CFFFFFF),
                0.30f to Color(0x0EFFFFFF),
                0.70f to Color(0x10080C16),
                1.0f to Color(0x20FFFFFF)
            )
        }
        // Balanced translucent frosted glass (~54% backing) — softly lets poster colors glow through while staying readable.
        val outerTintBacking = remember { Color(0x8A0D121D) }
        val outerRimBorder = remember {
            Brush.horizontalGradient(
                0.0f to Color(0xD8FFFFFF),
                0.15f to Color(0x52FFFFFF),
                0.50f to Color(0x2EFFFFFF),
                0.85f to Color(0x52FFFFFF),
                1.0f to Color(0xD8FFFFFF)
            )
        }
        val innerTopHighlight = remember {
            Brush.verticalGradient(
                0.0f to Color(0x38FFFFFF),
                0.35f to Color(0x0AFFFFFF),
                1.0f to Color.Transparent
            )
        }
        val lensFill = remember {
            Brush.verticalGradient(
                0.0f to Color(0x36FFFFFF),
                0.5f to Color(0x18FFFFFF),
                1.0f to Color(0x24FFFFFF)
            )
        }
        val lensRim = remember {
            Brush.verticalGradient(
                0.0f to Color(0x88FFFFFF),
                0.5f to Color(0x24FFFFFF),
                1.0f to Color(0x48FFFFFF)
            )
        }

        val view = androidx.compose.ui.platform.LocalView.current
        val navBarBottomPadding = remember(view, density) {
            val insetPx = androidx.core.view.ViewCompat.getRootWindowInsets(view)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            val resPx = if (insetPx > 0) insetPx else {
                val resId = view.resources.getIdentifier("navigation_bar_height", "dimen", "android")
                if (resId > 0) view.resources.getDimensionPixelSize(resId) else 0
            }
            with(density) { resPx.toDp() }.coerceAtLeast(20.dp)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navBarBottomPadding + 14.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .graphicsLayer {
                        val s = barScaleAnim.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(pillShape)
                    .background(outerTintBacking)
                    .background(outerFill)
                    .border(width = 1.dp, brush = outerRimBorder, shape = pillShape)
                    .pointerInput(count) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val widthPx = size.width.toFloat().coerceAtLeast(1f)
                            val slotPx = widthPx / count.toFloat()

                            snapJob?.cancel()
                            isDragging = true
                            useDirectDrag = false

                            scope.launch {
                                barScaleAnim.animateTo(
                                    0.985f,
                                    spring(dampingRatio = 0.85f, stiffness = 750f)
                                )
                            }

                            val downIdx = (down.position.x / slotPx).toInt().coerceIn(0, count - 1)
                            var lastHapticIdx = downIdx
                            var movedPx = 0f

                            // Smoothly glide lens to finger-down slot immediately.
                            val startPos = ((down.position.x - slotPx * 0.5f) / slotPx)
                                .coerceIn(0f, (count - 1).toFloat())
                            dragPos.floatValue = startPos
                            snapJob = scope.launch {
                                indicatorAnim.animateTo(
                                    targetValue = downIdx.toFloat(),
                                    animationSpec = spring(
                                        dampingRatio = 0.84f,
                                        stiffness = 620f
                                    )
                                )
                            }

                            var currentFrac = startPos
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break

                                val dx = abs(change.positionChange().x)
                                movedPx += dx

                                if (movedPx > 8f) {
                                    // Cancel initial tap snap once user clearly starts dragging.
                                    if (!useDirectDrag) {
                                        snapJob?.cancel()
                                        useDirectDrag = true
                                    }
                                    currentFrac = ((change.position.x - slotPx * 0.5f) / slotPx)
                                        .coerceIn(0f, (count - 1).toFloat())
                                    // Direct float update read in graphicsLayer — ZERO coroutine allocations per frame!
                                    dragPos.floatValue = currentFrac
                                    stretchAmount = (0.06f + dx * 0.008f).coerceIn(0.06f, 0.14f)

                                    val hoveredIdx = currentFrac.roundToInt().coerceIn(0, count - 1)
                                    if (hoveredIdx != lastHapticIdx) {
                                        lastHapticIdx = hoveredIdx
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    change.consume()
                                }
                            }

                            val finalIdx = if (movedPx > 8f) {
                                currentFrac.roundToInt().coerceIn(0, count - 1)
                            } else {
                                downIdx
                            }

                            val releaseStart = if (useDirectDrag) currentFrac else indicatorAnim.value
                            isDragging = false
                            useDirectDrag = false
                            scope.launch {
                                barScaleAnim.animateTo(
                                    1f,
                                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f)
                                )
                            }
                            snapJob = scope.launch {
                                indicatorAnim.snapTo(releaseStart)
                                indicatorAnim.animateTo(
                                    targetValue = finalIdx.toFloat(),
                                    animationSpec = spring(
                                        dampingRatio = 0.82f,
                                        stiffness = 540f
                                    )
                                ) {
                                    dragPos.floatValue = value
                                }
                                stretchAmount = 0f
                            }

                            // Commit navigation ONCE on release — zero lag while dragging!
                            if (finalIdx != lastHapticIdx || movedPx <= 8f) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            currentOnSelect(LiquidGlassNavItems[finalIdx].destinationId)
                        }
                    }
            ) {
                // Faint upper specular inner glass glaze
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .background(innerTopHighlight)
                )

                val horizontalInset = 6.dp
                val verticalInset = 5.dp
                val usableWidth = maxWidth - (horizontalInset * 2)
                val slotW = usableWidth / count.toFloat()
                val slotWPx = with(density) { slotW.toPx() }
                val insetPx = with(density) { horizontalInset.toPx() }

                // Gliding crystal-clear active glass capsule (pure GPU transform!)
                Box(
                    modifier = Modifier
                        .padding(vertical = verticalInset)
                        .width(slotW)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val activePos = if (useDirectDrag) dragPos.floatValue else indicatorAnim.value
                            translationX = insetPx + (activePos * slotWPx)
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                            scaleX = 1f + stretchAmount
                            scaleY = 1f - (stretchAmount * 0.16f)
                        }
                        .clip(pillShape)
                        .background(lensFill)
                        .border(width = 0.8.dp, brush = lensRim, shape = pillShape)
                )

                // Crisp outline icons + centered labels with zero-recomposition GPU focus lift
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalInset, vertical = verticalInset),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassNavItems.forEachIndexed { idx, item ->
                        val isCurrent = idx == selectedIndex
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    val activePos = if (useDirectDrag) dragPos.floatValue else indicatorAnim.value
                                    val dist = abs(activePos - idx.toFloat()).coerceIn(0f, 1f)
                                    val focus = 1f - dist
                                    val s = 0.96f + (0.09f * focus)
                                    scaleX = s
                                    scaleY = s
                                    alpha = 0.72f + (0.28f * focus)
                                }
                                .semantics {
                                    role = Role.Tab
                                    selected = isCurrent
                                    contentDescription = item.label
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                painter = painterResource(item.iconRes),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = item.label,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                letterSpacing = 0.1.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
