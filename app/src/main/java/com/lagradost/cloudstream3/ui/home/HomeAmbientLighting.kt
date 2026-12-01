package com.lagradost.cloudstream3.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

internal fun ambientStrength(index: Int, offset: Int, heroHeight: Int): Float {
    if (index != 0) return 0f
    val remaining = (1f - offset.coerceAtLeast(0) / heroHeight.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    return remaining * remaining * (3f - 2f * remaining)
}

@Composable
internal fun HomeAmbientLighting(
    color: State<Color>,
    secondary: State<Color>,
    background: Color,
    artwork: ImageRequest?,
    scroll: LazyListState,
    reduced: Boolean,
    scene: GraphicsLayer?,
    onOrigin: (Offset) -> Unit,
) {
    fun strength(): Float {
        val hero = scroll.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
        return ambientStrength(scroll.firstVisibleItemIndex, scroll.firstVisibleItemScrollOffset, hero?.size ?: 1)
    }

    val capture = if (scene == null) Modifier else Modifier.drawWithContent {
        scene.record { this@drawWithContent.drawContent() }
        drawLayer(scene)
    }

    Box(Modifier.fillMaxSize()) {
        // The toolbar samples lighting only. Artwork takes its own path to the screen.
        Box(Modifier.fillMaxSize().onGloballyPositioned { if (scene != null) onOrigin(it.positionInRoot()) }
            .then(capture).drawWithCache {
            val vertical = Brush.verticalGradient(
                0f to Color.White.copy(alpha = .38f),
                .42f to Color.White.copy(alpha = .27f),
                .75f to Color.White.copy(alpha = .09f),
                1f to Color.Transparent,
            )
            val halo = Brush.radialGradient(
                listOf(Color.White.copy(alpha = .22f), Color.White.copy(alpha = .085f), Color.Transparent),
                center = Offset(size.width * .51f, size.height * .30f),
                radius = maxOf(size.width * .87f, size.height * .56f).coerceAtMost(size.height * .65f),
            )
            var lastPrimary = Color.Unspecified
            var lastAccent = Color.Unspecified
            var primaryFilter: ColorFilter? = null
            var accentFilter: ColorFilter? = null
            onDrawBehind {
                drawRect(background)
                val glow = strength()
                if (glow > .001f) {
                    val primary = color.value
                    val accent = secondary.value
                    if (primary != lastPrimary) {
                        lastPrimary = primary
                        primaryFilter = ColorFilter.tint(primary, BlendMode.SrcIn)
                    }
                    if (accent != lastAccent) {
                        lastAccent = accent
                        accentFilter = ColorFilter.tint(accent, BlendMode.SrcIn)
                    }
                    drawRect(vertical, alpha = glow, colorFilter = primaryFilter)
                    drawRect(halo, alpha = glow, colorFilter = accentFilter)
                }
            }
        })
        Crossfade(artwork, Modifier.fillMaxSize(), if (reduced) snap() else tween(530), label = "ambient artwork") { request ->
            if (request != null) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = .42f * strength()
                }.drawWithCache {
                    val mask = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = .44f),
                        .27f to Color.White,
                        .49f to Color.White.copy(alpha = .72f),
                        .69f to Color.White.copy(alpha = .23f),
                        .9f to Color.Transparent,
                        1f to Color.Transparent,
                    )
                    val feather = Brush.radialGradient(
                        listOf(Color.White, Color.White.copy(alpha = .72f), Color.Transparent),
                        center = Offset(size.width * .5f, size.height * .34f),
                        radius = maxOf(size.width, size.height * .62f),
                    )
                    onDrawWithContent {
                        drawContent()
                        drawRect(mask, blendMode = BlendMode.DstIn)
                        drawRect(feather, blendMode = BlendMode.DstIn)
                    }
                }) {
                    AsyncImage(
                        request, null, Modifier.fillMaxSize()
                            .blur(30.dp, BlurredEdgeTreatment.Unbounded),
                        contentScale = ContentScale.Crop,
                        alignment = androidx.compose.ui.Alignment.TopCenter,
                    )
                }
            }
        }
    }
}
