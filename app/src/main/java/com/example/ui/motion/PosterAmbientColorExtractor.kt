package com.example.ui.motion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

data class AmbientPalette(
    val primary: Color,
    val secondary: Color
) {
    companion object {
        val Default = AmbientPalette(
            primary = Color(0xFF1D3557),
            secondary = Color(0xFF2D1B4E)
        )
    }
}

/**
 * Ultra-fast zero-dependency poster color extractor for dynamic homepage ambient lighting.
 * Samples a tiny 36x36 software bitmap from Coil's memory/disk cache on Dispatchers.Default
 * and caches the resulting vibrant duo-tone palette in a bounded LRU cache (max 128 entries).
 */
object PosterAmbientColorExtractor {

    private val cache = LruCache<String, AmbientPalette>(128)

    suspend fun extract(context: Context, imageUrl: String): AmbientPalette {
        if (imageUrl.isBlank()) return AmbientPalette.Default
        synchronized(cache) { cache.get(imageUrl) }?.let { return it }

        return withContext(Dispatchers.Default) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .size(36, 36)
                    .allowHardware(false)
                    .build()

                val result = context.imageLoader.execute(request)
                val bitmap: Bitmap? = if (result is SuccessResult) {
                    (result.drawable as? BitmapDrawable)?.bitmap
                } else {
                    null
                }
                if (bitmap == null || bitmap.width == 0 || bitmap.height == 0) {
                    return@withContext AmbientPalette.Default
                }

                // Bucket hues into 24 bins (15 deg each) weighted by saturation & mid-brightness
                val hueWeight = FloatArray(24)
                val hueR = FloatArray(24)
                val hueG = FloatArray(24)
                val hueB = FloatArray(24)
                val hsv = FloatArray(3)

                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

                var totalR = 0f
                var totalG = 0f
                var totalB = 0f
                var totalCount = 0

                for (p in pixels) {
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    android.graphics.Color.RGBToHSV(r, g, b, hsv)
                    val sat = hsv[1]
                    val value = hsv[2]
                    if (value < 0.14f || value > 0.96f) continue

                    totalR += r
                    totalG += g
                    totalB += b
                    totalCount++

                    if (sat < 0.18f) continue
                    val bin = ((hsv[0] / 360f) * 24f).toInt().coerceIn(0, 23)
                    val weight = sat * sat * (if (value in 0.28f..0.88f) 1.35f else 0.7f)
                    hueWeight[bin] += weight
                    hueR[bin] += r * weight
                    hueG[bin] += g * weight
                    hueB[bin] += b * weight
                }

                val bestBin = hueWeight.indices.maxByOrNull { hueWeight[it] } ?: -1
                val primary = if (bestBin >= 0 && hueWeight[bestBin] > 0.5f) {
                    val wt = hueWeight[bestBin]
                    boostColor(hueR[bestBin] / wt, hueG[bestBin] / wt, hueB[bestBin] / wt, targetValue = 0.62f, minSat = 0.52f)
                } else if (totalCount > 0) {
                    boostColor(totalR / totalCount, totalG / totalCount, totalB / totalCount, targetValue = 0.50f, minSat = 0.35f)
                } else {
                    AmbientPalette.Default.primary
                }

                // Choose a harmonious second hue at least 2 bins away from primary
                val secondBin = hueWeight.indices
                    .filter {
                        val diff = abs(it - bestBin)
                        diff >= 3 && diff <= 21
                    }
                    .maxByOrNull { hueWeight[it] } ?: -1

                val secondary = if (secondBin >= 0 && hueWeight[secondBin] > 0.35f) {
                    val wt = hueWeight[secondBin]
                    boostColor(hueR[secondBin] / wt, hueG[secondBin] / wt, hueB[secondBin] / wt, targetValue = 0.48f, minSat = 0.48f)
                } else {
                    // Subtle shifted harmonic fallback
                    val pHsv = FloatArray(3)
                    android.graphics.Color.colorToHSV(
                        android.graphics.Color.rgb(
                            (primary.red * 255).toInt(),
                            (primary.green * 255).toInt(),
                            (primary.blue * 255).toInt()
                        ),
                        pHsv
                    )
                    pHsv[0] = (pHsv[0] + 42f) % 360f
                    pHsv[1] = pHsv[1].coerceIn(0.45f, 0.78f)
                    pHsv[2] = 0.42f
                    Color(android.graphics.Color.HSVToColor(pHsv))
                }

                AmbientPalette(primary, secondary).also { synchronized(cache) { cache.put(imageUrl, it) } }
            } catch (_: Exception) {
                AmbientPalette.Default
            }
        }
    }

    private fun boostColor(r: Float, g: Float, b: Float, targetValue: Float, minSat: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255), hsv)
        hsv[1] = hsv[1].coerceIn(minSat, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.36f, targetValue)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}
