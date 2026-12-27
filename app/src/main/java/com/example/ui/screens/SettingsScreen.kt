package com.example.ui.screens

import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StreamXApp
import com.example.network.StreamXNetwork
import com.example.ui.components.IosGroupedCard
import com.example.ui.components.IosInsetDivider
import com.example.ui.components.IosLargeTitleHeader
import com.example.ui.components.IosSectionLabel
import com.example.ui.components.IosSettingsRow
import com.example.ui.components.IosSettingsSwitchRow
import com.example.ui.motion.DisplayRefreshRate
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosIndigo
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosTeal
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXGreen
import com.example.ui.theme.StreamXPink
import com.example.ui.theme.StreamXPurple
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onNavigateToExtensions: () -> Unit,
    onNavigateToDownloads: () -> Unit
) {
    val app = StreamXApp.instance
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val preferredQuality by app.preferences.preferredQuality.collectAsState(initial = "1080p FHD")
    val playbackSpeed by app.preferences.playbackSpeed.collectAsState(initial = 1.0f)
    val autoPlayNext by app.preferences.autoPlayNext.collectAsState(initial = true)
    val subtitleLanguage by app.preferences.subtitleLanguage.collectAsState(initial = "English")
    val cellularDownloads by app.preferences.cellularDownloads.collectAsState(initial = false)
    val downloadThreads by app.preferences.downloadThreads.collectAsState(initial = 6)
    val highRefreshRate by app.preferences.highRefreshRate.collectAsState(initial = true)

    val maxHz = DisplayRefreshRate.detectedMaxHz

    var showQualityDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showThreadsDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearSearchDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
            .statusBarsPadding()
    ) {
        IosLargeTitleHeader(title = "Settings")

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Section 1: Performance & Network (ProMotion 120Hz + Parallel Downloads)
            item {
                IosSectionLabel("Performance & Network")
                IosGroupedCard {
                    IosSettingsSwitchRow(
                        icon = Icons.Default.Bolt,
                        iconBgColor = IosOrange,
                        title = "High Refresh Rate (ProMotion)",
                        subtitle = if (highRefreshRate) {
                            "Active · Up to ${maxHz} Hz display output"
                        } else {
                            "Standard 60 Hz mode"
                        },
                        checked = highRefreshRate,
                        onCheckedChange = { enabled ->
                            coroutineScope.launch {
                                app.preferences.setHighRefreshRate(enabled)
                            }
                        }
                    )

                    IosInsetDivider()

                    IosSettingsRow(
                        icon = Icons.Default.Tune,
                        iconBgColor = IosBlue,
                        title = "Parallel Download Threads",
                        value = "${downloadThreads}x",
                        onClick = { showThreadsDialog = true }
                    )

                    IosInsetDivider()

                    IosSettingsRow(
                        icon = Icons.Default.Refresh,
                        iconBgColor = IosTeal,
                        title = "Reset Network & DNS Cache",
                        subtitle = "Flush HTTP/2 pool, DNS cache, and API disk cache",
                        onClick = {
                            StreamXNetwork.resetNetworkCache()
                            Toast.makeText(context, "Network cache cleared", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }

            // Section 2: Playback
            item {
                IosSectionLabel("Playback")
                IosGroupedCard {
                    IosSettingsRow(
                        icon = Icons.Default.HighQuality,
                        iconBgColor = IosIndigo,
                        title = "Preferred Quality",
                        value = preferredQuality,
                        onClick = { showQualityDialog = true }
                    )

                    IosInsetDivider()

                    IosSettingsRow(
                        icon = Icons.Default.Speed,
                        iconBgColor = StreamXPurple,
                        title = "Default Speed",
                        value = "${playbackSpeed}x",
                        onClick = { showSpeedDialog = true }
                    )

                    IosInsetDivider()

                    IosSettingsSwitchRow(
                        icon = Icons.Default.PlayCircle,
                        iconBgColor = StreamXGreen,
                        title = "Auto-Play Next Episode",
                        checked = autoPlayNext,
                        onCheckedChange = {
                            coroutineScope.launch {
                                app.preferences.setAutoPlayNext(it)
                            }
                        }
                    )

                    IosInsetDivider()

                    IosSettingsRow(
                        icon = Icons.Default.ClosedCaption,
                        iconBgColor = Color(0xFF636366),
                        title = "Subtitle Language",
                        value = subtitleLanguage,
                        onClick = { showSubtitleDialog = true }
                    )
                }
            }

            // Section 3: Extensions & Downloads
            item {
                IosSectionLabel("Library & Extensions")
                IosGroupedCard {
                    IosSettingsRow(
                        icon = Icons.Default.Extension,
                        iconBgColor = StreamXPink,
                        title = "Extension Manager",
                        subtitle = "Repositories & provider health",
                        onClick = onNavigateToExtensions
                    )

                    IosInsetDivider()

                    IosSettingsRow(
                        icon = Icons.Default.Download,
                        iconBgColor = IosBlue,
                        title = "Downloads & Storage",
                        subtitle = "Offline media & multi-thread queue",
                        onClick = onNavigateToDownloads
                    )

                    IosInsetDivider()

                    IosSettingsSwitchRow(
                        icon = Icons.Default.NetworkCheck,
                        iconBgColor = StreamXGreen,
                        title = "Cellular Downloads",
                        checked = cellularDownloads,
                        onCheckedChange = {
                            coroutineScope.launch {
                                app.preferences.setCellularDownloads(it)
                            }
                        }
                    )
                }
            }

            // Section 4: Data Maintenance
            item {
                IosSectionLabel("Storage & Privacy")
                IosGroupedCard {
                    IosSettingsRow(
                        icon = Icons.Default.History,
                        iconBgColor = StreamXRed,
                        title = "Clear Watch History",
                        onClick = { showClearHistoryDialog = true }
                    )

                    IosInsetDivider()

                    IosSettingsRow(
                        icon = Icons.Default.DeleteSweep,
                        iconBgColor = IosOrange,
                        title = "Clear Search History",
                        onClick = { showClearSearchDialog = true }
                    )
                }
            }

            // Section 5: About
            item {
                IosSectionLabel("About")
                IosGroupedCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(
                                        Brush.linearGradient(listOf(IosBlue, IosIndigo))
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "S",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp
                                )
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column {
                                Text(
                                    text = "StreamX",
                                    color = StreamXTextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Version 3.5 · ProMotion ${maxHz} Hz Engine",
                                    color = StreamXTextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "iOS Liquid Glass UI powered by CloudStream 3 runtime & Media3 ExoPlayer 1.5.1 + NextLib FFmpeg (SurfaceView, AC-3/E-AC-3/DTS/TrueHD PCM audio, external .cs3 subtitles), grouped CloudStream search, high-speed pooled networking, and background offline downloads.",
                            color = StreamXTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(108.dp))
            }
        }
    }

    if (showQualityDialog) {
        IosOptionDialog(
            title = "Preferred Quality",
            options = listOf("4K Ultra HD", "1080p FHD", "720p HD", "Auto Multi-Bitrate HLS"),
            selectedOption = preferredQuality,
            onDismiss = { showQualityDialog = false },
            onSelect = { q ->
                coroutineScope.launch {
                    app.preferences.setPreferredQuality(q)
                    showQualityDialog = false
                }
            }
        )
    }

    if (showSpeedDialog) {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        IosOptionDialog(
            title = "Default Playback Speed",
            options = speeds.map { "${it}x" },
            selectedOption = "${playbackSpeed}x",
            onDismiss = { showSpeedDialog = false },
            onSelect = { label ->
                val chosen = label.removeSuffix("x").toFloatOrNull() ?: 1.0f
                coroutineScope.launch {
                    app.preferences.setPlaybackSpeed(chosen)
                    showSpeedDialog = false
                }
            }
        )
    }

    if (showSubtitleDialog) {
        IosOptionDialog(
            title = "Subtitle Language",
            options = listOf("English", "Spanish", "Japanese", "French", "German", "Hindi"),
            selectedOption = subtitleLanguage,
            onDismiss = { showSubtitleDialog = false },
            onSelect = { lang ->
                coroutineScope.launch {
                    app.preferences.setSubtitleLanguage(lang)
                    showSubtitleDialog = false
                }
            }
        )
    }

    if (showThreadsDialog) {
        val threadOptions = listOf("1x (Standard)", "2x (Fast)", "4x (Balanced)", "6x (Recommended)", "8x (Maximum)")
        val currentLabel = threadOptions.firstOrNull { it.startsWith("${downloadThreads}x") } ?: "6x (Recommended)"
        IosOptionDialog(
            title = "Parallel Download Threads",
            options = threadOptions,
            selectedOption = currentLabel,
            onDismiss = { showThreadsDialog = false },
            onSelect = { label ->
                val count = label.substringBefore("x").toIntOrNull() ?: 6
                coroutineScope.launch {
                    app.preferences.setDownloadThreads(count)
                    showThreadsDialog = false
                }
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = StreamXSurface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Clear Watch History?", color = StreamXTextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("This will remove all continue-watching progress.", color = StreamXTextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            app.database.watchHistoryDao().clearAllHistory()
                            showClearHistoryDialog = false
                            Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = StreamXRed)
                ) {
                    Text("Clear", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = IosBlue)
                }
            }
        )
    }

    if (showClearSearchDialog) {
        AlertDialog(
            onDismissRequest = { showClearSearchDialog = false },
            containerColor = StreamXSurface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Clear Search History?", color = StreamXTextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("This will erase all recent search queries.", color = StreamXTextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            app.database.searchHistoryDao().clearAllSearches()
                            showClearSearchDialog = false
                            Toast.makeText(context, "Search history cleared", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = StreamXRed)
                ) {
                    Text("Clear", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSearchDialog = false }) {
                    Text("Cancel", color = IosBlue)
                }
            }
        )
    }
}

@Composable
private fun IosOptionDialog(
    title: String,
    options: List<String>,
    selectedOption: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StreamXSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(title, color = StreamXTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column {
                options.forEachIndexed { index, option ->
                    val isSelected = option == selectedOption
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = option,
                            color = if (isSelected) IosBlue else StreamXTextPrimary,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (index < options.lastIndex) {
                        IosInsetDivider(startIndent = 0.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = IosBlue, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
