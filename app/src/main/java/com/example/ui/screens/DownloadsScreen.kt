package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileDownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.StreamXApp
import com.example.download.DownloadMetrics
import com.example.model.ContentType
import com.example.model.DownloadInfo
import com.example.model.DownloadStatus
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.ui.components.IosBackButton
import com.example.ui.components.IosGroupedCard
import com.example.ui.components.IosSectionLabel
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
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
    val liveMetrics by app.downloadManager.liveMetrics.collectAsState(initial = emptyMap())
    val failureReasons by app.downloadManager.failureReasons.collectAsState(initial = emptyMap())
    val storageStats = remember(downloads) { app.downloadManager.getStorageStats() }

    val activeDownloads = downloads.filter {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.QUEUED ||
            it.status == DownloadStatus.PAUSED
    }
    val failedDownloads = downloads.filter { it.status == DownloadStatus.FAILED }
    val completedDownloads = downloads.filter { it.status == DownloadStatus.COMPLETED }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IosBackButton(onClick = onBackClick)

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Downloads",
                    color = StreamXTextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
                Text(
                    text = "${completedDownloads.size} offline · ${activeDownloads.size} active" +
                        if (failedDownloads.isNotEmpty()) " · ${failedDownloads.size} failed" else "",
                    color = StreamXTextSecondary,
                    fontSize = 12.sp
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Storage Summary Card
            item {
                IosGroupedCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Storage,
                                    contentDescription = null,
                                    tint = IosBlue,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Device Storage",
                                    color = StreamXTextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                            }

                            Text(
                                text = "${formatBytes(storageStats.availableBytes)} free",
                                color = IosBlue,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val usedFraction = if (storageStats.totalStorageBytes > 0) {
                            (storageStats.appUsedBytes.toFloat() / storageStats.totalStorageBytes.toFloat()).coerceIn(0.01f, 1f)
                        } else 0.02f

                        LinearProgressIndicator(
                            progress = { usedFraction },
                            color = IosBlue,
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
                                text = "StreamX: ${formatBytes(storageStats.appUsedBytes)}",
                                color = StreamXTextSecondary,
                                fontSize = 12.sp
                            )
                            Text(
                                text = "Total: ${formatBytes(storageStats.totalStorageBytes)}",
                                color = StreamXTextMuted,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            if (activeDownloads.isNotEmpty()) {
                item {
                    IosSectionLabel("Active Queue (${activeDownloads.size})", modifier = Modifier.padding(start = 4.dp))
                }

                items(activeDownloads, key = { it.id }) { item ->
                    ActiveDownloadCard(
                        item = item,
                        metrics = liveMetrics[item.id],
                        onPause = { app.downloadManager.pauseDownload(item.id) },
                        onResume = { app.downloadManager.resumeDownload(item) },
                        onCancel = { app.downloadManager.cancelOrDeleteDownload(item.id) }
                    )
                }
            }

            if (failedDownloads.isNotEmpty()) {
                item {
                    IosSectionLabel("Failed (${failedDownloads.size})", modifier = Modifier.padding(start = 4.dp))
                }

                items(failedDownloads, key = { it.id }) { item ->
                    ActiveDownloadCard(
                        item = item,
                        metrics = null,
                        errorReason = failureReasons[item.id],
                        onPause = { app.downloadManager.pauseDownload(item.id) },
                        onResume = { app.downloadManager.resumeDownload(item) },
                        onCancel = { app.downloadManager.cancelOrDeleteDownload(item.id) }
                    )
                }
            }

            item {
                IosSectionLabel("Downloaded (${completedDownloads.size})", modifier = Modifier.padding(start = 4.dp))
            }

            if (completedDownloads.isEmpty()) {
                item {
                    IosGroupedCard {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = null,
                                tint = StreamXTextMuted,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "No Downloads Yet",
                                color = StreamXTextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap Download on any movie, episode, or inside the player to watch offline.",
                                color = StreamXTextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                items(completedDownloads, key = { it.id }) { item ->
                    CompletedDownloadCard(
                        item = item,
                        onPlayOffline = {
                            val localPath = item.localFilePath
                            val localFile = localPath?.let { java.io.File(it) }
                            if (localFile == null || !localFile.exists() || localFile.length() == 0L) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Offline file missing — tap Retry or re-download",
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                                return@CompletedDownloadCard
                            }
                            val offlineEpisode = Episode(
                                id = item.episodeId,
                                mediaId = item.mediaId,
                                seasonNumber = 1,
                                episodeNumber = 1,
                                title = item.subTitle,
                                overview = "Played offline from device storage",
                                durationMinutes = 0,
                                thumbnailUrl = item.posterUrl,
                                streamSources = listOf(
                                    StreamSource(
                                        id = "local_${item.id}",
                                        name = "Offline download",
                                        quality = "Offline",
                                        url = localFile.absolutePath,
                                        format = localFile.extension.uppercase().ifBlank { "MP4" }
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
                                type = ContentType.MOVIE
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
    metrics: DownloadMetrics? = null,
    errorReason: String? = null,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit
) {
    val progress = metrics?.progress ?: item.progress
    val downloadedBytes = metrics?.downloadedBytes ?: item.downloadedBytes
    val totalBytes = metrics?.totalBytes?.takeIf { it > 0 } ?: item.totalBytes
    val speed = metrics?.bytesPerSecond ?: 0L
    val etaSeconds = metrics?.etaSeconds ?: -1L
    val connections = metrics?.activeConnections ?: 1

    Surface(
        color = StreamXSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, Color(0x20FFFFFF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StreamXSurfaceVariant)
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
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.subTitle,
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.status == DownloadStatus.DOWNLOADING && connections > 1) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(IosOrange.copy(alpha = 0.18f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = IosOrange,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = "${connections}x",
                                    color = IosOrange,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                IconButton(onClick = if (item.status == DownloadStatus.DOWNLOADING) onPause else onResume) {
                    Icon(
                        imageVector = if (item.status == DownloadStatus.DOWNLOADING) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (item.status == DownloadStatus.DOWNLOADING) "Pause" else "Resume",
                        tint = IosBlue
                    )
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

            if (item.status == DownloadStatus.DOWNLOADING && totalBytes <= 0L) {
                LinearProgressIndicator(
                    color = IosBlue,
                    trackColor = StreamXSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                )
            } else {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = if (item.status == DownloadStatus.PAUSED) StreamXTextMuted else IosBlue,
                    trackColor = StreamXSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                )
            }

            Spacer(modifier = Modifier.height(7.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val statusLabel = buildString {
                    if (totalBytes > 0L) {
                        append("${(progress * 100).toInt()}%")
                    } else if (item.status == DownloadStatus.DOWNLOADING) {
                        append(if (downloadedBytes > 0L) "Downloading" else "Starting…")
                    } else {
                        append(item.status.name.lowercase().replaceFirstChar { it.titlecase() })
                    }
                    if (item.status == DownloadStatus.DOWNLOADING && speed > 0L) {
                        append(" · ${formatSpeed(speed)}")
                        if (totalBytes > 0L && etaSeconds > 0L) append(" · ${formatEta(etaSeconds)}")
                    } else if (totalBytes > 0L) {
                        append(" · ${item.status.name.lowercase().replaceFirstChar { it.titlecase() }}")
                    }
                }
                Text(
                    text = statusLabel,
                    color = when (item.status) {
                        DownloadStatus.DOWNLOADING -> IosBlue
                        DownloadStatus.FAILED -> StreamXRed
                        else -> StreamXTextSecondary
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
                val bytesLabel = if (totalBytes > 0L) {
                    "${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}"
                } else if (downloadedBytes > 0L) {
                    formatBytes(downloadedBytes)
                } else {
                    "Connecting…"
                }
                Text(
                    text = bytesLabel,
                    color = StreamXTextMuted,
                    fontSize = 11.5.sp
                )
            }

            if (item.status == DownloadStatus.FAILED && !errorReason.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorReason,
                    color = StreamXRed.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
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
        onClick = onPlayOffline,
        color = StreamXSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(0.5.dp, Color(0x20FFFFFF)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StreamXSurfaceVariant)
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
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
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
                        text = formatBytes(item.totalBytes.takeIf { it > 0 } ?: item.downloadedBytes),
                        color = StreamXTextMuted,
                        fontSize = 11.5.sp
                    )
                }
            }

            IconButton(
                onClick = onPlayOffline,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play offline",
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete download",
                    tint = StreamXRed,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb >= 1024) {
        String.format(java.util.Locale.US, "%.1f GB", mb / 1024)
    } else {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}

private fun formatSpeed(bytesPerSecond: Long): String {
    val mbPerSec = bytesPerSecond.toDouble() / (1024 * 1024)
    return if (mbPerSec >= 1.0) {
        String.format(java.util.Locale.US, "%.1f MB/s", mbPerSec)
    } else {
        String.format(java.util.Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
    }
}

private fun formatEta(seconds: Long): String = when {
    seconds < 60 -> "${seconds}s"
    seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s"
    else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
}
