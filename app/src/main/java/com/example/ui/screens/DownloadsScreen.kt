package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.model.DownloadInfo
import com.example.model.DownloadStatus
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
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

@Composable
fun DownloadsScreen(
    onBackClick: () -> Unit,
    onPlayOffline: (MediaItem, Episode) -> Unit
) {
    val app = StreamXApp.instance
    val downloads by app.downloadManager.allDownloads.collectAsState(initial = emptyList())
    val storageStats = remember(downloads) { app.downloadManager.getStorageStats() }

    val activeDownloads = downloads.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.PAUSED }
    val completedDownloads = downloads.filter { it.status == DownloadStatus.COMPLETED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Downloads & Offline",
                    color = StreamXTextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${completedDownloads.size} downloaded items",
                    color = StreamXTextMuted,
                    fontSize = 11.sp
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Storage Statistics Card
            item {
                Surface(
                    color = StreamXSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Storage,
                                    contentDescription = null,
                                    tint = StreamXCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Device Storage",
                                    color = StreamXTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }

                            Text(
                                text = "${formatBytes(storageStats.availableBytes)} free",
                                color = StreamXCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val usedFraction = if (storageStats.totalStorageBytes > 0) {
                            (storageStats.appUsedBytes.toFloat() / storageStats.totalStorageBytes.toFloat()).coerceIn(0.01f, 1f)
                        } else 0.05f

                        LinearProgressIndicator(
                            progress = { usedFraction },
                            color = StreamXCyan,
                            trackColor = StreamXSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "StreamX files: ${formatBytes(storageStats.appUsedBytes)}",
                                color = StreamXTextSecondary,
                                fontSize = 11.sp
                            )
                            Text(
                                text = "Total Capacity: ${formatBytes(storageStats.totalStorageBytes)}",
                                color = StreamXTextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Active Downloads Section
            if (activeDownloads.isNotEmpty()) {
                item {
                    Text(
                        text = "Active Queue (${activeDownloads.size})",
                        color = StreamXTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(activeDownloads, key = { it.id }) { item ->
                    ActiveDownloadCard(
                        item = item,
                        onPause = { app.downloadManager.pauseDownload(item.id) },
                        onResume = { app.downloadManager.resumeDownload(item) },
                        onCancel = { app.downloadManager.cancelOrDeleteDownload(item.id) }
                    )
                }
            }

            // Completed Downloads Section
            item {
                Text(
                    text = "Downloaded Media (${completedDownloads.size})",
                    color = StreamXTextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (completedDownloads.isEmpty()) {
                item {
                    Surface(
                        color = StreamXSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = StreamXTextMuted,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "No downloaded episodes yet",
                                color = StreamXTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Download episodes from the details screen to watch offline.",
                                color = StreamXTextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            } else {
                items(completedDownloads, key = { it.id }) { item ->
                    CompletedDownloadCard(
                        item = item,
                        onPlayOffline = {
                            val offlineEpisode = Episode(
                                id = item.episodeId,
                                mediaId = item.mediaId,
                                seasonNumber = 1,
                                episodeNumber = 1,
                                title = item.subTitle,
                                overview = "Played from the local download",
                                durationMinutes = 0,
                                thumbnailUrl = item.posterUrl,
                                streamSources = listOf(
                                    StreamSource(
                                        id = "local_src",
                                        name = "Local download",
                                        quality = "Downloaded file",
                                        url = item.localFilePath ?: item.streamUrl
                                    )
                                )
                            )
                            val offlineMedia = MediaItem(
                                id = item.mediaId,
                                title = item.title,
                                overview = "",
                                posterUrl = item.posterUrl,
                                backdropUrl = item.posterUrl,
                                releaseYear = 0,
                                genres = emptyList(),
                                rating = 0.0,
                                durationMinutes = 0,
                                type = com.example.model.ContentType.MOVIE
                            )
                            onPlayOffline(offlineMedia, offlineEpisode)
                        },
                        onDelete = { app.downloadManager.cancelOrDeleteDownload(item.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun ActiveDownloadCard(
    item: DownloadInfo,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        color = StreamXSurface,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(StreamXSurfaceElevated)
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(item.posterUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = StreamXTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.subTitle,
                        color = StreamXTextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (item.status == DownloadStatus.DOWNLOADING) {
                    IconButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = "Pause",
                            tint = StreamXCyan
                        )
                    }
                } else {
                    IconButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Resume",
                            tint = StreamXCyan
                        )
                    }
                }

                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Cancel",
                        tint = StreamXRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { item.progress.coerceIn(0f, 1f) },
                color = StreamXCyan,
                trackColor = StreamXSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${(item.progress * 100).toInt()}% • ${item.status.name}",
                    color = StreamXCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${formatBytes(item.downloadedBytes)} / ${formatBytes(item.totalBytes)}",
                    color = StreamXTextMuted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun CompletedDownloadCard(
    item: DownloadInfo,
    onPlayOffline: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = StreamXSurface,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(StreamXSurfaceElevated)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(item.posterUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = StreamXTextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subTitle,
                    color = StreamXTextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FileDownloadDone,
                        contentDescription = null,
                        tint = StreamXGreen,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Downloaded • ${formatBytes(item.totalBytes.takeIf { it > 0 } ?: item.downloadedBytes)}",
                        color = StreamXTextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // Play button
            IconButton(
                onClick = onPlayOffline,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(StreamXCyan)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play offline",
                    tint = StreamXDarkBg,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Delete button
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete download",
                    tint = StreamXRed,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb > 1024) {
        String.format("%.1f GB", mb / 1024)
    } else {
        String.format("%.1f MB", mb)
    }
}
