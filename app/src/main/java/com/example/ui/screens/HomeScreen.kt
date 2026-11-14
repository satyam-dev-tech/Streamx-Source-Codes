package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlinx.coroutines.CancellationException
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.StreamXApp
import com.example.data.local.BookmarkEntity
import com.example.extension.HomeCatalog
import com.example.extension.ProviderState
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.ui.components.ContentSectionHeader
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.HorizontalMediaRow
import com.example.ui.components.RatingBadge
import com.example.ui.components.StreamXHeader
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXPink
import com.example.ui.theme.StreamXPurple
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onNavigateToDetails: (String) -> Unit,
    onPlayMedia: (MediaItem, Episode, List<StreamSource>, Long) -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToExtensions: () -> Unit,
    onNavigateToDiscover: () -> Unit
) {
    val app = StreamXApp.instance
    val coroutineScope = rememberCoroutineScope()
    var homeCatalog by remember { mutableStateOf<HomeCatalog?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    val providerStatuses by app.extensionManager.providerStatuses
        .collectAsState(initial = emptyMap())
    val registeredProviderCount = providerStatuses.values.count {
        it.state == ProviderState.REGISTERED && it.isSearchable
    }

    // Observe Watch History for Continue Watching
    val watchHistory by app.database.watchHistoryDao().getAllHistory()
        .collectAsState(initial = emptyList())

    // Bookmarks state
    val bookmarks by app.database.bookmarkDao().getAllBookmarks()
        .collectAsState(initial = emptyList())
    val bookmarkedIds = remember(bookmarks) { bookmarks.map { it.mediaId }.toSet() }

    LaunchedEffect(registeredProviderCount) {
        isLoading = true
        homeCatalog = app.extensionManager.getAggregatedHomeCatalog()
        isLoading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
            .statusBarsPadding()
    ) {
        // App Header matching reference UI
        StreamXHeader(
            onSearchClick = onNavigateToSearch,
            onExtensionsClick = onNavigateToExtensions
        )

        // Category Navigation Bar matching Screenshots 1, 2, and 4
        var selectedCategory by remember { mutableStateOf("Trending") }
        val categories = listOf("Trending", "New", "Movies", "Series", "TV Shows")

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(categories) { category ->
                val isSelected = selectedCategory == category
                Text(
                    text = category,
                    color = if (isSelected) Color.White else Color(0x99AFAFB5),
                    fontSize = if (isSelected) 20.sp else 15.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .clickable { selectedCategory = category }
                        .padding(vertical = 4.dp)
                )
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = StreamXCyan,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(48.dp)
                )
            }
        } else {
            val catalog = homeCatalog
            if (catalog == null || catalog.isEmpty) {
                EmptyHomeState(
                    registeredProviderCount = registeredProviderCount,
                    onOpenExtensions = onNavigateToExtensions,
                    onOpenSearch = onNavigateToSearch
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 100.dp)
                ) {
                    // 1. Featured Content Hero Carousel
                    if (catalog.featured.isNotEmpty()) {
                        item {
                            FeaturedHeroSection(
                                items = catalog.featured,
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
                                    coroutineScope.launch {
                                        val episode = item.episodes.firstOrNull()
                                        if (episode == null) {
                                            onNavigateToDetails(item.id)
                                        } else {
                                            val sources = app.extensionManager
                                                .resolveSources(item, episode)
                                                .getOrDefault(emptyList())
                                            onPlayMedia(item, episode, sources, 0L)
                                        }
                                    }
                                },
                                onDetailsClick = { onNavigateToDetails(it.id) }
                            )
                        }
                    }

                    // 2. Continue Watching Row
                    if (watchHistory.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(14.dp))
                            ContentSectionHeader(
                                title = "Continue Watching",
                                actionLabel = "Clear all",
                                onActionClick = {
                                    coroutineScope.launch {
                                        app.database.watchHistoryDao().clearAllHistory()
                                    }
                                }
                            )

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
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

                    // 3. For You (matching Screenshots 1, 2, and 4)
                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalMediaRow(
                            title = "For You",
                            items = catalog.trending,
                            onItemClick = { onNavigateToDetails(it.id) },
                            onSeeAllClick = onNavigateToDiscover
                        )
                    }

                    // 4. Popular Movies
                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalMediaRow(
                            title = "Popular Movies",
                            items = catalog.popularMovies,
                            onItemClick = { onNavigateToDetails(it.id) },
                            onSeeAllClick = onNavigateToDiscover
                        )
                    }

                    // 5. Popular TV Shows & Series
                    if (catalog.popularTvShows.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalMediaRow(
                                title = "TV Series & Web Originals",
                                items = catalog.popularTvShows,
                                onItemClick = { onNavigateToDetails(it.id) },
                                onSeeAllClick = onNavigateToDiscover
                            )
                        }
                    }

                    // 6. Anime Vault
                    if (catalog.anime.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalMediaRow(
                                title = "Top Anime & Animation",
                                items = catalog.anime,
                                onItemClick = { onNavigateToDetails(it.id) },
                                onSeeAllClick = onNavigateToDiscover
                            )
                        }
                    }

                    // 7. Space & Documentaries
                    if (catalog.documentaries.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalMediaRow(
                                title = "Documentaries & Real Science",
                                items = catalog.documentaries,
                                onItemClick = { onNavigateToDetails(it.id) },
                                onSeeAllClick = onNavigateToDiscover
                            )
                        }
                    }

                    // 8. Recently Added
                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalMediaRow(
                            title = "Recently Added to StreamX",
                            items = catalog.recentlyAdded,
                            onItemClick = { onNavigateToDetails(it.id) },
                            onSeeAllClick = onNavigateToDiscover
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHomeState(
    registeredProviderCount: Int,
    onOpenExtensions: () -> Unit,
    onOpenSearch: () -> Unit
) {
    var showHowItWorksDialog by remember { mutableStateOf(false) }

    if (showHowItWorksDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showHowItWorksDialog = false },
            confirmButton = {
                Button(
                    onClick = { showHowItWorksDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = StreamXCyan, contentColor = StreamXDarkBg)
                ) {
                    Text("Got it", fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Text("How Extensions Work", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Text(
                    "StreamX does not host media content. Repositories provide community extensions and providers.\n\nOnce you add a repository URL and install extensions, available movies and TV shows will appear in your catalogue.",
                    color = StreamXTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            },
            containerColor = Color(0xFF1C1A24)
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
                .clip(RoundedCornerShape(16.dp))
                .background(StreamXSurface)
                .border(BorderStroke(1.dp, StreamXSurfaceVariant), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(StreamXCyan.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Extension,
                    contentDescription = null,
                    tint = StreamXCyan,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (registeredProviderCount == 0) {
                    "Welcome to StreamX"
                } else {
                    "No Content Available"
                },
                color = StreamXTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (registeredProviderCount == 0) {
                    "Your streaming experience starts here. Add an extension repository to discover available movies and TV shows."
                } else {
                    "$registeredProviderCount provider(s) are registered but their catalogue requests returned no items. Open Extensions to check status or add another repository."
                },
                color = StreamXTextMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenExtensions,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StreamXCyan,
                        contentColor = StreamXDarkBg
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Add Repository", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = { showHowItWorksDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, StreamXTextMuted)
                ) {
                    Text("How does this work?", color = StreamXTextPrimary, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun FeaturedHeroSection(
    items: List<MediaItem>,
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
    val coroutineScope = rememberCoroutineScope()

    // Automatic 5-second hero carousel timer with cancellation safety
    LaunchedEffect(pagerState.settledPage, itemCount) {
        if (itemCount > 1) {
            try {
                kotlinx.coroutines.delay(5000L)
                if (!pagerState.isScrollInProgress) {
                    pagerState.animateScrollToPage(
                        page = pagerState.currentPage + 1,
                        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing)
                    )
                }
            } catch (e: CancellationException) {
                // User touched or dragged - coroutine cleanly resets on next settled page
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 3D Cover Flow Perspective Pager (matching Screenshots 1, 2, and 4)
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 85.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
        ) { page ->
            val realIndex = page % itemCount
            val item = items[realIndex]
            val pageOffset = (
                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            )
            val absOffset = kotlin.math.abs(pageOffset)

            // 3D Perspective Transformations
            val scale = (1f - (absOffset * 0.15f)).coerceIn(0.78f, 1.0f)
            val rotationY = (pageOffset * -22f).coerceIn(-30f, 30f)
            val translationX = (pageOffset * -15f)
            val alpha = (1f - (absOffset * 0.35f)).coerceIn(0.6f, 1.0f)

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
                        this.shadowElevation = if (absOffset < 0.5f) 16f else 4f
                    }
                    .clip(RoundedCornerShape(24.dp))
                    .border(
                        1.dp,
                        if (absOffset < 0.5f) Color(0x66FFFFFF) else Color(0x1AFFFFFF),
                        RoundedCornerShape(24.dp)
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
                                    listOf(Color(0xFF252A34), Color(0xFF161A22))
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

        // Selected Item Metadata below 3D Carousel (matching Screenshots 1, 2, and 4)
        val currentRealIndex = pagerState.currentPage % itemCount
        val currentItem = items.getOrNull(currentRealIndex)
        if (currentItem != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDetailsClick(currentItem) }
                    .padding(horizontal = 20.dp)
            ) {
                if (currentItem.releaseYear > 0) {
                    Text(
                        text = "${currentItem.releaseYear}",
                        color = Color(0xFF8A8F9B),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                }

                Text(
                    text = currentItem.title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Metadata Pill Chips: [ Genre ] [ 2h 29m ] [ IMDb ★ 8.4 ]
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val firstGenre = currentItem.genres.firstOrNull() ?: currentItem.type.label
                    Surface(
                        color = Color(0x1AFFFFFF),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(0.5.dp, Color(0x22FFFFFF))
                    ) {
                        Text(
                            text = firstGenre,
                            color = Color(0xFFB0B5C0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }

                    if (currentItem.durationMinutes > 0) {
                        val formattedDuration = com.example.data.remote.MdbListRepository.formatRuntime(currentItem.durationMinutes)
                        Surface(
                            color = Color(0x1AFFFFFF),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(0.5.dp, Color(0x22FFFFFF))
                        ) {
                            Text(
                                text = formattedDuration,
                                color = Color(0xFFB0B5C0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (!currentItem.imdbRating.isNullOrBlank() && currentItem.imdbRating != "N/A") {
                        Surface(
                            color = Color(0xFFF5C518),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "IMDb ★ ${currentItem.imdbRating}",
                                    color = Color.Black,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!currentItem.imdbVotes.isNullOrBlank()) {
                                    Text(
                                        text = " (${currentItem.imdbVotes})",
                                        color = Color(0xCC000000),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    } else if (currentItem.rating > 0.0) {
                        Surface(
                            color = Color(0x1AFFFFFF),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(0.5.dp, Color(0x22FFFFFF))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFFFC107),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = String.format(java.util.Locale.US, "%.1f", currentItem.rating),
                                    color = Color(0xFFFFC107),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Animated Carousel Indicator Pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(itemCount) { index ->
                val isSelected = currentRealIndex == index
                val dotWidth by animateDpAsState(
                    targetValue = if (isSelected) 18.dp else 6.dp,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "dotWidth"
                )
                val dotColor by animateColorAsState(
                    targetValue = if (isSelected) Color(0xFFFFB000) else Color(0x44FFFFFF),
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "dotColor"
                )

                Box(
                    modifier = Modifier
                        .height(6.dp)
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
