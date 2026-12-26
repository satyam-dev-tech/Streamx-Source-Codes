package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import com.example.ui.motion.IosMotion
import com.example.ui.motion.iosPressable
import com.example.ui.theme.IosGlassBorderBrush
import com.example.ui.theme.IosSeparatorHairline
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary

/**
 * Circular Liquid Glass button matching iOS 26 / Apple TV+ navigation bar controls.
 */
@Composable
fun IosCircularGlassButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconTint: Color = Color.White,
    containerColor: Color = Color(0x991C1C1E)
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(size)
            .iosPressable(pressedScale = 0.90f, pressedAlpha = 0.80f) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        containerColor.copy(alpha = (containerColor.alpha + 0.08f).coerceAtMost(1f)),
                        containerColor
                    )
                )
            )
            .border(0.75.dp, IosGlassBorderBrush, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

/**
 * Authentic iOS back chevron button.
 */
@Composable
fun IosBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IosCircularGlassButton(
        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
        contentDescription = "Back",
        onClick = onClick,
        modifier = modifier,
        size = 38.dp
    )
}

/**
 * Zero-lag, zero-recomposition 120/240 Hz iOS Liquid Glass Segmented Control (upper nav bar):
 * - Synchronous [mutableFloatStateOf] updated directly on pointer events -> 0 coroutine launches during drag!
 * - Values read ONLY inside GPU [graphicsLayer] -> 0 layout passes and 0 recompositions per frame!
 * - Tap ANY tab OR hold & drag smoothly with a crisp single-job spring settle on release.
 */
