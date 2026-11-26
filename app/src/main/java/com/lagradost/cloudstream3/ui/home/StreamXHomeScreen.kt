package com.lagradost.cloudstream3.ui.home

import android.view.View
import android.widget.ImageView
import androidx.compose.ui.viewinterop.AndroidView
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import com.lagradost.cloudstream3.utils.DataStoreHelper
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import android.os.Build
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.SuccessResult
import kotlin.math.abs
import kotlinx.coroutines.delay
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.ui.glass.GlassAction
import com.lagradost.cloudstream3.ui.glass.GlassMotion
import com.lagradost.cloudstream3.ui.glass.glassPill
import com.lagradost.cloudstream3.ui.glass.streamXDockClearance
import com.lagradost.cloudstream3.ui.result.ResultViewModel2
import com.lagradost.cloudstream3.ui.result.getId
import com.lagradost.cloudstream3.utils.DataStoreHelper.getResultWatchState
import kotlinx.coroutines.launch

private val ScreenBlack = Color(0xFF090B0E)

@Composable
internal fun StreamXHome(
    viewModel: StreamXHomeViewModel,
    resultModel: ResultViewModel2,
    open: (SearchResponse, Boolean) -> Unit,
    resume: (SearchResponse, View) -> Unit,
    profile: () -> Unit,
    search: (String) -> Unit,
    extensions: () -> Unit,
    classic: () -> Unit,
    openPoster: (CatalogCard, View) -> Unit,
) {
    val catalog by viewModel.catalog.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val history by viewModel.resume.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val accountRevision by DataStoreHelper.selectedAccountNumberFlow.collectAsState()
    val avatar = remember(accountRevision) {
        DataStoreHelper.accounts.firstOrNull { it.keyIndex == DataStoreHelper.selectedKeyIndex }?.image
    }
    val scope = rememberCoroutineScope()
    var reducedMotion by remember { mutableStateOf(GlassMotion.reduced(context)) }
    var showOptions by remember { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val active = selected?.takeIf { it in catalog.providers }
    val shelves = remember(catalog.shelves, active) {
        catalog.shelves.filter { active == null || it.provider == active }
    }
    val featured = remember(shelves) {
        val cards = shelves.flatMap { it.cards }.filter { !it.posterUrl.isNullOrBlank() }
        (cards.filter { it.type == TvType.Movie || it.type == TvType.AnimeMovie } + cards)
            .distinctBy { it.identity }.sortedByDescending { it.horizontal }.take(9)
    }
    val grouped = remember(shelves, active) { groupShelves(shelves, active) }
    val listState = rememberLazyListState()
    var bookmarkError by remember { mutableStateOf(false) }
    var ambientColors by remember { mutableStateOf(StreamXAmbience.baseline) }
    var ambientArtwork by remember { mutableStateOf<ImageRequest?>(null) }
    val topColor by animateColorAsState(
        lerp(ScreenBlack, ambientColors.dominant, 0.34f),
        if (reducedMotion) snap() else tween(440), label = "poster ambient light",
    )
    val lowerColor by animateColorAsState(
        lerp(ScreenBlack, ambientColors.secondary, 0.27f),
        if (reducedMotion) snap() else tween(500), label = "poster ambient shadows",
    )

    Box(Modifier.fillMaxSize().drawWithCache {
        val light = Brush.verticalGradient(
            0f to topColor, 0.57f to lowerColor, 1f to ScreenBlack,
        )
        onDrawBehind { drawRect(light) }
    }) {
        Crossfade(
            ambientArtwork,
            Modifier.fillMaxWidth().height(610.dp),
            animationSpec = if (reducedMotion) snap() else tween(480),
            label = "ambient artwork",
        ) { request ->
            if (request != null) {
                AsyncImage(
                    request, null,
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer {
                            val offset = listState.firstVisibleItemScrollOffset
                            val heroVisible = listState.firstVisibleItemIndex == 0
                            alpha = if (heroVisible) 0.41f * (1f - offset / (540f * density)).coerceIn(0f, 1f)
                                else 0f
                            translationY = if (!reducedMotion && heroVisible) -offset * 0.18f else 0f
                        }.blur(28.dp),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(615.dp).drawWithCache {
            val scrim = Brush.verticalGradient(0f to Color(0x69090B0E), 0.38f to Color(0x4A090B0E),
                0.76f to lowerColor.copy(alpha = 0.86f), 1f to lowerColor.copy(alpha = 0f))
            onDrawBehind { drawRect(scrim) }
        })
        val safeBottom = streamXDockClearance()
        LazyColumn(
            state = listState, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = safeBottom + 16.dp),
        ) {
            item("featured") {
                Box {
                    if (featured.isNotEmpty()) {
                        HeroCarousel(
                            cards = featured,
                            reduced = reducedMotion,
                            visible = listState.firstVisibleItemIndex == 0 && !searchExpanded,
                            viewModel = viewModel,
                            onShow = openPoster,
                            onAmbient = { colors, artwork ->
                                ambientColors = colors
                                if (artwork != null) ambientArtwork = artwork
                            },
                            onPlay = { open(it, true) },
                            onBookmark = { card, detail, done ->
                                scope.launch {
                                    val response = detail ?: viewModel.details(card)
                                    if (response == null) {
                                        bookmarkError = true
                                        done(false)
                                    } else {
                                        val saved = getResultWatchState(response.getId()) != WatchType.NONE
                                        resultModel.updateWatchStatus(
                                            if (saved) WatchType.NONE else WatchType.PLANTOWATCH,
                                            context,
                                            response,
                                        ) { changed -> done(changed) }
                                    }
                                }
                            },
                        )
                    } else {
                        Spacer(Modifier.height(88.dp).statusBarsPadding())
                    }
                    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.streamx_brand),
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            GlassIcon(stringResource(R.string.title_search), R.drawable.search_icon) {
                                searchExpanded = !searchExpanded
                            }
                            Spacer(Modifier.width(8.dp))
                            if (avatar == null) {
                                GlassIcon(stringResource(R.string.streamx_profile), R.drawable.ic_outline_account_circle_24, profile)
                            } else {
                                val profileLabel = stringResource(R.string.streamx_profile)
                                AndroidView(
                                    factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                                    modifier = Modifier.size(48.dp).glassPill().padding(4.dp).clip(CircleShape),
                                    update = { icon ->
                                        if (icon.tag != avatar) {
                                            icon.tag = avatar
                                            icon.loadImage(avatar)
                                        }
                                        icon.contentDescription = profileLabel
                                        icon.setOnClickListener { profile() }
                                    },
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box {
                                GlassAction(stringResource(R.string.streamx_home_options), reducedMotion) { showOptions = true }
                                DropdownMenu(
                                    expanded = showOptions,
                                    onDismissRequest = { showOptions = false },
                                    shape = RoundedCornerShape(20.dp),
                                    containerColor = Color(0xFF252A30),
                                modifier = Modifier.widthIn(min = 190.dp),
                                ) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.streamx_manage_extensions), color = Color.White) }, onClick = {
                                        showOptions = false
                                        extensions()
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.streamx_home_refresh), color = Color.White) }, onClick = {
                                        showOptions = false
                                        viewModel.reload()
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.streamx_home_classic), color = Color.White) }, onClick = {
                                        showOptions = false
                                        classic()
                                    })
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.streamx_reduce_motion), color = Color.White) },
                                        trailingIcon = { Checkbox(checked = reducedMotion, onCheckedChange = null) },
                                        onClick = {
                                            reducedMotion = !reducedMotion
                                            GlassMotion.update(context, reducedMotion)
                                        },
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = searchExpanded,
                            enter = if (reducedMotion) fadeIn(snap()) else expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                            exit = if (reducedMotion) fadeOut(snap()) else shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
                        ) {
                            FeaturedSearchField(searchQuery, { searchQuery = it }) {
                                searchExpanded = false
                                search(searchQuery.trim())
                            }
                        }
                    }
                }
            }

            if (catalog.providers.isNotEmpty()) {
                item("provider-filter") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            GlassAction(stringResource(R.string.streamx_all_providers), reducedMotion, primary = active == null) {
                                viewModel.select(null)
                            }
                        }
                        items(catalog.providers, key = { it }) { provider ->
                            GlassAction(provider, reducedMotion, primary = active == provider) { viewModel.select(provider) }
                        }
                    }
                }
            }

            if (catalog.loading) {
                item("loading") {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp))
                }
            } else if (shelves.isEmpty()) {
                item("empty") {
                    Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            stringResource(
                                when {
                                    catalog.failed -> R.string.streamx_catalog_retry
                                    catalog.searchableOnly.isNotEmpty() -> R.string.streamx_home_search_only
                                    catalog.providers.isNotEmpty() -> R.string.streamx_catalog_empty
                                    else -> R.string.streamx_home_add_provider
                                }
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        GlassAction(
                            stringResource(
                                when {
                                    catalog.failed -> R.string.streamx_home_refresh
                                    catalog.searchableOnly.isNotEmpty() -> R.string.title_search
                                    else -> R.string.streamx_manage_extensions
                                }
                            ),
                            reducedMotion,
                            onClick = when {
                                catalog.failed -> viewModel::reload
                                catalog.searchableOnly.isNotEmpty() -> { { search("") } }
                                else -> extensions
                            },
                        )
                    }
                }
            }

            if (history.isNotEmpty()) {
                item("continue") {
                    PosterShelf(stringResource(R.string.streamx_home_continue), history.distinctBy { it.id ?: it.url }) {
                        resume(it, view)
                    }
                }
            }
            items(grouped, key = { it.key }) { shelf ->
                val title = shelf.labelRes?.let { stringResource(it) } ?: shelf.label
                PosterShelf(title, shelf.cards) { open(it, false) }
            }
            if (shelves.isNotEmpty() && (catalog.failed || catalog.searchableOnly.isNotEmpty())) {
                item("providers-note") {
                    Text(
                        stringResource(if (catalog.failed) R.string.streamx_home_partial else R.string.streamx_home_some_search_only),
                        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        color = Color(0xFFC3CBD3),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        if (bookmarkError) {
            AlertDialog(
                onDismissRequest = { bookmarkError = false },
                title = { Text(stringResource(R.string.streamx_bookmark_unavailable)) },
                confirmButton = {
                    TextButton(onClick = { bookmarkError = false }) { Text(stringResource(android.R.string.ok)) }
                },
            )
        }
    }
}

@Composable
private fun GlassIcon(label: String, drawable: Int, action: () -> Unit) {
    Box(
        Modifier.size(48.dp).glassPill().clickable(onClick = action),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(drawable), label, tint = Color.White, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun FeaturedSearchField(query: String, update: (String) -> Unit, submit: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).glassPill(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.bodyLarge.copy(color = Color.White)
        BasicTextField(
            query, update, Modifier.weight(1f).focusRequester(focus).padding(start = 16.dp),
            singleLine = true, textStyle = style, cursorBrush = SolidColor(Color.White),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            decorationBox = { field ->
                Box {
                    if (query.isBlank()) Text(
                        stringResource(R.string.search_hint),
                        style = style.copy(color = Color(0xFFD0D8E1)),
                    )
                    field()
                }
            },
        )
        GlassIcon(stringResource(R.string.title_search), R.drawable.search_icon, submit)
    }
}

@Composable
private fun HeroCarousel(
    cards: List<CatalogCard>,
    reduced: Boolean,
    visible: Boolean,
    viewModel: StreamXHomeViewModel,
    onShow: (CatalogCard, View) -> Unit,
    onPlay: (CatalogCard) -> Unit,
    onAmbient: (AmbientColors, ImageRequest?) -> Unit,
    onBookmark: (CatalogCard, LoadResponse?, (Boolean) -> Unit) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val compositionView = LocalView.current
    DisposableEffect(compositionView) {
        onDispose {
            if (Build.VERSION.SDK_INT >= 35) {
                compositionView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
            }
        }
    }
    val context = LocalContext.current
    val count = cards.size
    // A finite pager with a wide virtual range avoids a wrap-around jump from the last movie to the first.
    val virtualPages = 20_001
    val start = if (count == 1) 0 else (virtualPages / 2).let { it - (it % count) }
    val pager = rememberPagerState(initialPage = start) { if (count == 1) 1 else virtualPages }
    val currentIndex = pager.settledPage % count
    val focus = cards[currentIndex]
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(pager, compositionView, lifecycle) {
        if (Build.VERSION.SDK_INT >= 35) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    snapshotFlow { pager.isScrollInProgress }.collectLatest { scrolling ->
                        compositionView.setRequestedFrameRate(
                            if (scrolling) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                            else View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE,
                        )
                    }
                } finally {
                    compositionView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
                }
            }
        }
    }
    var detail by remember(focus.apiName, focus.url) { mutableStateOf<LoadResponse?>(null) }
    var saved by remember(focus.apiName, focus.url, detail) {
        mutableStateOf(detail?.let { getResultWatchState(it.getId()) != WatchType.NONE } ?: false)
    }
    var saving by remember(focus.apiName, focus.url) { mutableStateOf(false) }
    val currentOnAmbient by rememberUpdatedState(onAmbient)
    LaunchedEffect(focus.apiName, focus.url) { detail = viewModel.details(focus) }
    var focusColors by remember(focus) { mutableStateOf<AmbientColors?>(null) }
    LaunchedEffect(focus) {
        val colors = StreamXAmbience.colors(context, focus)
        focusColors = colors
        currentOnAmbient(colors, null)
    }
    LaunchedEffect(focus, focusColors, detail?.backgroundPosterUrl, detail?.posterHeaders) {
        val colors = focusColors ?: return@LaunchedEffect
        val imageUrl = detail?.backgroundPosterUrl ?: focus.posterUrl ?: return@LaunchedEffect
        val request = StreamXAmbience.request(context, imageUrl, detail?.posterHeaders ?: focus.posterHeaders)
            .size(384).build()
        if (SingletonImageLoader.get(context).execute(request) is SuccessResult) {
            currentOnAmbient(colors, request)
        }
    }
    LaunchedEffect(focus, count) {
        val offsets = when (count) {
            1 -> emptyList()
            2 -> listOf(1)
            else -> listOf(1, -1)
        }
        for (offset in offsets) {
            val candidate = cards[(currentIndex + offset + count) % count]
            if (candidate == focus) continue
            SingletonImageLoader.get(context).execute(
                StreamXAmbience.request(context, candidate.posterUrl, candidate.posterHeaders).size(384).build()
            )
            StreamXAmbience.colors(context, candidate)
        }
    }
    LaunchedEffect(lifecycle, pager, count, reduced, visible, dragging, saving) {
        if (count < 2 || reduced || !visible || dragging || saving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val page = pager.settledPage
                delay(5_000)
                if (!pager.isScrollInProgress && page == pager.settledPage && page < pager.pageCount - 1) {
                    pager.animateScrollToPage(
                        page + 1,
                        animationSpec = spring(dampingRatio = 0.87f, stiffness = 270f),
                    )
                }
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().statusBarsPadding().padding(top = 74.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val posterWidth = (maxWidth * 0.57f).coerceIn(135.dp, 245.dp)
            val side = (maxWidth - posterWidth) / 2
            val cardShape = RoundedCornerShape(19.dp)
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = side),
                pageSpacing = (-17).dp,
                beyondViewportPageCount = 1,
                key = { index -> index },
            ) { index ->
                val card = cards[index % count]
                val depth = { ((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f) }
                Box(
                    Modifier.width(posterWidth).aspectRatio(0.69f)
                        .zIndex(if (index == pager.currentPage) 1f else 0f)
                        .graphicsLayer {
                            val shift = depth()
                            val distance = abs(shift)
                            scaleX = 1f - distance * 0.20f
                            scaleY = 1f - distance * 0.20f
                            rotationY = if (reduced) 0f else shift * 14f
                            translationX = shift * size.width * 0.21f
                            cameraDistance = 18f * density
                            alpha = 1f - distance * 0.42f
                        }.padding(vertical = 8.dp)
                        .shadow(14.dp, cardShape)
                        .clip(cardShape),
                ) {
                    AndroidView(
                        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                        modifier = Modifier.fillMaxSize().background(Color(0xFF1D232B)),
                        update = { poster ->
                            if (poster.tag != card) {
                                poster.tag = card
                                poster.loadImage(card.posterUrl, card.posterHeaders)
                            }
                            poster.transitionName = "streamx-poster-$index"
                            poster.contentDescription = card.name
                            poster.setOnClickListener { onShow(card, poster) }
                        },
                    )
                }
            }
        }
        Row(
            Modifier.padding(top = 7.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            cards.indices.forEach { index ->
                val width by animateDpAsState(
                    if (index == (pager.currentPage % count)) 18.dp else 5.dp,
                    animationSpec = if (reduced) snap() else spring(stiffness = 480f),
                    label = "active poster",
                )
                Box(Modifier.size(width, 5.dp).clip(CircleShape).background(
                    if (index == (pager.currentPage % count)) Color.White else Color(0xFF83909D)
                ))
            }
        }
        AnimatedContent(
            targetState = focus,
            transitionSpec = {
                if (reduced) fadeIn(snap()) togetherWith fadeOut(snap())
                else (fadeIn(tween(210)) + slideInVertically(tween(240)) { it / 6 }) togetherWith fadeOut(tween(120))
            },
            label = "featured metadata",
        ) { card ->
            val loaded = detail.takeIf { card == focus }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    card.name, style = MaterialTheme.typography.headlineMedium,
                    color = Color.White, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                val metadata = listOfNotNull(
                    (loaded?.year ?: card.year)?.toString(),
                    loaded?.tags?.firstOrNull(),
                    loaded?.duration?.takeIf { it > 0 }?.let { stringResource(R.string.streamx_runtime_minutes, it) },
                    (loaded?.score ?: card.score)?.toStringNull(minScore = 0.1, maxScore = 10),
                ).joinToString("  ·  ")
                if (metadata.isNotBlank()) {
                    Text(metadata, color = Color(0xFFE0E6EC), style = MaterialTheme.typography.bodyMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    GlassAction(stringResource(R.string.streamx_home_play_now), reduced, primary = true) { onPlay(card) }
                    GlassAction(
                        stringResource(if (saved && card == focus) R.string.streamx_home_saved else R.string.streamx_home_watchlist),
                        reduced, enabled = !saving,
                    ) {
                        saving = true
                        onBookmark(card, loaded) { changed ->
                            saving = false
                            if (changed && card == focus) saved = !saved
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterShelf(title: String, cards: List<SearchResponse>, open: (SearchResponse) -> Unit) {
    Column(Modifier.padding(top = 17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            title,
            Modifier.padding(horizontal = 19.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(cards) { card ->
                val wide = (card as? CatalogCard)?.horizontal == true
                Column(
                    Modifier.width(if (wide) 182.dp else 113.dp)
                        .clip(RoundedCornerShape(13.dp)).clickable { open(card) },
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Artwork(
                        card, card.posterUrl,
                        Modifier.fillMaxWidth().aspectRatio(if (wide) 1.65f else 0.68f)
                            .clip(RoundedCornerShape(13.dp)),
                    )
                    Text(
                        card.name, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                        overflow = TextOverflow.Ellipsis, maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun Artwork(
    card: SearchResponse,
    url: String?,
    modifier: Modifier,
    headers: Map<String, String>? = card.posterHeaders,
) {
    val context = LocalContext.current
    val request = remember(context, url, headers) {
        val network = NetworkHeaders.Builder()
        headers.orEmpty().forEach { (name, value) -> network[name] = value }
        ImageRequest.Builder(context).data(url).httpHeaders(network.build()).build()
    }
    AsyncImage(
        request,
        contentDescription = null,
        modifier = modifier.background(Color(0xFF1D232B)),
        contentScale = ContentScale.Crop,
    )
}

internal data class DisplayShelf(val key: String, val label: String, val labelRes: Int?, val cards: List<CatalogCard>)

internal fun groupShelves(shelves: List<HomeShelf>, selected: String?): List<DisplayShelf> {
    val distinct = shelves.distinctBy { it.provider to it.label }
    val categories = listOf(
        R.string.streamx_home_trending to listOf("trending"),
        R.string.streamx_home_popular_movies to listOf("popular movies", "popular films"),
        R.string.streamx_home_latest to listOf("latest releases", "new releases"),
        R.string.streamx_home_popular_shows to listOf("popular tv", "popular series", "popular shows"),
        R.string.streamx_home_recent to listOf("recently added", "recently updated"),
        R.string.streamx_home_recommended to listOf("recommended", "recommendations"),
    )
    val used = mutableSetOf<HomeShelf>()
    val curated = categories.mapNotNull { (label, terms) ->
        val matching = distinct.filter { shelf -> terms.any { term -> shelf.label.contains(term, ignoreCase = true) } }
        used += matching
        val cards = matching.flatMap { it.cards }.distinctBy { it.identity }.take(36)
        cards.takeIf { it.isNotEmpty() }?.let { DisplayShelf("featured-$label", "", label, it) }
    }
    return curated + distinct.filterNot { it in used }.map { shelf ->
        val label = if (selected == null) listOf(shelf.label, shelf.provider).filter { it.isNotBlank() }.joinToString(" · ")
        else shelf.label.ifBlank { shelf.provider }
        DisplayShelf("provider:${shelf.provider}:${shelf.label}", label, null, shelf.cards)
    }
}
