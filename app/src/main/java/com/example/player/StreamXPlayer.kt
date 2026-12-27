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
import androidx.compose.material.icons.filled.Download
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
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

enum class PlayerResizeMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FIXED_WIDTH("Width", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH)
}

private enum class StreamEngine(val label: String) {
    EXO("ExoPlayer"),
    VLC("VLC")
}

private data class ExoTrackOption(
    val group: TrackGroup,
    val trackIndex: Int,
    val label: String,
    val isSelected: Boolean
)

private data class VlcTrackOption(
    val id: Int,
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

private fun isLikelyHlsUrl(rawUrl: String, format: String): Boolean {
    val fmt = format.lowercase()
    val lower = rawUrl.lowercase()
    val path = lower.substringBefore('?').substringBefore('#')
    return fmt.contains("hls") ||
        path.endsWith(".m3u8") ||
        lower.contains(".m3u8?") ||
        path.contains("/hls/") ||
        path.endsWith("/playlist") ||
        path.endsWith("/master")
}

private fun sanitizeHeaderValue(value: String): String {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return ""
    val sb = StringBuilder(trimmed.length)
    for (ch in trimmed) {
        if (ch.code in 0x20..0x7E) sb.append(ch)
    }
    return sb.toString().trim()
}

private fun openInExternalPlayer(context: Context, source: StreamSource, title: String): Boolean {
    val raw = source.url.trim().let { if (it.startsWith("//")) "https:$it" else it }
    if (!raw.startsWith("http://", true) && !raw.startsWith("https://", true)) return false
    return runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(raw), "video/*")
            putExtra("title", title)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            val headerArr = ArrayList<String>()
            source.headers.forEach { (k, v) ->
                val ck = k.trim()
                val cv = sanitizeHeaderValue(v)
                if (ck.isNotBlank() && cv.isNotBlank()) {
                    headerArr.add(ck)
                    headerArr.add(cv)
                }
            }
            if (headerArr.isNotEmpty()) {
                putExtra("headers", headerArr.toTypedArray())
            }
        }
        val chooser = android.content.Intent.createChooser(intent, "Play with external player").apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}

