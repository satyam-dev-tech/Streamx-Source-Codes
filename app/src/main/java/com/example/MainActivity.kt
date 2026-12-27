package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.data.local.WatchHistoryEntity
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.player.StreamXPlayerScreen
import com.example.ui.components.StreamXNavTab
import com.example.ui.components.StreamXPillNavigationBar
import com.example.ui.components.StreamXSplashOverlay
import com.example.ui.motion.DisplayRefreshRate
import com.example.ui.motion.IosMotion
import com.example.ui.screens.BookmarksScreen
import com.example.ui.screens.DetailsScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.ExtensionsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.IosBlue
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXTextSecondary
import com.example.ui.theme.StreamXTheme
import kotlinx.coroutines.launch

sealed class StreamXScreen {
    object Home : StreamXScreen()
    object Discover : StreamXScreen()
    object Search : StreamXScreen()
    object Bookmarks : StreamXScreen()
    object Settings : StreamXScreen()
    data class Details(val mediaId: String) : StreamXScreen()
    data class Player(
        val media: MediaItem,
        val episode: Episode,
        val sources: List<StreamSource>,
        val initialPos: Long = 0L
    ) : StreamXScreen()

    object Extensions : StreamXScreen()
    object Downloads : StreamXScreen()
}

private enum class NavTransitionType { PUSH, POP, TAB, MODAL_OPEN, MODAL_CLOSE }

private fun StreamXScreen.isRootTab(): Boolean = when (this) {
    is StreamXScreen.Home,
    is StreamXScreen.Discover,
    is StreamXScreen.Search,
    is StreamXScreen.Bookmarks,
    is StreamXScreen.Settings -> true
    else -> false
}

class MainActivity : ComponentActivity() {
    private var highRefreshEnabled: Boolean = true

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            com.lagradost.cloudstream3.CloudStreamApp.context = applicationContext
        } catch (_: Throwable) {
        }
        try {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
            )
        } catch (_: Throwable) {
        }
        // Unlock ProMotion-style 120 Hz safely after window decor is ready.
        DisplayRefreshRate.applyPreferredRefreshRate(this, enableHighRefresh = true)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val perm = android.Manifest.permission.POST_NOTIFICATIONS
                if (androidx.core.content.ContextCompat.checkSelfPermission(this, perm) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(perm), 1001)
                }
            }
        }

        try {
            setContent {
                val highRefresh by StreamXApp.instance.preferences.highRefreshRate
                    .collectAsState(initial = true)
                var showSplash by remember { mutableStateOf(true) }
                LaunchedEffect(highRefresh) {
                    highRefreshEnabled = highRefresh
                    DisplayRefreshRate.applyPreferredRefreshRate(this@MainActivity, highRefresh)
                }
                StreamXTheme {
                    Box(modifier = Modifier.fillMaxSize().background(StreamXDarkBg)) {
                        StreamXMainApp()
                        if (showSplash) {
                            StreamXSplashOverlay(
                                onFinished = { showSplash = false },
                                modifier = Modifier.zIndex(10f)
                            )
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            showFallbackCrashView(t)
        }
    }

    private fun showFallbackCrashView(throwable: Throwable) {
        val text = "StreamX failed to start:\n\n" + android.util.Log.getStackTraceString(throwable)
        val tv = TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.BLACK)
            setPadding(40, 80, 40, 80)
            textSize = 12f
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(tv)
        })
    }

    override fun onResume() {
        super.onResume()
        DisplayRefreshRate.applyPreferredRefreshRate(this, highRefreshEnabled)
    }
}

