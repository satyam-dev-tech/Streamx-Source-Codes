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
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lagradost.cloudstream3.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private object StreamXSplashState {
    var hasPlayedColdStart = false
}

/**
 * Minimal, professional streaming-app opening animation played once per cold start.
 * Runs purely on GPU transforms/alpha and never blocks Home screen loading underneath.
 */
@Composable
fun StreamXSplashOverlay() {
    var visible by remember { mutableStateOf(!StreamXSplashState.hasPlayedColdStart) }
    if (!visible) return

    val overlayAlpha = remember { Animatable(1f) }
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.76f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkOffsetY = remember { Animatable(22f) }
    val accentWidthFraction = remember { Animatable(0f) }
    val glowScale = remember { Animatable(0.65f) }

    LaunchedEffect(Unit) {
        StreamXSplashState.hasPlayedColdStart = true

        launch {
            glowScale.animateTo(
                targetValue = 1.15f,
                animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }

        delay(170L)
        launch {
            wordmarkAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            )
        }
        launch {
            wordmarkOffsetY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
        launch {
            accentWidthFraction.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
            )
        }

        // Hold briefly so the brand mark lands cleanly, then dissolve smoothly into Home.
        delay(640L)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
        )
        visible = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(Color(0xFF06080D)),
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient midnight-blue radial glow behind emblem
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = glowScale.value
                    scaleY = glowScale.value
                }
        ) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x360A84FF),
                        Color(0x140A84FF),
                        Color.Transparent
                    ),
                    center = Offset(size.width / 2f, size.height * 0.46f),
                    radius = size.minDimension * 0.56f
                ),
                center = Offset(size.width / 2f, size.height * 0.46f),
                radius = size.minDimension * 0.56f
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Minimal StreamX launcher mark (S ribbon + electric-blue play chevron)
            Icon(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "StreamX",
                tint = Color.Unspecified,
                modifier = Modifier
                    .size(116.dp)
                    .graphicsLayer {
                        alpha = logoAlpha.value
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                    }
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Wordmark rise + fade
            Text(
                text = "StreamX",
                color = Color.White,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.4.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = wordmarkAlpha.value
                    translationY = wordmarkOffsetY.value
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Minimal electric-blue cinema hairline reveal
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(2.5.dp)
                    .graphicsLayer {
                        scaleX = accentWidthFraction.value
                        alpha = wordmarkAlpha.value
                    }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color(0x000A84FF),
                                Color(0xFF0A84FF),
                                Color(0xFFFFFFFF),
                                Color(0xFF0A84FF),
                                Color(0x000A84FF)
                            )
                        )
                    )
            )
        }
    }
}
