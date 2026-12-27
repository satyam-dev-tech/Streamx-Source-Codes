package com.lagradost.cloudstream3.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.utils.DataStoreHelper
import kotlinx.coroutines.delay
import kotlin.math.abs

enum class HomeCategoryTab(val label: String) {
    FOR_YOU("For You"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    ANIME("Anime");

    fun matches(type: TvType?): Boolean = when (this) {
        FOR_YOU -> true
        MOVIES -> type == TvType.Movie || type == TvType.AnimeMovie
        TV_SHOWS -> type == TvType.TvSeries || type == TvType.AsianDrama ||
            type == TvType.Cartoon || type == TvType.Documentary || type == null
        ANIME -> type == TvType.Anime || type == TvType.AnimeMovie || type == TvType.OVA
    }
}

private fun TvType?.displayLabel(): String = when (this) {
    TvType.Movie -> "Movie"
    TvType.AnimeMovie -> "Anime Movie"
    TvType.TvSeries -> "TV Series"
    TvType.Anime -> "Anime"
    TvType.OVA -> "OVA"
    TvType.AsianDrama -> "Drama"
    TvType.Cartoon -> "Cartoon"
    TvType.Documentary -> "Documentary"
    else -> "Featured"
}

/**
 * Pixel-accurate StreamX Home header matching the user's reference design:
 * - Top bar: S▸ circular logo + StreamX wordmark + Search / Downloads / Extensions glass buttons
 * - Segmented glass category switcher: For You | Movies | TV Shows | Anime
 * - 3-card peeking horizontal poster carousel with auto-rotation & dynamic ambient glow
 * - Centered Title, Type subtitle, solid white Play pill, circular glass Bookmark button, and dot indicator
 */
@Composable
fun StreamXHomeHero(
    items: List<SearchResponse>,
    selectedTab: HomeCategoryTab,
    onSelectTab: (HomeCategoryTab) -> Unit,
    onSearchClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onExtensionsClick: () -> Unit,
    onPosterClick: (SearchResponse) -> Unit,
    onPlayClick: (SearchResponse) -> Unit,
    onBookmarkClick: (SearchResponse, () -> Unit) -> Unit,
    onHeroFocused: (SearchResponse) -> Unit
) {
    val context = LocalContext.current
    val displayItems = remember(items, selectedTab) {
        val filtered = items.filter { selectedTab.matches(it.type) }
        (if (filtered.isNotEmpty()) filtered else items).take(8)
    }

    var bookmarkTick by remember { mutableStateOf(0) }

    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val statusBarTopPadding = remember(view, density) {
        val insetPx = androidx.core.view.ViewCompat.getRootWindowInsets(view)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
        val resPx = if (insetPx > 0) insetPx else {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0
        }
        with(density) { resPx.toDp() }.coerceAtLeast(28.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = statusBarTopPadding + 8.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 1. Top Header Bar (S▸ StreamX   [Search] [Downloads] [Extensions])
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Minimal circular S▸ crystal Liquid Glass logo badge
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x360C1220))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x2EFFFFFF), Color(0x10FFFFFF), Color(0x1EFFFFFF))
                        )
                    )
                    .border(
                        width = 0.95.dp,
                        brush = Brush.linearGradient(
                            listOf(Color(0xCCFFFFFF), Color(0x30FFFFFF), Color(0x99FFFFFF))
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "S",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_play_arrow_24),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = "StreamX",
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )

            Spacer(modifier = Modifier.weight(1f))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroCircleIconButton(
                    iconRes = R.drawable.search_icon,
                    contentDescription = "Search",
                    onClick = onSearchClick
                )
                HeroCircleIconButton(
                    iconRes = R.drawable.netflix_download,
                    contentDescription = "Downloads",
                    onClick = onDownloadsClick
                )
                HeroCircleIconButton(
                    iconRes = R.drawable.ic_streamx_grid,
                    contentDescription = "Extensions & Repos",
                    onClick = onExtensionsClick
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 2. Crystal-Clear Liquid Glass Segmented Switcher (For You | Movies | TV Shows | Anime)
        val segShape = RoundedCornerShape(percent = 50)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(42.dp)
                .clip(segShape)
                .background(Color(0x360C1220))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x28FFFFFF), Color(0x0EFFFFFF), Color(0x1AFFFFFF))
                    )
                )
                .border(
                    width = 0.9.dp,
                    brush = Brush.horizontalGradient(
                        0.0f to Color(0xCCFFFFFF),
                        0.20f to Color(0x48FFFFFF),
                        0.50f to Color(0x28FFFFFF),
                        0.80f to Color(0x48FFFFFF),
                        1.0f to Color(0xCCFFFFFF)
                    ),
                    shape = segShape
                )
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HomeCategoryTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) Color(0x36FFFFFF) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "tab_pill_bg"
                )
                val borderAlpha = if (isSelected) 0.55f else 0f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(segShape)
                        .background(pillColor)
                        .border(0.75.dp, Color.White.copy(alpha = borderAlpha), segShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectTab(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (isSelected) Color.White else Color(0xCCFFFFFF),
                        fontSize = 12.5.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        if (displayItems.isEmpty()) {
            Spacer(modifier = Modifier.height(220.dp))
            return@Column
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. Peeking 3-Card Horizontal Poster Carousel
        val pagerState = rememberPagerState(
            initialPage = 0,
            pageCount = { displayItems.size }
        )

        LaunchedEffect(selectedTab, displayItems.size) {
            if (pagerState.currentPage >= displayItems.size) {
                pagerState.scrollToPage(0)
            }
        }

        // Auto-rotate featured hero posters every 3.2s (pauses while user touches/drags!)
        LaunchedEffect(displayItems.size) {
            if (displayItems.size <= 1) return@LaunchedEffect
            while (true) {
                delay(3_200L)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % displayItems.size
                    pagerState.animateScrollToPage(
                        page = next,
                        animationSpec = tween(
                            durationMillis = 520,
                            easing = androidx.compose.animation.core.FastOutSlowInEasing
                        )
                    )
                }
            }
        }

        val currentItem = displayItems.getOrNull(pagerState.currentPage) ?: displayItems.first()

        // Drive dynamic ambient lighting + silent detail cache pre-warming!
        LaunchedEffect(currentItem.url) {
            HomeAmbientLighting.updateForPoster(
                context = context,
                posterUrl = currentItem.posterUrl,
                headers = currentItem.posterHeaders
            )
            onHeroFocused(currentItem)
        }

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 78.dp),
            pageSpacing = 14.dp,
            beyondViewportPageCount = 2,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val item = displayItems[page]
            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
            val closeness = 1f - abs(pageOffset)
            val scale = 0.89f + (0.11f * closeness)
            val alpha = 0.58f + (0.42f * closeness)

            val headers = remember(item.posterHeaders) {
                NetworkHeaders.Builder().apply {
                    this["User-Agent"] = USER_AGENT
                    item.posterHeaders?.forEach { (k, v) -> this[k] = v }
                }.build()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF161618))
                    .border(0.85.dp, Color(0x28FFFFFF), RoundedCornerShape(22.dp))
                    .clickable { onPosterClick(item) }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.posterUrl)
                        .httpHeaders(headers)
                        .crossfade(220)
                        .build(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Title + Type Subtitle
        Text(
            text = currentItem.name,
            color = Color.White,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            letterSpacing = (-0.4).sp,
            modifier = Modifier.padding(horizontal = 24.dp)
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = currentItem.type.displayLabel(),
            color = Color(0xFFA8A8B2),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 5. White "▸ Play" Pill + Circular Glass Bookmark Button
        val isSaved = remember(currentItem.url, bookmarkTick) {
            runCatching {
                DataStoreHelper.getResultWatchState(searchResponseWatchId(currentItem)) != WatchType.NONE
            }.getOrDefault(false)
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(Color.White)
                    .clickable { onPlayClick(currentItem) }
                    .padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_baseline_play_arrow_24),
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Play",
                    color = Color.Black,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0x360C1220))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x2EFFFFFF), Color(0x10FFFFFF), Color(0x1EFFFFFF))
                        )
                    )
                    .border(
                        width = 0.95.dp,
                        brush = Brush.linearGradient(
                            listOf(Color(0xCCFFFFFF), Color(0x30FFFFFF), Color(0x99FFFFFF))
                        ),
                        shape = CircleShape
                    )
                    .clickable {
                        onBookmarkClick(currentItem) { bookmarkTick++ }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        if (isSaved) R.drawable.ic_streamx_bookmark_filled
                        else R.drawable.ic_streamx_bookmark_outline
                    ),
                    contentDescription = "Save to Library",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 6. Elongated Pill Pagination Dots
        val dotCount = displayItems.size.coerceAtMost(5)
        val activeDot = pagerState.currentPage % dotCount
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 0 until dotCount) {
                val active = i == activeDot
                val w by animateDpAsState(
                    targetValue = if (active) 22.dp else 5.dp,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 450f),
                    label = "hero_dot_w"
                )
                Box(
                    modifier = Modifier
                        .height(4.5.dp)
                        .width(w)
                        .clip(CircleShape)
                        .background(if (active) Color.White else Color(0x55FFFFFF))
                )
            }
        }
    }
}

@Composable
private fun HeroCircleIconButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(39.dp)
            .clip(CircleShape)
            .background(Color(0x360C1220))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x2EFFFFFF), Color(0x10FFFFFF), Color(0x1EFFFFFF))
                )
            )
            .border(
                width = 0.9.dp,
                brush = Brush.linearGradient(
                    listOf(Color(0xCCFFFFFF), Color(0x30FFFFFF), Color(0x99FFFFFF))
                ),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(19.dp)
        )
    }
}

internal fun searchResponseWatchId(item: SearchResponse): Int {
    return item.id ?: run {
        val mainUrl = com.lagradost.cloudstream3.APIHolder.getApiFromNameNull(item.apiName)?.mainUrl ?: ""
        item.url.replace(mainUrl, "").replace("/", "").hashCode()
    }
}
