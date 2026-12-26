@file:kotlin.OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.media3.common.util.UnstableApi::class
)

package com.example.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.model.Episode
import com.example.model.StreamSource
import com.example.network.StreamXNetwork
import com.example.ui.components.IosBackButton
import com.example.ui.components.IosCircularGlassButton
import com.example.ui.components.IosInsetDivider
import com.example.ui.motion.iosPressable
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGlassBorderBrush
import com.example.ui.theme.IosOrange
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.File

enum class PlayerResizeMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FIXED_WIDTH("Width", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH)
}

private data class ExoTrackOption(
    val group: TrackGroup,
    val trackIndex: Int,
    val label: String,
    val isSelected: Boolean
)

/**
 * Diagnostic logger (keeps [sanitizeUrl] compatible with unit tests).
 */
object StreamXPlayerLogger {
    private const val TAG = "StreamXPlayer"

    fun sanitizeUrl(url: String): String {
        if (url.isBlank()) return ""
        return url.replace(Regex("(key|token|auth|secret|pass|apiKey|sig|signature)=[^&]+", RegexOption.IGNORE_CASE)) {
            "${it.groupValues[1]}=REDACTED"
        }
    }

    fun logInit(source: StreamSource) {
        Log.i(TAG, "[INIT] ExoPlayer+NextLib - '${source.name}' [${source.quality}] (${source.format}): ${sanitizeUrl(source.url)}")
    }

    fun logError(msg: String, error: Throwable? = null) {
        Log.e(TAG, "[ERROR] $msg", error)
    }

    fun logFallback(fromId: String, toId: String, reason: String) {
        Log.w(TAG, "[FALLBACK] $fromId -> $toId ($reason)")
    }
}

private fun qualityRank(quality: String): Int {
    val q = quality.lowercase()
    return when {
        q.contains("4k") || q.contains("2160") -> 5000
        q.contains("1440") || q.contains("2k") -> 4000
        q.contains("1080") -> 3000
        q.contains("720") -> 2000
        q.contains("480") -> 1000
        q.contains("360") -> 500
        else -> 1500
    }
}

private fun buildMedia3Item(source: StreamSource): Media3Item {
    val rawUrl = source.url.trim()
    val uri = if (rawUrl.startsWith("/")) {
        Uri.fromFile(File(rawUrl))
    } else {
        Uri.parse(rawUrl)
    }

    val lower = rawUrl.lowercase()
    val fmt = source.format.lowercase()
    val mimeType = when {
        fmt.contains("hls") || lower.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
        fmt.contains("dash") || lower.contains(".mpd") -> MimeTypes.APPLICATION_MPD
        lower.contains(".mkv") -> MimeTypes.VIDEO_MATROSKA
        lower.contains(".webm") -> MimeTypes.VIDEO_WEBM
        lower.contains(".mp4") -> MimeTypes.VIDEO_MP4
        else -> null
    }

    val builder = Media3Item.Builder()
        .setMediaId(source.id)
        .setUri(uri)
    if (mimeType != null) {
        builder.setMimeType(mimeType)
    }
    return builder.build()
}

private fun buildDataSourceFactory(context: Context, source: StreamSource): DataSource.Factory {
    val rawUrl = source.url.trim()
    if (rawUrl.startsWith("/") || rawUrl.startsWith("file://")) {
        return DefaultDataSource.Factory(context)
    }

    val userAgent = source.headers.entries
        .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.value
        ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/128.0.0.0 Mobile Safari/537.36"

    val defaultHeaders = HashMap<String, String>()
    source.headers.forEach { (k, v) ->
        if (!k.equals("user-agent", ignoreCase = true)) {
            defaultHeaders[k] = v
        }
    }

    val okHttpFactory = OkHttpDataSource.Factory(StreamXNetwork.streamClient)
        .setUserAgent(userAgent)
        .setDefaultRequestProperties(defaultHeaders)

    // Direct OkHttpDataSource (no SimpleCache wrapper) guarantees clean HTTP Range seeks on signed
    // 4K/1080p MP4/MKV/redirecting URLs without cache-key/length mismatches resetting playback to 0:00.
    return DefaultDataSource.Factory(context, okHttpFactory)
}

