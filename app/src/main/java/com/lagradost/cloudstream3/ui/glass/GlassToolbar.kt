package com.lagradost.cloudstream3.ui.glass

import android.app.ActivityManager
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

@Composable
internal fun GlassToolbar(
    scene: GraphicsLayer?,
    sceneOrigin: State<Offset>,
    tint: State<Color>,
    content: @Composable RowScope.() -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var extent by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val density = LocalDensity.current.density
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
    Box(
        Modifier.clip(CircleShape).onGloballyPositioned {
            origin = it.positionInRoot()
            extent = it.size
        }
    ) {
        if (scene != null && optics != null) {
            Canvas(Modifier.matchParentSize().graphicsLayer { renderEffect = optics }) {
                val delta = sceneOrigin.value - origin
                translate(delta.x, delta.y) { drawLayer(scene) }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            drawRect(tint.value.copy(alpha = if (optics == null) .87f else .49f))
            drawRect(Brush.verticalGradient(listOf(Color(0x40E4F1FF), Color.Transparent, Color(0x223F6181))))
        }
        Row(Modifier.padding(horizontal = 3.dp), content = content)
        Canvas(Modifier.matchParentSize()) {
            val stroke = .8.dp.toPx()
            val inset = stroke / 2
            drawRoundRect(
                color = Color(0x6CE4F1FF),
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                style = Stroke(stroke),
            )
        }
    }
}

@Composable
internal fun GlassToolbarAction(label: String, reduced: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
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
                    drawCircle(glint, radius = radius, alpha = .23f * intensity)
                    drawCircle(Color(0xFFCAE9FF).copy(alpha = .24f * intensity),
                        radius = radius * (1f - .19f * intensity), style = stroke)
                }
            }
        })
        icon()
    }
}
