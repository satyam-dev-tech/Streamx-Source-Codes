package com.lagradost.cloudstream3.ui.startup

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.PathParser
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.glass.GlassMotion
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

private val startedInProcess = AtomicBoolean()
private val letterEasing = CubicBezierEasing(.16f, 1f, .3f, 1f)

internal fun ComponentActivity.showStreamXIntroduction(content: View) {
    if (!startedInProcess.compareAndSet(false, true)) return
    val animatorsEnabled = if (Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled()
    else Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    if (!animatorsEnabled || GlassMotion.reduced(this)) return

    val container = findViewById<ViewGroup>(android.R.id.content) ?: return
    val previousAccessibility = content.importantForAccessibility
    val overlay = ComposeView(this)
    content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    overlay.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    overlay.isClickable = true
    if (Build.VERSION.SDK_INT >= 35) {
        overlay.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)
    }
    overlay.setContent {
        StreamXIntroduction {
            content.importantForAccessibility = previousAccessibility
            container.removeView(overlay)
        }
    }
    container.addView(
        overlay,
        FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
}

@Composable
private fun StreamXIntroduction(onComplete: () -> Unit) {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val firstFrame = withFrameNanos { it }
        while (time.floatValue < StreamXSplashTimeline.duration) {
            time.floatValue = withFrameNanos { (it - firstFrame) / 1_000_000f }
        }
        onComplete()
    }

    val silverPath = stringResource(R.string.streamx_silver_ribbon_path)
    val purplePath = stringResource(R.string.streamx_purple_ribbon_path)
    val backPath = stringResource(R.string.streamx_ribbon_back_path)
    val tagline = stringResource(R.string.streamx_tagline)
    Spacer(
        Modifier.fillMaxSize()
            .semantics { contentDescription = "StreamX" }
            .graphicsLayer {
                alpha = 1f - FastOutSlowInEasing.transform(StreamXSplashTimeline.fade(time.floatValue))
            }
            .drawWithCache {
                val purple = PathParser().parsePathString(purplePath).toPath()
                val silver = PathParser().parsePathString(silverPath).toPath().apply { fillType = PathFillType.EvenOdd }
                val back = PathParser().parsePathString(backPath).toPath()
                val taglinePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    textAlign = android.graphics.Paint.Align.CENTER
                    textSize = 36f
                    color = android.graphics.Color.WHITE
                }
                val letters = wordmarkPaths.map {
                    PathParser().parsePathString(it).toPath().apply { fillType = PathFillType.EvenOdd }
                }
                val purpleStart = Offset(402f, 425f)
                val silverStart = Offset(375f, 637f)
                val purpleMetal = Brush.linearGradient(
                    0f to Color(0xFFFEFCFF), .35f to Color(0xFF615573),
                    .56f to Color(0xFF5B1EA7), .81f to Color(0xFF8725FE), 1f to Color(0xFFDC67FF),
                    start = Offset(464f, 435f), end = Offset(773f, 841f),
                )
                val silverMetal = Brush.linearGradient(
                    0f to Color(0xFFA29AB9), .17f to Color(0xFFFFFAFF), .32f to Color(0xFFDFD0F9),
                    .57f to Color(0xFF59426D), 1f to Color(0xFF08070C),
                    start = Offset(379f, 739f), end = Offset(796f, 684f),
                )
                val backMetal = Brush.verticalGradient(listOf(Color(0xFF766591), Color(0xFF1C132E), Color(0xFF621CBB)),
                    485f, 878f)
                val wordmarkAccent = Brush.linearGradient(
                    listOf(Color(0xFFB737FF), Color(0xFF7130E8)),
                    start = Offset(812f, 831f), end = Offset(902f, 909f),
                )
                val sweep = Brush.linearGradient(
                    0f to Color.Transparent, .5f to Color.White, 1f to Color.Transparent,
                    start = Offset(0f, 0f), end = Offset(126f, 0f),
                )
                val edge = Stroke(2.2f)
                val artworkScale = min(size.width * .72f / 525f, size.height * .68f / 670f)
                val artworkCenter = Offset(size.width / 2, size.height / 2)
                onDrawBehind {
                    drawRect(Color.Black)
                    val elapsed = time.floatValue
                    translate(artworkCenter.x, artworkCenter.y) {
                        scale(artworkScale, artworkScale, pivot = Offset.Zero) {
                            translate(-640f, -640f) {
                                revealRibbon(silverStart, 0f, StreamXSplashTimeline.silverRibbon(elapsed)) {
                                    drawPath(silver, silverMetal)
                                    drawPath(silver, Color(0x38FFFFFF), style = edge)
                                }
                                revealRibbon(purpleStart, 0f, StreamXSplashTimeline.purpleRibbon(elapsed)) {
                                    drawPath(back, backMetal)
                                    drawPath(silver, silverMetal)
                                    drawPath(purple, purpleMetal)
                                    drawPath(purple, Color(0x42FFFFFF), style = edge)
                                }
                                letters.forEachIndexed { index, path ->
                                    val progress = letterEasing.transform(StreamXSplashTimeline.letter(elapsed, index))
                                    if (progress > 0f) {
                                        translate(top = 97f + 14f * (1f - progress)) {
                                            if (index == letters.lastIndex) drawPath(path, wordmarkAccent, progress)
                                            else drawPath(path, Color.White, alpha = progress)
                                        }
                                    }
                                }
                                taglinePaint.alpha = (StreamXSplashTimeline.tagline(elapsed) * 207f).toInt()
                                if (taglinePaint.alpha > 0) drawIntoCanvas {
                                    it.nativeCanvas.drawText(tagline, 640f, 1069f, taglinePaint)
                                }
                                val reflection = StreamXSplashTimeline.reflection(elapsed)
                                if (reflection > 0f && reflection < 1f) {
                                    clipPath(silver) {
                                        translate(left = 265f + 630f * reflection) {
                                            drawRect(sweep, topLeft = Offset(0f, 400f),
                                                size = androidx.compose.ui.geometry.Size(126f, 390f), alpha = .17f)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
    )
}

private fun DrawScope.revealRibbon(start: Offset, degrees: Float, progress: Float, render: DrawScope.() -> Unit) {
    if (progress <= 0f) return
    if (progress >= 1f) {
        render()
        return
    }
    rotate(degrees, start) {
        clipRect(-1_300f, -1_300f, start.x + 601f * FastOutSlowInEasing.transform(progress), 2_600f) {
            rotate(-degrees, start, render)
        }
    }
}

// Each outline stays in the same position on the reference's 1280 × 1280 artboard.
private val wordmarkPaths = listOf(
    "M448,846 L438,854 C432,846 421,842 407,842 C395,842 389,847 389,854 C389,862 402,864 416,868 C436,873 449,877 449,890 C449,903 436,910 414,910 C398,910 385,906 378,896 L388,888 C395,895 403,899 416,899 C429,899 438,896 438,890 C438,883 424,881 408,877 C387,872 379,866 379,854 C379,840 391,831 409,831 C426,831 441,836 448,846 Z",
    "M469,837 H480 V853 H498 V863 H480 V892 C480,899 487,901 498,897 V907 C479,914 469,905 469,895 V863 H458 V853 H469 Z",
    "M515,853 H526 V864 C533,854 541,851 552,852 V863 C538,861 527,869 527,883 V908 H515 Z",
    "M622,883 H570 C571,894 579,900 592,900 C602,900 610,897 615,892 L621,899 C614,907 604,910 591,910 C571,910 559,898 559,881 C559,864 572,852 591,852 C609,852 622,863 622,880 Z M571,875 H611 C609,866 602,861 591,861 C580,861 573,866 571,875 Z",
    "M636,861 C643,855 651,852 663,852 C681,852 690,861 690,877 V908 H679 V901 C674,907 666,910 656,910 C642,910 632,903 632,892 C632,880 642,874 659,874 H679 C679,866 673,862 662,862 C653,862 647,864 641,869 Z M679,882 H659 C650,882 643,886 643,892 C643,898 648,901 657,901 C668,901 679,895 679,885 Z",
    "M707,853 H718 V861 C723,855 730,852 739,852 C749,852 755,855 759,862 C765,855 772,852 783,852 C797,852 804,860 804,875 V908 H793 V877 C793,866 789,862 781,862 C769,862 761,869 761,881 V908 H750 V877 C750,867 745,862 737,862 C727,862 718,869 718,881 V908 H707 Z",
    "M812,832 H831 L857,860 L883,832 H902 L867,869 L902,908 H883 L857,879 L831,908 H812 L847,869 Z",
)
