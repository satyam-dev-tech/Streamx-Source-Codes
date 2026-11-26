package com.lagradost.cloudstream3.ui.home

import android.content.Context
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AmbientColors(val dominant: Color, val secondary: Color)

internal object StreamXAmbience {
    val baseline = AmbientColors(Color(0xFF202C3B), Color(0xFF171C26))
    private val palettes = LruCache<String, AmbientColors>(48)

    fun request(context: Context, url: String?, headers: Map<String, String>?) =
        ImageRequest.Builder(context).data(url).httpHeaders(
            NetworkHeaders.Builder().apply {
                headers.orEmpty().forEach { (name, value) -> this[name] = value }
            }.build()
        )

    suspend fun colors(context: Context, card: CatalogCard): AmbientColors {
        val url = card.posterUrl ?: return baseline
        val key = "${card.apiName}\u0000$url"
        return withContext(Dispatchers.Default) {
            palettes.get(key) ?: run {
                val image = (SingletonImageLoader.get(context).execute(
                    request(context, url, card.posterHeaders).size(96).allowHardware(false).build()
                ) as? SuccessResult)?.image ?: return@withContext baseline
                val extracted = Palette.from(image.toBitmap()).maximumColorCount(10).generate()
                val first = extracted.darkVibrantSwatch ?: extracted.dominantSwatch
                val second = extracted.darkMutedSwatch ?: extracted.mutedSwatch ?: first
                AmbientColors(
                    first?.let { Color(it.rgb) } ?: baseline.dominant,
                    second?.let { Color(it.rgb) } ?: baseline.secondary,
                ).also { palettes.put(key, it) }
            }
        }
    }
}