@Composable
fun IosSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onItemSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xCC1C1C1E),
    thumbColor: Color = Color(0x40FFFFFF)
) {
    if (items.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val safeIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val currentOnSelected by rememberUpdatedState(onItemSelected)
    val currentSafeIndex by rememberUpdatedState(safeIndex)
    val lastIndexF = (items.size - 1).toFloat()

    val lensPos = remember { mutableFloatStateOf(safeIndex.toFloat()) }
    val swell = remember { mutableFloatStateOf(0f) }
    val stretch = remember { mutableFloatStateOf(0f) }
    val isDraggingRef = remember { booleanArrayOf(false) }
    val settleJobRef = remember { arrayOfNulls<Job>(1) }
    val touchSlopPx = viewConfig.touchSlop.coerceAtLeast(with(density) { 6.dp.toPx() })

    fun settleTo(targetSlot: Int) {
        settleJobRef[0]?.cancel()
        val targetF = targetSlot.toFloat()
        settleJobRef[0] = scope.launch {
            coroutineScope {
                launch {
                    animate(
                        initialValue = lensPos.floatValue,
                        targetValue = targetF,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 520f)
                    ) { value, _ -> lensPos.floatValue = value }
                }
                launch {
                    animate(
                        initialValue = swell.floatValue,
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)
                    ) { value, _ -> swell.floatValue = value }
                }
                launch {
                    animate(
                        initialValue = stretch.floatValue,
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f)
                    ) { value, _ -> stretch.floatValue = value }
                }
            }
        }
    }

    LaunchedEffect(safeIndex) {
        if (!isDraggingRef[0] && abs(lensPos.floatValue - safeIndex.toFloat()) > 0.002f) {
            settleTo(safeIndex)
        }
    }

    val pillShape = remember { RoundedCornerShape(20.dp) }
    val thumbShape = remember { RoundedCornerShape(17.dp) }
    val pillGradient = remember(thumbColor) {
        Brush.verticalGradient(
            listOf(Color(0x38FFFFFF), Color(0x20FFFFFF))
        )
    }
    val pillBorder = remember {
        Brush.verticalGradient(
            listOf(Color(0x4DFFFFFF), Color(0x12FFFFFF), Color(0x22FFFFFF))
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(pillShape)
            .background(Color(0xEB1C1C1E))
            .border(0.6.dp, Color(0x24FFFFFF), pillShape)
            .pointerInput(items.size) {
                val padPx = with(density) { 3.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val innerW = (size.width - padPx * 2f).coerceAtLeast(1f)
                    val slotW = innerW / items.size

                    fun xToFraction(x: Float): Float =
                        (((x - padPx) / slotW) - 0.5f).coerceIn(0f, lastIndexF)

                    settleJobRef[0]?.cancel()
                    isDraggingRef[0] = true
                    var hasDragged = false
                    val startX = down.position.x
                    var lastSlot = xToFraction(startX).roundToInt().coerceIn(0, items.lastIndex)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            val targetSlot = if (hasDragged) {
                                lensPos.floatValue.roundToInt().coerceIn(0, items.lastIndex)
                            } else {
                                xToFraction(startX).roundToInt().coerceIn(0, items.lastIndex)
                            }
                            isDraggingRef[0] = false
                            settleTo(targetSlot)
                            if (targetSlot != currentSafeIndex) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnSelected(targetSlot)
                            }
                            break
                        }

                        val totalMove = abs(change.position.x - startX)
                        if (!hasDragged && totalMove > touchSlopPx) {
                            hasDragged = true
                            swell.floatValue = 1f
                        }
                        if (hasDragged) {
                            val dx = change.positionChange().x
                            val nextFrac = xToFraction(change.position.x)
                            lensPos.floatValue = nextFrac
                            val targetStretch = (abs(dx) / 85f).coerceIn(0f, 0.05f)
                            stretch.floatValue = stretch.floatValue * 0.45f + targetStretch * 0.55f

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
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / items.size
        val segmentWidthPx = with(density) { segmentWidth.toPx() }

        Box(
            modifier = Modifier
                .width(segmentWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = lensPos.floatValue * segmentWidthPx
                    scaleX = 1f + swell.floatValue * 0.02f + stretch.floatValue
                    scaleY = 1f + swell.floatValue * 0.02f
                }
                .clip(thumbShape)
                .background(pillGradient)
                .border(0.5.dp, pillBorder, thumbShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { index, label ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val proximity = (1f - abs(lensPos.floatValue - index)).coerceIn(0f, 1f)
                            val s = 0.96f + proximity * (0.06f + swell.floatValue * 0.04f)
                            scaleX = s
                            scaleY = s
                            alpha = 0.62f + proximity * 0.38f
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = (-0.1).sp,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * Authentic iOS Settings Inset Grouped Card (`16.dp` corner radius, `#1C1C1E` surface).
 */
@Composable
fun IosGroupedCard(
    modifier: Modifier = Modifier,
    containerColor: Color = StreamXSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, Color(0x18FFFFFF)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

/**
 * Uppercase subtle section footer/header label matching iOS Settings.
 */
@Composable
fun IosSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text.uppercase(),
        color = StreamXTextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.5.sp,
        modifier = modifier.padding(start = 16.dp, bottom = 7.dp, top = 2.dp)
    )
}

/**
 * Colored rounded-square icon badge characteristic of iOS Settings rows.
 */
@Composable
fun IosIconBadge(
    icon: ImageVector,
    tintColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        tintColor.copy(alpha = 0.95f),
                        tintColor
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Indented hairline divider matching iOS UITableView insetGrouped style.
 */
@Composable
fun IosInsetDivider(
    startIndent: Dp = 60.dp
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startIndent)
            .height(0.5.dp)
            .background(IosSeparatorHairline)
    )
}

/**
 * Authentic iOS UISwitch replica (green `#30D158` capsule with smooth sliding white thumb).
 */
@Composable
fun IosToggleSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = StreamXGreen
) {
    val haptics = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else Color(0xFF39393D),
        animationSpec = tween(200, easing = IosMotion.EaseOutIos),
        label = "ios_toggle_track"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "ios_toggle_thumb"
    )

    Box(
        modifier = modifier
            .width(51.dp)
            .height(31.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(27.dp)
                .shadow(3.dp, CircleShape, ambientColor = Color(0x44000000), spotColor = Color(0x44000000))
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/**
 * Standard iOS navigation/settings disclosure row.
 */
@Composable
fun IosSettingsRow(
    icon: ImageVector,
    iconBgColor: Color,
    title: String,
    value: String? = null,
    subtitle: String? = null,
    showChevron: Boolean = true,
    onClick: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .iosPressable(pressedScale = 0.99f, pressedAlpha = 0.75f) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIconBadge(icon = icon, tintColor = iconBgColor)

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = StreamXTextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.15).sp
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = StreamXTextMuted,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 15.sp
                )
            }
        }

        if (!value.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = value,
                color = StreamXTextSecondary,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (showChevron) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color(0x66EBEBF5),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Standard iOS Settings switch row with colored icon badge & native-feel capsule toggle.
 */
@Composable
fun IosSettingsSwitchRow(
    icon: ImageVector,
    iconBgColor: Color,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIconBadge(icon = icon, tintColor = iconBgColor)

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = StreamXTextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal,
                letterSpacing = (-0.15).sp
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = StreamXTextMuted,
                    fontSize = 12.sp,
                    lineHeight = 15.sp
                )
            }
        }

        IosToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

/**
 * Authentic iOS Large Title Navigation Header.
 */
@Composable
fun IosLargeTitleHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = StreamXTextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = StreamXTextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Small rounded translucent pill chip in iOS style.
 */
@Composable
fun IosGlassChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedBgColor: Color = Color.White,
    selectedTextColor: Color = Color.Black
) {
    val haptics = LocalHapticFeedback.current
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) selectedBgColor else StreamXSurfaceVariant.copy(alpha = 0.85f),
        animationSpec = tween(180),
        label = "chip_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (isSelected) selectedTextColor else StreamXTextPrimary,
        animationSpec = tween(180),
        label = "chip_text"
    )
    Box(
        modifier = modifier
            .height(34.dp)
            .iosPressable(pressedScale = 0.94f) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .clip(RoundedCornerShape(17.dp))
            .background(bgColor)
            .border(
                width = 0.5.dp,
                color = if (isSelected) Color.Transparent else Color(0x28FFFFFF),
                shape = RoundedCornerShape(17.dp)
            )
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = (-0.1).sp,
            maxLines = 1
        )
    }
}
