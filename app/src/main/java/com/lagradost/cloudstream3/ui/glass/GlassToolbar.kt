package com.lagradost.cloudstream3.ui.glass

import android.app.ActivityManager
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

internal class GlassToolbarDrag(private val scope: CoroutineScope) {
    var action by mutableStateOf<Int?>(null)
        private set
    private var displacement by mutableStateOf(Offset.Zero)
    private var returning by mutableStateOf(false)
    private var raw = Offset.Zero
    private var returnJob: Job? = null
    private val rebound = Animatable(Offset.Zero, Offset.VectorConverter)

    val offset: Offset get() = if (returning) rebound.value else displacement

    fun start(index: Int, horizontalLimit: Float, verticalLimit: Float) {
        val current = if (action == index) offset else Offset.Zero
        returnJob?.cancel()
        action = index
        returning = false
        displacement = current
        fun unresist(value: Float, limit: Float): Float =
            value / (1f - abs(value) / limit).coerceAtLeast(.05f)
        raw = Offset(unresist(current.x, horizontalLimit), unresist(current.y, verticalLimit))
    }

    fun move(delta: Offset, horizontalLimit: Float, verticalLimit: Float) {
        raw += delta
        displacement = Offset(
            raw.x / (1f + abs(raw.x) / horizontalLimit),
            raw.y / (1f + abs(raw.y) / verticalLimit),
        )
    }

    fun finish(index: Int, velocity: Offset) {
        if (action != index) return
        returnJob?.cancel()
        val from = offset
        returnJob = scope.launch {
            rebound.snapTo(from)
            returning = true
            rebound.animateTo(
                Offset.Zero,
                spring(dampingRatio = .73f, stiffness = 430f),
                initialVelocity = velocity,
            )
            displacement = Offset.Zero
            action = null
            returning = false
        }
    }
}

@Composable
internal fun rememberGlassToolbarDrag(): GlassToolbarDrag {
    val scope = rememberCoroutineScope()
    return remember(scope) { GlassToolbarDrag(scope) }
}

@Composable
internal fun GlassToolbar(
    scene: GraphicsLayer?,
    sceneOrigin: State<Offset>,
    tint: State<Color>,
    pressedAction: Int?,
    drag: GlassToolbarDrag,
    quality: GlassQuality,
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
        ((pressedAction ?: if (menuExpanded) 2 else 1) + .5f) / 4f,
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
        }.drawWithCache {
            val outline = Path()
            val resting = Path().apply {
                addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2f)))
            }
            val reflection = Brush.verticalGradient(
                listOf(Color(0x40E4F1FF), Color.Transparent, Color(0x223F6181)),
            )
            val edge = Stroke(.8.dp.toPx())
            val sideLimit = 12.dp.toPx()
            val verticalLimit = 24.dp.toPx()
            onDrawWithContent {
                if (size.width < size.height || size.height <= 0f) {
                    this@onDrawWithContent.drawContent()
                    return@onDrawWithContent
                }
                val movement = if (reduced) Offset.Zero else drag.offset
                val anchor = ((drag.action ?: 1) + .5f) / 4f
                val focalX = size.width * (if (rtl) 1f - anchor else anchor)
                val left = (focalX + movement.x - size.height / 2f).coerceIn(-sideLimit, 0f)
                val right = (focalX + movement.x + size.height / 2f)
                    .coerceIn(size.width, size.width + sideLimit)
                val radius = size.height / 2f
                val top = movement.y.coerceIn(-verticalLimit, 0f)
                val bottom = size.height + movement.y.coerceIn(0f, verticalLimit)
                val focus = (focalX + movement.x * .55f).coerceIn(left + radius, right - radius)
                val shape = if (movement == Offset.Zero) resting else {
                    outline.reset()
                    if (quality == GlassQuality.FLAGSHIP) {
                        outline.moveTo(left + radius, 0f)
                        outline.cubicTo(focus, 0f, focus - radius, top, focus, top)
                        outline.cubicTo(focus + radius, top, focus, 0f, right - radius, 0f)
                        outline.cubicTo(right - radius * .45f, 0f, right, radius * .45f, right, radius)
                        outline.cubicTo(right, radius * 1.55f, right - radius * .45f, size.height, right - radius, size.height)
                        outline.cubicTo(focus, size.height, focus + radius, bottom, focus, bottom)
                        outline.cubicTo(focus - radius, bottom, focus, size.height, left + radius, size.height)
                        outline.cubicTo(left + radius * .45f, size.height, left, radius * 1.55f, left, radius)
                        outline.cubicTo(left, radius * .45f, left + radius * .45f, 0f, left + radius, 0f)
                        outline.close()
                    } else {
                        outline.addRoundRect(RoundRect(left, top, right, bottom, CornerRadius(radius)))
                    }
                    outline
                }
                clipPath(shape) {
                    this@onDrawWithContent.drawContent()
                    val spill = Offset(-sideLimit, -verticalLimit)
                    val glassSize = androidx.compose.ui.geometry.Size(
                        size.width + sideLimit * 2, size.height + verticalLimit * 2,
                    )
                    drawRect(tint.value.copy(alpha = if (optics == null) .87f else .57f), spill, glassSize)
                    drawRect(reflection, spill, glassSize)
                }
                drawPath(shape, Color(0x6CE4F1FF), style = edge)
            }
        }) {
            if (scene != null && optics != null) {
                Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = optics }) {
                    val delta = sceneOrigin.value - origin
                    translate(delta.x, delta.y) { drawLayer(scene) }
                }
            }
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
    index: Int,
    drag: GlassToolbarDrag,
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
    val gestures = if (reduced) Modifier else Modifier.pointerInput(drag, index) {
        val tracker = VelocityTracker()
        val horizontalLimit = 27.dp.toPx()
        val verticalLimit = 23.dp.toPx()
        val speedLimit = 240.dp.toPx()
        detectDragGestures(
            onDragStart = {
                tracker.resetTracking()
                drag.start(index, horizontalLimit, verticalLimit)
            },
            onDrag = { change, movement ->
                tracker.addPosition(change.uptimeMillis, change.position)
                drag.move(movement, horizontalLimit, verticalLimit)
            },
            onDragEnd = {
                val velocity = tracker.calculateVelocity()
                drag.finish(index, Offset(
                    (velocity.x * .25f).coerceIn(-speedLimit, speedLimit),
                    (velocity.y * .25f).coerceIn(-speedLimit, speedLimit),
                ))
            },
            onDragCancel = { drag.finish(index, Offset.Zero) },
        )
    }
    Box(
        Modifier.size(48.dp).then(gestures).clickable(interaction, indication = null, role = Role.Button) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onClick()
        }.semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            if (!reduced && drag.action == index) {
                translationX = drag.offset.x
                translationY = drag.offset.y
            }
        }, contentAlignment = Alignment.Center) {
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
}
