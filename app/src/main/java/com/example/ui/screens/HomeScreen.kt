package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.StreamXApp
import com.example.data.local.BookmarkEntity
import com.example.extension.HomeCatalog
import com.example.extension.ProviderState
import com.example.model.ContentType
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.ui.components.ContentSectionHeader
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.HorizontalMediaRow
import com.example.ui.components.IosSegmentedControl
import com.example.ui.components.StreamXHeader
import com.example.ui.motion.AmbientPalette
import com.example.ui.motion.IosMotion
import com.example.ui.motion.PosterAmbientColorExtractor
import com.example.ui.motion.iosPressable
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGlassBorderBrush
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onNavigateToDetails: (String) -> Unit,
    onPlayMedia: (MediaItem, Episode, List<StreamSource>, Long) -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToExtensions: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToDownloads: (() -> Unit)? = null,
    isActive: Boolean = true
) {
    val app = StreamXApp.instance
    val coroutineScope = rememberCoroutineScope()
    var homeCatalog by remember { mutableStateOf(app.extensionManager.getCachedHomeCatalogOrNull()) }
    var isLoading by remember { mutableStateOf(homeCatalog == null) }

    val providerStatuses by app.extensionManager.providerStatuses
        .collectAsState(initial = emptyMap())
    val registeredProviderCount = providerStatuses.values.count {
        it.state == ProviderState.REGISTERED && it.isSearchable
    }

    val watchHistory by app.database.watchHistoryDao().getAllHistory()
        .collectAsState(initial = emptyList())

    val bookmarks by app.database.bookmarkDao().getAllBookmarks()
        .collectAsState(initial = emptyList())
    val bookmarkedIds = remember(bookmarks) { bookmarks.map { it.mediaId }.toSet() }

    val context = LocalContext.current
    val categories = remember { listOf("For You", "Movies", "TV Shows", "Anime") }
    var selectedCategoryIndex by remember { mutableIntStateOf(0) }

    // Dynamic ambient lighting synced to the active auto-advancing hero poster
    var activeHeroPosterUrl by remember { mutableStateOf("") }
    var ambientPalette by remember { mutableStateOf(AmbientPalette.Default) }

    LaunchedEffect(activeHeroPosterUrl, isActive) {
        if (isActive && activeHeroPosterUrl.isNotBlank()) {
            ambientPalette = PosterAmbientColorExtractor.extract(context, activeHeroPosterUrl)
        }
    }

    val animatedAmbientPrimary by animateColorAsState(
        targetValue = ambientPalette.primary,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "home_ambient_primary"
    )
    val animatedAmbientSecondary by animateColorAsState(
        targetValue = ambientPalette.secondary,
        animationSpec = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
        label = "home_ambient_secondary"
    )

    LaunchedEffect(registeredProviderCount) {
        if (homeCatalog == null) isLoading = true
        val fetched = app.extensionManager.getAggregatedHomeCatalog()
        homeCatalog = fetched
        isLoading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
    ) {
        // Scoped ambient glow strictly to top hero zone — eliminates full-screen GPU fill-rate stalls!
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(480.dp)
                .drawWithCache {
                    val primaryBrush = Brush.radialGradient(
                        colors = listOf(
                            animatedAmbientPrimary.copy(alpha = 0.42f),
                            animatedAmbientPrimary.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.25f, size.height * 0.40f),
                        radius = size.width * 0.95f
                    )
                    val secondaryBrush = Brush.radialGradient(
                        colors = listOf(
                            animatedAmbientSecondary.copy(alpha = 0.34f),
                            animatedAmbientSecondary.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.80f, size.height * 0.52f),
                        radius = size.width * 0.85f
                    )
                    onDrawBehind {
                        drawRect(brush = primaryBrush)
                        drawRect(brush = secondaryBrush)
                    }
                }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            StreamXHeader(
                onSearchClick = onNavigateToSearch,
                onExtensionsClick = onNavigateToExtensions,
                onDownloadsClick = onNavigateToDownloads
            )

            // Authentic iOS Sliding Segmented Control
            IosSegmentedControl(
                items = categories,
                selectedIndex = selectedCategoryIndex,
                onItemSelected = { selectedCategoryIndex = it },
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(34.dp)
                )
            }
        } else {
            val catalog = homeCatalog
            if (catalog == null || catalog.isEmpty) {
                EmptyHomeState(
                    registeredProviderCount = registeredProviderCount,
                    onOpenExtensions = onNavigateToExtensions
                )
            } else {
                AnimatedContent(
                    targetState = selectedCategoryIndex,
                    transitionSpec = {
                        fadeIn(tween(220, easing = IosMotion.EaseOutIos))
                            .togetherWith(fadeOut(tween(140)))
                    },
                    label = "home_category_transition"
                ) { tabIndex ->
                    val heroItems = remember(catalog, tabIndex) {
                        when (tabIndex) {
                            1 -> (catalog.featured.filter { it.type == ContentType.MOVIE } + catalog.popularMovies).distinctBy { it.id }.take(5)
                            2 -> (catalog.featured.filter { it.type == ContentType.TV_SERIES } + catalog.popularTvShows).distinctBy { it.id }.take(5)
                            3 -> (catalog.featured.filter { it.type == ContentType.ANIME } + catalog.anime).distinctBy { it.id }.take(5)
                            else -> catalog.featured
                        }.ifEmpty { catalog.featured }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 112.dp)
                    ) {
                        if (heroItems.isNotEmpty()) {
                            item(key = "hero_$tabIndex") {
                                FeaturedHeroSection(
                                    items = heroItems,
                                    accentColor = animatedAmbientPrimary,
                                    isActive = isActive,
                                    onActivePosterChanged = { url -> activeHeroPosterUrl = url },
                                    isBookmarked = { id -> bookmarkedIds.contains(id) },
                                    onToggleBookmark = { item ->
                                        coroutineScope.launch {
                                            if (bookmarkedIds.contains(item.id)) {
                                                app.database.bookmarkDao().deleteBookmark(item.id)
                                            } else {
                                                app.database.bookmarkDao().insertBookmark(
                                                    BookmarkEntity(
                                                        mediaId = item.id,
                                                        title = item.title,
                                                        posterUrl = item.posterUrl,
                                                        type = item.type.name,
                                                        rating = item.rating,
                                                        releaseYear = item.releaseYear
                                                    )
                                                )
                                            }
                                        }
                                    },
                                    onPlayClick = { item ->
                                        val episode = item.episodes.firstOrNull()
                                        if (episode == null) {
                                            onNavigateToDetails(item.id)
                                        } else {
                                            val cached = episode.streamSources.ifEmpty {
                                                app.extensionManager.getCachedSources(item.id, episode.id)
                                            }
                                            onPlayMedia(item, episode, cached, 0L)
                                        }
                                    },
                                    onDetailsClick = { onNavigateToDetails(it.id) }
                                )
                            }
                        }

                        if (watchHistory.isNotEmpty() && tabIndex == 0) {
                            item(key = "continue_watching") {
                                Spacer(modifier = Modifier.height(22.dp))
                                ContentSectionHeader(
                                    title = "Continue Watching",
                                    actionLabel = "Clear",
                                    onActionClick = {
                                        coroutineScope.launch {
                                            app.database.watchHistoryDao().clearAllHistory()
                                        }
                                    }
                                )

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(watchHistory, key = { it.mediaId }) { history ->
                                        ContinueWatchingCard(
                                            history = history,
                                            onClick = { onNavigateToDetails(history.mediaId) }
                                        )
                                    }
                                }
                            }
                        }

                        when (tabIndex) {
                            0 -> {
                                item {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    HorizontalMediaRow(
                                        title = "Trending Now",
                                        items = catalog.trending,
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                                item {
                                    Spacer(modifier = Modifier.height(16.dp))
                                    HorizontalMediaRow(
                                        title = "Popular Movies",
                                        items = catalog.popularMovies,
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                                if (catalog.popularTvShows.isNotEmpty()) {
                                    item {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        HorizontalMediaRow(
                                            title = "TV Series & Originals",
                                            items = catalog.popularTvShows,
                                            onItemClick = { onNavigateToDetails(it.id) },
                                            onSeeAllClick = onNavigateToDiscover
                                        )
                                    }
                                }
                                if (catalog.anime.isNotEmpty()) {
                                    item {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        HorizontalMediaRow(
                                            title = "Anime & Animation",
                                            items = catalog.anime,
                                            onItemClick = { onNavigateToDetails(it.id) },
                                            onSeeAllClick = onNavigateToDiscover
                                        )
                                    }
                                }
                                if (catalog.documentaries.isNotEmpty()) {
                                    item {
                                        Spacer(modifier = Modifier.height(16.dp))
                                        HorizontalMediaRow(
                                            title = "Documentaries",
                                            items = catalog.documentaries,
                                            onItemClick = { onNavigateToDetails(it.id) },
                                            onSeeAllClick = onNavigateToDiscover
                                        )
                                    }
                                }
                                item {
                                    Spacer(modifier = Modifier.height(16.dp))
                                    HorizontalMediaRow(
                                        title = "Recently Added",
                                        items = catalog.recentlyAdded,
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                            }
                            1 -> {
                                item {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    HorizontalMediaRow(
                                        title = "Popular Movies",
                                        items = catalog.popularMovies,
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                                item {
                                    Spacer(modifier = Modifier.height(16.dp))
                                    HorizontalMediaRow(
                                        title = "Trending Movies",
                                        items = catalog.trending.filter { it.type == ContentType.MOVIE }.ifEmpty { catalog.popularMovies.reversed() },
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                            }
                            2 -> {
                                item {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    HorizontalMediaRow(
                                        title = "Top TV Series",
                                        items = catalog.popularTvShows.ifEmpty { catalog.trending },
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                                item {
                                    Spacer(modifier = Modifier.height(16.dp))
                                    HorizontalMediaRow(
                                        title = "Recently Updated",
                                        items = catalog.recentlyAdded.filter { it.type == ContentType.TV_SERIES }.ifEmpty { catalog.recentlyAdded },
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                            }
                            3 -> {
                                item {
                                    Spacer(modifier = Modifier.height(18.dp))
                                    HorizontalMediaRow(
                                        title = "Top Anime & Animation",
                                        items = catalog.anime.ifEmpty { catalog.trending },
                                        onItemClick = { onNavigateToDetails(it.id) },
                                        onSeeAllClick = onNavigateToDiscover
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun EmptyHomeState(
    registeredProviderCount: Int,
    onOpenExtensions: () -> Unit
) {
    var showHowItWorksDialog by remember { mutableStateOf(false) }

    if (showHowItWorksDialog) {
        AlertDialog(
            onDismissRequest = { showHowItWorksDialog = false },
            shape = RoundedCornerShape(22.dp),
            confirmButton = {
                Button(
                    onClick = { showHowItWorksDialog = false },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IosBlue, contentColor = Color.White)
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            },
            title = {
                Text("How Extensions Work", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Text(
                    "StreamX does not host media content. Repositories provide community extensions and providers.\n\nOnce you add a repository URL and install extensions, available movies and TV shows will appear in your catalog.",
                    color = StreamXTextSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            containerColor = StreamXSurface
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(StreamXSurface)
                .border(0.5.dp, Color(0x22FFFFFF), RoundedCornerShape(24.dp))
                .padding(28.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(IosBlue.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Extension,
                    contentDescription = null,
                    tint = IosBlue,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = if (registeredProviderCount == 0) "Welcome to StreamX" else "No Content Available",
                color = StreamXTextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (registeredProviderCount == 0) {
                    "Add an extension repository to start streaming movies, series, and anime."
                } else {
                    "$registeredProviderCount provider(s) are registered but returned no catalog items. Check Extensions or add another repository."
                },
                color = StreamXTextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenExtensions,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(22.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text("Add Repository", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }

                OutlinedButton(
                    onClick = { showHowItWorksDialog = true },
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(0.75.dp, Color(0x38FFFFFF)),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text("Learn More", color = StreamXTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun FeaturedHeroSection(
    items: List<MediaItem>,
    accentColor: Color,
    isActive: Boolean = true,
    onActivePosterChanged: (String) -> Unit,
    isBookmarked: (String) -> Boolean,
    onToggleBookmark: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit,
    onDetailsClick: (MediaItem) -> Unit
) {
    if (items.isEmpty()) return

    val itemCount = items.size
    val virtualPageCount = if (itemCount > 1) 10000 else 1
    val initialPage = if (itemCount > 1) 5000 - (5000 % itemCount) else 0

    val pagerState = rememberPagerState(
        initialPage = initialPage,
        pageCount = { virtualPageCount }
    )
    val activeIdx = pagerState.currentPage % itemCount
    val activeUrl = items.getOrNull(activeIdx)?.let { it.posterUrl.ifBlank { it.backdropUrl } }.orEmpty()
    LaunchedEffect(activeUrl, isActive) {
        if (isActive && activeUrl.isNotBlank()) onActivePosterChanged(activeUrl)
    }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(pagerState.settledPage, itemCount, isActive) {
        if (isActive && itemCount > 1) {
            try {
                delay(5500L)
                if (!pagerState.isScrollInProgress) {
                    pagerState.animateScrollToPage(
                        page = pagerState.currentPage + 1,
                        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
                    )
                }
            } catch (_: CancellationException) {
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Apple TV+ Cover Flow 3D Perspective Carousel
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 78.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
        ) { page ->
            val realIndex = page % itemCount
            val item = items[realIndex]
            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            val absOffset = kotlin.math.abs(pageOffset)

            val scale = (1f - (absOffset * 0.14f)).coerceIn(0.80f, 1.0f)
            val rotationY = (pageOffset * -18f).coerceIn(-26f, 26f)
            val translationX = pageOffset * -12f
            val alpha = (1f - (absOffset * 0.35f)).coerceIn(0.58f, 1.0f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        this.scaleX = scale
                        this.scaleY = scale
                        this.rotationY = rotationY
                        this.translationX = translationX
                        this.alpha = alpha
                        this.cameraDistance = 14 * density
                        this.shadowElevation = if (absOffset < 0.5f) 24f else 4f
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .border(
                        width = if (absOffset < 0.5f) 0.75.dp else 0.5.dp,
                        brush = IosGlassBorderBrush,
                        shape = RoundedCornerShape(22.dp)
                    )
                    .clickable {
                        if (page == pagerState.currentPage) {
                            onDetailsClick(item)
                        } else {
                            coroutineScope.launch {
                                pagerState.animateScrollToPage(page)
                            }
                        }
                    }
            ) {
                val displayImage = item.posterUrl.ifBlank { item.backdropUrl }
                if (displayImage.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(displayImage)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(StreamXSurfaceElevated, StreamXSurface)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val currentRealIndex = pagerState.currentPage % itemCount
        val currentItem = items.getOrNull(currentRealIndex)
        if (currentItem != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDetailsClick(currentItem) }
                    .padding(horizontal = 24.dp)
            ) {
                Text(
                    text = currentItem.title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Crisp Apple TV+ style metadata row
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val firstGenre = currentItem.genres.firstOrNull() ?: currentItem.type.label
                    Text(
                        text = listOfNotNull(
                            firstGenre,
                            currentItem.releaseYear.takeIf { it > 0 }?.toString(),
                            if (currentItem.durationMinutes > 0) {
                                com.example.data.remote.MdbListRepository.formatRuntime(currentItem.durationMinutes)
                            } else null
                        ).joinToString(" · "),
                        color = StreamXTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )

                    if (!currentItem.imdbRating.isNullOrBlank() && currentItem.imdbRating != "N/A") {
                        Surface(
                            color = StreamXAmber.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.5.dp, StreamXAmber.copy(alpha = 0.4f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = StreamXAmber,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = currentItem.imdbRating,
                                    color = StreamXAmber,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else if (currentItem.rating > 0.0) {
                        Surface(
                            color = StreamXAmber.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = StreamXAmber,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1f", currentItem.rating),
                                    color = StreamXAmber,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Authentic Apple TV+ white Play pill + frosted Save circle
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(42.dp)
                            .iosPressable(pressedScale = 0.94f) { onPlayClick(currentItem) }
                            .clip(RoundedCornerShape(21.dp))
                            .background(Color.White)
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Play",
                            color = Color.Black,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp
                        )
                    }

                    val saved = isBookmarked(currentItem.id)
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .iosPressable(pressedScale = 0.90f) { onToggleBookmark(currentItem) }
                            .clip(CircleShape)
                            .background(if (saved) Color(0x33FFFFFF) else Color(0xFF1C1C1E))
                            .border(0.75.dp, IosGlassBorderBrush, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = if (saved) "Saved" else "Save",
                            tint = if (saved) StreamXAmber else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Crisp iOS page indicator pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(itemCount) { index ->
                val isSelected = currentRealIndex == index
                val dotWidth by animateDpAsState(
                    targetValue = if (isSelected) 18.dp else 6.dp,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 460f),
                    label = "dotWidth"
                )
                val dotColor by animateColorAsState(
                    targetValue = if (isSelected) androidx.compose.ui.graphics.lerp(Color.White, accentColor, 0.35f) else Color(0x44FFFFFF),
                    animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
                    label = "dotColor"
                )

                Box(
                    modifier = Modifier
                        .height(5.dp)
                        .width(dotWidth)
                        .clip(CircleShape)
                        .background(dotColor)
                        .clickable {
                            coroutineScope.launch {
                                val currentModulo = pagerState.currentPage % itemCount
                                val targetPage = pagerState.currentPage + (index - currentModulo)
                                pagerState.animateScrollToPage(targetPage)
                            }
                        }
                )
            }
        }
    }
}
