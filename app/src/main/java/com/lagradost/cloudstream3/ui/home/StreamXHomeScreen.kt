package com.lagradost.cloudstream3.ui.home

import android.view.View
import android.widget.ImageView
import androidx.compose.ui.viewinterop.AndroidView
import com.lagradost.cloudstream3.utils.ImageLoader.loadImage
import com.lagradost.cloudstream3.utils.DataStoreHelper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.SuccessResult
import kotlin.math.abs
import kotlinx.coroutines.delay
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.res.colorResource
import com.lagradost.cloudstream3.ui.glass.GlassToolbar
import com.lagradost.cloudstream3.ui.glass.GraphicsQuality
import com.lagradost.cloudstream3.ui.glass.GlassQuality
import com.lagradost.cloudstream3.ui.glass.GlassToolbarAction
import com.lagradost.cloudstream3.ui.glass.GlassToolbarMenu
import com.lagradost.cloudstream3.ui.glass.rememberGlassToolbarDrag
import com.lagradost.cloudstream3.ui.glass.LocalGlassTint
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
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

@Composable
internal fun StreamXHome(
    viewModel: StreamXHomeViewModel,
    resultModel: ResultViewModel2,
    open: (SearchResponse, Boolean) -> Unit,
    resume: (SearchResponse, View) -> Unit,
    profile: () -> Unit,
    search: (String) -> Unit,
    settings: () -> Unit,
    extensions: () -> Unit,
    classic: () -> Unit,
    openPoster: (CatalogCard, View) -> Unit,
) {
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val history by viewModel.resume.collectAsStateWithLifecycle()
    val resumeCards = remember(history) { history.distinctBy { it.id ?: it.url } }
    var lastResumeCards by remember { mutableStateOf(resumeCards) }
    if (resumeCards.isNotEmpty()) SideEffect { lastResumeCards = resumeCards }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var confirmHistory by rememberSaveable { mutableStateOf(false) }
    val watched by viewModel.watchHistory.collectAsStateWithLifecycle()
    LaunchedEffect(showHistory) { if (showHistory) viewModel.openWatchHistory() }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val resumeNotice = remember { SnackbarHostState() }
    val context = LocalContext.current
    val view = LocalView.current
    val accountRevision by DataStoreHelper.selectedAccountNumberFlow.collectAsStateWithLifecycle()
    val avatar = remember(accountRevision) {
        DataStoreHelper.accounts.firstOrNull { it.keyIndex == DataStoreHelper.selectedKeyIndex }?.image
    }
    val scope = rememberCoroutineScope()
    val clearedMessage = stringResource(R.string.streamx_continue_cleared)
    val removalFailedMessage = stringResource(R.string.streamx_continue_failed)
    val removedMessage = stringResource(R.string.streamx_continue_removed)
    val undoLabel = stringResource(R.string.streamx_continue_undo)
    fun dismissResume(parentId: Int?) {
        if (clearing) return
        clearing = true
        scope.launch {
            val success = try {
                viewModel.dismissResume(parentId)
            } finally {
                clearing = false
            }
            if (!success) resumeNotice.showSnackbar(removalFailedMessage)
            else if (parentId == null) resumeNotice.showSnackbar(clearedMessage)
            else if (resumeNotice.showSnackbar(removedMessage, undoLabel, duration = SnackbarDuration.Short)
                == SnackbarResult.ActionPerformed) viewModel.undoDismissResume(parentId)
        }
    }
    var reducedMotion by remember { mutableStateOf(GlassMotion.reduced(context)) }
    var showOptions by remember { mutableStateOf(false) }
    val toolbarDrag = rememberGlassToolbarDrag()
    var pressedToolbarAction by remember { mutableStateOf<Int?>(null) }
    fun updateToolbarPress(index: Int, pressed: Boolean) {
        if (pressed) pressedToolbarAction = index
        else if (pressedToolbarAction == index) pressedToolbarAction = null
    }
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
    val carouselOnscreen by remember { derivedStateOf {
        val info = listState.layoutInfo
        info.visibleItemsInfo.firstOrNull { it.index == 0 }?.let {
            // The toolbar and metadata share the item. Stop rotation once the poster itself is offscreen.
            it.offset + it.size * .65f > info.viewportStartOffset
        } ?: false
    } }
    var bookmarkError by remember { mutableStateOf(false) }
    var ambientColors by remember { mutableStateOf(StreamXAmbience.baseline) }
    var ambientArtwork by remember { mutableStateOf<ImageRequest?>(null) }
    val background = colorResource(R.color.streamx_background)
    val topColor = animateColorAsState(
        ambientColors.dominant, if (reducedMotion) snap() else tween(510), label = "poster ambient light",
    )
    val lowerColor = animateColorAsState(
        ambientColors.secondary, if (reducedMotion) snap() else tween(530), label = "poster ambient shadows",
    )
    val glassTint = remember { derivedStateOf { lerp(Color(0xFF202B39), topColor.value, .55f) } }
    val qualityRevision by GraphicsQuality.changes.collectAsStateWithLifecycle()
    val quality = remember(context, qualityRevision) { GraphicsQuality.tier(context) }
    val scene = if (Build.VERSION.SDK_INT >= 31 && carouselOnscreen && quality == GlassQuality.FLAGSHIP) {
        rememberGraphicsLayer()
    } else null
    val sceneOrigin = remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(featured.isEmpty()) {
        if (featured.isEmpty()) {
            ambientArtwork = null
            ambientColors = StreamXAmbience.baseline
        }
    }

    CompositionLocalProvider(LocalGlassTint provides lerp(Color(0xFF202B39), ambientColors.dominant, .55f)) {
    Box(Modifier.fillMaxSize().background(background)) {
        HomeAmbientLighting(topColor, lowerColor, background, ambientArtwork.takeIf { carouselOnscreen && quality.sampleScale > 0f }, listState, reducedMotion, scene) {
            sceneOrigin.value = it
        }
        val safeBottom = streamXDockClearance()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = safeBottom + 16.dp),
        ) {
            item("featured") {
                Box {
                    if (featured.isNotEmpty()) {
                        HeroCarousel(
                            cards = featured,
                            reduced = reducedMotion,
                            visible = carouselOnscreen && !searchExpanded,
                            viewModel = viewModel,
                            onShow = openPoster,
                            onAmbient = { colors, artwork ->
                                ambientColors = colors
                                ambientArtwork = artwork
                            },
                            onPlay = { open(it, true) },
                            onBookmark = { card, detail, done ->
                                scope.launch {
                                    val response = detail ?: viewModel.details(card)
                                    if (response == null) {
                                        bookmarkError = true
                                        done(null)
                                    } else {
                                        val saved = getResultWatchState(response.getId()) != WatchType.NONE
                                        resultModel.updateWatchStatus(
                                            if (saved) WatchType.NONE else WatchType.PLANTOWATCH,
                                            context,
                                            response,
                                        ) { changed -> done(if (changed) !saved else null) }
                                    }
                                }
                            },
                        )
                    } else {
                        Spacer(Modifier.height(88.dp).statusBarsPadding())
                    }
                    Column(Modifier.fillMaxWidth().windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                    ).padding(horizontal = 18.dp, vertical = 10.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                Modifier.weight(1f).padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                androidx.compose.foundation.Image(
                                    painterResource(R.drawable.streamx_mark),
                                    contentDescription = null,
                                    modifier = Modifier.size(38.dp),
                                )
                                Text(
                                    stringResource(R.string.streamx_brand),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box {
                                GlassToolbar(scene, sceneOrigin, glassTint, pressedToolbarAction, toolbarDrag, quality, showOptions, reducedMotion) {
                                    GlassToolbarAction(stringResource(R.string.title_search), reducedMotion, 0, toolbarDrag, { updateToolbarPress(0, it) }, {
                                        searchExpanded = !searchExpanded
                                    }) {
                                        Icon(painterResource(R.drawable.search_icon), null, Modifier.size(22.dp), tint = Color.White)
                                    }
                                    GlassToolbarAction(stringResource(R.string.streamx_profile), reducedMotion, 1, toolbarDrag, { updateToolbarPress(1, it) }, profile) {
                                        if (avatar == null) {
                                            Icon(painterResource(R.drawable.ic_outline_account_circle_24), null,
                                                Modifier.size(23.dp), tint = Color.White)
                                        } else {
                                            AndroidView(
                                                factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                                                modifier = Modifier.size(24.dp).clip(CircleShape),
                                                update = { icon ->
                                                    if (icon.tag != avatar) {
                                                        icon.tag = avatar
                                                        icon.loadImage(avatar)
                                                    }
                                                },
                                            )
                                        }
                                    }
                                    GlassToolbarAction(stringResource(R.string.streamx_home_options), reducedMotion, 2, toolbarDrag, { updateToolbarPress(2, it) }, {
                                        showOptions = true
                                    }) {
                                        Icon(painterResource(R.drawable.ic_baseline_more_vert_24), null,
                                            Modifier.size(23.dp).rotate(90f), tint = Color.White)
                                    }
                                    GlassToolbarAction(stringResource(R.string.title_settings), reducedMotion, 3, toolbarDrag, { updateToolbarPress(3, it) }, settings) {
                                        Icon(painterResource(R.drawable.settings_icon_outline), null, Modifier.size(21.dp), tint = Color.White)
                                    }
                                }
                                GlassToolbarMenu(
                                    expanded = showOptions,
                                    reduced = reducedMotion,
                                    background = background,
                                    tint = glassTint,
                                    onDismissRequest = { showOptions = false },
                                ) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.streamx_manage_extensions), color = Color.White) }, onClick = {
                                        showOptions = false
                                        extensions()
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.streamx_watch_history)) }, onClick = {
                                        showOptions = false
                                        showHistory = true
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
                            enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(145)) + slideInVertically(tween(145)) { -it / 6 },
                            exit = if (reducedMotion) fadeOut(snap()) else fadeOut(tween(125)) + slideOutVertically(tween(125)) { -it / 6 },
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

            item("continue") {
                AnimatedVisibility(
                    visible = resumeCards.isNotEmpty(),
                    enter = if (reducedMotion) fadeIn(snap()) else fadeIn(tween(160)),
                    exit = if (reducedMotion) fadeOut(snap())
                    else shrinkVertically(tween(190)) + fadeOut(tween(135)),
                ) {
                    PosterShelf(
                        stringResource(R.string.streamx_home_continue),
                        resumeCards.ifEmpty { lastResumeCards },
                        headingAction = {
                            if (resumeCards.isNotEmpty()) {
                                TextButton(onClick = { confirmClear = true }, enabled = !clearing) {
                                    Text(stringResource(R.string.streamx_continue_clear_all))
                                }
                            }
                        },
                        remove = { card ->
                            (card as? DataStoreHelper.ResumeWatchingResult)?.parentId?.let(::dismissResume)
                        },
                    ) { resume(it, view) }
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
        SnackbarHost(resumeNotice, Modifier.align(Alignment.BottomCenter).padding(bottom = safeBottom))
        if (showHistory && !confirmHistory) {
            AlertDialog(
                onDismissRequest = { showHistory = false },
                title = { Text(stringResource(R.string.streamx_watch_history)) },
                text = {
                    if (watched.isEmpty()) Text(stringResource(R.string.streamx_watch_history_empty))
                    else LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(watched, key = { "${it.apiName}:${it.url}" }) { item ->
                            TextButton(onClick = {
                                showHistory = false
                                open(item, false)
                            }) { Text(item.name) }
                        }
                    }
                },
                confirmButton = {
                    if (watched.isNotEmpty()) TextButton(onClick = { confirmHistory = true }) {
                        Text(stringResource(R.string.clear_history))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showHistory = false }) { Text(stringResource(android.R.string.ok)) }
                },
            )
        }
        if (confirmHistory) {
            AlertDialog(
                onDismissRequest = { confirmHistory = false },
                title = { Text(stringResource(R.string.clear_history)) },
                text = { Text(stringResource(R.string.streamx_history_clear_message)) },
                dismissButton = {
                    TextButton(onClick = { confirmHistory = false }) { Text(stringResource(android.R.string.cancel)) }
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmHistory = false
                        scope.launch {
                            if (!viewModel.clearWatchHistory()) resumeNotice.showSnackbar(removalFailedMessage)
                        }
                    }) { Text(stringResource(R.string.clear_history)) }
                },
            )
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                shape = RoundedCornerShape(24.dp),
                containerColor = lerp(background, glassTint.value, .82f),
                title = { Text(stringResource(R.string.streamx_continue_clear_title)) },
                text = { Text(stringResource(R.string.streamx_continue_clear_message)) },
                dismissButton = {
                    TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) }
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        dismissResume(null)
                    }) { Text(stringResource(R.string.streamx_continue_clear_all)) }
                },
            )
        }
        if (bookmarkError) {
            AlertDialog(
                onDismissRequest = { bookmarkError = false },
                containerColor = lerp(background, glassTint.value, .82f),
                title = { Text(stringResource(R.string.streamx_bookmark_unavailable)) },
                confirmButton = {
                    TextButton(onClick = { bookmarkError = false }) { Text(stringResource(android.R.string.ok)) }
                },
            )
        }
    }
    }
}

