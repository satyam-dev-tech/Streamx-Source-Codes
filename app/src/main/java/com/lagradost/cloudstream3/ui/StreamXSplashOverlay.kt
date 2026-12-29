package com.lagradost.cloudstream3.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private object StreamXSplashState {
    var hasPlayedColdStart = false
}

/**
 * Original minimal Aperture-X opening animation played once per cold start.
 * Dual sculpted diagonal light blades draw & lock together into the X prism mark,
 * followed by a soft cyan-indigo aura bloom and spaced STREAMX wordmark reveal.
 */
@Composable
fun StreamXSplashOverlay() {
    var visible by remember { mutableStateOf(!StreamXSplashState.hasPlayedColdStart) }
    if (!visible) return

    val overlayAlpha = remember { Animatable(1f) }
    val bladeOne = remember { Animatable(0f) }
    val bladeTwo = remember { Animatable(0f) }
    val lockScale = remember { Animatable(0.88f) }
    val glowAlpha = remember { Animatable(0f) }
    val wordAlpha = remember { Animatable(0f) }
    val wordSpacing = remember { Animatable(9f) }

    LaunchedEffect(Unit) {
        StreamXSplashState.hasPlayedColdStart = true

        launch {
            bladeOne.animateTo(
                1f,
                tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(110L)
            bladeTwo.animateTo(
                1f,
                tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(200L)
            glowAlpha.animateTo(
                1f,
                tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(360L)
            lockScale.animateTo(
                1f,
                tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(430L)
            wordAlpha.animateTo(
                1f,
                tween(durationMillis = 380, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(430L)
            wordSpacing.animateTo(
                4.2f,
                tween(durationMillis = 460, easing = FastOutSlowInEasing)
            )
        }

        delay(1080L)
        overlayAlpha.animateTo(
            0f,
            tween(durationMillis = 280, easing = FastOutSlowInEasing)
        )
        visible = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(Color(0xFF05060B)),
        contentAlignment = Alignment.Center
    ) {
        // Dual aurora indigo/cyan soft radial bloom (cached once per screen size)
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = glowAlpha.value }
                .let { mod ->
                    mod.then(
                        Modifier.drawWithCache {
                            val c1 = Offset(size.width * 0.62f, size.height * 0.42f)
                            val r1 = size.minDimension * 0.48f
                            val b1 = Brush.radialGradient(
                                colors = listOf(Color(0x3800D4FF), Color.Transparent),
                                center = c1,
                                radius = r1
                            )
                            val c2 = Offset(size.width * 0.38f, size.height * 0.54f)
                            val r2 = size.minDimension * 0.50f
                            val b2 = Brush.radialGradient(
                                colors = listOf(Color(0x3E5E5CE6), Color.Transparent),
                                center = c2,
                                radius = r2
                            )
                            onDrawBehind {
                                drawCircle(brush = b1, center = c1, radius = r1)
                                drawCircle(brush = b2, center = c2, radius = r2)
                            }
                        }
                    )
                }
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Animated dual-blade Aperture-X convergence canvas
            Canvas(
                modifier = Modifier
                    .size(92.dp)
                    .graphicsLayer {
                        scaleX = lockScale.value
                        scaleY = lockScale.value
                    }
            ) {
                val pad = size.minDimension * 0.14f
                val w = size.width
                val h = size.height
                val strokeW = size.minDimension * 0.165f

                // Blade 1: descending crisp white blade (\)
                val p1 = bladeOne.value
                if (p1 > 0.01f) {
                    val start = Offset(pad, pad)
                    val end = Offset(
                        pad + (w - 2 * pad) * p1,
                        pad + (h - 2 * pad) * p1
                    )
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.White, Color(0xFFD5E6FF)),
                            start = start,
                            end = Offset(w - pad, h - pad)
                        ),
                        start = start,
                        end = end,
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                }

                // Blade 2: ascending cyan -> indigo prism blade (/)
                val p2 = bladeTwo.value
                if (p2 > 0.01f) {
                    val s2 = Offset(w - pad, pad)
                    val e2 = Offset(
                        (w - pad) - (w - 2 * pad) * p2,
                        pad + (h - 2 * pad) * p2
                    )
                    // Subtle dark cut so the interlocking cross has clean depth
                    drawLine(
                        color = Color(0xFF05060B),
                        start = s2,
                        end = e2,
                        strokeWidth = strokeW + 9f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF00D4FF), Color(0xFF5E5CE6), Color.White),
                            start = s2,
                            end = Offset(pad, h - pad)
                        ),
                        start = s2,
                        end = e2,
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = "STREAMX",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = wordSpacing.value.sp,
                modifier = Modifier.graphicsLayer { alpha = wordAlpha.value }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(2.dp)
                    .graphicsLayer {
                        scaleX = wordAlpha.value
                        alpha = wordAlpha.value
                    }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF5E5CE6), Color(0xFF00D4FF), Color.White)
                        )
                    )
            )
        }
    }
}
