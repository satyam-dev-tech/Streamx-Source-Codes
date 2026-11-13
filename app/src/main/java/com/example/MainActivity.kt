package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.local.WatchHistoryEntity
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.player.StreamXPlayerScreen
import com.example.ui.components.StreamXNavTab
import com.example.ui.components.StreamXPillNavigationBar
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

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.lagradost.cloudstream3.CloudStreamApp.context = applicationContext
        enableEdgeToEdge()
        setContent {
            StreamXTheme {
                StreamXMainApp()
            }
        }
    }
}

/**
 * Root composable.
 *
 * Insets are owned per screen: the Scaffold contributes no window insets of its own, so a screen
 * cannot accidentally receive the status-bar padding twice, and the hero of the home screen is
 * inset exactly once (see HomeScreen).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamXMainApp() {
    val app = StreamXApp.instance
    val coroutineScope = rememberCoroutineScope()

    var currentNavTab by remember { mutableStateOf(StreamXNavTab.HOME) }
    var screenStack by remember { mutableStateOf<List<StreamXScreen>>(listOf(StreamXScreen.Home)) }

    val currentScreen = screenStack.lastOrNull() ?: StreamXScreen.Home

    fun navigateTo(screen: StreamXScreen) {
        screenStack = screenStack + screen
    }

    fun popBack(): Boolean {
        return if (screenStack.size > 1) {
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

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg),
        // No Scaffold insets: every screen applies the system-bar insets it actually needs once.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = !isPlayerActive,
                enter = slideInVertically { it },
                exit = slideOutVertically { it }
            ) {
                StreamXPillNavigationBar(
                    currentTab = currentNavTab,
                    onTabSelected = { tab -> switchTab(tab) }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isPlayerActive) PaddingValues(0.dp) else innerPadding)
        ) {
            when (val screen = currentScreen) {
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
                            if (sources.isEmpty()) {
                                navigateTo(StreamXScreen.Player(media, ep, emptyList(), resumePos))
                            } else {
                                navigateTo(StreamXScreen.Player(media, ep, sources, resumePos))
                            }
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
        }
    }
}
