package com.lagradost.cloudstream3.ui.home

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.lagradost.cloudstream3.USER_AGENT
import java.lang.ref.WeakReference

/**
 * Extracts cinematic dominant/vibrant colors from the active Home hero movie poster
 * and smoothly crossfades an ambient radial/vertical lighting glow behind the Home page.
 */
object HomeAmbientLighting {
    private val DEFAULT_COLOR = Color.parseColor("#182848")
    private val colorCache = LruCache<String, Int>(64)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val argbEvaluator = ArgbEvaluator()

    private var glowViewRef: WeakReference<View>? = null
    private var currentColor: Int = DEFAULT_COLOR
    private var activeUrl: String? = null
    private var activeAnimator: ValueAnimator? = null

    fun attachGlowView(view: View?) {
        activeAnimator?.cancel()
        activeAnimator = null
        glowViewRef = view?.let { WeakReference(it) }
        if (view != null) {
            applyGradient(view, currentColor)
        }
    }

    fun clearGlowView(view: View?) {
        if (glowViewRef?.get() === view) {
            activeAnimator?.cancel()
            activeAnimator = null
            glowViewRef = null
        }
    }

    fun updateForPoster(
        context: Context,
        posterUrl: String?,
        headers: Map<String, String>? = null
    ) {
        val url = posterUrl?.takeIf { it.isNotBlank() } ?: return
        if (url == activeUrl) return
        activeUrl = url

        colorCache.get(url)?.let { cached ->
            animateToColor(cached)
            return
        }

        val appCtx = context.applicationContext
        val request = ImageRequest.Builder(appCtx)
            .data(url)
            .size(96, 144)
            .allowHardware(false)
            .httpHeaders(NetworkHeaders.Builder().apply {
                this["User-Agent"] = USER_AGENT
                headers?.forEach { (k, v) -> this[k] = v }
            }.build())
            .target(
                onSuccess = { image ->
                    val bitmap = runCatching { image.asDrawable(appCtx.resources).toBitmap(64, 96) }.getOrNull()
                    if (bitmap == null) return@target
                    Palette.from(bitmap).maximumColorCount(12).generate { palette ->
                        val extracted = pickAmbientColor(palette)
                        colorCache.put(url, extracted)
                        if (activeUrl == url) {
                            mainHandler.post { animateToColor(extracted) }
                        }
                    }
                }
            )
            .build()

        runCatching {
            SingletonImageLoader.get(appCtx).enqueue(request)
        }
    }

    private fun pickAmbientColor(palette: Palette?): Int {
        if (palette == null) return DEFAULT_COLOR
        val raw = palette.getVibrantColor(
            palette.getLightVibrantColor(
                palette.getDarkVibrantColor(
                    palette.getDominantColor(
                        palette.getMutedColor(DEFAULT_COLOR)
                    )
                )
            )
        )
        return tuneForAmbientGlow(raw)
    }

    private fun tuneForAmbientGlow(color: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(color, hsl)
        // Boost muted colors softly and keep luminance balanced so text stays sharp.
        hsl[1] = hsl[1].coerceIn(0.32f, 0.85f)
        hsl[2] = hsl[2].coerceIn(0.24f, 0.44f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun animateToColor(targetColor: Int) {
        val view = glowViewRef?.get() ?: run {
            currentColor = targetColor
            return
        }
        activeAnimator?.cancel()
        val start = currentColor
        if (start == targetColor) {
            applyGradient(view, targetColor)
            return
        }
        activeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val v = glowViewRef?.get() ?: return@addUpdateListener
                val blended = argbEvaluator.evaluate(anim.animatedFraction, start, targetColor) as Int
                currentColor = blended
                applyGradient(v, blended)
            }
            start()
        }
    }

    private fun applyGradient(view: View, rgbColor: Int) {
        val r = Color.red(rgbColor)
        val g = Color.green(rgbColor)
        val b = Color.blue(rgbColor)
        val drawable = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(215, r, g, b),
                Color.argb(145, r, g, b),
                Color.argb(55, r, g, b),
                Color.TRANSPARENT
            )
        )
        view.background = drawable
    }
}
