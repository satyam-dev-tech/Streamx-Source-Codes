@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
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
import com.example.ui.components.HorizontalMediaRow
import com.example.ui.components.RatingBadge
import com.example.ui.components.TypeBadge
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXPink
import com.example.ui.theme.StreamXPurple
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXSurfaceVariant
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.launch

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
    var isResolvingSources by remember { mutableStateOf(false) }
    var sourceError by remember { mutableStateOf<String?>(null) }

    // Download quality picker sheet state
    var downloadTargetEpisode by remember { mutableStateOf<Episode?>(null) }
    var isLoadingDownloadSources by remember { mutableStateOf(false) }
    val downloadSources = remember { mutableStateListOf<StreamSource>() }

    fun playWithResolvedSources(media: MediaItem, episode: Episode, resumePos: Long) {
        sourceError = null
        // CloudStream-style instant open: hand off cached links (if any) and stream remaining links live inside the player.
        val cached = episode.streamSources.ifEmpty {
            app.extensionManager.getCachedSources(media.id, episode.id)
        }
        onPlayEpisode(media, episode, cached, resumePos)
    }

    // Observe Bookmarks State
    val bookmarks by app.database.bookmarkDao().getAllBookmarks()
        .collectAsState(initial = emptyList())
    val isBookmarked = remember(bookmarks, mediaId) {
        bookmarks.any { it.mediaId == mediaId }
    }

    // Observe Watch History
    val watchHistory by app.database.watchHistoryDao().observeHistoryForMedia(mediaId)
        .collectAsState(initial = null)

    // Observe Downloads & live progress
    val downloads by app.downloadManager.allDownloads
        .collectAsState(initial = emptyList())
    val downloadMetrics by app.downloadManager.liveMetrics
        .collectAsState(initial = emptyMap())

    LaunchedEffect(mediaId) {
        sourceError = null
        val fetched = app.extensionManager.getMediaDetails(mediaId)
        mediaItem = fetched
        isLoading = false

        if (fetched != null) {
            coroutineScope.launch {
                val catalog = app.extensionManager.getAggregatedHomeCatalog()
                relatedItems = (catalog.trending + catalog.popularMovies + catalog.popularTvShows)
                    .filter { it.id != mediaId }
                    .distinctBy { it.id }
                    .take(10)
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
                modifier = Modifier.size(48.dp)
            )
        }
        return
    }

    val loadedItem = mediaItem
    if (loadedItem == null) {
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
                    text = "StreamX keeps the provider that produced a result so it is never resolved elsewhere. " +
                        "Re-enable that extension, then search again.",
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

    val item = loadedItem

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 100.dp)
        ) {
            // 1. Header Backdrop with Gradient Scrim
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    val backdropImg = item.backdropUrl.ifBlank { item.posterUrl }
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(backdropImg)
                            .crossfade(true)
                            .build(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Multi-layer gradient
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

                    // Big center play button overlay
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(StreamXAmber)
                            .align(Alignment.Center)
                            .clickable {
                                val firstEpisode = item.episodes.firstOrNull()
                                if (firstEpisode == null) {
                                    sourceError = "This provider returned the title without any playable episode."
                                } else {
                                    playWithResolvedSources(item, firstEpisode, watchHistory?.positionMs ?: 0L)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = Color.Black,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }

            if (sourceError != null) {
                item {
                    Surface(
                        color = StreamXRed.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, StreamXRed.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "No playable source",
                                color = StreamXRed,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = sourceError!!,
                                color = StreamXTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }

            // 2. Main Metadata Card
            item {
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
                                    Surface(
                                        color = Color(0xFFF5C518),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "IMDb",
                                                color = Color.Black,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "★ ${item.imdbRating}",
                                                color = Color.Black,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (!item.imdbVotes.isNullOrBlank() && item.imdbVotes != "N/A") {
                                                Text(
                                                    text = " (${item.imdbVotes})",
                                                    color = Color(0xCC000000),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    RatingBadge(rating = item.rating)
                                }

                                if (!item.rtRating.isNullOrBlank()) {
                                    Surface(
                                        color = Color(0xFFFA320A),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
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
                                    Surface(
                                        color = Color(0xFF00CE7A),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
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
                                        formattedRuntime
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
                                        Icon(
                                            imageVector = Icons.Default.Extension,
                                            contentDescription = null,
                                            tint = StreamXCyan,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Source: ${item.providerName}",
                                            color = StreamXCyan,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        // Poster thumbnail
                        Box(
                            modifier = Modifier
                                .width(70.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, StreamXBorder, RoundedCornerShape(8.dp))
                        ) {
                            val posterImg = item.posterUrl.ifBlank { item.backdropUrl }
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(posterImg)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Genres row
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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

                    // Action Buttons (Play & Bookmark)
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val firstEpisode = item.episodes.firstOrNull()
                        val resumePos = watchHistory?.positionMs ?: 0L
                        val playLabel = when {
                            isResolvingSources -> "Resolving sources…"
                            resumePos > 0 -> "Resume (${resumePos / 60000}m)"
                            else -> "Play Now"
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White)
                                .clickable {
                                    if (firstEpisode == null) {
                                        sourceError = "This provider returned the title without any playable episode."
                                    } else {
                                        playWithResolvedSources(item, firstEpisode, resumePos)
                                    }
                                }
                                .testTag("details_play_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(21.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = playLabel,
                                    color = Color.Black,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    letterSpacing = (-0.2).sp
                                )
                            }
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
                            border = BorderStroke(
                                1.dp,
                                if (isBookmarked) StreamXAmber else StreamXBorder
                            ),
                            shape = RoundedCornerShape(23.dp),
                            modifier = Modifier
                                .height(46.dp)
                                .testTag("details_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = "Bookmark",
                                tint = if (isBookmarked) StreamXAmber else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isBookmarked) "Saved" else "Save",
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Primary Download button (opens quality picker or shows live progress / offline status)
                        val primaryDl = firstEpisode?.let { ep -> downloads.firstOrNull { it.episodeId == ep.id } }
                        val primaryProgress = primaryDl?.let { dl ->
                            ((downloadMetrics[dl.id]?.progress ?: dl.progress) * 100).toInt()
                        } ?: 0
                        OutlinedButton(
                            onClick = {
                                if (firstEpisode == null) {
                                    sourceError = "This provider returned the title without any playable episode."
                                } else if (primaryDl?.status == DownloadStatus.COMPLETED) {
                                    val localPath = primaryDl.localFilePath
                                    val localFile = localPath?.let { java.io.File(it) }
                                    if (localFile != null && localFile.exists() && localFile.length() > 0L) {
                                        val offlineEp = firstEpisode.copy(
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
                                        downloadTargetEpisode = firstEpisode
                                    }
                                } else if (primaryDl?.status == DownloadStatus.DOWNLOADING) {
                                    app.downloadManager.pauseDownload(primaryDl.id)
                                    Toast.makeText(context, "Download paused", Toast.LENGTH_SHORT).show()
                                } else {
                                    downloadTargetEpisode = firstEpisode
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
                            shape = RoundedCornerShape(23.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            modifier = Modifier
                                .height(46.dp)
                                .testTag("details_download_button")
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
                                modifier = Modifier.size(18.dp)
                            )
                            if (primaryDl?.status == DownloadStatus.DOWNLOADING) {
                                val metric = downloadMetrics[primaryDl.id]
                                val dlBytes = metric?.downloadedBytes ?: primaryDl.downloadedBytes
                                val dlTotal = metric?.totalBytes?.takeIf { it > 0L } ?: primaryDl.totalBytes
                                val dlLabel = when {
                                    dlTotal > 0L -> "$primaryProgress%"
                                    dlBytes >= 1024L * 1024L -> "${dlBytes / (1024L * 1024L)} MB"
                                    dlBytes > 0L -> "${dlBytes / 1024L} KB"
                                    else -> "…"
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(dlLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            } else if (primaryDl?.status == DownloadStatus.COMPLETED) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Offline", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Synopsis Overview
                    if (item.overview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = "Synopsis",
                            color = StreamXTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.overview,
                            color = StreamXTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }

                    // Cast Section
                    if (item.cast.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = "Starring Cast",
                            color = StreamXTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(item.cast) { actor ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(68.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(StreamXSurfaceElevated)
                                            .border(1.dp, StreamXAmber.copy(alpha = 0.5f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = actor.take(1),
                                            color = StreamXAmber,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp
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

                    // Episodes Section
                    if (item.episodes.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Episodes (${item.episodes.size})",
                                color = StreamXTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (item.seasonsCount > 1) {
                                    "${item.seasonsCount} seasons"
                                } else {
                                    "Season 1"
                                },
                                color = StreamXAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            item.episodes.forEach { ep ->
                                val isDownloaded = downloads.any { it.episodeId == ep.id && it.status.name == "COMPLETED" }

                                Surface(
                                    color = StreamXSurface,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(0.5.dp, Color(0x20FFFFFF)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { playWithResolvedSources(item, ep, 0L) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(90.dp)
                                                .height(55.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(StreamXSurfaceElevated)
                                        ) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(LocalContext.current)
                                                    .data(ep.thumbnailUrl)
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(StreamXAmber)
                                                    .align(Alignment.Center),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = null,
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(16.dp)
                                                )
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
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = if (ep.durationMinutes > 0) "${ep.durationMinutes} min" else "Full video",
                                                color = StreamXTextMuted,
                                                fontSize = 11.sp
                                            )
                                        }

                                        IconButton(
                                            onClick = {
                                                val existing = downloads.firstOrNull { it.episodeId == ep.id }
                                                if (existing?.status == DownloadStatus.COMPLETED) {
                                                    app.downloadManager.cancelOrDeleteDownload(existing.id)
                                                    Toast.makeText(context, "Removed download for ${ep.title}", Toast.LENGTH_SHORT).show()
                                                } else if (existing?.status == DownloadStatus.DOWNLOADING) {
                                                    app.downloadManager.pauseDownload(existing.id)
                                                    Toast.makeText(context, "Paused ${ep.title}", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    downloadTargetEpisode = ep
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (isDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                                contentDescription = "Download",
                                                tint = if (isDownloaded) StreamXGreen else StreamXTextMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Related Content
            if (relatedItems.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalMediaRow(
                        title = "You Might Also Like",
                        items = relatedItems,
                        onItemClick = { onNavigateToMedia(it.id) }
                    )
                }
            }
        }

        // Top Floating iOS Liquid Glass Action Bar (Back & Share)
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
                    Toast.makeText(context, "Shared link to ${item.title}", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    // Download Quality Picker Sheet (streams links live & passes full HTTP headers/format to DownloadManager)
    val dlEpisode = downloadTargetEpisode
    if (dlEpisode != null) {
        LaunchedEffect(dlEpisode.id) {
            downloadSources.clear()
            val cached = dlEpisode.streamSources.ifEmpty {
                app.extensionManager.getCachedSources(item.id, dlEpisode.id)
            }
            cached.distinctBy { it.url }.forEach { downloadSources.add(it) }
            isLoadingDownloadSources = true
            try {
                app.extensionManager.resolveSourcesStreaming(item, dlEpisode).collect { src ->
                    if (downloadSources.none { it.url == src.url }) {
                        downloadSources.add(src)
                    }
                }
            } catch (_: Exception) {
            } finally {
                isLoadingDownloadSources = false
            }
        }

        fun dlQualityRank(q: String): Int {
            val l = q.lowercase()
            return when {
                l.contains("4k") || l.contains("2160") -> 5000
                l.contains("1440") || l.contains("2k") -> 4000
                l.contains("1080") -> 3000
                l.contains("720") -> 2000
                l.contains("480") -> 1000
                l.contains("360") -> 500
                else -> 1500
            }
        }

        ModalBottomSheet(
            onDismissRequest = { downloadTargetEpisode = null },
            containerColor = StreamXSurface
        ) {
            val sortedSources = downloadSources.sortedByDescending { dlQualityRank(it.quality) }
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
                        Text("Download Quality", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${item.title} · ${dlEpisode.title}",
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isLoadingDownloadSources) {
                        CircularProgressIndicator(
                            color = IosBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (sortedSources.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isLoadingDownloadSources) "Finding downloadable links…" else "No downloadable sources found.",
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
                                    downloadTargetEpisode = null
                                    app.downloadManager.startDownload(
                                        mediaId = item.id,
                                        episodeId = dlEpisode.id,
                                        title = item.title,
                                        subTitle = dlEpisode.title,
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
                            Icon(Icons.Default.Download, contentDescription = "Download", tint = IosBlue, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}