/**
 * Root composable with kept-alive root tabs (instant 0 ms switches, preserved scroll positions,
 * locked 120 FPS nav bar), authentic iOS push/pop/modal transitions, and left-edge swipe-back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamXMainApp() {
    val app = StreamXApp.instance
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var crashLogToShow by remember { mutableStateOf(app.consumeLastCrashLog()) }

    if (crashLogToShow != null) {
        val logText = crashLogToShow.orEmpty()
        AlertDialog(
            onDismissRequest = { crashLogToShow = null },
            shape = RoundedCornerShape(20.dp),
            containerColor = StreamXSurface,
            title = {
                Text("Previous Crash Log", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    text = logText.take(2000),
                    color = StreamXTextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("StreamX Crash Log", logText))
                        crashLogToShow = null
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IosBlue)
                ) {
                    Text("Copy & Close")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { crashLogToShow = null },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Dismiss", color = androidx.compose.ui.graphics.Color.White)
                }
            }
        )
    }

    var currentNavTab by remember { mutableStateOf(StreamXNavTab.HOME) }
    var visitedTabs by remember { mutableStateOf(setOf(StreamXNavTab.HOME)) }
    var screenStack by remember { mutableStateOf<List<StreamXScreen>>(listOf(StreamXScreen.Home)) }
    var transitionType by remember { mutableStateOf(NavTransitionType.TAB) }

    val currentScreen = screenStack.lastOrNull() ?: StreamXScreen.Home
    val lastNavMsRef = remember { longArrayOf(0L) }

    fun navigateTo(screen: StreamXScreen) {
        val now = android.os.SystemClock.uptimeMillis()
        if (screenStack.lastOrNull() == screen) return
        if (now - lastNavMsRef[0] < 180L && screen !is StreamXScreen.Player) return
        lastNavMsRef[0] = now
        transitionType = if (screen is StreamXScreen.Player) {
            NavTransitionType.MODAL_OPEN
        } else {
            NavTransitionType.PUSH
        }
        screenStack = screenStack + screen
    }

    fun popBack(): Boolean {
        return if (screenStack.size > 1) {
            val exiting = screenStack.last()
            transitionType = if (exiting is StreamXScreen.Player) {
                NavTransitionType.MODAL_CLOSE
            } else {
                NavTransitionType.POP
            }
            screenStack = screenStack.dropLast(1)
            when (screenStack.lastOrNull()) {
                is StreamXScreen.Home -> currentNavTab = StreamXNavTab.HOME
                is StreamXScreen.Search -> currentNavTab = StreamXNavTab.SEARCH
                is StreamXScreen.Discover -> currentNavTab = StreamXNavTab.DISCOVER
                is StreamXScreen.Bookmarks -> currentNavTab = StreamXNavTab.BOOKMARKS
                is StreamXScreen.Settings -> currentNavTab = StreamXNavTab.SETTINGS
                else -> {}
            }
            true
        } else {
            false
        }
    }

    fun switchTab(tab: StreamXNavTab) {
        transitionType = NavTransitionType.TAB
        currentNavTab = tab
        visitedTabs = visitedTabs + tab
        val rootScreen = when (tab) {
            StreamXNavTab.HOME -> StreamXScreen.Home
            StreamXNavTab.SEARCH -> StreamXScreen.Search
            StreamXNavTab.DISCOVER -> StreamXScreen.Discover
            StreamXNavTab.BOOKMARKS -> StreamXScreen.Bookmarks
            StreamXNavTab.SETTINGS -> StreamXScreen.Settings
        }
        screenStack = listOf(rootScreen)
    }

    val isPlayerActive = currentScreen is StreamXScreen.Player
    val showBottomBar = !isPlayerActive && currentScreen.isRootTab()
    val canSwipeBack = !isPlayerActive && screenStack.size > 1
    val overlayScreen: StreamXScreen? = if (currentScreen.isRootTab()) null else currentScreen

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg),
        containerColor = StreamXDarkBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(240, easing = IosMotion.EaseOutIos)) { it } +
                    fadeIn(tween(180)),
                exit = slideOutVertically(tween(180, easing = IosMotion.EaseInOutIos)) { it } +
                    fadeOut(tween(130))
            ) {
                StreamXPillNavigationBar(
                    currentTab = currentNavTab,
                    onTabSelected = { tab -> switchTab(tab) }
                )
            }
        }
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StreamXDarkBg)
        ) {
            // Kept-alive root tabs: inactive tabs skip placement, draw & hit-testing (0 GPU waste, 0 reload lag!)
            visitedTabs.forEach { tab ->
                val isSelected = (currentNavTab == tab) && overlayScreen == null
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (isSelected) 1f else 0f)
                        .layout { measurable, constraints ->
                            if (!isSelected) {
                                layout(0, 0) {}
                            } else {
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) {
                                    placeable.place(0, 0)
                                }
                            }
                        }
                        .background(StreamXDarkBg)
                ) {
                    when (tab) {
                        StreamXNavTab.HOME -> HomeScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) },
                            onPlayMedia = { media, episode, sources, initialPos ->
                                navigateTo(StreamXScreen.Player(media, episode, sources, initialPos))
                            },
                            onNavigateToSearch = { switchTab(StreamXNavTab.SEARCH) },
                            onNavigateToExtensions = { navigateTo(StreamXScreen.Extensions) },
                            onNavigateToDiscover = { switchTab(StreamXNavTab.DISCOVER) },
                            onNavigateToDownloads = { navigateTo(StreamXScreen.Downloads) },
                            isActive = isSelected
                        )
                        StreamXNavTab.DISCOVER -> DiscoverScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) }
                        )
                        StreamXNavTab.SEARCH -> SearchScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) }
                        )
                        StreamXNavTab.BOOKMARKS -> BookmarksScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) },
                            onNavigateToDiscover = { switchTab(StreamXNavTab.DISCOVER) }
                        )
                        StreamXNavTab.SETTINGS -> SettingsScreen(
                            onNavigateToExtensions = { navigateTo(StreamXScreen.Extensions) },
                            onNavigateToDownloads = { navigateTo(StreamXScreen.Downloads) }
                        )
                    }
                }
            }

            // Pushed / modal screens (Details, Extensions, Downloads, Player) with iOS push/pop/modal transitions
            AnimatedContent(
                targetState = overlayScreen,
                modifier = Modifier.zIndex(2f),
                transitionSpec = {
                    when {
                        targetState == null && initialState != null -> when (transitionType) {
                            NavTransitionType.MODAL_CLOSE -> IosMotion.iosModalDismissTransform()
                            else -> IosMotion.iosPopTransform()
                        }
                        targetState != null && initialState == null -> when (transitionType) {
                            NavTransitionType.MODAL_OPEN -> IosMotion.iosModalPresentTransform()
                            else -> IosMotion.iosPushTransform()
                        }
                        else -> when (transitionType) {
                            NavTransitionType.PUSH -> IosMotion.iosPushTransform()
                            NavTransitionType.POP -> IosMotion.iosPopTransform()
                            NavTransitionType.MODAL_OPEN -> IosMotion.iosModalPresentTransform()
                            NavTransitionType.MODAL_CLOSE -> IosMotion.iosModalDismissTransform()
                            NavTransitionType.TAB -> IosMotion.iosTabTransform()
                        }
                    }
                },
                label = "ios_overlay_transition"
            ) { screen ->
                if (screen == null) return@AnimatedContent

                var rawEdgeDrag by remember(screen) { mutableFloatStateOf(0f) }
                var isEdgeDragging by remember(screen) { mutableStateOf(false) }
                val edgeDragOffsetState = androidx.compose.animation.core.animateFloatAsState(
                    targetValue = rawEdgeDrag,
                    animationSpec = if (isEdgeDragging) {
                        androidx.compose.animation.core.snap()
                    } else {
                        androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 500f)
                    },
                    label = "edge_swipe_offset"
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (screen is StreamXScreen.Player) androidx.compose.ui.graphics.Color.Black
                            else StreamXDarkBg
                        )
                        .then(
                            if (screen is StreamXScreen.Player) {
                                Modifier
                            } else {
                                Modifier.graphicsLayer {
                                    translationX = edgeDragOffsetState.value
                                }
                            }
                        )
                ) {
                    when (screen) {
                        is StreamXScreen.Details -> {
                            BackHandler { popBack() }
                            DetailsScreen(
                                mediaId = screen.mediaId,
                                onBackClick = { popBack() },
                                onPlayEpisode = { media, ep, sources, resumePos ->
                                    navigateTo(StreamXScreen.Player(media, ep, sources, resumePos))
                                },
                                onNavigateToMedia = { newId -> navigateTo(StreamXScreen.Details(newId)) }
                            )
                        }

                        is StreamXScreen.Extensions -> {
                            BackHandler { popBack() }
                            ExtensionsScreen(onBackClick = { popBack() })
                        }

                        is StreamXScreen.Downloads -> {
                            BackHandler { popBack() }
                            DownloadsScreen(
                                onBackClick = { popBack() },
                                onPlayOffline = { offlineMedia, offlineEpisode ->
                                    navigateTo(
                                        StreamXScreen.Player(
                                            offlineMedia,
                                            offlineEpisode,
                                            offlineEpisode.streamSources,
                                            0L
                                        )
                                    )
                                }
                            )
                        }

                        is StreamXScreen.Player -> {
                            BackHandler { popBack() }
                            val lastSaved = remember(screen.media.id, screen.episode.id) {
                                mutableLongStateOf(0L)
                            }
                            val isOfflinePlayback = remember(screen.sources) {
                                screen.sources.isNotEmpty() && screen.sources.all {
                                    it.url.startsWith("/") || it.url.startsWith("file://")
                                }
                            }
                            StreamXPlayerScreen(
                                mediaTitle = screen.media.title,
                                episode = screen.episode,
                                sources = screen.sources,
                                initialPositionMs = screen.initialPos,
                                allEpisodes = if (isOfflinePlayback) emptyList() else screen.media.episodes,
                                externalSubtitles = if (isOfflinePlayback) emptyList()
                                    else app.extensionManager.getCachedSubtitles(screen.media.id, screen.episode.id),
                                onGetLatestSubtitles = if (isOfflinePlayback) null else {
                                    { app.extensionManager.getCachedSubtitles(screen.media.id, screen.episode.id) }
                                },
                                onPositionUpdate = { posMs, durationMs ->
                                    val now = System.currentTimeMillis()
                                    if (durationMs > 0 && (now - lastSaved.longValue > 4_000 || posMs == 0L)) {
                                        lastSaved.longValue = now
                                        val percent = (posMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                                        coroutineScope.launch {
                                            app.database.watchHistoryDao().saveProgress(
                                                WatchHistoryEntity(
                                                    mediaId = screen.media.id,
                                                    episodeId = screen.episode.id,
                                                    title = screen.media.title,
                                                    episodeTitle = screen.episode.title,
                                                    posterUrl = screen.media.posterUrl,
                                                    positionMs = posMs,
                                                    durationMs = durationMs,
                                                    percentage = percent,
                                                    lastWatchedAt = System.currentTimeMillis()
                                                )
                                            )
                                        }
                                    }
                                },
                                onNextEpisode = { nextEp ->
                                    val cached = app.extensionManager.getCachedSources(screen.media.id, nextEp.id)
                                    screenStack = screenStack.dropLast(1) +
                                        StreamXScreen.Player(screen.media, nextEp, cached, 0L)
                                },
                                onPreviousEpisode = { prevEp ->
                                    val cached = app.extensionManager.getCachedSources(screen.media.id, prevEp.id)
                                    screenStack = screenStack.dropLast(1) +
                                        StreamXScreen.Player(screen.media, prevEp, cached, 0L)
                                },
                                onResolveSources = {
                                    if (isOfflinePlayback) Result.success(screen.sources)
                                    else app.extensionManager.resolveSources(screen.media, screen.episode)
                                },
                                onResolveSourcesStreaming = if (isOfflinePlayback) null else {
                                    { app.extensionManager.resolveSourcesStreaming(screen.media, screen.episode) }
                                },
                                onForceRefreshSourcesStreaming = if (isOfflinePlayback) null else {
                                    {
                                        app.extensionManager.invalidateSourcesCache(screen.media.id, screen.episode.id)
                                        app.extensionManager.resolveSourcesStreaming(screen.media, screen.episode, forceRefresh = true)
                                    }
                                },
                                onDownloadSource = if (isOfflinePlayback) null else { src ->
                                    app.downloadManager.startDownload(
                                        mediaId = screen.media.id,
                                        episodeId = screen.episode.id,
                                        title = screen.media.title,
                                        subTitle = screen.episode.title,
                                        posterUrl = screen.media.posterUrl,
                                        streamUrl = src.url,
                                        headers = src.headers,
                                        format = src.format,
                                        quality = src.quality
                                    )
                                },
                                onClosePlayer = { popBack() }
                            )
                        }

                        else -> {}
                    }

                    // Interactive iOS left-edge swipe-back gesture strip on pushed pages
                    if (canSwipeBack && screen == currentScreen) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .width(22.dp)
                                .pointerInput(screen) {
                                    detectHorizontalDragGestures(
                                        onDragStart = { isEdgeDragging = true },
                                        onDragEnd = {
                                            isEdgeDragging = false
                                            if (rawEdgeDrag > 140f) {
                                                popBack()
                                            }
                                            rawEdgeDrag = 0f
                                        },
                                        onDragCancel = {
                                            isEdgeDragging = false
                                            rawEdgeDrag = 0f
                                        },
                                        onHorizontalDrag = { _, dragAmount ->
                                            rawEdgeDrag = (rawEdgeDrag + dragAmount).coerceAtLeast(0f)
                                        }
                                    )
                                }
                        )
                    }
                }
            }
        }
    }
}
