@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.example.model.DownloadStatus
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.player.SourceSelector
import com.example.ui.components.HorizontalMediaRow
import com.example.ui.components.IosGlassChip
import com.example.ui.components.RatingBadge
import com.example.ui.components.TypeBadge
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXPurple
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.launch
import java.io.File

private const val EPISODE_PAGE_SIZE = 50

@Composable
fun DetailsScreen(
    mediaId: String,
    onBackClick: () -> Unit,
    onPlayEpisode: (MediaItem, Episode, List<StreamSource>, Long) -> Unit,
    onNavigateToMedia: (String) -> Unit
) {
    val app = StreamXApp.instance
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var mediaItem by remember { mutableStateOf<MediaItem?>(null) }
    var relatedItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var sourceError by remember { mutableStateOf<String?>(null) }
    var expandPlot by remember { mutableStateOf(false) }

    // Season & episode pagination (CloudStream 3 style)
    var selectedSeason by remember { mutableIntStateOf(-1) }
    var selectedPageIdx by remember { mutableIntStateOf(0) }

    // CloudStream-style Links / Servers sheet (works for both Play & Download!)
    var sheetEpisode by remember { mutableStateOf<Episode?>(null) }
    var sheetIsDownloadMode by remember { mutableStateOf(false) }
    var sheetForceRefreshTick by remember { mutableIntStateOf(0) }
    var isLoadingSheetSources by remember { mutableStateOf(false) }
    val sheetSources = remember { mutableStateListOf<StreamSource>() }

    fun playWithResolvedSources(media: MediaItem, episode: Episode, resumePos: Long, explicitSources: List<StreamSource>? = null) {
        sourceError = null
        val cached = explicitSources?.takeIf { it.isNotEmpty() }
            ?: episode.streamSources.ifEmpty {
                app.extensionManager.getCachedSources(media.id, episode.id)
            }
        onPlayEpisode(media, episode, cached, resumePos)
    }

    val bookmarks by app.database.bookmarkDao().getAllBookmarks()
        .collectAsState(initial = emptyList())
    val isBookmarked = remember(bookmarks, mediaId) {
        bookmarks.any { it.mediaId == mediaId }
    }

    val watchHistory by app.database.watchHistoryDao().observeHistoryForMedia(mediaId)
        .collectAsState(initial = null)

    val downloads by app.downloadManager.allDownloads
        .collectAsState(initial = emptyList())
    val downloadMetrics by app.downloadManager.liveMetrics
        .collectAsState(initial = emptyMap())

    LaunchedEffect(mediaId) {
        sourceError = null
        isLoading = true
        selectedSeason = -1
        selectedPageIdx = 0
        expandPlot = false

        val fetched = app.extensionManager.getMediaDetails(mediaId)
        mediaItem = fetched
        isLoading = false

        if (fetched != null) {
            if (fetched.recommendations.isNotEmpty()) {
                // CloudStream 3 behavior: prefer provider-native LoadResponse.recommendations
                relatedItems = fetched.recommendations.filter { it.id != mediaId }.take(15)
            } else {
                coroutineScope.launch {
                    val catalog = app.extensionManager.getAggregatedHomeCatalog()
                    relatedItems = (catalog.trending + catalog.popularMovies + catalog.popularTvShows)
                        .filter { it.id != mediaId }
                        .distinctBy { it.id }
                        .take(10)
                }
            }
        }
    }

    if (isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StreamXDarkBg)
                .statusBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                color = StreamXAmber,
                strokeWidth = 3.dp,
                modifier = Modifier.size(44.dp)
            )
        }
        return
    }

    val item = mediaItem
    if (item == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StreamXDarkBg)
                .statusBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.Extension,
                    contentDescription = null,
                    tint = StreamXCyan,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "This title's provider is not available",
                    color = StreamXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Re-enable the extension that provided this title, then open it again.",
                    color = StreamXTextMuted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onBackClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StreamXAmber,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Back", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val seasons = remember(item.episodes) {
        item.episodes.map { it.seasonNumber }.distinct().sorted()
    }
    val activeSeason = if (selectedSeason in seasons) selectedSeason else (seasons.firstOrNull() ?: 1)
    val seasonEpisodes = remember(item.episodes, activeSeason) {
        if (seasons.size <= 1) item.episodes else item.episodes.filter { it.seasonNumber == activeSeason }
    }
    val totalPages = ((seasonEpisodes.size - 1).coerceAtLeast(0) / EPISODE_PAGE_SIZE) + 1
    val safePageIdx = selectedPageIdx.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
    val visibleEpisodes = remember(seasonEpisodes, safePageIdx) {
        if (seasonEpisodes.size <= EPISODE_PAGE_SIZE) {
            seasonEpisodes
        } else {
            val from = safePageIdx * EPISODE_PAGE_SIZE
            seasonEpisodes.subList(from, (from + EPISODE_PAGE_SIZE).coerceAtMost(seasonEpisodes.size))
        }
    }

    // CloudStream smart resume: jump straight back into the exact last-watched episode!
    val lastWatchedEpisode = remember(item.episodes, watchHistory?.episodeId) {
        watchHistory?.episodeId?.let { id -> item.episodes.firstOrNull { it.id == id } }
    }
    val primaryEpisode = lastWatchedEpisode ?: item.episodes.firstOrNull()
    val primaryResumePos = if (lastWatchedEpisode != null) (watchHistory?.positionMs ?: 0L) else 0L
    val isSeries = item.episodes.size > 1 || seasons.size > 1

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 100.dp)
        ) {
            // 1. Header Backdrop with CloudStream-style big center Play trigger
            item(key = "details_backdrop") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    val backdropImg = item.backdropUrl.ifBlank { item.posterUrl }
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(backdropImg)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0x99000000),
                                        Color.Transparent,
                                        Color(0xCC000000),
                                        StreamXDarkBg
                                    )
                                )
                            )
                    )

                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.94f))
                            .align(Alignment.Center)
                            .clickable {
                                if (primaryEpisode == null) {
                                    sourceError = "This provider returned the title without any playable episode."
                                } else {
                                    playWithResolvedSources(item, primaryEpisode, primaryResumePos)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }

            if (sourceError != null) {
                item(key = "details_error") {
                    Surface(
                        color = StreamXRed.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StreamXRed.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("No playable source", color = StreamXRed, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(sourceError.orEmpty(), color = StreamXTextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }

            // 2. Main Metadata + CloudStream Action Row (Play Now / Links / Save / Download)
            item(key = "details_meta") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = StreamXTextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Black
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!item.imdbRating.isNullOrBlank() && item.imdbRating != "N/A") {
                                    Surface(color = Color(0xFFF5C518), shape = RoundedCornerShape(4.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text("IMDb", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Black)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("★ ${item.imdbRating}", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                } else if (item.rating > 0.0) {
                                    RatingBadge(rating = item.rating)
                                }

                                if (!item.rtRating.isNullOrBlank()) {
                                    Surface(color = Color(0xFFFA320A), shape = RoundedCornerShape(4.dp)) {
                                        Text(
                                            text = "RT ${item.rtRating}",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                if (!item.metaRating.isNullOrBlank()) {
                                    Surface(color = Color(0xFF00CE7A), shape = RoundedCornerShape(4.dp)) {
                                        Text(
                                            text = "Meta ${item.metaRating}",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TypeBadge(text = item.type.label)
                                Spacer(modifier = Modifier.width(8.dp))
                                val formattedRuntime = if (item.durationMinutes > 0) {
                                    com.example.data.remote.MdbListRepository.formatRuntime(item.durationMinutes)
                                } else null
                                Text(
                                    text = listOfNotNull(
                                        item.releaseYear.takeIf { it > 0 }?.toString(),
                                        formattedRuntime,
                                        if (seasons.size > 1) "${seasons.size} Seasons" else null
                                    ).joinToString(" • ").ifBlank { item.type.label },
                                    color = StreamXTextSecondary,
                                    fontSize = 12.sp
                                )
                            }

                            if (item.providerName.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Surface(
                                    color = StreamXPurple.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(0.5.dp, StreamXPurple.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Icon(Icons.Default.Extension, contentDescription = null, tint = StreamXCyan, modifier = Modifier.size(11.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = item.providerName,
                                            color = StreamXCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .width(78.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, StreamXBorder, RoundedCornerShape(10.dp))
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(item.posterUrl.ifBlank { item.backdropUrl })
                                    .crossfade(true)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (item.genres.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(item.genres) { genre ->
                                Surface(
                                    color = StreamXSurfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.5.dp, StreamXBorder)
                                ) {
                                    Text(
                                        text = genre,
                                        color = StreamXTextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Primary Play Now / Resume Button (CloudStream 3 style full-width hero CTA)
                    Spacer(modifier = Modifier.height(16.dp))
                    val playLabel = when {
                        primaryEpisode == null -> "Unavailable"
                        primaryResumePos > 10_000L && isSeries ->
                            "Resume S${primaryEpisode.seasonNumber}:E${primaryEpisode.episodeNumber} · ${primaryResumePos / 60000}m"
                        primaryResumePos > 10_000L ->
                            "Resume Movie · ${primaryResumePos / 60000}m"
                        isSeries ->
                            "Play S${primaryEpisode.seasonNumber}:E${primaryEpisode.episodeNumber}"
                        else -> "Play Now"
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.White)
                            .clickable {
                                if (primaryEpisode == null) {
                                    sourceError = "This provider returned the title without any playable episode."
                                } else {
                                    playWithResolvedSources(item, primaryEpisode, primaryResumePos)
                                }
                            }
                            .testTag("details_play_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = playLabel,
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = (-0.2).sp
                            )
                        }
                    }

                    // Secondary CloudStream action row: Links | Save | Download
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (primaryEpisode != null) {
                                    sheetIsDownloadMode = false
                                    sheetEpisode = primaryEpisode
                                }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = StreamXTextPrimary),
                            border = BorderStroke(1.dp, StreamXBorder),
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Icon(Icons.Default.Source, contentDescription = "Links", tint = IosBlue, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Links", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    if (isBookmarked) {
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
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (isBookmarked) StreamXAmber else StreamXTextPrimary
                            ),
                            border = BorderStroke(1.dp, if (isBookmarked) StreamXAmber else StreamXBorder),
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f).height(42.dp).testTag("details_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Bookmark",
                                tint = if (isBookmarked) StreamXAmber else Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(if (isBookmarked) "Saved" else "Save", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }

                        val primaryDl = primaryEpisode?.let { ep -> downloads.firstOrNull { it.episodeId == ep.id } }
                        val primaryProgress = primaryDl?.let { dl ->
                            ((downloadMetrics[dl.id]?.progress ?: dl.progress) * 100).toInt()
                        } ?: 0
                        OutlinedButton(
                            onClick = {
                                if (primaryEpisode == null) {
                                    sourceError = "This provider returned the title without any playable episode."
                                } else if (primaryDl?.status == DownloadStatus.COMPLETED) {
                                    val localFile = primaryDl.localFilePath?.let { File(it) }
                                    if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                                        val offlineEp = primaryEpisode.copy(
                                            streamSources = listOf(
                                                StreamSource(
                                                    id = "local_${primaryDl.id}",
                                                    name = "Offline download",
                                                    quality = "Offline",
                                                    url = localFile.absolutePath,
                                                    format = localFile.extension.uppercase().ifBlank { "MP4" }
                                                )
                                            )
                                        )
                                        onPlayEpisode(item, offlineEp, offlineEp.streamSources, 0L)
                                    } else {
                                        sheetIsDownloadMode = true
                                        sheetEpisode = primaryEpisode
                                    }
                                } else if (primaryDl?.status == DownloadStatus.DOWNLOADING) {
                                    app.downloadManager.pauseDownload(primaryDl.id)
                                    Toast.makeText(context, "Download paused", Toast.LENGTH_SHORT).show()
                                } else {
                                    sheetIsDownloadMode = true
                                    sheetEpisode = primaryEpisode
                                }
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = when (primaryDl?.status) {
                                    DownloadStatus.COMPLETED -> StreamXGreen
                                    DownloadStatus.DOWNLOADING -> IosBlue
                                    else -> StreamXTextPrimary
                                }
                            ),
                            border = BorderStroke(
                                1.dp,
                                when (primaryDl?.status) {
                                    DownloadStatus.COMPLETED -> StreamXGreen
                                    DownloadStatus.DOWNLOADING -> IosBlue
                                    else -> StreamXBorder
                                }
                            ),
                            shape = RoundedCornerShape(22.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.weight(1f).height(42.dp).testTag("details_download_button")
                        ) {
                            Icon(
                                imageVector = if (primaryDl?.status == DownloadStatus.COMPLETED) {
                                    Icons.Default.DownloadDone
                                } else {
                                    Icons.Default.Download
                                },
                                contentDescription = "Download",
                                tint = when (primaryDl?.status) {
                                    DownloadStatus.COMPLETED -> StreamXGreen
                                    DownloadStatus.DOWNLOADING -> IosBlue
                                    else -> Color.White
                                },
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val dlLabel = when (primaryDl?.status) {
                                DownloadStatus.COMPLETED -> "Offline"
                                DownloadStatus.DOWNLOADING -> {
                                    val m = downloadMetrics[primaryDl.id]
                                    val tot = m?.totalBytes?.takeIf { it > 0L } ?: primaryDl.totalBytes
                                    if (tot > 0L) "$primaryProgress%" else "…"
                                }
                                else -> "Save File"
                            }
                            Text(dlLabel, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }

                    // Synopsis with Read More toggle
                    if (item.overview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text("Synopsis", color = StreamXTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.overview,
                            color = StreamXTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            maxLines = if (expandPlot) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { expandPlot = !expandPlot }
                        )
                        if (item.overview.length > 180) {
                            Text(
                                text = if (expandPlot) "Show less" else "Read more",
                                color = IosBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clickable { expandPlot = !expandPlot }
                            )
                        }
                    }

                    // Cast Row
                    if (item.cast.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text("Cast", color = StreamXTextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(item.cast.take(20)) { actor ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(68.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(StreamXSurfaceElevated)
                                            .border(1.dp, StreamXAmber.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = actor.take(1).uppercase(),
                                            color = StreamXAmber,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 17.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = actor,
                                        color = StreamXTextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. CloudStream 3 Seasons & Episodes Section
            if (item.episodes.isNotEmpty() && isSeries) {
                item(key = "details_episodes_header") {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Spacer(modifier = Modifier.height(22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Episodes (${seasonEpisodes.size})",
                                color = StreamXTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (seasons.size > 1) {
                                Text(
                                    text = "${seasons.size} Seasons",
                                    color = IosBlue,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (seasons.size > 1) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(seasons) { s ->
                                    IosGlassChip(
                                        label = "Season $s",
                                        isSelected = s == activeSeason,
                                        selectedBgColor = IosBlue,
                                        selectedTextColor = Color.White,
                                        onClick = {
                                            selectedSeason = s
                                            selectedPageIdx = 0
                                        }
                                    )
                                }
                            }
                        }

                        if (totalPages > 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items((0 until totalPages).toList()) { pageIdx ->
                                    val startEp = pageIdx * EPISODE_PAGE_SIZE + 1
                                    val endEp = ((pageIdx + 1) * EPISODE_PAGE_SIZE).coerceAtMost(seasonEpisodes.size)
                                    IosGlassChip(
                                        label = "$startEp–$endEp",
                                        isSelected = pageIdx == safePageIdx,
                                        onClick = { selectedPageIdx = pageIdx }
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                items(visibleEpisodes, key = { it.id }) { ep ->
                    val existingDl = downloads.firstOrNull { it.episodeId == ep.id }
                    val isDownloaded = existingDl?.status == DownloadStatus.COMPLETED
                    val epProgress = if (watchHistory?.episodeId == ep.id) {
                        watchHistory?.percentage?.coerceIn(0f, 1f) ?: 0f
                    } else 0f

                    Surface(
                        color = StreamXSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            0.5.dp,
                            if (watchHistory?.episodeId == ep.id) IosBlue.copy(alpha = 0.55f) else Color(0x20FFFFFF)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp)
                            .clickable {
                                val resume = if (watchHistory?.episodeId == ep.id) (watchHistory?.positionMs ?: 0L) else 0L
                                playWithResolvedSources(item, ep, resume)
                            }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(92.dp)
                                        .height(56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(StreamXSurfaceElevated)
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(ep.thumbnailUrl.ifBlank { item.posterUrl })
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.9f))
                                            .align(Alignment.Center),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "E${ep.episodeNumber} • ${ep.title}",
                                        color = StreamXTextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ep.overview.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = ep.overview,
                                            color = StreamXTextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (ep.durationMinutes > 0) "${ep.durationMinutes} min" else "Episode ${ep.episodeNumber}",
                                            color = StreamXTextMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        sheetIsDownloadMode = false
                                        sheetEpisode = ep
                                    }
                                ) {
                                    Icon(Icons.Default.Source, contentDescription = "Links", tint = StreamXTextSecondary, modifier = Modifier.size(18.dp))
                                }

                                IconButton(
                                    onClick = {
                                        if (existingDl?.status == DownloadStatus.COMPLETED) {
                                            app.downloadManager.cancelOrDeleteDownload(existingDl.id)
                                            Toast.makeText(context, "Removed download for ${ep.title}", Toast.LENGTH_SHORT).show()
                                        } else if (existingDl?.status == DownloadStatus.DOWNLOADING) {
                                            app.downloadManager.pauseDownload(existingDl.id)
                                            Toast.makeText(context, "Paused ${ep.title}", Toast.LENGTH_SHORT).show()
                                        } else {
                                            sheetIsDownloadMode = true
                                            sheetEpisode = ep
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (isDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                        contentDescription = "Download",
                                        tint = if (isDownloaded) StreamXGreen else StreamXTextMuted,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            if (epProgress > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.5.dp)
                                        .background(Color(0x28FFFFFF))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(epProgress)
                                            .height(2.5.dp)
                                            .background(IosBlue)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Related / Recommendations (CloudStream LoadResponse.recommendations first)
            if (relatedItems.isNotEmpty()) {
                item(key = "details_related") {
                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalMediaRow(
                        title = if (item.recommendations.isNotEmpty()) "More Like This" else "You Might Also Like",
                        items = relatedItems,
                        onItemClick = { onNavigateToMedia(it.id) }
                    )
                }
            }
        }

        // Top Floating iOS Liquid Glass Action Bar (Back & Real Android Share)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.example.ui.components.IosBackButton(onClick = onBackClick)

            com.example.ui.components.IosCircularGlassButton(
                icon = Icons.Default.Share,
                contentDescription = "Share",
                onClick = {
                    val shareText = buildString {
                        append(item.title)
                        if (item.releaseYear > 0) append(" (${item.releaseYear})")
                        if (item.shareUrl.startsWith("http", ignoreCase = true)) {
                            append("\n")
                            append(item.shareUrl)
                        }
                    }
                    runCatching {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share ${item.title}"))
                    }
                }
            )
        }
    }

    // CloudStream 3-style Links / Download Picker Sheet
    val targetEp = sheetEpisode
    if (targetEp != null) {
        LaunchedEffect(targetEp.id, sheetForceRefreshTick) {
            val forceRefresh = sheetForceRefreshTick > 0
            sheetSources.clear()
            if (!forceRefresh) {
                val cached = targetEp.streamSources.ifEmpty {
                    app.extensionManager.getCachedSources(item.id, targetEp.id)
                }
                cached.distinctBy { it.url }.forEach { sheetSources.add(it) }
            }
            isLoadingSheetSources = true
            try {
                if (forceRefresh) app.extensionManager.invalidateSourcesCache(item.id, targetEp.id)
                app.extensionManager.resolveSourcesStreaming(item, targetEp, forceRefresh = forceRefresh).collect { src ->
                    if (sheetSources.none { it.url == src.url }) {
                        sheetSources.add(src)
                    }
                }
            } catch (_: Exception) {
            } finally {
                isLoadingSheetSources = false
            }
        }

        ModalBottomSheet(
            onDismissRequest = {
                sheetEpisode = null
                sheetForceRefreshTick = 0
            },
            containerColor = StreamXSurface
        ) {
            val sortedSources = SourceSelector.sortForDisplay(sheetSources)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (sheetIsDownloadMode) "Download Links" else "Play Links",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${item.title} · ${targetEp.title}",
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isLoadingSheetSources) {
                        CircularProgressIndicator(color = IosBlue, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        IconButton(onClick = { sheetForceRefreshTick += 1 }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh links", tint = IosBlue)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (sortedSources.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isLoadingSheetSources) "Finding stream links…" else "No links found. Tap refresh to retry.",
                            color = StreamXTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    sortedSources.forEach { src ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    sheetEpisode = null
                                    sheetForceRefreshTick = 0
                                    if (sheetIsDownloadMode) {
                                        app.downloadManager.startDownload(
                                            mediaId = item.id,
                                            episodeId = targetEp.id,
                                            title = item.title,
                                            subTitle = targetEp.title,
                                            posterUrl = item.posterUrl,
                                            streamUrl = src.url,
                                            headers = src.headers,
                                            format = src.format,
                                            quality = src.quality
                                        )
                                        Toast.makeText(
                                            context,
                                            "Downloading ${src.quality} (${src.format}) — check Downloads",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        val ordered = listOf(src) + sortedSources.filterNot { it.url == src.url }
                                        val resume = if (watchHistory?.episodeId == targetEp.id) (watchHistory?.positionMs ?: 0L) else 0L
                                        playWithResolvedSources(item, targetEp, resume, ordered)
                                    }
                                }
                                .padding(vertical = 12.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (src.quality.contains("4K", true)) IosOrange.copy(alpha = 0.2f) else IosBlue.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = src.quality,
                                    color = if (src.quality.contains("4K", true)) IosOrange else IosBlue,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${src.format} · ${src.providerName}", color = StreamXTextSecondary, fontSize = 11.5.sp)
                            }
                            Icon(
                                imageVector = if (sheetIsDownloadMode) Icons.Default.Download else Icons.Default.PlayArrow,
                                contentDescription = if (sheetIsDownloadMode) "Download" else "Play",
                                tint = IosBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
