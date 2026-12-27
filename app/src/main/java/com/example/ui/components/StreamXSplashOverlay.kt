package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reusable razor-sharp minimal StreamX emblem (matches adaptive launcher icon & splash screen 1:1).
 */
@Composable
fun StreamXMinimalLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tint: Color = Color.White,
    accentTint: Color = Color(0xFFE8ECF4)
) {
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 100f
        val sy = this.size.height / 100f

        val sPath = Path().apply {
            moveTo(54f * sx, 27f * sy)
            cubicTo(54f * sx, 15f * sy, 16f * sx, 15f * sy, 16f * sx, 33f * sy)
            cubicTo(16f * sx, 48f * sy, 56f * sx, 52f * sy, 56f * sx, 67f * sy)
            cubicTo(56f * sx, 85f * sy, 18f * sx, 85f * sy, 18f * sx, 73f * sy)
        }
        drawPath(
            path = sPath,
            color = tint,
            style = Stroke(
                width = 9.2f * sx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        val playPath = Path().apply {
            moveTo(69f * sx, 36.5f * sy)
            lineTo(69f * sx, 63.5f * sy)
            lineTo(91f * sx, 50f * sy)
            close()
        }
        drawPath(path = playPath, color = accentTint, style = Fill)
        drawPath(
            path = playPath,
            color = accentTint,
            style = Stroke(width = 5.4f * sx, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )
    }
}

/**
 * 120 FPS pure OLED black professional startup animation for StreamX:
 * 1. Continuous minimal "S" ribbon stroke draws itself smoothly (PathMeasure)
 * 2. Soft monochrome radial bloom + precision Play triangle materialize
 * 3. Tight-tracked "StreamX" wordmark glides cleanly beneath the mark
 * 4. Seamless cinematic scale/fade reveal directly into the already-loaded HomeScreen
 *
 * Tap anywhere to skip instantly.
 */
@Composable
fun StreamXSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val easeOutExpo = remember { CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f) }
    val easeInOut = remember { CubicBezierEasing(0.32f, 0.72f, 0.0f, 1.0f) }

    val strokeProgress = remember { Animatable(0f) }
    val playAlpha = remember { Animatable(0f) }
    val playOffsetX = remember { Animatable(-8f) }
    val glowAlpha = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkShiftY = remember { Animatable(12f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        val animScale = runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        if (animScale <= 0f) {
            onFinished()
            return@LaunchedEffect
        }
        coroutineScope {
            // Phase 1: Crisp stroke draw-in
            launch {
                strokeProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 520, easing = easeOutExpo)
                )
            }
            // Phase 2: Ambient halo bloom
            launch {
                delay(180)
                glowAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 480, easing = easeOutExpo)
                )
            }
            // Phase 3: Play notch glides into place
            launch {
                delay(320)
                playAlpha.animateTo(1f, tween(durationMillis = 280, easing = easeOutExpo))
            }
            launch {
                delay(320)
                playOffsetX.animateTo(0f, tween(durationMillis = 320, easing = easeOutExpo))
            }
            // Phase 4: Minimal wordmark reveal
            launch {
                delay(420)
                wordmarkAlpha.animateTo(1f, tween(durationMillis = 340, easing = easeOutExpo))
            }
            launch {
                delay(420)
                wordmarkShiftY.animateTo(0f, tween(durationMillis = 380, easing = easeOutExpo))
            }
        }
        // Brief confident hold before revealing HomeScreen
        delay(260)
        coroutineScope {
            launch {
                exitScale.animateTo(1.06f, tween(durationMillis = 320, easing = easeInOut))
            }
            launch {
                exitAlpha.animateTo(0f, tween(durationMillis = 280, easing = easeInOut))
            }
        }
        onFinished()
    }

    val fullPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = exitAlpha.value
                scaleX = exitScale.value
                scaleY = exitScale.value
            }
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            ),
        contentAlignment = Alignment.Center
    ) {
        // Soft OLED ambient bloom behind logo mark
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = glowAlpha.value }
        ) {
            val r = size.minDimension * 0.42f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x26E8ECF4),
                        Color(0x0D9EB0D0),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    radius = r
                ),
                radius = r,
                center = Offset(size.width * 0.5f, size.height * 0.46f)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Canvas(modifier = Modifier.size(96.dp)) {
                val sx = size.width / 100f
                val sy = size.height / 100f

                fullPath.reset()
                fullPath.moveTo(54f * sx, 27f * sy)
                fullPath.cubicTo(54f * sx, 15f * sy, 16f * sx, 15f * sy, 16f * sx, 33f * sy)
                fullPath.cubicTo(16f * sx, 48f * sy, 56f * sx, 52f * sy, 56f * sx, 67f * sy)
                fullPath.cubicTo(56f * sx, 85f * sy, 18f * sx, 85f * sy, 18f * sx, 73f * sy)

                pathMeasure.setPath(fullPath, false)
                segmentPath.reset()
                pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = pathMeasure.length * strokeProgress.value,
                    destination = segmentPath,
                    startWithMoveTo = true
                )

                // Soft silver glow under stroke
                if (strokeProgress.value > 0.02f) {
                    drawPath(
                        path = segmentPath,
                        color = Color.White.copy(alpha = 0.14f),
                        style = Stroke(
                            width = 16f * sx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Crisp primary S ribbon
                drawPath(
                    path = segmentPath,
                    brush = Brush.verticalGradient(
                        listOf(Color.White, Color(0xFFDDE3EE))
                    ),
                    style = Stroke(
                        width = 9.2f * sx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Precision rounded Play triangle accent gliding into place
                val pAlpha = playAlpha.value
                if (pAlpha > 0.01f) {
                    val tx = playOffsetX.value * sx
                    withTransform({ translate(left = tx, top = 0f) }) {
                        val playPath = Path().apply {
                            moveTo(69f * sx, 36.5f * sy)
                            lineTo(69f * sx, 63.5f * sy)
                            lineTo(91f * sx, 50f * sy)
                            close()
                        }
                        val col = Color(0xFFE8ECF4).copy(alpha = pAlpha)
                        drawPath(path = playPath, color = col, style = Fill)
                        drawPath(
                            path = playPath,
                            color = col,
                            style = Stroke(width = 5.4f * sx, join = StrokeJoin.Round, cap = StrokeCap.Round)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "StreamX",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.graphicsLayer {
                    alpha = wordmarkAlpha.value
                    translationY = wordmarkShiftY.value
                }
            )
        }
    }
}
