package com.example.ui.motion

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset

/**
 * ProMotion 120 Hz spring & easing system modeled after iOS UIKit / SwiftUI animations.
 * All motion uses GPU-composited properties (scale/alpha/translation) to avoid relayout jank.
 */
object IosMotion {
    // Classic iOS navigation push curve (fast out, velvety settle).
    val EaseOutIos = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
    val EaseInOutIos = CubicBezierEasing(0.32f, 0.72f, 0.0f, 1.0f)

    // Spring tuned for sliding pills, segmented controls & floating tab indicator.
    val PillSpring = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 460f
    )

    // Snappy spring for tactile card/button press feedback.
    val PressSpring = spring<Float>(
        dampingRatio = 0.75f,
        stiffness = 580f
    )

    // Fluid spring with subtle bounce for active tab icons.
    val IconBounceSpring = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 420f
    )

    // Smooth non-bouncy tween for iOS push/pop navigation.
    val PushDurationMs = 340
    val PopDurationMs = 300
    val TabFadeDurationMs = 210

    val IntOffsetTween = tween<IntOffset>(durationMillis = PushDurationMs, easing = EaseOutIos)
    val PopOffsetTween = tween<IntOffset>(durationMillis = PopDurationMs, easing = EaseOutIos)

    fun iosPushTransform(): ContentTransform {
        return (slideInHorizontally(animationSpec = IntOffsetTween) { width -> width } +
            fadeIn(animationSpec = tween(180, easing = EaseOutIos)))
            .togetherWith(
                slideOutHorizontally(animationSpec = IntOffsetTween) { width -> -(width * 0.28f).toInt() } +
                    fadeOut(animationSpec = tween(PushDurationMs, easing = EaseOutIos))
            )
    }

    fun iosPopTransform(): ContentTransform {
        return (slideInHorizontally(animationSpec = PopOffsetTween) { width -> -(width * 0.28f).toInt() } +
            fadeIn(animationSpec = tween(PopDurationMs, easing = EaseOutIos)))
            .togetherWith(
                slideOutHorizontally(animationSpec = PopOffsetTween) { width -> width } +
                    fadeOut(animationSpec = tween(220, easing = EaseOutIos))
            )
    }

    fun iosTabTransform(): ContentTransform {
        return (fadeIn(animationSpec = tween(TabFadeDurationMs, easing = EaseOutIos)) +
            scaleIn(initialScale = 0.98f, animationSpec = tween(TabFadeDurationMs, easing = EaseOutIos)))
            .togetherWith(
                fadeOut(animationSpec = tween(150, easing = EaseInOutIos)) +
                    scaleOut(targetScale = 1.015f, animationSpec = tween(150, easing = EaseInOutIos))
            )
    }

    fun iosModalPresentTransform(): ContentTransform {
        return (slideInVertically(animationSpec = tween(360, easing = EaseOutIos)) { h -> h } +
            fadeIn(animationSpec = tween(200)))
            .togetherWith(
                fadeOut(animationSpec = tween(280, easing = EaseOutIos)) +
                    scaleOut(targetScale = 0.94f, animationSpec = tween(320, easing = EaseOutIos))
            )
    }

    fun iosModalDismissTransform(): ContentTransform {
        return (fadeIn(animationSpec = tween(280, easing = EaseOutIos)) +
            scaleIn(initialScale = 0.94f, animationSpec = tween(300, easing = EaseOutIos)))
            .togetherWith(
                slideOutVertically(animationSpec = tween(300, easing = EaseOutIos)) { h -> h } +
                    fadeOut(animationSpec = tween(220))
            )
    }

    fun <T> AnimatedContentTransitionScope<T>.useTransform(transform: ContentTransform): ContentTransform = transform
}

/**
 * Adds authentic iOS tactile press feedback (subtle scale-down & dim on press)
 * executed entirely on the GPU render layer for locked 120 Hz performance.
 * Uses [MutableInteractionSource] so LazyRow/LazyColumn scrolling, D-pad, and TalkBack work naturally.
 */
fun Modifier.iosPressable(
    pressedScale: Float = 0.96f,
    pressedAlpha: Float = 0.88f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = IosMotion.PressSpring,
        label = "ios_press_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "ios_press_alpha"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * Applies only the GPU press scale/alpha when an existing clickable/focusable handles clicks.
 */
fun Modifier.iosPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
    pressedAlpha: Float = 0.90f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = IosMotion.PressSpring,
        label = "ios_press_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "ios_press_alpha"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}
