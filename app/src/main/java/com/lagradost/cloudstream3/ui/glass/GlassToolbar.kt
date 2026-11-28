package com.lagradost.cloudstream3.ui.glass

import android.app.ActivityManager
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.dp

@Composable
internal fun GlassToolbar(
    scene: GraphicsLayer?,
    sceneOrigin: State<Offset>,
    tint: State<Color>,
    pressedAction: Int?,
    menuExpanded: Boolean,
    reduced: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var extent by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val lowRam = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    val optics = remember(extent, density, lowRam, scene) {
        if (Build.VERSION.SDK_INT < 31 || scene == null || extent == IntSize.Zero) null
        else runCatching {
            val blur = android.graphics.RenderEffect.createBlurEffect(4 * density, 4 * density, Shader.TileMode.CLAMP)
            val effect = if (Build.VERSION.SDK_INT >= 33 && !lowRam) {
                val bounds = RectF(0f, 0f, extent.width.toFloat(), extent.height.toFloat())
                GlassRefraction(blur).apply { update(bounds, RectF(), 0f) }.effect
            } else blur
            effect.asComposeRenderEffect()
        }.getOrNull()
    }
    val tension by animateFloatAsState(
        if (pressedAction == null) 0f else 1f,
        if (reduced) snap() else spring(dampingRatio = .78f, stiffness = if (pressedAction == null) 450f else 850f),
        label = "toolbar tension",
    )
    val anchor by animateFloatAsState(
        ((pressedAction ?: if (menuExpanded) 2 else 1) + .5f) / 3f,
        if (reduced) snap() else spring(dampingRatio = .9f, stiffness = 650f),
        label = "toolbar touch position",
    )
    val pull by animateFloatAsState(
        if (menuExpanded) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = .78f, stiffness = 420f),
        label = "toolbar menu pull",
    )
    Box(Modifier.onGloballyPositioned {
        origin = it.positionInRoot()
        extent = it.size
    }) {
        Box(Modifier.matchParentSize().graphicsLayer {
            if (!reduced) {
                val focus = if (rtl) 1f - anchor else anchor
                val pressure = tension.coerceIn(-.12f, 1f)
                transformOrigin = TransformOrigin(1f - focus, .37f)
                scaleX = 1f + .041f * pressure
                scaleY = 1f - .075f * pressure + .13f * pull
            }
        }.clip(CircleShape)) {
            if (scene != null && optics != null) {
                Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = optics }) {
                    val delta = sceneOrigin.value - origin
                    translate(delta.x, delta.y) { drawLayer(scene) }
                }
            }
            Box(Modifier.matchParentSize().drawWithCache {
                val reflection = Brush.verticalGradient(
                    listOf(Color(0x40E4F1FF), Color.Transparent, Color(0x223F6181)),
                )
                val stroke = .8.dp.toPx()
                val inset = stroke / 2
                onDrawBehind {
                    drawRect(tint.value.copy(alpha = if (optics == null) .87f else .49f))
                    drawRect(reflection)
                    drawRoundRect(
                        color = Color(0x6CE4F1FF),
                        topLeft = Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                        style = Stroke(stroke),
                    )
                }
            })
        }
        Row(Modifier.padding(horizontal = 3.dp), content = content)
    }
}

@Composable
internal fun GlassToolbarMenu(
    expanded: Boolean,
    reduced: Boolean,
    background: Color,
    tint: State<Color>,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    val gap = with(LocalDensity.current) { 5.dp.roundToPx() }
    val position = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = if (layoutDirection == LayoutDirection.Ltr) {
                    anchorBounds.right - popupContentSize.width
                } else anchorBounds.left
                val below = anchorBounds.bottom + gap
                val y = if (below + popupContentSize.height <= windowSize.height) below
                else anchorBounds.top - popupContentSize.height - gap
                return IntOffset(
                    x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                    y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
                )
            }
        }
    }
    val ltr = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Ltr
    val origin = TransformOrigin(if (ltr) .91f else .09f, 0f)
    if (visibility.currentState || visibility.targetState || !visibility.isIdle) {
        Popup(
            popupPositionProvider = position,
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = expanded),
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = if (reduced) fadeIn(snap()) else fadeIn() + scaleIn(
                    spring(dampingRatio = .83f, stiffness = 580f), initialScale = .89f, transformOrigin = origin,
                ),
                exit = if (reduced) fadeOut(snap()) else fadeOut() + scaleOut(
                    spring(dampingRatio = .9f, stiffness = 700f), targetScale = .92f, transformOrigin = origin,
                ),
            ) {
                Surface(
                    modifier = Modifier.widthIn(min = 190.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = lerp(background, tint.value, .84f),
                    shadowElevation = 8.dp,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()), content = content)
                }
            }
        }
    }
}

@Composable
internal fun GlassToolbarAction(
    label: String,
    reduced: Boolean,
    onPressed: (Boolean) -> Unit,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val currentOnPressed by rememberUpdatedState(onPressed)
    LaunchedEffect(pressed) { currentOnPressed(pressed) }
    val pressure by animateFloatAsState(
        if (pressed) 1f else 0f,
        if (reduced) snap() else spring(dampingRatio = .72f, stiffness = 490f),
        label = "toolbar glass pressure",
    )
    val view = LocalView.current
    Box(
        Modifier.size(48.dp).clickable(interaction, indication = null, role = Role.Button) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onClick()
        }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val radius = size.minDimension * .36f
            val glint = Brush.radialGradient(listOf(Color.White, Color.Transparent), Offset(size.width / 2, size.height / 2), radius)
            val stroke = Stroke(.8.dp.toPx())
            onDrawBehind {
                val intensity = pressure.coerceIn(0f, 1f)
                if (intensity > .005f) {
                    drawCircle(glint, radius = radius, alpha = .22f * intensity)
                    drawOval(
                        Color(0xFFCAE9FF).copy(alpha = .34f * intensity),
                        topLeft = Offset(center.x - radius, center.y - radius * .78f),
                        size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 1.56f),
                        style = stroke,
                    )
                }
            }
        })
        icon()
    }
}
