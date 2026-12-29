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
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.lagradost.cloudstream3.USER_AGENT
import java.lang.ref.WeakReference

/**
 * Extracts cinematic dominant/vibrant colors from the active Home hero movie poster
 * and smoothly crossfades an ambient radial/vertical lighting glow behind the Home page.
 *
 * Zero-allocation animation loop: mutates a single reusable GradientDrawable & IntArray
 * and cancels obsolete in-flight Coil requests when posters change rapidly.
 */
object HomeAmbientLighting {
    private val DEFAULT_COLOR = Color.parseColor("#182848")
    private val colorCache = LruCache<String, Int>(64)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val argbEvaluator = ArgbEvaluator()
    private val hslBuffer = FloatArray(3)
    private val gradientColors = IntArray(4)

    private var glowDrawable: GradientDrawable? = null
    private var glowViewRef: WeakReference<View>? = null
    private var currentColor: Int = DEFAULT_COLOR
    private var activeUrl: String? = null
    private var activeAnimator: ValueAnimator? = null
    private var activeRequest: Disposable? = null

    fun attachGlowView(view: View?) {
        activeAnimator?.cancel()
        activeAnimator = null
        glowViewRef = view?.let { WeakReference(it) }
        if (view != null) {
            val drawable = glowDrawable ?: GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                fillGradientColors(currentColor)
            ).also { glowDrawable = it }
            fillGradientColors(currentColor)
            drawable.colors = gradientColors
            view.background = drawable
        }
    }

    fun clearGlowView(view: View?) {
        if (glowViewRef?.get() === view) {
            activeAnimator?.cancel()
            activeAnimator = null
            activeRequest?.dispose()
            activeRequest = null
            mainHandler.removeCallbacksAndMessages(null)
            glowViewRef = null
            glowDrawable = null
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
        activeRequest?.dispose()
        activeRequest = null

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
                    val bitmap = runCatching {
                        image.asDrawable(appCtx.resources).toBitmap(64, 96)
                    }.getOrNull() ?: return@target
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

        activeRequest = runCatching {
            SingletonImageLoader.get(appCtx).enqueue(request)
        }.getOrNull()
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
        ColorUtils.colorToHSL(color, hslBuffer)
        // Boost muted colors softly and keep luminance balanced so text stays sharp.
        hslBuffer[1] = hslBuffer[1].coerceIn(0.32f, 0.85f)
        hslBuffer[2] = hslBuffer[2].coerceIn(0.24f, 0.44f)
        return ColorUtils.HSLToColor(hslBuffer)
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
            duration = 750L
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

    private fun fillGradientColors(rgbColor: Int): IntArray {
        val r = Color.red(rgbColor)
        val g = Color.green(rgbColor)
        val b = Color.blue(rgbColor)
        gradientColors[0] = Color.argb(215, r, g, b)
        gradientColors[1] = Color.argb(145, r, g, b)
        gradientColors[2] = Color.argb(55, r, g, b)
        gradientColors[3] = Color.TRANSPARENT
        return gradientColors
    }

    private fun applyGradient(view: View, rgbColor: Int) {
        fillGradientColors(rgbColor)
        val drawable = glowDrawable
        if (drawable != null && view.background === drawable) {
            drawable.colors = gradientColors
            view.invalidate()
        } else {
            val fresh = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, gradientColors.copyOf())
            glowDrawable = fresh
            view.background = fresh
        }
    }
}