/**
 * CloudStream-style video player powered by AndroidX Media3 ExoPlayer + NextLib (FFmpeg):
 * - Opens instantly (0ms) and streams links live with a central **"Skip Loading"** button
 * - Continues loading higher-quality / 4K / backup links silently in the background
 * - Hardware 4K / HDR / HEVC decoding + NextLib FFmpeg audio (E-AC-3, AC-3, DTS, TrueHD, Opus)
 * - Instant source / 4K switching inside the same live player surface without losing timestamp
 * - Full iOS Liquid Glass controls, double-tap seek, brightness/volume swipes, audio/sub/speed sheets
 */
@Composable
fun StreamXPlayerScreen(
    mediaTitle: String,
    episode: Episode,
    sources: List<StreamSource>,
    initialPositionMs: Long = 0L,
    allEpisodes: List<Episode> = emptyList(),
    onPositionUpdate: (Long, Long) -> Unit = { _, _ -> },
    onNextEpisode: (Episode) -> Unit = {},
    onPreviousEpisode: (Episode) -> Unit = {},
    onResolveSources: suspend () -> Result<List<StreamSource>> = { Result.success(emptyList()) },
    onResolveSourcesStreaming: (() -> Flow<StreamSource>)? = null,
    onClosePlayer: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = context as? Activity

    // Landscape + immersive edge-to-edge system bars
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        controller?.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller?.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Live progressive sources list (CloudStream-style!)
    val liveSources = remember(episode.id) {
        mutableStateListOf<StreamSource>().apply {
            addAll(sources.distinctBy { it.url })
        }
    }
    val attemptedIds = remember(episode.id) { mutableSetOf<String>() }

    var selectedSource by remember(episode.id) { mutableStateOf<StreamSource?>(null) }
    var isResolving by remember(episode.id) { mutableStateOf(sources.isEmpty()) }
    var userSkippedLoading by remember(episode.id) { mutableStateOf(false) }
    var hasStartedPlayback by remember(episode.id) { mutableStateOf(false) }
    var playbackError by remember(episode.id) { mutableStateOf<String?>(null) }

    var isBuffering by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(initialPositionMs) }
    var bufferedPositionMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragMs by remember { mutableLongStateOf(0L) }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var controlsHideKey by remember { mutableLongStateOf(0L) }
    var currentSpeed by remember { mutableFloatStateOf(1.0f) }
    var currentResizeMode by remember { mutableStateOf(PlayerResizeMode.FIT) }

    // Bottom sheets
    var showSourcesSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }

    // Gesture overlays
    var gestureText by remember { mutableStateOf<String?>(null) }
    var gestureIcon by remember { mutableStateOf<ImageVector?>(null) }
    var gestureKey by remember { mutableLongStateOf(0L) }

    // Available audio & subtitle tracks from Media3
    var audioTracks by remember { mutableStateOf<List<ExoTrackOption>>(emptyList()) }
    var subtitleTracks by remember { mutableStateOf<List<ExoTrackOption>>(emptyList()) }

    fun showGesture(text: String, icon: ImageVector? = null) {
        gestureText = text
        gestureIcon = icon
        gestureKey = System.currentTimeMillis()
    }

    LaunchedEffect(gestureKey) {
        if (gestureText != null) {
            delay(950)
            gestureText = null
        }
    }

    // Build shared ExoPlayer with FFmpeg audio-first factory (guaranteed 4K/1080p sound) + fast LoadControl + OkHttp HTTP/2 pool
    val exoPlayer = remember {
        val renderersFactory = StreamXRenderersFactory(context)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 120_000,
                /* bufferForPlaybackMs = */ 2_000,
                /* bufferForPlaybackAfterRebufferMs = */ 4_000
            )
            // Generous 150 MB buffer budget so 4K 20-60 Mbps streams stay rock-solid without stalling
            .setTargetBufferBytes(150 * 1024 * 1024)
            .setBackBuffer(/* backBufferDurationMs = */ 30_000, /* retainBackBufferFromKeyframe = */ true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply {
                volume = 1.0f
                // CLOSEST_SYNC avoids decoding from far-away keyframes on 4K HEVC/H.264 seeks.
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setForceLowestBitrate(false)
                    .build()
            }
    }

    // Play a given source inside the SAME live ExoPlayer instance (instant 4K switch!)
    fun loadSource(source: StreamSource, seekPosMs: Long) {
        StreamXPlayerLogger.logInit(source)
        playbackError = null
        isBuffering = true
        selectedSource = source
        hasStartedPlayback = true

        try {
            val dataSourceFactory = buildDataSourceFactory(context, source)
            val mediaItem = buildMedia3Item(source)
            val errorPolicy = DefaultLoadErrorHandlingPolicy(/* minimumLoadableRetryCount = */ 6)
            val extractorsFactory = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
            val lower = source.url.lowercase()
            val fmt = source.format.lowercase()
            val mediaSource = when {
                fmt.contains("hls") || lower.contains(".m3u8") -> {
                    HlsMediaSource.Factory(dataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
                fmt.contains("dash") || lower.contains(".mpd") -> {
                    DashMediaSource.Factory(dataSourceFactory)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
                else -> {
                    DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
            }
            val safeStartMs = seekPosMs.coerceAtLeast(0L)
            exoPlayer.setMediaSource(mediaSource, safeStartMs)
            exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            exoPlayer.setPlaybackSpeed(currentSpeed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } catch (e: Exception) {
            StreamXPlayerLogger.logError("Failed to prepare ${source.id}", e)
            playbackError = e.localizedMessage ?: "Failed to load stream."
            isBuffering = false
        }
    }

    fun pickBestSource(candidates: List<StreamSource>): StreamSource? {
        return candidates
            .filter { !attemptedIds.contains(it.url) }
            .maxByOrNull { qualityRank(it.quality) }
    }

    fun tryFallback(reason: String) {
        val current = selectedSource
        if (current != null) attemptedIds.add(current.url)
        val next = pickBestSource(liveSources)
        if (next != null) {
            val resumeAt = maxOf(exoPlayer.currentPosition, currentPositionMs, sliderDragMs).coerceAtLeast(0L)
            StreamXPlayerLogger.logFallback(current?.id ?: "none", next.id, reason)
            showGesture("Switching to ${next.quality}…", Icons.Default.Refresh)
            loadSource(next, resumeAt)
        } else if (!isResolving) {
            playbackError = "Unable to play this video ($reason). Try another source."
            isBuffering = false
        }
    }

    // Progressive CloudStream-style source streaming
    LaunchedEffect(episode.id) {
        if (sources.isNotEmpty()) {
            val best = pickBestSource(liveSources)
            if (best != null) {
                loadSource(best, initialPositionMs)
            }
            isResolving = false
            return@LaunchedEffect
        }

        isResolving = true
        playbackError = null

        val streamingFn = onResolveSourcesStreaming
        if (streamingFn != null) {
            try {
                streamingFn().collect { newSource ->
                    if (liveSources.none { it.url == newSource.url }) {
                        liveSources.add(newSource)
                    }
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Streaming source error", e)
                if (liveSources.isEmpty()) {
                    playbackError = e.localizedMessage ?: "Failed to resolve sources."
                }
            } finally {
                isResolving = false
                if (!hasStartedPlayback) {
                    val best = pickBestSource(liveSources)
                    if (best != null) {
                        loadSource(best, initialPositionMs)
                    } else if (playbackError == null) {
                        playbackError = "No playable sources found for this episode."
                    }
                }
            }
        } else {
            val result = onResolveSources()
            isResolving = false
            result.onSuccess { fetched ->
                fetched.forEach { src ->
                    if (liveSources.none { it.url == src.url }) liveSources.add(src)
                }
                val best = pickBestSource(liveSources)
                if (best != null) {
                    loadSource(best, initialPositionMs)
                } else {
                    playbackError = "No playable sources found for this episode."
                }
            }.onFailure { err ->
                playbackError = err.localizedMessage ?: "Failed to resolve sources."
            }
        }
    }

    // Smart CloudStream auto-start: start playing right after Skip Loading OR briefly after first good link arrives
    LaunchedEffect(liveSources.size, userSkippedLoading, hasStartedPlayback) {
        if (hasStartedPlayback || liveSources.isEmpty()) return@LaunchedEffect

        if (userSkippedLoading) {
            val best = pickBestSource(liveSources)
            if (best != null) loadSource(best, initialPositionMs)
            return@LaunchedEffect
        }

        val hasHd = liveSources.any { qualityRank(it.quality) >= 3000 } // 1080p or 4K
        delay(if (hasHd) 1_100L else 2_000L)
        if (!hasStartedPlayback && liveSources.isNotEmpty()) {
            val best = pickBestSource(liveSources)
            if (best != null) loadSource(best, initialPositionMs)
        }
    }

    // ExoPlayer listener for state, tracks, and instant fallback
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    totalDurationMs = exoPlayer.duration.coerceAtLeast(0L)
                    playbackError = null
                }
                if (playbackState == Player.STATE_ENDED) {
                    val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                    if (idx in 0 until allEpisodes.lastIndex) {
                        onNextEpisode(allEpisodes[idx + 1])
                    }
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                val aList = mutableListOf<ExoTrackOption>()
                val sList = mutableListOf<ExoTrackOption>()
                for (group in tracks.groups) {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val format: Format = group.getTrackFormat(i)
                        val selected = group.isTrackSelected(i)
                        when (group.type) {
                            C.TRACK_TYPE_AUDIO -> {
                                val lang = format.language?.uppercase() ?: "UND"
                                val ch = if (format.channelCount > 0) "${format.channelCount}ch" else ""
                                val label = listOfNotNull(
                                    format.label?.takeIf { it.isNotBlank() } ?: lang,
                                    ch.takeIf { it.isNotBlank() },
                                    format.sampleMimeType?.substringAfter('/')?.uppercase()
                                ).joinToString(" · ")
                                aList.add(ExoTrackOption(group.mediaTrackGroup, i, label, selected))
                            }
                            C.TRACK_TYPE_TEXT -> {
                                val lang = format.language?.uppercase() ?: "SUB"
                                val label = format.label?.takeIf { it.isNotBlank() } ?: lang
                                sList.add(ExoTrackOption(group.mediaTrackGroup, i, label, selected))
                            }
                        }
                    }
                }
                audioTracks = aList
                subtitleTracks = sList

                // Safety net: if a 4K/1080p stream has supported audio tracks but none is selected, select the first one automatically.
                if (aList.isNotEmpty() && aList.none { it.isSelected }) {
                    val first = aList.first()
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(first.group, first.trackIndex))
                        .build()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                StreamXPlayerLogger.logError("ExoPlayer error: ${error.errorCodeName}", error)
                tryFallback(error.errorCodeName)
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            if (dur > 0L) onPositionUpdate(pos, dur)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Lifecycle pause/resume
    DisposableEffect(lifecycleOwner, exoPlayer) {
        var wasPlaying = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasPlaying = exoPlayer.isPlaying
                    exoPlayer.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPlaying) exoPlayer.play()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Lightweight 250ms UI position ticker (also reports resume position to DB)
    LaunchedEffect(exoPlayer, isDraggingSlider) {
        while (true) {
            if (!isDraggingSlider) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                currentPositionMs = pos
                sliderDragMs = pos
                totalDurationMs = dur
                bufferedPositionMs = buf
                if (dur > 0L) onPositionUpdate(pos, dur)
            }
            delay(500)
        }
    }

    // Auto-hide controls after 3.8s (paused smoothly while scrubbing the seekbar)
    LaunchedEffect(showControls, controlsHideKey, isPlaying, isDraggingSlider) {
        if (showControls && isPlaying && !isLocked && !isDraggingSlider &&
            !showSourcesSheet && !showAudioSheet && !showSubtitleSheet && !showSpeedSheet
        ) {
            delay(3_800)
            showControls = false
        }
    }

    BackHandler {
        if (isLocked) {
            showControls = true
        } else {
            onClosePlayer()
        }
    }

    val currentEpIdx = allEpisodes.indexOfFirst { it.id == episode.id }
    val hasPrev = currentEpIdx > 0
    val hasNext = currentEpIdx in 0 until allEpisodes.lastIndex

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Native Media3 PlayerView surface (hardware 4K compositing!)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = currentResizeMode.resizeMode
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.resizeMode != currentResizeMode.resizeMode) {
                    view.resizeMode = currentResizeMode.resizeMode
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture capture layer: tap to toggle controls, double-tap left/right ±10s, vertical swipe brightness/volume
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = {
                            showControls = !showControls
                            controlsHideKey = System.currentTimeMillis()
                        },
                        onDoubleTap = { offset ->
                            if (isLocked) return@detectTapGestures
                            val width = size.width
                            if (offset.x < width * 0.42f) {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                showGesture("-10s", Icons.Default.Replay10)
                            } else if (offset.x > width * 0.58f) {
                                val dur = exoPlayer.duration.coerceAtLeast(0L)
                                val target = if (dur > 0) (exoPlayer.currentPosition + 10_000L).coerceAtMost(dur) else exoPlayer.currentPosition + 10_000L
                                exoPlayer.seekTo(target)
                                showGesture("+10s", Icons.Default.Forward10)
                            } else {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                            controlsHideKey = System.currentTimeMillis()
                        }
                    )
                }
                .pointerInput(isLocked) {
                    if (isLocked) return@pointerInput
                    detectVerticalDragGestures { change, dragAmount ->
                        val isLeft = change.position.x < size.width / 2f
                        val delta = -dragAmount / size.height.coerceAtLeast(1).toFloat()
                        if (isLeft && activity != null) {
                            val lp = activity.window.attributes
                            val currentB = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                            val nextB = (currentB + delta * 1.4f).coerceIn(0.03f, 1.0f)
                            lp.screenBrightness = nextB
                            activity.window.attributes = lp
                            showGesture("Brightness ${(nextB * 100).toInt()}%", Icons.Default.BrightnessHigh)
                        } else {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val targetVol = (curVol + if (delta > 0) 1 else -1).coerceIn(0, maxVol)
                            if (kotlin.math.abs(delta) > 0.012f) {
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                showGesture("Volume ${(targetVol * 100) / maxVol}%", Icons.AutoMirrored.Filled.VolumeUp)
                            }
                        }
                    }
                }
        )

        // CloudStream-style LIVE Loading Overlay with "Skip Loading" button!
        val showInitialLoading = !hasStartedPlayback && playbackError == null
        if (showInitialLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD9000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(46.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (liveSources.isEmpty()) "Finding streams…" else "Loading sources · ${liveSources.size} found",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (liveSources.isNotEmpty()) {
                        val badges = liveSources.map { it.quality }.distinct().sortedByDescending { qualityRank(it) }.take(4)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            badges.forEach { q ->
                                Surface(
                                    color = if (q.contains("4K", true)) IosOrange.copy(alpha = 0.25f) else Color(0x28FFFFFF),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.5.dp, if (q.contains("4K", true)) IosOrange else Color(0x33FFFFFF))
                                ) {
                                    Text(
                                        text = q,
                                        color = if (q.contains("4K", true)) IosOrange else Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        // Prominent CloudStream "Skip Loading" pill button!
                        Row(
                            modifier = Modifier
                                .height(46.dp)
                                .iosPressable(pressedScale = 0.94f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    userSkippedLoading = true
                                }
                                .clip(RoundedCornerShape(23.dp))
                                .background(Color.White)
                                .padding(horizontal = 26.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FastForward,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Skip Loading",
                                color = Color.Black,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            text = mediaTitle,
                            color = StreamXTextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Subtle mid-playback buffering spinner
        if (hasStartedPlayback && isBuffering && playbackError == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .size(42.dp)
                    .align(Alignment.Center)
            )
        }

        // Error overlay with Retry
        if (playbackError != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(28.dp)
                ) {
                    Text(
                        text = playbackError ?: "Playback error",
                        color = StreamXTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .iosPressable {
                                    attemptedIds.clear()
                                    val src = selectedSource ?: liveSources.firstOrNull()
                                    if (src != null) loadSource(src, currentPositionMs)
                                }
                                .clip(RoundedCornerShape(21.dp))
                                .background(Color.White)
                                .padding(horizontal = 22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        if (liveSources.size > 1) {
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .iosPressable { showSourcesSheet = true }
                                    .clip(RoundedCornerShape(21.dp))
                                    .background(StreamXSurface)
                                    .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(21.dp))
                                    .padding(horizontal = 20.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Switch Source", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        }

        // Floating iOS Glass Gesture HUD
        AnimatedVisibility(
            visible = gestureText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xB81C1C1E))
                    .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                gestureIcon?.let {
                    Icon(it, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = gestureText.orEmpty(),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Controls Overlay
        AnimatedVisibility(
            visible = showControls && !showInitialLoading,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xBB000000),
                                Color.Transparent,
                                Color.Transparent,
                                Color(0xD9000000)
                            )
                        )
                    )
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isLocked) {
                        IosBackButton(onClick = onClosePlayer)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mediaTitle,
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(episode.title.ifBlank { "Episode ${episode.episodeNumber}" })
                                    if (isResolving && liveSources.isNotEmpty()) {
                                        append(" · Loading more links (${liveSources.size})")
                                    }
                                },
                                color = StreamXTextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Quality pill button (instant 4K switch!)
                        selectedSource?.let { src ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .height(34.dp)
                                    .iosPressable(pressedScale = 0.94f) { showSourcesSheet = true }
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(Color(0x991C1C1E))
                                    .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(17.dp))
                                    .padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    Icons.Default.HighQuality,
                                    contentDescription = "Quality",
                                    tint = if (src.quality.contains("4K", true)) IosOrange else IosBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "${src.quality}${if (liveSources.size > 1) " (${liveSources.size})" else ""}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    IosCircularGlassButton(
                        icon = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                        contentDescription = if (isLocked) "Unlock" else "Lock",
                        iconTint = if (isLocked) IosOrange else Color.White,
                        onClick = { isLocked = !isLocked }
                    )
                }

                // Center Play/Pause + Skip Controls
                if (!isLocked) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(26.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasPrev) {
                            IosCircularGlassButton(
                                icon = Icons.Default.SkipPrevious,
                                contentDescription = "Previous",
                                size = 46.dp,
                                onClick = { onPreviousEpisode(allEpisodes[currentEpIdx - 1]) }
                            )
                        }
                        IosCircularGlassButton(
                            icon = Icons.Default.Replay10,
                            contentDescription = "Back 10s",
                            size = 50.dp,
                            onClick = {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                controlsHideKey = System.currentTimeMillis()
                            }
                        )
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .iosPressable(pressedScale = 0.90f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    controlsHideKey = System.currentTimeMillis()
                                }
                                .clip(CircleShape)
                                .background(Color(0xE6FFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        IosCircularGlassButton(
                            icon = Icons.Default.Forward10,
                            contentDescription = "Forward 10s",
                            size = 50.dp,
                            onClick = {
                                val dur = exoPlayer.duration.coerceAtLeast(0L)
                                val target = if (dur > 0) (exoPlayer.currentPosition + 10_000L).coerceAtMost(dur) else exoPlayer.currentPosition + 10_000L
                                exoPlayer.seekTo(target)
                                controlsHideKey = System.currentTimeMillis()
                            }
                        )
                        if (hasNext) {
                            IosCircularGlassButton(
                                icon = Icons.Default.SkipNext,
                                contentDescription = "Next",
                                size = 46.dp,
                                onClick = { onNextEpisode(allEpisodes[currentEpIdx + 1]) }
                            )
                        }
                    }

                    // Bottom Scrubber & Quick Action Pills
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        val duration = totalDurationMs.coerceAtLeast(1L)
                        val progressFraction = (currentPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        val bufferedFraction = (bufferedPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

                        MinimalIosSeekbar(
                            progress = progressFraction,
                            buffered = bufferedFraction,
                            durationMs = totalDurationMs,
                            onDragStateChange = { dragging ->
                                isDraggingSlider = dragging
                                if (!dragging) {
                                    controlsHideKey = System.currentTimeMillis()
                                }
                            },
                            onSeekCommitted = { targetMs ->
                                exoPlayer.seekTo(targetMs)
                                currentPositionMs = targetMs
                                sliderDragMs = targetMs
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatPlayerTime(if (isDraggingSlider) sliderDragMs else currentPositionMs),
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = formatPlayerTime(totalDurationMs),
                                color = StreamXTextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerActionPill(Icons.Default.HighQuality, "Sources (${liveSources.size})") {
                                showSourcesSheet = true
                            }
                            PlayerActionPill(Icons.Default.GraphicEq, "Audio") {
                                showAudioSheet = true
                            }
                            PlayerActionPill(Icons.Default.ClosedCaption, "Subtitles") {
                                showSubtitleSheet = true
                            }
                            PlayerActionPill(Icons.Default.Speed, "${currentSpeed}x") {
                                showSpeedSheet = true
                            }
                            PlayerActionPill(Icons.Default.AspectRatio, currentResizeMode.label) {
                                val nextIdx = (currentResizeMode.ordinal + 1) % PlayerResizeMode.entries.size
                                currentResizeMode = PlayerResizeMode.entries[nextIdx]
                                showGesture(currentResizeMode.label, Icons.Default.AspectRatio)
                            }
                        }
                    }
                }
            }
        }
    }

    // Sources / Quality Selector Sheet (Instant switch preserving exact timestamp!)
    if (showSourcesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSourcesSheet = false },
            containerColor = StreamXSurface
        ) {
            val sorted = liveSources.sortedByDescending { qualityRank(it.quality) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Streams & Quality", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    if (isResolving) {
                        Text("Loading more…", color = IosBlue, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                sorted.forEachIndexed { idx, src ->
                    val active = selectedSource?.url == src.url
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (!active) {
                                    val keepPos = exoPlayer.currentPosition.coerceAtLeast(currentPositionMs)
                                    loadSource(src, keepPos)
                                    showGesture("Switched to ${src.quality}", Icons.Default.HighQuality)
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
                        if (active) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(20.dp))
                        }
                    }
                    if (idx < sorted.lastIndex) IosInsetDivider(startIndent = 8.dp)
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Audio Tracks Sheet
    if (showAudioSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAudioSheet = false },
            containerColor = StreamXSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Audio Track", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                if (audioTracks.isEmpty()) {
                    Text("Default stream audio active", color = StreamXTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                } else {
                    audioTracks.forEachIndexed { idx, opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                        .build()
                                    showAudioSheet = false
                                }
                                .padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp, fontWeight = if (opt.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                            if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                        }
                        if (idx < audioTracks.lastIndex) IosInsetDivider(startIndent = 0.dp)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Subtitles Sheet
    if (showSubtitleSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSubtitleSheet = false },
            containerColor = StreamXSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Subtitles", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                val noneSelected = subtitleTracks.none { it.isSelected }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            showSubtitleSheet = false
                        }
                        .padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Off", color = if (noneSelected) IosBlue else Color.White, fontSize = 15.sp)
                    if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                }
                subtitleTracks.forEach { opt ->
                    IosInsetDivider(startIndent = 0.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                    .build()
                                showSubtitleSheet = false
                            }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp)
                        if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Playback Speed Sheet
    if (showSpeedSheet) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        ModalBottomSheet(
            onDismissRequest = { showSpeedSheet = false },
            containerColor = StreamXSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Playback Speed", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                speeds.forEachIndexed { idx, s ->
                    val selected = currentSpeed == s
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                currentSpeed = s
                                exoPlayer.setPlaybackSpeed(s)
                                showSpeedSheet = false
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${s}x", color = if (selected) IosBlue else Color.White, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                    }
                    if (idx < speeds.lastIndex) IosInsetDivider(startIndent = 0.dp)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun PlayerActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .iosPressable(pressedScale = 0.92f, onClick = onClick)
            .clip(RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Minimal Apple TV+ / iOS style seekbar with zero shivering:
 * - Slim 3.5.dp rounded hairline track at rest (shows buffered range subtly), swells to 7.dp when dragged
 * - Drag state is 100% finger-locked in local state (ignores player position ticks until release)
 * - Shows a crisp floating time bubble above the finger while scrubbing
 * - Single clean seek commit on release / tap-anywhere-to-seek
 */
@Composable
private fun MinimalIosSeekbar(
    progress: Float,
    buffered: Float,
    durationMs: Long,
    onDragStateChange: (Boolean) -> Unit,
    onSeekCommitted: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }

    val displayedFraction = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 7.dp else 3.5.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "seekbar_track_height"
    )

    BoxWithConstraints(
        modifier = modifier
            .height(34.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (size.width <= 0 || durationMs <= 0L) return@detectTapGestures
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSeekCommitted((frac * durationMs).toLong())
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (size.width <= 0) return@detectHorizontalDragGestures
                        isDragging = true
                        onDragStateChange(true)
                        dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isDragging = false
                        onDragStateChange(false)
                        if (durationMs > 0L) {
                            onSeekCommitted((dragFraction * durationMs).toLong())
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        onDragStateChange(false)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (size.width <= 0) return@detectHorizontalDragGestures
                        dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }
        val trackHeightPx = with(density) { trackHeight.toPx() }

        // Floating minimal time bubble while holding/dragging
        if (isDragging && durationMs > 0L) {
            val bubbleWidthDp = 56.dp
            val centerOffsetDp = maxWidth * displayedFraction
            val clampedX = (centerOffsetDp - bubbleWidthDp / 2).coerceIn(0.dp, (maxWidth - bubbleWidthDp).coerceAtLeast(0.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = clampedX, y = (-26).dp)
                    .width(bubbleWidthDp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xD91C1C1E))
                    .border(0.5.dp, Color(0x44FFFFFF), RoundedCornerShape(10.dp))
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatPlayerTime((displayedFraction * durationMs).toLong()),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        ) {
            val cy = size.height / 2f
            val top = cy - trackHeightPx / 2f
            val radius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

            // 1. Remaining track
            drawRoundRect(
                color = Color(0x40FFFFFF),
                topLeft = Offset(0f, top),
                size = Size(barWidthPx, trackHeightPx),
                cornerRadius = radius
            )

            // 2. Buffered progress
            val bufW = (barWidthPx * buffered.coerceIn(0f, 1f))
            if (bufW > 0f) {
                drawRoundRect(
                    color = Color(0x55FFFFFF),
                    topLeft = Offset(0f, top),
                    size = Size(bufW, trackHeightPx),
                    cornerRadius = radius
                )
            }

            // 3. Played progress (crisp pure white)
            val playedW = (barWidthPx * displayedFraction).coerceIn(0f, barWidthPx)
            if (playedW > 0f) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, top),
                    size = Size(playedW, trackHeightPx),
                    cornerRadius = radius
                )
            }

            // 4. Minimal glowing dot only while dragging (pure minimal look at rest!)
            if (isDragging) {
                drawCircle(
                    color = Color.White,
                    radius = (trackHeightPx * 0.92f).coerceAtLeast(6f),
                    center = Offset(playedW.coerceIn(0f, barWidthPx), cy)
                )
            }
        }
    }
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }
}
