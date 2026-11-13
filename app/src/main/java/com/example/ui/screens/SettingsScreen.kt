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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.StreamXApp
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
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
fun SettingsScreen(
    onNavigateToExtensions: () -> Unit,
    onNavigateToDownloads: () -> Unit
) {
    val app = StreamXApp.instance
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Preferences
    val preferredQuality by app.preferences.preferredQuality.collectAsState(initial = "1080p FHD")
    val playbackSpeed by app.preferences.playbackSpeed.collectAsState(initial = 1.0f)
    val autoPlayNext by app.preferences.autoPlayNext.collectAsState(initial = true)
    val subtitleLanguage by app.preferences.subtitleLanguage.collectAsState(initial = "English")
    val cellularDownloads by app.preferences.cellularDownloads.collectAsState(initial = false)

    // Dialog states
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showClearSearchDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamXDarkBg)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Settings",
                    color = StreamXTextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "StreamX v3.4.0 • Android Native Edition",
                    color = StreamXTextMuted,
                    fontSize = 12.sp
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Section 1: Playback & Streaming
            item {
                SettingsSectionHeader("Playback & Streaming")
                Surface(
                    color = StreamXSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsRow(
                            icon = Icons.Default.HighQuality,
                            title = "Preferred Video Quality",
                            subtitle = preferredQuality,
                            onClick = { showQualityDialog = true }
                        )

                        SettingsDivider()

                        SettingsRow(
                            icon = Icons.Default.Speed,
                            title = "Default Playback Speed",
                            subtitle = "${playbackSpeed}x",
                            onClick = { showSpeedDialog = true }
                        )

                        SettingsDivider()

                        SettingsSwitchRow(
                            icon = Icons.Default.PlayCircle,
                            title = "Auto-play Next Episode",
                            subtitle = "Automatically load the next episode when current finishes",
                            checked = autoPlayNext,
                            onCheckedChange = {
                                coroutineScope.launch {
                                    app.preferences.setAutoPlayNext(it)
                                }
                            }
                        )
                    }
                }
            }

            // Section 2: Subtitles
            item {
                SettingsSectionHeader("Subtitles & Audio")
                Surface(
                    color = StreamXSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SettingsRow(
                        icon = Icons.Default.ClosedCaption,
                        title = "Preferred Subtitle Language",
                        subtitle = subtitleLanguage,
                        onClick = { showSubtitleDialog = true }
                    )
                }
            }

            // Section 3: Extensions & Downloads
            item {
                SettingsSectionHeader("Extensions & Downloads")
                Surface(
                    color = StreamXSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsRow(
                            icon = Icons.Default.Extension,
                            title = "Extension & Repo Manager",
                            subtitle = "Install, configure and manage authorized providers",
                            onClick = onNavigateToExtensions
                        )

                        SettingsDivider()

                        SettingsRow(
                            icon = Icons.Default.Download,
                            title = "Download Manager & Storage",
                            subtitle = "Inspect downloaded files and storage allocation",
                            onClick = onNavigateToDownloads
                        )

                        SettingsDivider()

                        SettingsSwitchRow(
                            icon = Icons.Default.NetworkCheck,
                            title = "Download over Cellular",
                            subtitle = "Allow downloads without Wi-Fi connection",
                            checked = cellularDownloads,
                            onCheckedChange = {
                                coroutineScope.launch {
                                    app.preferences.setCellularDownloads(it)
                                }
                            }
                        )
                    }
                }
            }

            // Section 4: Data & History
            item {
                SettingsSectionHeader("Data & Storage Maintenance")
                Surface(
                    color = StreamXSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        SettingsRow(
                            icon = Icons.Default.History,
                            title = "Clear Watch History",
                            subtitle = "Remove resume progress and history entries",
                            onClick = { showClearHistoryDialog = true }
                        )

                        SettingsDivider()

                        SettingsRow(
                            icon = Icons.Default.DeleteSweep,
                            title = "Clear Search History",
                            subtitle = "Reset search suggestions and queries",
                            onClick = { showClearSearchDialog = true }
                        )
                    }
                }
            }

            // Section 5: About StreamX
            item {
                SettingsSectionHeader("About StreamX")
                Surface(
                    color = StreamXSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StreamXBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StreamXCyan),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "X",
                                    color = StreamXDarkBg,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 20.sp
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Text(
                                    text = "StreamX Mobile",
                                    color = StreamXTextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Version 3.4.0 (Build 3601)",
                                    color = StreamXTextMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "A mobile-first native Android streaming platform built with Kotlin, Jetpack Compose, AndroidX Media3 ExoPlayer, and Room Database. Designed for authorized streaming archives and open cinema repositories.",
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    // Quality Dialog
    if (showQualityDialog) {
        val qualities = listOf("4K Ultra HD", "1080p FHD", "720p HD", "Auto Multi-Bitrate HLS")
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            containerColor = StreamXSurfaceElevated,
            title = { Text("Preferred Video Quality", color = StreamXTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    qualities.forEach { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch {
                                        app.preferences.setPreferredQuality(q)
                                        showQualityDialog = false
                                    }
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = q,
                                color = if (preferredQuality == q) StreamXCyan else StreamXTextSecondary,
                                fontWeight = if (preferredQuality == q) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // Speed Dialog
    if (showSpeedDialog) {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            containerColor = StreamXSurfaceElevated,
            title = { Text("Default Playback Speed", color = StreamXTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    speeds.forEach { s ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch {
                                        app.preferences.setPlaybackSpeed(s)
                                        showSpeedDialog = false
                                    }
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${s}x",
                                color = if (playbackSpeed == s) StreamXCyan else StreamXTextSecondary,
                                fontWeight = if (playbackSpeed == s) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // Subtitle Language Dialog
    if (showSubtitleDialog) {
        val languages = listOf("English", "Spanish", "Japanese", "French", "German")
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            containerColor = StreamXSurfaceElevated,
            title = { Text("Preferred Subtitle Language", color = StreamXTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    languages.forEach { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch {
                                        app.preferences.setSubtitleLanguage(lang)
                                        showSubtitleDialog = false
                                    }
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = lang,
                                color = if (subtitleLanguage == lang) StreamXCyan else StreamXTextSecondary,
                                fontWeight = if (subtitleLanguage == lang) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // Clear Watch History confirmation
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = StreamXSurfaceElevated,
            title = { Text("Clear Watch History?", color = StreamXTextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("This will delete all saved continue-watching progress.", color = StreamXTextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            app.database.watchHistoryDao().clearAllHistory()
                            showClearHistoryDialog = false
                            Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StreamXRed)
                ) {
                    Text("Clear All", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = StreamXTextSecondary)
                }
            }
        )
    }

    // Clear Search History confirmation
    if (showClearSearchDialog) {
        AlertDialog(
            onDismissRequest = { showClearSearchDialog = false },
            containerColor = StreamXSurfaceElevated,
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
                    colors = ButtonDefaults.buttonColors(containerColor = StreamXRed)
                ) {
                    Text("Clear", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearSearchDialog = false }) {
                    Text("Cancel", color = StreamXTextSecondary)
                }
            }
        )
    }
}

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = StreamXCyan,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
    )
}

@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = StreamXCyan,
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = StreamXTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = StreamXTextMuted,
                fontSize = 12.sp
            )
        }

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = StreamXTextMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = StreamXCyan,
            modifier = Modifier.size(22.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = StreamXTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = StreamXTextMuted,
                fontSize = 12.sp
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StreamXCyan,
                checkedTrackColor = StreamXCyan.copy(alpha = 0.4f),
                uncheckedThumbColor = StreamXTextMuted,
                uncheckedTrackColor = StreamXSurfaceVariant
            )
        )
    }
}

@Composable
fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(StreamXBorder)
    )
}