@Composable
private fun GlassIcon(label: String, drawable: Int, action: () -> Unit) {
    Box(
        Modifier.size(48.dp).clickable(onClick = action),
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
        Modifier.fillMaxWidth().padding(top = 8.dp).glassPill(tint = LocalGlassTint.current),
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

internal fun featuredIndex(page: Int, count: Int): Int = (page % count + count) % count

internal fun featuredSwipeStep(offset: Float, velocity: Float): Int = when {
    velocity > 1.65f && offset > -.25f -> 1
    velocity < -1.65f && offset < .25f -> -1
    offset > .30f -> 1
    offset < -.30f -> -1
    else -> 0
}

private class FeaturedDeckMotion(private val scope: CoroutineScope) {
    var page by mutableIntStateOf(0)
        private set
    var target by mutableIntStateOf(0)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var dragging by mutableStateOf(false)
        private set
    var moving by mutableStateOf(false)
        private set
    private var animation: Job? = null
    private var generation = 0

    fun beginDrag() {
        generation++
        animation?.cancel()
        moving = false
        dragging = true
        target = page + offset.roundToInt()
    }

    fun dragBy(amount: Float) {
        offset = (offset + amount).coerceIn(-1.05f, 1.05f)
        // A small dead band keeps both ambient layers from flipping during a tentative swipe.
        if (offset > .32f) target = page + 1
        else if (offset < -.32f) target = page - 1
        else if (abs(offset) < .18f) target = page
    }

    fun finishDrag(velocity: Float, reduced: Boolean) {
        dragging = false
        stepTo(featuredSwipeStep(offset, velocity), reduced, velocity)
    }

    fun pause() {
        generation++
        animation?.cancel()
        if (moving || dragging) page += offset.roundToInt()
        offset = 0f
        target = page
        moving = false
        dragging = false
    }

    fun stepTo(step: Int, reduced: Boolean, velocity: Float = 0f) {
        if (dragging) return
        val destination = step.coerceIn(-1, 1)
        val token = ++generation
        animation?.cancel()
        target = page + destination
        if (reduced) {
            page = target
            offset = 0f
            moving = false
            return
        }
        moving = true
        animation = scope.launch {
            try {
                Animatable(offset).animateTo(
                    destination.toFloat(),
                    spring(dampingRatio = .87f, stiffness = 220f, visibilityThreshold = .002f),
                    initialVelocity = velocity.coerceIn(-4f, 4f),
                ) {
                    offset = value
                }
                page = target
                offset = 0f
            } finally {
                if (generation == token) {
                    moving = false
                    target = page
                }
            }
        }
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
    onBookmark: (CatalogCard, LoadResponse?, (Boolean?) -> Unit) -> Unit,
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
    val scope = rememberCoroutineScope()
    val motion = remember(cards, scope) { FeaturedDeckMotion(scope) }
    DisposableEffect(lifecycle, motion) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) motion.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            motion.pause()
        }
    }
    LaunchedEffect(visible, motion) {
        if (!visible) motion.pause()
    }
    val focusedPage by remember(motion) { derivedStateOf { motion.page + motion.offset.roundToInt() } }
    val focus = cards[featuredIndex(focusedPage, count)]
    val backdropCard = cards[featuredIndex(motion.target, count)]
    LaunchedEffect(motion, compositionView, lifecycle) {
        if (Build.VERSION.SDK_INT >= 35) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    snapshotFlow { motion.moving || motion.dragging }.collectLatest { scrolling ->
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
    val watchlistStates = remember(cards) { mutableStateMapOf<Pair<String, String>, Boolean>() }
    var saving by remember { mutableStateOf(false) }
    val currentOnAmbient by rememberUpdatedState(onAmbient)
    val currentOnPlay by rememberUpdatedState(onPlay)
    val currentOnBookmark by rememberUpdatedState(onBookmark)
    val currentFocus by rememberUpdatedState(focus)
    val currentDetail by rememberUpdatedState(detail)
    val playFeatured = remember { { currentOnPlay(currentFocus) } }
    val bookmarkFeatured = remember(watchlistStates) {
        {
            if (!saving) {
                val card = currentFocus
                saving = true
                currentOnBookmark(card, currentDetail) { membership ->
                    if (membership != null) watchlistStates[card.apiName to card.url] = membership
                    saving = false
                }
            }
        }
    }
    LaunchedEffect(focus.apiName, focus.url) {
        val loaded = viewModel.details(focus)
        detail = loaded
        if (loaded != null) {
            watchlistStates[focus.apiName to focus.url] =
                getResultWatchState(loaded.getId()) != WatchType.NONE
        }
    }
    LaunchedEffect(backdropCard, visible) {
        if (!visible) return@LaunchedEffect
        val imageUrl = backdropCard.posterUrl ?: return@LaunchedEffect
        val request = StreamXAmbience.request(context, imageUrl, backdropCard.posterHeaders).size(384).build()
        coroutineScope {
            val palette = async { StreamXAmbience.colors(context, backdropCard) }
            val image = async { request.takeIf { SingletonImageLoader.get(context).execute(it) is SuccessResult } }
            currentOnAmbient(palette.await(), image.await())
        }
    }
    LaunchedEffect(motion.page, cards, visible, reduced) {
        if (!visible || reduced) return@LaunchedEffect
        val settledIndex = featuredIndex(motion.page, count)
        val offsets = when (count) {
            1 -> emptyList()
            2 -> listOf(1)
            else -> listOf(1, -1)
        }
        coroutineScope {
            for (offset in offsets) launch {
                val candidate = cards[(settledIndex + offset + count) % count]
                coroutineScope {
                    launch { StreamXAmbience.colors(context, candidate) }
                    launch {
                        SingletonImageLoader.get(context).execute(
                            StreamXAmbience.request(context, candidate.posterUrl, candidate.posterHeaders).size(384).build(),
                        )
                    }
                }
            }
        }
    }
    LaunchedEffect(lifecycle, motion, count, reduced, visible, motion.dragging, motion.moving, saving) {
        if (count < 2 || reduced || !visible || motion.dragging || motion.moving || saving) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(5_000)
            motion.stepTo(1, reduced)
        }
    }

    Column(
        Modifier.fillMaxWidth().statusBarsPadding().padding(top = 74.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val direction = if (LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Ltr) 1f else -1f
        BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
            val posterWidth = (maxWidth * .48f).coerceAtMost(255.dp)
            val stride = posterWidth * .51f
            val stridePx = with(LocalDensity.current) { stride.toPx() }.coerceAtLeast(1f)
            val dragState = rememberDraggableState { pixels -> motion.dragBy(-pixels * direction / stridePx) }
            val gesture = if (count > 1) Modifier.draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = { motion.beginDrag() },
                onDragStopped = { velocity -> motion.finishDrag(-velocity * direction / stridePx, reduced) },
            ) else Modifier
            Box(
                Modifier.fillMaxWidth().height(posterWidth / .69f + 22.dp).then(gesture),
                contentAlignment = Alignment.Center,
            ) {
                val neighbors = if (count > 1) -2..2 else 0..0
                for (slot in neighbors) {
                    val absolutePage = motion.page + slot
                    val card = cards[featuredIndex(absolutePage, count)]
                    key(absolutePage) {
                        val rank = abs(focusedPage - absolutePage)
                        val active = rank == 0
                        val cardShape = RoundedCornerShape(19.dp)
                        Box(
                            Modifier.width(posterWidth).aspectRatio(.69f)
                                .zIndex(6f - rank)
                                .graphicsLayer {
                                    val relative = absolutePage - motion.page - motion.offset
                                    val depth = abs(relative)
                                    val near = depth.coerceAtMost(1f)
                                    val far = (depth - 1f).coerceIn(0f, 1f)
                                    val scale = 1f - near * .14f - far * .15f
                                    translationX = relative * stridePx * direction
                                    translationY = (near * 6f + far * 5f) * density
                                    scaleX = scale
                                    scaleY = scale
                                    rotationY = if (reduced) 0f else -relative.coerceIn(-1f, 1f) * direction * 10f
                                    rotationZ = if (reduced) 0f else relative.coerceIn(-1f, 1f) * direction * 4f
                                    cameraDistance = 16f * density
                                    alpha = (1f - near * .12f - far * .16f) * ((1.76f - depth) / .61f).coerceIn(0f, 1f)
                                }.shadow(if (active) 12.dp else 6.dp, cardShape)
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
                                    poster.transitionName = "streamx-poster-$absolutePage"
                                    poster.contentDescription = card.name
                                    poster.importantForAccessibility = if (rank <= 1) View.IMPORTANT_FOR_ACCESSIBILITY_YES
                                        else View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                    poster.setOnClickListener {
                                        val distance = absolutePage - motion.page
                                        if (distance == 0 && !motion.moving && !motion.dragging) onShow(card, poster)
                                        else if (abs(distance - motion.offset) <= 1.35f) motion.stepTo(distance, reduced)
                                    }
                                    poster.isClickable = rank <= 1
                                },
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier.padding(top = 7.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            cards.indices.forEach { index ->
                val width by animateDpAsState(
                    if (index == featuredIndex(focusedPage, count)) 18.dp else 5.dp,
                    animationSpec = if (reduced) snap() else spring(stiffness = 480f),
                    label = "active poster",
                )
                Box(Modifier.size(width, 5.dp).clip(CircleShape).background(
                    if (index == featuredIndex(focusedPage, count)) Color.White else Color(0xFF83909D)
                ))
            }
        }
        val titleStyle = MaterialTheme.typography.headlineMedium.resolveFeaturedTypography(28f, 36f)
        val metadataStyle = MaterialTheme.typography.bodyMedium.resolveFeaturedTypography(14f, 20f)
        val density = LocalDensity.current
        val titleHeight = with(density) { titleStyle.lineHeight.toDp() * 2 }
        val metadataHeight = with(density) { metadataStyle.lineHeight.toDp() }
        AnimatedContent(
            targetState = focus,
            modifier = Modifier.fillMaxWidth().clipToBounds(),
            transitionSpec = {
                val enter = if (reduced) fadeIn(snap())
                else fadeIn(tween(210)) + slideInVertically(tween(240)) { it / 6 }
                val exit = if (reduced) fadeOut(snap()) else fadeOut(tween(120))
                (enter togetherWith exit).using(null)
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
                    card.name, modifier = Modifier.height(titleHeight), style = titleStyle,
                    color = Color.White, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val metadata = listOfNotNull(
                    (loaded?.year ?: card.year)?.toString(),
                    loaded?.tags?.firstOrNull(),
                    loaded?.duration?.takeIf { it > 0 }?.let { stringResource(R.string.streamx_runtime_minutes, it) },
                    (loaded?.score ?: card.score)?.toStringNull(minScore = 0.1, maxScore = 10),
                ).joinToString("  ·  ")
                Text(
                    metadata, modifier = Modifier.height(metadataHeight),
                    color = Color(0xFFE0E6EC), style = metadataStyle,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FeaturedActions(
            reduced,
            saved = watchlistStates[focus.apiName to focus.url] == true,
            onPlay = playFeatured,
            onBookmark = bookmarkFeatured,
        )
    }
}

@Composable
private fun FeaturedActions(
    reduced: Boolean,
    saved: Boolean,
    onPlay: () -> Unit,
    onBookmark: () -> Unit,
) {
    val watchlist = stringResource(R.string.streamx_home_watchlist)
    val savedLabel = stringResource(R.string.streamx_home_saved)
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        GlassAction(stringResource(R.string.streamx_home_play_now), reduced, primary = true, onClick = onPlay)
        GlassAction(
            if (saved) savedLabel else watchlist,
            reduced,
            sizeForLabel = if (saved) watchlist else savedLabel,
            onClick = onBookmark,
        )
    }
}

@Composable
private fun PosterShelf(
    title: String,
    cards: List<SearchResponse>,
    headingAction: (@Composable () -> Unit)? = null,
    remove: ((SearchResponse) -> Unit)? = null,
    open: (SearchResponse) -> Unit,
) {
    val posters = remember(cards) { cards.distinctBy { it.apiName to it.url } }
    Column(Modifier.padding(top = 17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 19.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = Color.White)
            headingAction?.invoke()
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(posters, key = { "${it.apiName}\u0000${it.url}" }, contentType = { (it as? CatalogCard)?.horizontal == true }) { card ->
                val resume = card as? DataStoreHelper.ResumeWatchingResult
                val wide = resume != null || (card as? CatalogCard)?.horizontal == true
                val episode = resume?.episode?.let {
                    "S${(resume.season ?: 1).toString().padStart(2, '0')}E${it.toString().padStart(2, '0')}"
                }
                val removeDescription = stringResource(R.string.streamx_continue_remove)
                var showActions by remember { mutableStateOf(false) }
                Box {
                    Column(
                        Modifier.width(if (wide) 182.dp else 113.dp).clip(RoundedCornerShape(13.dp))
                            .combinedClickable(
                                onClick = { open(card) },
                                onLongClick = remove?.let { { showActions = true } },
                                onLongClickLabel = if (remove != null) stringResource(R.string.streamx_continue_remove) else null,
                            ),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 1.65f else .68f)
                            .clip(RoundedCornerShape(13.dp))) {
                            Artwork(card, card.posterUrl, Modifier.matchParentSize())
                            resume?.watchPos?.takeIf { it.duration > 0 }?.let { progress ->
                                LinearProgressIndicator(
                                    progress = { (progress.position.toFloat() / progress.duration).coerceIn(0f, 1f) },
                                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                                    color = Color(0xFFC5A1FF),
                                )
                            }
                        }
                        val subtitle = if (resume?.playNext == true && episode != null)
                            stringResource(R.string.streamx_continue_next, episode) else episode
                        Text(listOfNotNull(card.name, subtitle).joinToString(" · "), color = Color.White, style = MaterialTheme.typography.bodyMedium,
                            overflow = TextOverflow.Ellipsis, maxLines = 2)
                    }
                    if (remove != null) {
                        IconButton(
                            onClick = { showActions = true },
                            modifier = Modifier.align(Alignment.TopEnd),
                        ) {
                            Text("⋮", color = Color.White, modifier = Modifier.semantics {
                                contentDescription = removeDescription
                            })
                        }
                        DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false },
                            shape = RoundedCornerShape(18.dp), containerColor = LocalGlassTint.current) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.streamx_continue_remove)) }, onClick = {
                                showActions = false
                                remove(card)
                            })
                        }
                    }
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