private fun buildMedia3Item(source: StreamSource, forceHls: Boolean = false): Media3Item {
    var rawUrl = source.url.trim()
    if (rawUrl.startsWith("//")) rawUrl = "https:$rawUrl"
    val uri = if (rawUrl.startsWith("/")) {
        Uri.fromFile(File(rawUrl))
    } else {
        Uri.parse(rawUrl)
    }

    val lower = rawUrl.lowercase()
    val fmt = source.format.lowercase()
    val mimeType = when {
        forceHls || isLikelyHlsUrl(rawUrl, fmt) -> MimeTypes.APPLICATION_M3U8
        fmt.contains("dash") || lower.substringBefore('?').endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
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

private fun buildDataSourceFactory(
    context: Context,
    source: StreamSource,
    minimalHeaders: Boolean = false
): DataSource.Factory {
    val rawUrl = source.url.trim()
    if (rawUrl.startsWith("/") || rawUrl.startsWith("file://")) {
        return DefaultDataSource.Factory(context)
    }

    val defaultUa =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    val userAgent = source.headers.entries
        .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
        ?.value?.let { sanitizeHeaderValue(it) }
        ?.takeIf { it.isNotBlank() }
        ?: defaultUa

    val defaultHeaders = HashMap<String, String>()
    if (!minimalHeaders) {
        source.headers.forEach { (rawK, rawV) ->
            val k = rawK.trim()
            val v = sanitizeHeaderValue(rawV)
            val lower = k.lowercase()
            if (k.isNotBlank() && v.isNotBlank() &&
                lower != "user-agent" && lower != "host" && lower != "range" &&
                lower != "content-length" && lower != "accept-encoding" && lower != "accept"
            ) {
                defaultHeaders[k] = v
            }
        }
    }
    defaultHeaders["Accept"] = "*/*"
    // Prevents transparent gzip compression from breaking byte offsets / Range seeking.
    defaultHeaders["Accept-Encoding"] = "identity"

    val okHttpFactory = OkHttpDataSource.Factory(StreamXNetwork.streamClient)
        .setUserAgent(userAgent)
        .setDefaultRequestProperties(defaultHeaders)

    return DefaultDataSource.Factory(context, okHttpFactory)
}

/**
 * Ultra-fast CloudStream-style video player powered by AndroidX Media3 ExoPlayer + NextLib (FFmpeg):
 * - Opens instantly (0 ms delay) and starts playing the very first valid stream immediately
 * - Continues discovering additional / 4K / backup links silently in the background
 * - Hardware 4K / HDR / HEVC decoding + NextLib FFmpeg audio (E-AC-3, AC-3, DTS, TrueHD, Opus)
 * - Clean Range seeking with Accept-Encoding: identity, seek lock, and non-seekable detection
 * - Automatic 1-time transient retry & stale signed-URL refresh before reporting an error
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
    onForceRefreshSourcesStreaming: (() -> Flow<StreamSource>)? = null,
    onDownloadSource: ((StreamSource) -> Unit)? = null,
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

    val liveSources = remember(episode.id) {
        mutableStateListOf<StreamSource>().apply {
            addAll(sources.distinctBy { it.url })
        }
    }
    val attemptedIds = remember(episode.id) { mutableSetOf<String>() }
    val retriedUrls = remember(episode.id) { mutableSetOf<String>() }
    val forcedHlsUrls = remember(episode.id) { mutableSetOf<String>() }
    val minimalHeaderUrls = remember(episode.id) { mutableSetOf<String>() }
    val vlcRetriedUrls = remember(episode.id) { mutableSetOf<String>() }
    val vlcFailedUrls = remember(episode.id) { mutableSetOf<String>() }
    var isHolding2x by remember { mutableStateOf(false) }

    var activeEngine by remember(episode.id) { mutableStateOf(StreamEngine.EXO) }
    var vlcInstance by remember { mutableStateOf<LibVLC?>(null) }
    var vlcPlayer by remember { mutableStateOf<VlcMediaPlayer?>(null) }
    var vlcLayout by remember { mutableStateOf<VLCVideoLayout?>(null) }
    var vlcPendingStartSeekMs by remember(episode.id) { mutableLongStateOf(-1L) }
    var vlcPendingStartPlay by remember(episode.id) { mutableStateOf(false) }
    var vlcLastSeekTimestamp by remember(episode.id) { mutableLongStateOf(0L) }
    var vlcAudioTracks by remember { mutableStateOf<List<VlcTrackOption>>(emptyList()) }
    var vlcSubtitleTracks by remember { mutableStateOf<List<VlcTrackOption>>(emptyList()) }
    var lastSeekBounceTargetMs by remember(episode.id) { mutableLongStateOf(-1L) }
    var lastSeekBounceAtMs by remember(episode.id) { mutableLongStateOf(0L) }
    var exoSeekable by remember(episode.id) { mutableStateOf(true) }

    var selectedSource by remember(episode.id) { mutableStateOf<StreamSource?>(null) }
    var isResolving by remember(episode.id) { mutableStateOf(sources.isEmpty()) }
    var hasRefreshedStaleSources by remember(episode.id) { mutableStateOf(false) }
    var hasStartedPlayback by remember(episode.id) { mutableStateOf(false) }
    var playbackError by remember(episode.id) { mutableStateOf<String?>(null) }

    var isBuffering by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(initialPositionMs) }
    var bufferedPositionMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragMs by remember { mutableLongStateOf(initialPositionMs) }
    var pendingSeekTargetMs by remember { mutableLongStateOf(-1L) }
    var pendingSeekUntilMs by remember { mutableLongStateOf(0L) }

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

    // Fast-start ExoPlayer tuned for instant open, smooth 4K/1080p playback, and low GC overhead
    val exoPlayer = remember {
        val renderersFactory = StreamXRenderersFactory(context)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 800,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            // 64 MB buffer keeps 4K silky smooth without GC stalls on mobile RAM
            .setTargetBufferBytes(64 * 1024 * 1024)
            .setBackBuffer(/* backBufferDurationMs = */ 15_000, /* retainBackBufferFromKeyframe = */ true)
            .setPrioritizeTimeOverSizeThresholds(false)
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
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setForceLowestBitrate(false)
                    .build()
            }
    }

    fun applyVlcScale(mp: VlcMediaPlayer?, mode: PlayerResizeMode) {
        if (mp == null) return
        runCatching {
            mp.videoScale = when (mode) {
                PlayerResizeMode.FIT -> VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT
                PlayerResizeMode.FILL -> VlcMediaPlayer.ScaleType.SURFACE_FILL
                PlayerResizeMode.ZOOM -> VlcMediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                PlayerResizeMode.FIXED_WIDTH -> VlcMediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            }
        }
    }

    fun refreshVlcTracks(mp: VlcMediaPlayer?) {
        if (mp == null) return
        runCatching {
            val activeAudioId = mp.audioTrack
            val aList = mp.audioTracks?.filter { it.id != -1 }?.map { t ->
                VlcTrackOption(t.id, t.name.ifBlank { "Track ${t.id}" }, t.id == activeAudioId)
            } ?: emptyList()
            val activeSpuId = mp.spuTrack
            val sList = mp.spuTracks?.filter { it.id != -1 }?.map { t ->
                VlcTrackOption(t.id, t.name.ifBlank { "Subtitle ${t.id}" }, t.id == activeSpuId)
            } ?: emptyList()
            vlcAudioTracks = aList
            vlcSubtitleTracks = sList
        }
    }

    fun ensureVlcPlayer(): Result<Pair<LibVLC, VlcMediaPlayer>> {
        val existingLib = vlcInstance
        val existingMp = vlcPlayer
        if (existingLib != null && existingMp != null) return Result.success(existingLib to existingMp)

        val appCtx = context.applicationContext
        val safeOptions = ArrayList<String>().apply {
            add("--drop-late-frames")
            add("--skip-frames")
            add("--network-caching=2000")
            add("--file-caching=2000")
            add("--live-caching=2000")
        }

        var lastError: Throwable? = null
        val attempts: List<() -> LibVLC> = listOf(
            { LibVLC(appCtx, safeOptions) },
            { LibVLC(appCtx) },
            { LibVLC(context) }
        )

        for (create in attempts) {
            try {
                val lib = create()
                val mp = VlcMediaPlayer(lib)
                mp.volume = 100
                mp.rate = currentSpeed
                applyVlcScale(mp, currentResizeMode)
                vlcInstance = lib
                vlcPlayer = mp
                return Result.success(lib to mp)
            } catch (t: Throwable) {
                lastError = t
                StreamXPlayerLogger.logError("LibVLC init attempt failed: ${t.javaClass.simpleName}: ${t.message}", t)
            }
        }
        return Result.failure(lastError ?: IllegalStateException("LibVLC init failed"))
    }

    fun safeCurrentPositionMs(): Long {
        if (pendingSeekTargetMs >= 0L && System.currentTimeMillis() < pendingSeekUntilMs) {
            return pendingSeekTargetMs
        }
        return if (activeEngine == StreamEngine.VLC) {
            runCatching { vlcPlayer?.time?.coerceAtLeast(0L) ?: currentPositionMs }.getOrDefault(currentPositionMs)
        } else {
            exoPlayer.currentPosition.coerceAtLeast(0L)
        }
    }

    lateinit var loadSourceExoRef: (StreamSource, Long) -> Unit
    lateinit var loadSourceVlcRef: (StreamSource, Long) -> Unit
    lateinit var tryFallbackRef: (PlaybackException) -> Unit

    fun switchToVlcEngine(source: StreamSource, targetMs: Long, reason: String) {
        StreamXPlayerLogger.logFallback("${source.id}[EXO]", "${source.id}[VLC]", reason)
        val initResult = ensureVlcPlayer()
        if (initResult.isFailure) {
            val err = initResult.exceptionOrNull()
            val detail = listOfNotNull(err?.javaClass?.simpleName, err?.message?.take(40)).joinToString(": ")
            showGesture("VLC error: ${detail.ifBlank { "unavailable" }}", Icons.Default.Refresh)
            return
        }
        runCatching { exoPlayer.pause() }
        runCatching { exoPlayer.stop() }
        activeEngine = StreamEngine.VLC
        showGesture("Switching to VLC engine…", Icons.Default.Refresh)
        loadSourceVlcRef(source, targetMs)
    }

    fun switchToExoEngine(source: StreamSource, targetMs: Long) {
        StreamXPlayerLogger.logFallback("${source.id}[VLC]", "${source.id}[EXO]", "manual switch")
        runCatching { vlcPlayer?.stop() }
        activeEngine = StreamEngine.EXO
        vlcPendingStartSeekMs = -1L
        showGesture("Switched to ExoPlayer", Icons.Default.Refresh)
        loadSourceExoRef(source, targetMs)
    }

    fun commitSeek(targetMs: Long, feedback: Pair<String, ImageVector>? = null) {
        if (activeEngine == StreamEngine.VLC) {
            val mp = vlcPlayer ?: return
            val dur = maxOf(totalDurationMs, runCatching { mp.length }.getOrDefault(0L)).coerceAtLeast(0L)
            val clamped = if (dur > 0L) targetMs.coerceIn(0L, (dur - 1_000L).coerceAtLeast(0L)) else targetMs.coerceAtLeast(0L)
            pendingSeekTargetMs = clamped
            pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
            vlcLastSeekTimestamp = System.currentTimeMillis()
            currentPositionMs = clamped
            sliderDragMs = clamped
            isBuffering = true
            runCatching {
                mp.time = clamped
                if (dur > 0L && clamped >= 10_000L && mp.time < 3_000L) {
                    mp.position = (clamped.toFloat() / dur.toFloat()).coerceIn(0f, 0.995f)
                }
            }.onFailure { err ->
                StreamXPlayerLogger.logError("VLC seek failed", err)
            }
            if (feedback != null) showGesture(feedback.first, feedback.second)
            controlsHideKey = System.currentTimeMillis()
            return
        }

        val dur = exoPlayer.duration.coerceAtLeast(totalDurationMs)
        val clamped = if (dur > 0L) targetMs.coerceIn(0L, dur) else targetMs.coerceAtLeast(0L)
        val cur = selectedSource
        if (exoPlayer.playbackState == Player.STATE_READY && !exoPlayer.isCurrentMediaItemSeekable) {
            exoSeekable = false
            if (cur != null && !vlcFailedUrls.contains(cur.url)) {
                switchToVlcEngine(cur, clamped, "Unindexed stream in ExoPlayer")
                controlsHideKey = System.currentTimeMillis()
                return
            }
            exoPlayer.seekTo(clamped)
            showGesture("Host does not support skipping", Icons.Default.Refresh)
            controlsHideKey = System.currentTimeMillis()
            return
        }
        pendingSeekTargetMs = clamped
        pendingSeekUntilMs = System.currentTimeMillis() + 2_000L
        if (clamped >= 15_000L) {
            lastSeekBounceTargetMs = clamped
            lastSeekBounceAtMs = System.currentTimeMillis()
        } else {
            lastSeekBounceTargetMs = -1L
        }
        currentPositionMs = clamped
        sliderDragMs = clamped
        exoPlayer.seekTo(clamped)
        if (feedback != null) showGesture(feedback.first, feedback.second)
        controlsHideKey = System.currentTimeMillis()
    }

    fun loadSourceVlc(source: StreamSource, seekPosMs: Long) {
        val initResult = ensureVlcPlayer()
        val pair = initResult.getOrNull()
        if (pair == null) {
            val err = initResult.exceptionOrNull()
            playbackError = "VLC engine error: ${err?.javaClass?.simpleName}: ${err?.message ?: "unavailable"}"
            isBuffering = false
            return
        }
        val (lib, mp) = pair
        StreamXPlayerLogger.logInit(source)
        playbackError = null
        isBuffering = true
        selectedSource = source
        hasStartedPlayback = true
        activeEngine = StreamEngine.VLC
        vlcAudioTracks = emptyList()
        vlcSubtitleTracks = emptyList()

        val safeStartMs = seekPosMs.coerceAtLeast(0L)
        vlcPendingStartSeekMs = if (safeStartMs > 0L) safeStartMs else -1L
        if (safeStartMs > 0L) {
            pendingSeekTargetMs = safeStartMs
            pendingSeekUntilMs = System.currentTimeMillis() + 4_500L
            currentPositionMs = safeStartMs
            sliderDragMs = safeStartMs
        } else {
            pendingSeekTargetMs = -1L
        }

        try {
            if (mp.isPlaying) mp.stop()
            var rawUrl = source.url.trim()
            if (rawUrl.startsWith("//")) rawUrl = "https:$rawUrl"
            val isLocalFile = rawUrl.startsWith("/") || rawUrl.startsWith("file://")
            val media = when {
                rawUrl.startsWith("/") -> Media(lib, rawUrl)
                rawUrl.startsWith("file://") -> Media(lib, Uri.parse(rawUrl).path ?: rawUrl)
                else -> Media(lib, Uri.parse(rawUrl))
            }
            media.setHWDecoderEnabled(true, false)
            if (!isLocalFile) {
                val pathOnly = rawUrl.lowercase().substringBefore('?').substringBefore('#')
                if (pathOnly.endsWith(".m3u8")) {
                    media.addOption(":demux=hls")
                } else if (pathOnly.endsWith(".mpd")) {
                    media.addOption(":demux=dash")
                }
                media.addOption(":network-caching=2000")

                val userAgent = source.headers.entries
                    .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
                    ?.value?.let { sanitizeHeaderValue(it) }
                    ?.takeIf { it.isNotBlank() }
                    ?: "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                media.addOption(":http-user-agent=$userAgent")

                val referer = source.headers.entries
                    .firstOrNull { it.key.equals("referer", ignoreCase = true) }
                    ?.value?.let { sanitizeHeaderValue(it) }
                    ?.takeIf { it.isNotBlank() }
                if (referer != null) {
                    media.addOption(":http-referrer=$referer")
                }
            }

            mp.media = media
            media.release()
            mp.rate = currentSpeed
            applyVlcScale(mp, currentResizeMode)
            if (vlcLayout != null) {
                vlcPendingStartPlay = false
                mp.play()
            } else {
                vlcPendingStartPlay = true
            }
        } catch (t: Throwable) {
            StreamXPlayerLogger.logError("VLC failed to prepare ${source.id}", t)
            vlcFailedUrls.add(source.url)
            playbackError = "${t.javaClass.simpleName}: ${t.localizedMessage ?: "Failed to load stream in VLC."}"
            isBuffering = false
        }
    }

    fun loadSourceExo(
        source: StreamSource,
        seekPosMs: Long,
        forceHls: Boolean = forcedHlsUrls.contains(source.url),
        minimalHeaders: Boolean = minimalHeaderUrls.contains(source.url)
    ) {
        StreamXPlayerLogger.logInit(source)
        playbackError = null
        isBuffering = true
        selectedSource = source
        hasStartedPlayback = true
        activeEngine = StreamEngine.EXO
        exoSeekable = true
        lastSeekBounceTargetMs = -1L

        try {
            val dataSourceFactory = buildDataSourceFactory(context, source, minimalHeaders = minimalHeaders)
            val mediaItem = buildMedia3Item(source, forceHls = forceHls)
            val errorPolicy = DefaultLoadErrorHandlingPolicy(/* minimumLoadableRetryCount = */ 4)
            val extractorsFactory = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)
            val lower = source.url.lowercase()
            val fmt = source.format.lowercase()
            val mediaSource = when {
                forceHls || isLikelyHlsUrl(source.url, fmt) -> {
                    HlsMediaSource.Factory(dataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
                fmt.contains("dash") || lower.substringBefore('?').endsWith(".mpd") -> {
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
            if (safeStartMs > 0L) {
                pendingSeekTargetMs = safeStartMs
                pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                currentPositionMs = safeStartMs
                sliderDragMs = safeStartMs
            } else {
                pendingSeekTargetMs = -1L
            }
            exoPlayer.setMediaSource(mediaSource, safeStartMs)
            exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            exoPlayer.setPlaybackSpeed(currentSpeed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } catch (e: Exception) {
            StreamXPlayerLogger.logError("Failed to prepare ${source.id}", e)
            playbackError = "${e.javaClass.simpleName}: ${e.localizedMessage ?: "Failed to load stream."}"
            isBuffering = false
        }
    }

    fun loadSource(source: StreamSource, seekPosMs: Long) {
        if (activeEngine == StreamEngine.VLC) {
            loadSourceVlc(source, seekPosMs)
        } else {
            loadSourceExo(source, seekPosMs)
        }
    }

    loadSourceExoRef = { s, p -> loadSourceExo(s, p) }
    loadSourceVlcRef = ::loadSourceVlc

    fun pickBestSource(candidates: List<StreamSource>): StreamSource? {
        return candidates
            .filter { !attemptedIds.contains(it.url) }
            .maxByOrNull { qualityRank(it.quality) }
    }

    fun refreshFreshSources() {
        val refreshFn = onForceRefreshSourcesStreaming ?: return
        hasRefreshedStaleSources = true
        isResolving = true
        playbackError = null
        coroutineScope.launch {
            var startedFresh = false
            try {
                refreshFn().collect { newSource ->
                    if (liveSources.none { it.url == newSource.url }) {
                        liveSources.add(newSource)
                    }
                    if (!startedFresh && !attemptedIds.contains(newSource.url)) {
                        startedFresh = true
                        val resumeAt = safeCurrentPositionMs()
                        loadSource(newSource, resumeAt)
                    }
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Fresh source refresh failed", e)
            } finally {
                isResolving = false
                if (!startedFresh && playbackError == null && !hasStartedPlayback) {
                    playbackError = "Unable to play this video. Try another source or check connection."
                }
            }
        }
    }

    fun tryFallback(error: PlaybackException) {
        val current = selectedSource
        val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs).coerceAtLeast(0L)
        val diag = current?.let { StreamXNetwork.getStreamDiag(it.url) }

        // 1. Auto-retry once with minimal headers on HTTP 400/403 (many CDNs reject stale Referer/Cookie headers).
        if (current != null &&
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
            (diag?.statusCode == 400 || diag?.statusCode == 403 || current.headers.isNotEmpty()) &&
            minimalHeaderUrls.add(current.url)
        ) {
            StreamXPlayerLogger.logFallback(current.id, current.id, "minimal-headers retry (${error.errorCodeName})")
            loadSourceExo(current, resumeAt, minimalHeaders = true)
            return
        }

        // 2. Auto-retry extensionless HLS playlists detected as unsupported progressive containers.
        if (current != null &&
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
            !isLikelyHlsUrl(current.url, current.format) &&
            forcedHlsUrls.add(current.url)
        ) {
            StreamXPlayerLogger.logFallback(current.id, current.id, "HLS retry (${error.errorCodeName})")
            showGesture("Trying HLS stream mode…", Icons.Default.Refresh)
            loadSourceExo(current, resumeAt, forceHls = true)
            return
        }

        // 3. Retry once on the exact same URL for transient network resets before abandoning it.
        val isTransientNet = error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT
        if (current != null && isTransientNet && retriedUrls.add(current.url)) {
            StreamXPlayerLogger.logFallback(current.id, current.id, "retry ${error.errorCodeName}")
            loadSourceExo(current, resumeAt)
            return
        }

        // 4. For container/demux/decoder/audio failures, hand the exact URL to LibVLC (TextureView)!
        val isFormatOrDecoderError = error.errorCodeName.startsWith("ERROR_CODE_PARSING") ||
            error.errorCodeName.startsWith("ERROR_CODE_DECODER") ||
            error.errorCodeName.startsWith("ERROR_CODE_AUDIO_TRACK")
        if (current != null && isFormatOrDecoderError && !vlcFailedUrls.contains(current.url)) {
            switchToVlcEngine(current, resumeAt, error.errorCodeName)
            return
        }

        // 5. Try the next available backup stream.
        if (current != null) attemptedIds.add(current.url)
        val next = pickBestSource(liveSources)
        if (next != null) {
            StreamXPlayerLogger.logFallback(current?.id ?: "none", next.id, error.errorCodeName)
            showGesture("Switching to ${next.quality}…", Icons.Default.Refresh)
            loadSourceExo(next, resumeAt)
        } else if (!hasRefreshedStaleSources && onForceRefreshSourcesStreaming != null) {
            showGesture("Refreshing links…", Icons.Default.Refresh)
            refreshFreshSources()
        } else if (!isResolving) {
            val detail = buildString {
                append(error.errorCodeName)
                if (diag != null) append(" · HTTP ${diag.statusCode}")
            }
            playbackError = "Playback failed ($detail). Try VLC, another source, or External Player."
            isBuffering = false
        }
    }
    tryFallbackRef = ::tryFallback

    // ZERO-DELAY instant playback: start the very first link immediately as it arrives!
    LaunchedEffect(episode.id) {
        if (sources.isNotEmpty()) {
            val best = pickBestSource(liveSources)
            if (best != null) loadSource(best, initialPositionMs)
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
                        if (!hasStartedPlayback) {
                            // Instant 0 ms start — zero artificial Skip Loading wait!
                            loadSource(newSource, initialPositionMs)
                        }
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

    // ExoPlayer listener for state, seek confirmation, seek-bounce detection, tracks, and fallback
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (activeEngine != StreamEngine.EXO) return
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    totalDurationMs = exoPlayer.duration.coerceAtLeast(0L)
                    exoSeekable = exoPlayer.isCurrentMediaItemSeekable
                    playbackError = null
                    pendingSeekTargetMs = -1L
                }
                if (playbackState == Player.STATE_ENDED) {
                    val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                    if (idx in 0 until allEpisodes.lastIndex) {
                        onNextEpisode(allEpisodes[idx + 1])
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (activeEngine != StreamEngine.EXO) return
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    val np = newPosition.positionMs.coerceAtLeast(0L)
                    val target = lastSeekBounceTargetMs
                    val elapsed = System.currentTimeMillis() - lastSeekBounceAtMs
                    // Auto-recover from fake-seekable MKVs (e.g. broken/tracks-after-clusters Cues)
                    // that silently bounce back to 0:00 even when isCurrentMediaItemSeekable was true!
                    val cur = selectedSource
                    if (target >= 15_000L && elapsed in 0..4_500L && np < 3_000L &&
                        cur != null && !vlcFailedUrls.contains(cur.url)
                    ) {
                        lastSeekBounceTargetMs = -1L
                        switchToVlcEngine(cur, target, "Seek bounced to 0:00 in ExoPlayer")
                        return
                    }
                    lastSeekBounceTargetMs = -1L
                    currentPositionMs = np
                    if (!isDraggingSlider) sliderDragMs = np
                    pendingSeekTargetMs = -1L
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (activeEngine == StreamEngine.EXO) isPlaying = playing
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
                if (activeEngine != StreamEngine.EXO) return
                StreamXPlayerLogger.logError("ExoPlayer error: ${error.errorCodeName}", error)
                tryFallbackRef(error)
            }
        }
        exoPlayer.addListener(listener)

        onDispose {
            val pos = safeCurrentPositionMs()
            val dur = maxOf(totalDurationMs, exoPlayer.duration.coerceAtLeast(0L))
            if (dur > 0L) onPositionUpdate(pos, dur)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Attach VLCVideoLayout whenever VLC engine is mounted & listen for VLC events
    DisposableEffect(vlcPlayer, vlcLayout) {
        val mp = vlcPlayer ?: return@DisposableEffect onDispose {}
        val layout = vlcLayout
        if (layout != null) {
            // useTextureView = true avoids SurfaceView black-screen bugs inside Compose AnimatedContent.
            runCatching { mp.attachViews(layout, null, true, true) }
            applyVlcScale(mp, currentResizeMode)
        }
        val listener = VlcMediaPlayer.EventListener { event ->
            if (activeEngine != StreamEngine.VLC) return@EventListener
            when (event.type) {
                VlcMediaPlayer.Event.Playing -> {
                    isPlaying = true
                    isBuffering = false
                    playbackError = null
                    val len = runCatching { mp.length }.getOrDefault(0L)
                    if (len > 0L) totalDurationMs = len
                    val startSeek = vlcPendingStartSeekMs
                    if (startSeek > 0L) {
                        vlcPendingStartSeekMs = -1L
                        val target = if (len > 0L) startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L)) else startSeek
                        vlcLastSeekTimestamp = System.currentTimeMillis()
                        pendingSeekTargetMs = target
                        pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                        runCatching {
                            mp.time = target
                            if (len > 0L && target >= 10_000L && mp.time < 3_000L) {
                                mp.position = (target.toFloat() / len.toFloat()).coerceIn(0f, 0.995f)
                            }
                        }
                    }
                    refreshVlcTracks(mp)
                }
                VlcMediaPlayer.Event.Paused -> {
                    isPlaying = false
                    isBuffering = false
                }
                VlcMediaPlayer.Event.Stopped -> {
                    isPlaying = false
                    isBuffering = false
                }
                VlcMediaPlayer.Event.Buffering -> {
                    isBuffering = event.buffering < 100f && !mp.isPlaying
                }
                VlcMediaPlayer.Event.LengthChanged -> {
                    val len = runCatching { mp.length }.getOrDefault(0L)
                    if (len > 0L) totalDurationMs = len
                    val startSeek = vlcPendingStartSeekMs
                    if (startSeek > 0L && len > 0L && mp.isPlaying) {
                        vlcPendingStartSeekMs = -1L
                        val target = startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L))
                        vlcLastSeekTimestamp = System.currentTimeMillis()
                        pendingSeekTargetMs = target
                        pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                        runCatching { mp.time = target }
                    }
                }
                VlcMediaPlayer.Event.TimeChanged -> {
                    val now = System.currentTimeMillis()
                    if (!isDraggingSlider && now >= pendingSeekUntilMs && (now - vlcLastSeekTimestamp > 700L)) {
                        val t = runCatching { mp.time }.getOrDefault(0L).coerceAtLeast(0L)
                        if (isBuffering && mp.isPlaying) isBuffering = false
                        currentPositionMs = t
                        sliderDragMs = t
                        pendingSeekTargetMs = -1L
                    }
                }
                VlcMediaPlayer.Event.EndReached -> {
                    isPlaying = false
                    isBuffering = false
                    val now = System.currentTimeMillis()
                    if (!isDraggingSlider && (now - vlcLastSeekTimestamp > 3_000L)) {
                        val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                        if (idx in 0 until allEpisodes.lastIndex) {
                            onNextEpisode(allEpisodes[idx + 1])
                        }
                    }
                }
                VlcMediaPlayer.Event.EncounteredError -> {
                    isPlaying = false
                    isBuffering = false
                    val cur = selectedSource
                    val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs)
                    if (cur != null && vlcRetriedUrls.add(cur.url)) {
                        StreamXPlayerLogger.logFallback(cur.id, cur.id, "VLC retry")
                        loadSourceVlcRef(cur, resumeAt)
                    } else if (cur != null) {
                        vlcFailedUrls.add(cur.url)
                        attemptedIds.add(cur.url)
                        val next = pickBestSource(liveSources)
                        if (next != null) {
                            showGesture("Switching to ${next.quality}…", Icons.Default.Refresh)
                            activeEngine = StreamEngine.EXO
                            loadSourceExoRef(next, resumeAt)
                        } else {
                            playbackError = "Unable to play this video. Try another source."
                        }
                    }
                }
            }
        }
        mp.setEventListener(listener)
        if (layout != null && vlcPendingStartPlay) {
            vlcPendingStartPlay = false
            runCatching { mp.play() }
        }
        onDispose {
            runCatching { mp.setEventListener(null) }
            runCatching { mp.detachViews() }
        }
    }

    // Release lazy LibVLC resources cleanly on screen exit
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                vlcPlayer?.let { mp ->
                    if (mp.isPlaying) mp.stop()
                    mp.detachViews()
                    mp.release()
                }
            }
            runCatching { vlcInstance?.release() }
            vlcPlayer = null
            vlcInstance = null
        }
    }

    // Lifecycle pause/resume across both engines
    DisposableEffect(lifecycleOwner, exoPlayer, vlcPlayer) {
        var wasPlaying = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    if (activeEngine == StreamEngine.VLC) {
                        wasPlaying = runCatching { vlcPlayer?.isPlaying == true }.getOrDefault(false)
                        if (wasPlaying) runCatching { vlcPlayer?.pause() }
                    } else {
                        wasPlaying = exoPlayer.isPlaying
                        exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPlaying) {
                        if (activeEngine == StreamEngine.VLC) {
                            runCatching { vlcPlayer?.play() }
                        } else {
                            exoPlayer.play()
                        }
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Seek-aware 500ms UI position ticker (never overwrites an active in-flight seek!)
    LaunchedEffect(exoPlayer, activeEngine, vlcPlayer) {
        while (true) {
            if (!isDraggingSlider) {
                val now = System.currentTimeMillis()
                val seekPending = pendingSeekTargetMs >= 0L && now < pendingSeekUntilMs
                if (activeEngine == StreamEngine.VLC) {
                    val mp = vlcPlayer
                    val pos = if (seekPending) pendingSeekTargetMs else runCatching { mp?.time?.coerceAtLeast(0L) ?: currentPositionMs }.getOrDefault(currentPositionMs)
                    val dur = runCatching { mp?.length?.coerceAtLeast(0L) ?: 0L }.getOrDefault(0L)
                    currentPositionMs = pos
                    sliderDragMs = pos
                    if (dur > 0L) totalDurationMs = dur
                    bufferedPositionMs = 0L
                    if (dur > 0L && !seekPending) onPositionUpdate(pos, dur)
                    if (vlcAudioTracks.isEmpty() && mp?.isPlaying == true) refreshVlcTracks(mp)
                } else {
                    val pos = if (seekPending) pendingSeekTargetMs else exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.coerceAtLeast(0L)
                    val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    currentPositionMs = pos
                    sliderDragMs = pos
                    totalDurationMs = dur
                    bufferedPositionMs = buf
                    if (exoPlayer.playbackState == Player.STATE_READY) {
                        exoSeekable = exoPlayer.isCurrentMediaItemSeekable
                    }
                    if (dur > 0L && !seekPending) onPositionUpdate(pos, dur)
                }
            }
            delay(500)
        }
    }

    // Stuck-buffering watchdog: auto-recover if a stream stalls continuously for 18s.
    LaunchedEffect(isBuffering, hasStartedPlayback, playbackError, selectedSource?.url, activeEngine, isDraggingSlider) {
        if (hasStartedPlayback && isBuffering && playbackError == null && !isDraggingSlider) {
            delay(18_000L)
            val cur = selectedSource
            if (cur != null && isBuffering && playbackError == null) {
                val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs)
                if (activeEngine == StreamEngine.EXO && !vlcFailedUrls.contains(cur.url)) {
                    switchToVlcEngine(cur, resumeAt, "Buffering timeout (18s)")
                } else {
                    attemptedIds.add(cur.url)
                    val next = pickBestSource(liveSources)
                    if (next != null) {
                        showGesture("Stream stalled, trying ${next.quality}…", Icons.Default.Refresh)
                        activeEngine = StreamEngine.EXO
                        loadSourceExo(next, resumeAt)
                    } else if (!hasRefreshedStaleSources && onForceRefreshSourcesStreaming != null) {
                        refreshFreshSources()
                    }
                }
            }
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
        // Hardware-composited video surface for active engine (ExoPlayer primary, LibVLC universal seek!)
        if (activeEngine == StreamEngine.VLC) {
            AndroidView(
                factory = { ctx ->
                    VLCVideoLayout(ctx).apply {
                        keepScreenOn = true
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        vlcLayout = this
                    }
                },
                update = { layout ->
                    if (vlcLayout !== layout) {
                        vlcLayout = layout
                    }
                    applyVlcScale(vlcPlayer, currentResizeMode)
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        resizeMode = currentResizeMode.resizeMode
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                    if (view.resizeMode != currentResizeMode.resizeMode) {
                        view.resizeMode = currentResizeMode.resizeMode
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Gesture capture layer: tap controls, double-tap ±10s, long-press 2x speed, vertical brightness/volume
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = {
                            if (isHolding2x) {
                                isHolding2x = false
                                exoPlayer.setPlaybackSpeed(currentSpeed)
                                runCatching { vlcPlayer?.rate = currentSpeed }
                                return@detectTapGestures
                            }
                            showControls = !showControls
                            controlsHideKey = System.currentTimeMillis()
                        },
                        onLongPress = {
                            if (isLocked || !hasStartedPlayback || playbackError != null) return@detectTapGestures
                            isHolding2x = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            exoPlayer.setPlaybackSpeed(2.0f)
                            runCatching { vlcPlayer?.rate = 2.0f }
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (isHolding2x) {
                                isHolding2x = false
                                exoPlayer.setPlaybackSpeed(currentSpeed)
                                runCatching { vlcPlayer?.rate = currentSpeed }
                            }
                        },
                        onDoubleTap = { offset ->
                            if (isLocked) return@detectTapGestures
                            val width = size.width
                            if (offset.x < width * 0.42f) {
                                val target = (safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L)
                                commitSeek(target, "-10s" to Icons.Default.Replay10)
                            } else if (offset.x > width * 0.58f) {
                                val dur = if (activeEngine == StreamEngine.VLC) {
                                    maxOf(totalDurationMs, runCatching { vlcPlayer?.length ?: 0L }.getOrDefault(0L))
                                } else {
                                    exoPlayer.duration.coerceAtLeast(totalDurationMs)
                                }
                                val base = safeCurrentPositionMs()
                                val target = if (dur > 0) (base + 10_000L).coerceAtMost(dur) else base + 10_000L
                                commitSeek(target, "+10s" to Icons.Default.Forward10)
                            } else {
                                if (activeEngine == StreamEngine.VLC) {
                                    val mp = vlcPlayer
                                    if (mp != null) {
                                        if (mp.isPlaying) mp.pause() else mp.play()
                                    }
                                } else {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                                controlsHideKey = System.currentTimeMillis()
                            }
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

        // Sleek 2x Hold Speed Indicator Badge
        if (isHolding2x) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xCC1C1C1E))
                    .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Speed, contentDescription = null, tint = IosOrange, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("2× Speed", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Lightweight instant loading spinner
        val showInitialLoading = !hasStartedPlayback && playbackError == null
        if (showInitialLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Starting playback…",
                        color = StreamXTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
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

        // Diagnostic Error Overlay with Retry, Engine Switch, Source Switch & External Player
        if (playbackError != null) {
            val activeErrSrc = selectedSource ?: liveSources.firstOrNull()
            val errDiag = activeErrSrc?.let { StreamXNetwork.getStreamDiag(it.url) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD8000000)),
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
                        fontWeight = FontWeight.SemiBold
                    )
                    if (activeErrSrc != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = buildString {
                                append("${activeEngine.label} · ${activeErrSrc.quality} · ${activeErrSrc.format}")
                                if (errDiag != null) append(" · ${errDiag.summary()}")
                            },
                            color = StreamXTextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .iosPressable {
                                    attemptedIds.clear()
                                    retriedUrls.clear()
                                    forcedHlsUrls.clear()
                                    minimalHeaderUrls.clear()
                                    vlcRetriedUrls.clear()
                                    vlcFailedUrls.clear()
                                    val src = activeErrSrc
                                    if (src != null) {
                                        loadSource(src, maxOf(safeCurrentPositionMs(), currentPositionMs))
                                    } else if (onForceRefreshSourcesStreaming != null) {
                                        refreshFreshSources()
                                    }
                                }
                                .clip(RoundedCornerShape(21.dp))
                                .background(Color.White)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                        if (activeErrSrc != null) {
                            val altLabel = if (activeEngine == StreamEngine.EXO) "Try VLC" else "Try ExoPlayer"
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .iosPressable {
                                        val keepPos = maxOf(safeCurrentPositionMs(), currentPositionMs)
                                        if (activeEngine == StreamEngine.EXO) {
                                            vlcFailedUrls.remove(activeErrSrc.url)
                                            vlcRetriedUrls.remove(activeErrSrc.url)
                                            switchToVlcEngine(activeErrSrc, keepPos, "manual error retry")
                                        } else {
                                            switchToExoEngine(activeErrSrc, keepPos)
                                        }
                                    }
                                    .clip(RoundedCornerShape(21.dp))
                                    .background(IosOrange.copy(alpha = 0.22f))
                                    .border(0.75.dp, IosOrange, RoundedCornerShape(21.dp))
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(altLabel, color = IosOrange, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            }
                        }
                        if (liveSources.size > 1) {
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .iosPressable { showSourcesSheet = true }
                                    .clip(RoundedCornerShape(21.dp))
                                    .background(StreamXSurface)
                                    .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(21.dp))
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("Sources", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            }
                        }
                        val canOpenExternal = activeErrSrc?.url?.trim()?.let {
                            it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("//")
                        } == true
                        if (canOpenExternal && activeErrSrc != null) {
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .iosPressable {
                                        val ok = openInExternalPlayer(context, activeErrSrc, mediaTitle)
                                        if (!ok) {
                                            showGesture("No external video player found", Icons.Default.Refresh)
                                        }
                                    }
                                    .clip(RoundedCornerShape(21.dp))
                                    .background(IosBlue.copy(alpha = 0.22f))
                                    .border(0.75.dp, IosBlue, RoundedCornerShape(21.dp))
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("External", color = IosBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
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

                        // Quality pill button (instant 4K switch + active engine badge!)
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
                                    text = buildString {
                                        append(src.quality)
                                        if (activeEngine == StreamEngine.VLC) append(" · VLC")
                                        if (liveSources.size > 1) append(" (${liveSources.size})")
                                    },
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
                                commitSeek((safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L))
                            }
                        )
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .iosPressable(pressedScale = 0.90f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (activeEngine == StreamEngine.VLC) {
                                        val mp = vlcPlayer
                                        if (mp != null) {
                                            if (mp.isPlaying) mp.pause() else mp.play()
                                        }
                                    } else {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    }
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
                                val dur = if (activeEngine == StreamEngine.VLC) {
                                    maxOf(totalDurationMs, runCatching { vlcPlayer?.length ?: 0L }.getOrDefault(0L))
                                } else {
                                    exoPlayer.duration.coerceAtLeast(totalDurationMs)
                                }
                                val base = safeCurrentPositionMs()
                                val target = if (dur > 0) (base + 10_000L).coerceAtMost(dur) else base + 10_000L
                                commitSeek(target)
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
                                commitSeek(targetMs)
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
                            val activeForDownload = selectedSource
                            val isLocalOffline = activeForDownload?.url?.let {
                                it.startsWith("/") || it.startsWith("file://")
                            } == true
                            if (onDownloadSource != null && activeForDownload != null && !isLocalOffline) {
                                PlayerActionPill(Icons.Default.Download, "Download") {
                                    onDownloadSource(activeForDownload)
                                    showGesture("Downloading ${activeForDownload.quality}…", Icons.Default.Download)
                                }
                            }
                            PlayerActionPill(Icons.Default.AspectRatio, currentResizeMode.label) {
                                val nextIdx = (currentResizeMode.ordinal + 1) % PlayerResizeMode.entries.size
                                currentResizeMode = PlayerResizeMode.entries[nextIdx]
                                applyVlcScale(vlcPlayer, currentResizeMode)
                                showGesture(currentResizeMode.label, Icons.Default.AspectRatio)
                            }
                        }
                    }
                }
            }
        }
    }

    // Sources / Quality Selector Sheet (with Dual-Engine toggle + live HTTP seek diagnostics!)
    if (showSourcesSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSourcesSheet = false },
            containerColor = StreamXSurface
        ) {
            val sorted = liveSources.sortedByDescending { qualityRank(it.quality) }
            val activeSrc = selectedSource
            val diag = activeSrc?.let { StreamXNetwork.getStreamDiag(it.url) }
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
                Spacer(modifier = Modifier.height(10.dp))

                // Engine Switcher (ExoPlayer fast hardware vs VLC universal seeking)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isExo = activeEngine == StreamEngine.EXO
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isExo) IosBlue.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                            .border(
                                1.dp,
                                if (isExo) IosBlue else Color(0x28FFFFFF),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                showSourcesSheet = false
                                if (!isExo && activeSrc != null) {
                                    switchToExoEngine(activeSrc, maxOf(safeCurrentPositionMs(), currentPositionMs))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "ExoPlayer · Fast",
                            color = if (isExo) IosBlue else StreamXTextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (!isExo) IosOrange.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                            .border(
                                1.dp,
                                if (!isExo) IosOrange else Color(0x28FFFFFF),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                showSourcesSheet = false
                                if (isExo && activeSrc != null) {
                                    switchToVlcEngine(activeSrc, maxOf(safeCurrentPositionMs(), currentPositionMs), "manual switch")
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "VLC · Universal Seek",
                            color = if (!isExo) IosOrange else StreamXTextSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                val canExternalSheet = activeSrc?.url?.trim()?.let {
                    it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("//")
                } == true
                if (canExternalSheet && activeSrc != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x16FFFFFF))
                            .border(0.75.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                val ok = openInExternalPlayer(context, activeSrc, mediaTitle)
                                if (!ok) {
                                    showGesture("No external video player found", Icons.Default.Refresh)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Open in External Player (VLC / MX / Just Player)",
                            color = StreamXTextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Compact live diagnostic readout for current stream
                if (activeSrc != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = buildString {
                            append(activeEngine.label)
                            append(" · seek:")
                            append(if (activeEngine == StreamEngine.VLC) "vlc" else if (exoSeekable) "yes" else "no")
                            if (diag != null) {
                                append(" · ")
                                append(diag.summary())
                            }
                        },
                        color = StreamXTextSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                sorted.forEachIndexed { idx, src ->
                    val active = selectedSource?.url == src.url
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (!active) {
                                    val keepPos = maxOf(safeCurrentPositionMs(), currentPositionMs)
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
                if (activeEngine == StreamEngine.VLC) {
                    if (vlcAudioTracks.isEmpty()) {
                        Text("Default stream audio active", color = StreamXTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                    } else {
                        vlcAudioTracks.forEachIndexed { idx, opt ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        runCatching { vlcPlayer?.audioTrack = opt.id }
                                        refreshVlcTracks(vlcPlayer)
                                        showAudioSheet = false
                                    }
                                    .padding(vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp, fontWeight = if (opt.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                                if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                            }
                            if (idx < vlcAudioTracks.lastIndex) IosInsetDivider(startIndent = 0.dp)
                        }
                    }
                } else {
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
                if (activeEngine == StreamEngine.VLC) {
                    val noneSelected = vlcSubtitleTracks.none { it.isSelected }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching { vlcPlayer?.spuTrack = -1 }
                                refreshVlcTracks(vlcPlayer)
                                showSubtitleSheet = false
                            }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Off", color = if (noneSelected) IosBlue else Color.White, fontSize = 15.sp)
                        if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                    }
                    vlcSubtitleTracks.forEach { opt ->
                        IosInsetDivider(startIndent = 0.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching { vlcPlayer?.spuTrack = opt.id }
                                    refreshVlcTracks(vlcPlayer)
                                    showSubtitleSheet = false
                                }
                                .padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp)
                            if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                        }
                    }
                } else {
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
                                runCatching { vlcPlayer?.rate = s }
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
