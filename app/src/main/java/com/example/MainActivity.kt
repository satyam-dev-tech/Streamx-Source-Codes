package com.example

import android.graphics.Color
import android.os.Bundle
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.example.data.local.WatchHistoryEntity
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.player.StreamXPlayerScreen
import com.example.ui.components.StreamXNavTab
import com.example.ui.components.StreamXPillNavigationBar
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
import com.example.ui.theme.StreamXDarkBg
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
        com.lagradost.cloudstream3.CloudStreamApp.context = applicationContext
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        // Unlock ProMotion-style 120 Hz immediately on first frame.
        DisplayRefreshRate.applyPreferredRefreshRate(this, enableHighRefresh = true)

        setContent {
            val highRefresh by StreamXApp.instance.preferences.highRefreshRate
                .collectAsState(initial = true)
            LaunchedEffect(highRefresh) {
                highRefreshEnabled = highRefresh
                DisplayRefreshRate.applyPreferredRefreshRate(this@MainActivity, highRefresh)
            }
            StreamXTheme {
                StreamXMainApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DisplayRefreshRate.applyPreferredRefreshRate(this, highRefreshEnabled)
    }
}

/**
 * Root composable with authentic iOS push/pop/modal navigation transitions,
 * floating Liquid Glass tab bar, and interactive left-edge swipe-back gesture.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamXMainApp() {
    val app = StreamXApp.instance
    val coroutineScope = rememberCoroutineScope()

    var currentNavTab by remember { mutableStateOf(StreamXNavTab.HOME) }
    var screenStack by remember { mutableStateOf<List<StreamXScreen>>(listOf(StreamXScreen.Home)) }
    var transitionType by remember { mutableStateOf(NavTransitionType.TAB) }

    val currentScreen = screenStack.lastOrNull() ?: StreamXScreen.Home

    fun navigateTo(screen: StreamXScreen) {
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

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg),
        containerColor = StreamXDarkBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(tween(280, easing = IosMotion.EaseOutIos)) { it } +
                    fadeIn(tween(200)),
                exit = slideOutVertically(tween(220, easing = IosMotion.EaseInOutIos)) { it } +
                    fadeOut(tween(150))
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
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    when (transitionType) {
                        NavTransitionType.PUSH -> IosMotion.iosPushTransform()
                        NavTransitionType.POP -> IosMotion.iosPopTransform()
                        NavTransitionType.MODAL_OPEN -> IosMotion.iosModalPresentTransform()
                        NavTransitionType.MODAL_CLOSE -> IosMotion.iosModalDismissTransform()
                        NavTransitionType.TAB -> IosMotion.iosTabTransform()
                    }
                },
                label = "ios_screen_transition"
            ) { screen ->
                var rawEdgeDrag by remember(screen) { mutableFloatStateOf(0f) }
                var isEdgeDragging by remember(screen) { mutableStateOf(false) }
                val edgeDragOffset by androidx.compose.animation.core.animateFloatAsState(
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
                        .background(StreamXDarkBg)
                        .graphicsLayer {
                            translationX = edgeDragOffset
                        }
                ) {
                    when (screen) {
                        is StreamXScreen.Home -> HomeScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) },
                            onPlayMedia = { media, episode, sources, initialPos ->
                                navigateTo(StreamXScreen.Player(media, episode, sources, initialPos))
                            },
                            onNavigateToSearch = { switchTab(StreamXNavTab.SEARCH) },
                            onNavigateToExtensions = { navigateTo(StreamXScreen.Extensions) },
                            onNavigateToDiscover = { switchTab(StreamXNavTab.DISCOVER) }
                        )

                        is StreamXScreen.Discover -> DiscoverScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) }
                        )

                        is StreamXScreen.Search -> SearchScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) }
                        )

                        is StreamXScreen.Bookmarks -> BookmarksScreen(
                            onNavigateToDetails = { mediaId -> navigateTo(StreamXScreen.Details(mediaId)) },
                            onNavigateToDiscover = { switchTab(StreamXNavTab.DISCOVER) }
                        )

                        is StreamXScreen.Settings -> SettingsScreen(
                            onNavigateToExtensions = { navigateTo(StreamXScreen.Extensions) },
                            onNavigateToDownloads = { navigateTo(StreamXScreen.Downloads) }
                        )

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
                            StreamXPlayerScreen(
                                mediaTitle = screen.media.title,
                                episode = screen.episode,
                                sources = screen.sources,
                                initialPositionMs = screen.initialPos,
                                allEpisodes = screen.media.episodes,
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
                                    coroutineScope.launch {
                                        val sources = app.extensionManager
                                            .resolveSources(screen.media, nextEp)
                                            .getOrDefault(emptyList())
                                        screenStack = screenStack.dropLast(1) +
                                            StreamXScreen.Player(screen.media, nextEp, sources, 0L)
                                    }
                                },
                                onPreviousEpisode = { prevEp ->
                                    coroutineScope.launch {
                                        val sources = app.extensionManager
                                            .resolveSources(screen.media, prevEp)
                                            .getOrDefault(emptyList())
                                        screenStack = screenStack.dropLast(1) +
                                            StreamXScreen.Player(screen.media, prevEp, sources, 0L)
                                    }
                                },
                                onResolveSources = {
                                    app.extensionManager.resolveSources(screen.media, screen.episode)
                                },
                                onClosePlayer = { popBack() }
                            )
                        }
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
