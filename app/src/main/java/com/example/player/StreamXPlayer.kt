@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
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
import androidx.compose.runtime.collectAsState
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
import com.example.StreamXApp
import com.example.model.Episode
import com.example.model.StreamSource
import com.example.ui.components.IosBackButton
import com.example.ui.components.IosCircularGlassButton
import com.example.ui.components.IosInsetDivider
import com.example.ui.motion.iosPressable
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGlassBorderBrush
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

private val VlcAccent = Color(0xFFFF8800)

private data class VlcTrackOption(
    val id: Int,
    val label: String,
    val isSelected: Boolean
)

/**
 * Pure LibVLC 3.6.5 Universal Playback Controller (ZERO ExoPlayer / ZERO Media3!).
 *
 * Guarantees:
 * - Plays 4K/1080p/720p/480p MKV, MP4, HLS (.m3u8), DASH (.mpd), TS, AVI, FLV, and local offline files.
 * - Native FFmpeg audio decoding inside VLC for AC-3, E-AC-3 (DDP/Atmos), DTS, TrueHD, AAC, Opus, FLAC.
 * - 3-step recovery per URL: (1) HW decode + headers -> (2) SW decode + headers -> (3) SW decode + clean UA.
 * - Strict Quality Lock: choosing 1080p/720p/480p permanently locks fallback to <= that quality
 *   so it NEVER jumps back up to 4K behind your back!
 */
private class PureVlcController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val episode: Episode,
    initialSources: List<StreamSource>,
    private val onPositionUpdate: (Long, Long) -> Unit,
    private val onNextEpisode: (Episode) -> Unit,
    private val allEpisodes: List<Episode>,
    private val onForceRefreshSourcesStreaming: (() -> Flow<StreamSource>)?
) {
    val liveSources = mutableStateListOf<StreamSource>().apply {
        addAll(initialSources.distinctBy { it.url })
    }
    val attemptedUrls = mutableSetOf<String>()
    private val retryStageByUrl = mutableMapOf<String, Int>() // 0=HW+hdr, 1=SW+hdr, 2=SW+cleanUA

    var selectedSource by mutableStateOf<StreamSource?>(null)
    var isUserManualSelection by mutableStateOf(false)
    var lockedQualityCapRank by mutableStateOf<Int?>(null)
    var lockedQualityLabel by mutableStateOf<String?>(null)

    var useHardwareDecoding by mutableStateOf(true)
    var vlcVolumeBoost by mutableIntStateOf(100) // 100 / 125 / 150
    var currentSpeed by mutableFloatStateOf(1.0f)
    var currentResizeMode by mutableStateOf(PlayerResizeMode.FIT)

    var isResolving by mutableStateOf(initialSources.isEmpty())
    var hasStartedPlayback by mutableStateOf(false)
    var hasRefreshedStaleSources by mutableStateOf(false)
    var playbackError by mutableStateOf<String?>(null)
    var isBuffering by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)
    var isSeekable by mutableStateOf(true)

    var currentPositionMs by mutableLongStateOf(0L)
    var totalDurationMs by mutableLongStateOf(0L)
    var isDraggingSlider by mutableStateOf(false)
    var sliderDragMs by mutableLongStateOf(0L)
    var pendingSeekTargetMs by mutableLongStateOf(-1L)
    var pendingSeekUntilMs by mutableLongStateOf(0L)

    var audioTracks by mutableStateOf<List<VlcTrackOption>>(emptyList())
    var subtitleTracks by mutableStateOf<List<VlcTrackOption>>(emptyList())

    var gestureText by mutableStateOf<String?>(null)
    var gestureIcon by mutableStateOf<ImageVector?>(null)
    var gestureKey by mutableLongStateOf(0L)
    var meterValue by mutableFloatStateOf(-1f)

    var libVlc: LibVLC? = null
    var mediaPlayer: VlcMediaPlayer? = null
    var videoLayout: VLCVideoLayout? = null
    var pendingStartSeekMs: Long = -1L
    var pendingStartPlay: Boolean = false
    var lastSeekAtMs: Long = 0L
    private var startedAtMs: Long = 0L
    private var lastLoadedHw: Boolean = true
    private var lastLoadedMinimalHeaders: Boolean = false

    fun showHud(text: String, icon: ImageVector? = null, meter: Float = -1f) {
        gestureText = text
        gestureIcon = icon
        meterValue = meter
        gestureKey = System.currentTimeMillis()
    }

    fun ensureVlc(): Result<Pair<LibVLC, VlcMediaPlayer>> {
        val existingLib = libVlc
        val existingMp = mediaPlayer
        if (existingLib != null && existingMp != null) return Result.success(existingLib to existingMp)

        val appCtx = context.applicationContext
        val safeOptions = arrayListOf(
            "--drop-late-frames",
            "--skip-frames",
            "--network-caching=2500",
            "--file-caching=2000",
            "--live-caching=2500"
        )
        var lastErr: Throwable? = null
        for (builder in listOf<() -> LibVLC>(
            { LibVLC(appCtx, safeOptions) },
            { LibVLC(appCtx) },
            { LibVLC(context) }
        )) {
            try {
                val lib = builder()
                val mp = VlcMediaPlayer(lib).apply {
                    volume = vlcVolumeBoost
                    rate = currentSpeed
                }
                libVlc = lib
                mediaPlayer = mp
                applyScale()
                return Result.success(lib to mp)
            } catch (t: Throwable) {
                lastErr = t
                StreamXPlayerLogger.logError("LibVLC init attempt failed", t)
            }
        }
        return Result.failure(lastErr ?: IllegalStateException("Unable to initialize LibVLC"))
    }

    fun safeCurrentPositionMs(): Long {
        if (pendingSeekTargetMs >= 0L && System.currentTimeMillis() < pendingSeekUntilMs) {
            return pendingSeekTargetMs
        }
        return runCatching { mediaPlayer?.time?.coerceAtLeast(0L) ?: currentPositionMs }
            .getOrDefault(currentPositionMs)
    }

    fun currentDurationMs(): Long =
        maxOf(totalDurationMs, runCatching { mediaPlayer?.length ?: 0L }.getOrDefault(0L)).coerceAtLeast(0L)

    fun applyScale(mode: PlayerResizeMode = currentResizeMode) {
        runCatching { mediaPlayer?.videoScale = mode.vlcScaleType }
    }

    fun applySpeed(speed: Float) {
        currentSpeed = speed
        runCatching { mediaPlayer?.rate = speed }
    }

    fun applyTempSpeed(speed: Float) {
        runCatching { mediaPlayer?.rate = speed }
    }

    fun applyVolumeBoost(percent: Int) {
        vlcVolumeBoost = percent.coerceIn(0, 150)
        runCatching { mediaPlayer?.volume = vlcVolumeBoost }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.isPlaying) mp.pause() else mp.play()
        }
    }

    fun refreshTracks() {
        val mp = mediaPlayer ?: return
        runCatching {
            var activeAudioId = mp.audioTrack
            val validAudio = mp.audioTracks?.filter { it.id != -1 }.orEmpty()
            // Force-enable the first valid audio track if none is currently selected.
            if (activeAudioId == -1 && validAudio.isNotEmpty()) {
                val first = validAudio.first()
                runCatching { mp.audioTrack = first.id }
                activeAudioId = first.id
            }
            audioTracks = validAudio.map { t ->
                VlcTrackOption(t.id, t.name.ifBlank { "Track ${t.id}" }, t.id == activeAudioId)
            }

            val activeSpuId = mp.spuTrack
            subtitleTracks = mp.spuTracks?.filter { it.id != -1 }?.map { t ->
                VlcTrackOption(t.id, t.name.ifBlank { "Subtitle ${t.id}" }, t.id == activeSpuId)
            }.orEmpty()
        }
    }

    /**
     * Explicit user tap on a stream quality (e.g. 1080p): permanently locks auto-fallback
     * to <= this quality rank so it NEVER bounces back up to 4K!
     */
    fun selectSourceByUser(source: StreamSource) {
        val keepPos = maxOf(safeCurrentPositionMs(), currentPositionMs)
        isUserManualSelection = true
        lockedQualityCapRank = SourceSelector.qualityRank(source.quality)
        lockedQualityLabel = source.quality
        attemptedUrls.clear()
        retryStageByUrl[source.url] = 0
        loadSource(source, keepPos, hwDecode = useHardwareDecoding, minimalHeaders = false)
        showHud("VLC · Locked ${source.quality}", Icons.Default.HighQuality)
    }

    fun unlockQualityAuto() {
        isUserManualSelection = false
        lockedQualityCapRank = null
        lockedQualityLabel = null
        showHud("Auto quality unlocked", Icons.Default.HighQuality)
    }

    fun onDiscoveredSource(source: StreamSource, preferredQuality: String, initialPositionMs: Long) {
        if (liveSources.none { it.url == source.url }) {
            liveSources.add(source)
        }
        if (!hasStartedPlayback) {
            loadSource(source, initialPositionMs, hwDecode = useHardwareDecoding, minimalHeaders = false)
            return
        }
        if (!isUserManualSelection &&
            System.currentTimeMillis() - startedAtMs < 2_500L &&
            currentPositionMs < 3_000L
        ) {
            val cur = selectedSource ?: return
            val prefRank = SourceSelector.qualityRank(preferredQuality)
            if (SourceSelector.qualityRank(cur.quality) != prefRank &&
                SourceSelector.qualityRank(source.quality) == prefRank
            ) {
                lockedQualityCapRank = prefRank
                lockedQualityLabel = preferredQuality
                loadSource(source, maxOf(safeCurrentPositionMs(), initialPositionMs), useHardwareDecoding, false)
            }
        }
    }

    fun loadSource(
        source: StreamSource,
        seekPosMs: Long,
        hwDecode: Boolean = useHardwareDecoding,
        minimalHeaders: Boolean = false
    ) {
        val initResult = ensureVlc()
        val pair = initResult.getOrNull()
        if (pair == null) {
            val err = initResult.exceptionOrNull()
            playbackError = "VLC init failed: ${err?.javaClass?.simpleName}: ${err?.message ?: "unknown"}"
            isBuffering = false
            return
        }
        val (lib, mp) = pair
        useHardwareDecoding = hwDecode
        lastLoadedHw = hwDecode
        lastLoadedMinimalHeaders = minimalHeaders
        StreamXPlayerLogger.logInit(if (hwDecode) "HW" else "SW", source)

        playbackError = null
        isBuffering = true
        selectedSource = source
        if (!hasStartedPlayback) startedAtMs = System.currentTimeMillis()
        hasStartedPlayback = true
        audioTracks = emptyList()
        subtitleTracks = emptyList()
        isSeekable = true

        val safeStart = seekPosMs.coerceAtLeast(0L)
        pendingStartSeekMs = if (safeStart > 0L) safeStart else -1L
        if (safeStart > 0L) {
            pendingSeekTargetMs = safeStart
            pendingSeekUntilMs = System.currentTimeMillis() + 4_500L
            currentPositionMs = safeStart
            sliderDragMs = safeStart
        } else {
            pendingSeekTargetMs = -1L
        }

        try {
            if (mp.isPlaying) mp.stop()
            val normalized = StreamUrlUtils.normalizeUrl(source.url)
            val isLocal = StreamUrlUtils.isLocalFile(normalized)
            val media = when {
                normalized.startsWith("/") -> Media(lib, normalized)
                normalized.startsWith("file://") -> Media(lib, Uri.parse(normalized).path ?: normalized)
                else -> Media(lib, Uri.parse(normalized))
            }

            // Hardware decoding with automatic software FFmpeg fallback for stubborn 4K/HEVC/10-bit!
            media.setHWDecoderEnabled(hwDecode, false)

            if (!isLocal) {
                val pathOnly = normalized.lowercase().substringBefore('?').substringBefore('#')
                if (pathOnly.endsWith(".m3u8")) {
                    media.addOption(":demux=hls")
                } else if (pathOnly.endsWith(".mpd")) {
                    media.addOption(":demux=dash")
                }
                media.addOption(":network-caching=2500")

                val (ua, sanitized) = StreamUrlUtils.buildSanitizedHeaders(
                    source.headers,
                    minimalHeaders = minimalHeaders
                )
                media.addOption(":http-user-agent=$ua")
                if (!minimalHeaders) {
                    sanitized.entries.firstOrNull { it.key.equals("referer", true) }?.value?.let { ref ->
                        media.addOption(":http-referrer=$ref")
                    }
                }
            }

            mp.media = media
            media.release()
            mp.volume = vlcVolumeBoost
            mp.rate = currentSpeed
            applyScale(currentResizeMode)

            if (videoLayout != null) {
                pendingStartPlay = false
                mp.play()
            } else {
                pendingStartPlay = true
            }
        } catch (t: Throwable) {
            StreamXPlayerLogger.logError("VLC prepare failed", t)
            playbackError = "${t.javaClass.simpleName}: ${t.localizedMessage ?: "Failed to load stream in VLC."}"
            isBuffering = false
        }
    }

    fun commitSeek(targetMs: Long, feedback: Pair<String, ImageVector>? = null) {
        val mp = mediaPlayer ?: return
        val dur = currentDurationMs()
        val clamped = if (dur > 0L) targetMs.coerceIn(0L, (dur - 1_000L).coerceAtLeast(0L)) else targetMs.coerceAtLeast(0L)
        pendingSeekTargetMs = clamped
        pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
        lastSeekAtMs = System.currentTimeMillis()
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
        if (feedback != null) showHud(feedback.first, feedback.second)
    }

    fun handleVlcError() {
        isPlaying = false
        isBuffering = false
        val cur = selectedSource ?: return
        val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs)
        val stage = retryStageByUrl[cur.url] ?: 0

        when (stage) {
            0 -> {
                retryStageByUrl[cur.url] = 1
                showHud("VLC trying Software Decode…", Icons.Default.Refresh)
                loadSource(cur, resumeAt, hwDecode = false, minimalHeaders = false)
                return
            }
            1 -> {
                retryStageByUrl[cur.url] = 2
                showHud("VLC retrying clean headers…", Icons.Default.Refresh)
                loadSource(cur, resumeAt, hwDecode = false, minimalHeaders = true)
                return
            }
        }

        // All 3 stages failed on this exact URL -> try backup strictly <= lockedQualityCapRank!
        attemptedUrls.add(cur.url)
        val next = SourceSelector.pickFallbackSource(liveSources, attemptedUrls, lockedQualityCapRank)
        if (next != null) {
            StreamXPlayerLogger.logFallback(cur.id, next.id, "VLC error after 3 attempts")
            showHud("Switching to ${next.quality}…", Icons.Default.Refresh)
            retryStageByUrl[next.url] = 0
            loadSource(next, resumeAt, hwDecode = true, minimalHeaders = false)
            return
        }

        if (!hasRefreshedStaleSources && onForceRefreshSourcesStreaming != null && !isUserManualSelection) {
            refreshFreshSources()
            return
        }

        val lockNote = lockedQualityLabel?.let { " (locked ≤ $it)" }.orEmpty()
        playbackError = "VLC could not play ${cur.quality}$lockNote. Try SW Mode, another source, or External Player."
    }

    fun handleStallTimeout() {
        val cur = selectedSource ?: return
        val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs)
        if (lastLoadedHw) {
            retryStageByUrl[cur.url] = 1
            showHud("Stalled — switching to SW Decode…", Icons.Default.Refresh)
            loadSource(cur, resumeAt, hwDecode = false, minimalHeaders = lastLoadedMinimalHeaders)
            return
        }
        attemptedUrls.add(cur.url)
        val next = SourceSelector.pickFallbackSource(liveSources, attemptedUrls, lockedQualityCapRank)
        if (next != null) {
            showHud("Stalled — trying ${next.quality}…", Icons.Default.Refresh)
            retryStageByUrl[next.url] = 0
            loadSource(next, resumeAt, hwDecode = true, minimalHeaders = false)
        }
    }

    fun refreshFreshSources() {
        val refreshFn = onForceRefreshSourcesStreaming ?: return
        hasRefreshedStaleSources = true
        isResolving = true
        playbackError = null
        scope.launch {
            var started = false
            try {
                refreshFn().collect { newSrc ->
                    if (liveSources.none { it.url == newSrc.url }) {
                        liveSources.add(newSrc)
                    }
                    if (!started && newSrc.url !in attemptedUrls) {
                        val cap = lockedQualityCapRank
                        if (cap == null || SourceSelector.qualityRank(newSrc.quality) <= cap) {
                            started = true
                            loadSource(newSrc, safeCurrentPositionMs(), hwDecode = true, minimalHeaders = false)
                        }
                    }
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Fresh source refresh failed", e)
            } finally {
                isResolving = false
                if (!started && playbackError == null && !hasStartedPlayback) {
                    playbackError = "Unable to play this video. Try another source."
                }
            }
        }
    }

    fun retryCurrent(forceSw: Boolean = false) {
        attemptedUrls.clear()
        retryStageByUrl.clear()
        val src = selectedSource ?: liveSources.firstOrNull()
        if (src != null) {
            val hw = if (forceSw) false else useHardwareDecoding
            loadSource(src, maxOf(safeCurrentPositionMs(), currentPositionMs), hwDecode = hw, minimalHeaders = false)
        } else if (onForceRefreshSourcesStreaming != null) {
            refreshFreshSources()
        }
    }

    fun releaseAll() {
        val pos = safeCurrentPositionMs()
        val dur = currentDurationMs()
        if (dur > 0L) onPositionUpdate(pos, dur)
        runCatching {
            mediaPlayer?.let { mp ->
                mp.setEventListener(null)
                if (mp.isPlaying) mp.stop()
                mp.detachViews()
                mp.release()
            }
        }
        runCatching { libVlc?.release() }
        mediaPlayer = null
        libVlc = null
    }
}

/**
 * Pure LibVLC 3.6.5 Video Player Screen (NO ExoPlayer!).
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
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = context as? Activity

    val preferredQuality by StreamXApp.instance.preferences.preferredQuality
        .collectAsState(initial = "1080p")

    val controller = remember(episode.id) {
        PureVlcController(
            context = context,
            scope = scope,
            episode = episode,
            initialSources = sources,
            onPositionUpdate = onPositionUpdate,
            onNextEpisode = onNextEpisode,
            allEpisodes = allEpisodes,
            onForceRefreshSourcesStreaming = onForceRefreshSourcesStreaming
        ).apply {
            currentPositionMs = initialPositionMs
            sliderDragMs = initialPositionMs
        }
    }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var controlsHideKey by remember { mutableLongStateOf(0L) }
    var isHolding2x by remember { mutableStateOf(false) }

    var showSourcesSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }

    // Landscape + immersive full-screen
    DisposableEffect(activity) {
        val window = activity?.window
        val insets = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        insets?.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Release LibVLC on exit
    DisposableEffect(controller) {
        onDispose { controller.releaseAll() }
    }

    // Attach VLCVideoLayout using TextureView (prevents black screen in Compose) + listen for VLC events
    DisposableEffect(controller.mediaPlayer, controller.videoLayout) {
        val mp = controller.mediaPlayer ?: return@DisposableEffect onDispose {}
        val layout = controller.videoLayout
        if (layout != null) {
            runCatching { mp.attachViews(layout, null, true, true) }
            controller.applyScale()
        }
        val listener = VlcMediaPlayer.EventListener { event ->
            when (event.type) {
                VlcMediaPlayer.Event.Opening -> controller.isBuffering = true
                VlcMediaPlayer.Event.Playing -> {
                    controller.isPlaying = true
                    controller.isBuffering = false
                    controller.playbackError = null
                    val len = runCatching { mp.length }.getOrDefault(0L)
                    if (len > 0L) controller.totalDurationMs = len
                    controller.isSeekable = runCatching { mp.isSeekable }.getOrDefault(true)
                    val startSeek = controller.pendingStartSeekMs
                    if (startSeek > 0L) {
                        controller.pendingStartSeekMs = -1L
                        val target = if (len > 0L) startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L)) else startSeek
                        controller.lastSeekAtMs = System.currentTimeMillis()
                        controller.pendingSeekTargetMs = target
                        controller.pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                        runCatching {
                            mp.time = target
                            if (len > 0L && target >= 10_000L && mp.time < 3_000L) {
                                mp.position = (target.toFloat() / len.toFloat()).coerceIn(0f, 0.995f)
                            }
                        }
                    }
                    controller.refreshTracks()
                }
                VlcMediaPlayer.Event.Paused, VlcMediaPlayer.Event.Stopped -> {
                    controller.isPlaying = false
                    controller.isBuffering = false
                }
                VlcMediaPlayer.Event.Buffering -> {
                    controller.isBuffering = event.buffering < 100f && !mp.isPlaying
                }
                VlcMediaPlayer.Event.LengthChanged -> {
                    val len = runCatching { mp.length }.getOrDefault(0L)
                    if (len > 0L) controller.totalDurationMs = len
                    val startSeek = controller.pendingStartSeekMs
                    if (startSeek > 0L && len > 0L && mp.isPlaying) {
                        controller.pendingStartSeekMs = -1L
                        val target = startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L))
                        controller.lastSeekAtMs = System.currentTimeMillis()
                        controller.pendingSeekTargetMs = target
                        controller.pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                        runCatching { mp.time = target }
                    }
                }
                VlcMediaPlayer.Event.SeekableChanged -> {
                    controller.isSeekable = event.seekable
                }
                VlcMediaPlayer.Event.TimeChanged -> {
                    val now = System.currentTimeMillis()
                    if (!controller.isDraggingSlider &&
                        now >= controller.pendingSeekUntilMs &&
                        now - controller.lastSeekAtMs > 700L
                    ) {
                        val t = runCatching { mp.time }.getOrDefault(0L).coerceAtLeast(0L)
                        if (controller.isBuffering && mp.isPlaying) controller.isBuffering = false
                        controller.currentPositionMs = t
                        controller.sliderDragMs = t
                        controller.pendingSeekTargetMs = -1L
                    }
                }
                VlcMediaPlayer.Event.EndReached -> {
                    controller.isPlaying = false
                    controller.isBuffering = false
                    if (!controller.isDraggingSlider && (System.currentTimeMillis() - controller.lastSeekAtMs > 3_000L)) {
                        val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                        if (idx in 0 until allEpisodes.lastIndex) onNextEpisode(allEpisodes[idx + 1])
                    }
                }
                VlcMediaPlayer.Event.EncounteredError -> controller.handleVlcError()
            }
        }
        mp.setEventListener(listener)
        if (layout != null && controller.pendingStartPlay) {
            controller.pendingStartPlay = false
            runCatching { mp.play() }
        }
        onDispose {
            runCatching { mp.setEventListener(null) }
            runCatching { mp.detachViews() }
        }
    }

    // Lifecycle pause/resume
    DisposableEffect(lifecycleOwner, controller) {
        var wasPlaying = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasPlaying = runCatching { controller.mediaPlayer?.isPlaying == true }.getOrDefault(false)
                    if (wasPlaying) runCatching { controller.mediaPlayer?.pause() }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPlaying) runCatching { controller.mediaPlayer?.play() }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Start playing immediately respecting Settings preferredQuality (default 1080p)
    LaunchedEffect(episode.id) {
        if (sources.isNotEmpty()) {
            val initial = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
            if (initial != null) controller.loadSource(initial, initialPositionMs)
            controller.isResolving = false
            return@LaunchedEffect
        }
        controller.isResolving = true
        controller.playbackError = null
        val streamingFn = onResolveSourcesStreaming
        if (streamingFn != null) {
            try {
                streamingFn().collect { newSrc ->
                    controller.onDiscoveredSource(newSrc, preferredQuality, initialPositionMs)
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Streaming source error", e)
                if (controller.liveSources.isEmpty()) {
                    controller.playbackError = e.localizedMessage ?: "Failed to resolve sources."
                }
            } finally {
                controller.isResolving = false
                if (!controller.hasStartedPlayback) {
                    val best = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
                    if (best != null) controller.loadSource(best, initialPositionMs)
                    else if (controller.playbackError == null) {
                        controller.playbackError = "No playable sources found for this episode."
                    }
                }
            }
        } else {
            val res = onResolveSources()
            controller.isResolving = false
            res.onSuccess { fetched ->
                fetched.forEach { s ->
                    if (controller.liveSources.none { it.url == s.url }) controller.liveSources.add(s)
                }
                val best = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
                if (best != null) controller.loadSource(best, initialPositionMs)
                else controller.playbackError = "No playable sources found for this episode."
            }.onFailure { err ->
                controller.playbackError = err.localizedMessage ?: "Failed to resolve sources."
            }
        }
    }

    // Position ticker (500ms)
    LaunchedEffect(controller) {
        while (true) {
            if (!controller.isDraggingSlider) {
                val mp = controller.mediaPlayer
                val now = System.currentTimeMillis()
                val seekPending = controller.pendingSeekTargetMs >= 0L && now < controller.pendingSeekUntilMs
                val pos = if (seekPending) controller.pendingSeekTargetMs
                else runCatching { mp?.time?.coerceAtLeast(0L) ?: controller.currentPositionMs }.getOrDefault(controller.currentPositionMs)
                val dur = runCatching { mp?.length?.coerceAtLeast(0L) ?: 0L }.getOrDefault(0L)
                controller.currentPositionMs = pos
                controller.sliderDragMs = pos
                if (dur > 0L) controller.totalDurationMs = dur
                if (dur > 0L && !seekPending) onPositionUpdate(pos, dur)
                if (controller.audioTracks.isEmpty() && mp?.isPlaying == true) controller.refreshTracks()
            }
            delay(500)
        }
    }

    // 18s stuck-buffer watchdog
    LaunchedEffect(
        controller.isBuffering,
        controller.hasStartedPlayback,
        controller.playbackError,
        controller.selectedSource?.url,
        controller.useHardwareDecoding,
        controller.isDraggingSlider
    ) {
        if (controller.hasStartedPlayback && controller.isBuffering &&
            controller.playbackError == null && !controller.isDraggingSlider
        ) {
            delay(18_000L)
            if (controller.isBuffering && controller.playbackError == null) {
                controller.handleStallTimeout()
            }
        }
    }

    // Auto-hide gesture HUD
    LaunchedEffect(controller.gestureKey) {
        if (controller.gestureText != null) {
            delay(950)
            controller.gestureText = null
            controller.meterValue = -1f
        }
    }

    // Auto-hide controls
    LaunchedEffect(showControls, controlsHideKey, controller.isPlaying, controller.isDraggingSlider) {
        if (showControls && controller.isPlaying && !isLocked && !controller.isDraggingSlider &&
            !showSourcesSheet && !showAudioSheet && !showSubtitleSheet && !showSpeedSheet
        ) {
            delay(3_800)
            showControls = false
        }
    }

    BackHandler {
        if (isLocked) showControls = true else onClosePlayer()
    }

    val currentEpIdx = allEpisodes.indexOfFirst { it.id == episode.id }
    val hasPrev = currentEpIdx > 0
    val hasNext = currentEpIdx in 0 until allEpisodes.lastIndex

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Pure LibVLC Video Surface (TextureView mode for reliable Compose rendering)
        AndroidView(
            factory = { ctx ->
                VLCVideoLayout(ctx).apply {
                    keepScreenOn = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    controller.videoLayout = this
                }
            },
            update = { layout ->
                if (controller.videoLayout !== layout) controller.videoLayout = layout
                controller.applyScale()
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = {
                            if (isHolding2x) {
                                isHolding2x = false
                                controller.applyTempSpeed(controller.currentSpeed)
                                return@detectTapGestures
                            }
                            showControls = !showControls
                            controlsHideKey = System.currentTimeMillis()
                        },
                        onLongPress = {
                            if (isLocked || !controller.hasStartedPlayback || controller.playbackError != null) return@detectTapGestures
                            isHolding2x = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.applyTempSpeed(2.0f)
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (isHolding2x) {
                                isHolding2x = false
                                controller.applyTempSpeed(controller.currentSpeed)
                            }
                        },
                        onDoubleTap = { offset ->
                            if (isLocked) return@detectTapGestures
                            val w = size.width
                            when {
                                offset.x < w * 0.42f -> {
                                    controller.commitSeek(
                                        (controller.safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L),
                                        "-10s" to Icons.Default.Replay10
                                    )
                                }
                                offset.x > w * 0.58f -> {
                                    val dur = controller.currentDurationMs()
                                    val base = controller.safeCurrentPositionMs()
                                    val t = if (dur > 0) (base + 10_000L).coerceAtMost(dur) else base + 10_000L
                                    controller.commitSeek(t, "+10s" to Icons.Default.Forward10)
                                }
                                else -> controller.togglePlayPause()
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
                            val curB = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                            val nextB = (curB + delta * 1.4f).coerceIn(0.03f, 1.0f)
                            lp.screenBrightness = nextB
                            activity.window.attributes = lp
                            controller.showHud("${(nextB * 100).toInt()}%", Icons.Default.BrightnessHigh, nextB)
                        } else {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            if (kotlin.math.abs(delta) > 0.012f) {
                                val nextVol = (curVol + if (delta > 0) 1 else -1).coerceIn(0, maxVol)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                val frac = nextVol.toFloat() / maxVol.toFloat()
                                controller.showHud("${(frac * 100).toInt()}%", Icons.AutoMirrored.Filled.VolumeUp, frac)
                            }
                        }
                    }
                }
        )

        // 2x Hold Speed pill
        if (isHolding2x) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 18.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xCC1C1C1E))
                    .border(0.75.dp, VlcAccent.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.Speed, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("2× Speed", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Initial VLC loading state
        val showInitialLoading = !controller.hasStartedPlayback && controller.playbackError == null
        if (showInitialLoading) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = VlcAccent, strokeWidth = 2.8.dp, modifier = Modifier.size(40.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Opening in VLC Player…", color = StreamXTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Buffering spinner
        if (controller.hasStartedPlayback && controller.isBuffering && controller.playbackError == null) {
            CircularProgressIndicator(
                color = VlcAccent,
                strokeWidth = 3.dp,
                modifier = Modifier.size(42.dp).align(Alignment.Center)
            )
        }

        // Error overlay
        if (controller.playbackError != null) {
            val activeErrSrc = controller.selectedSource ?: controller.liveSources.firstOrNull()
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xDC000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
                    Text(
                        text = controller.playbackError ?: "VLC playback error",
                        color = StreamXTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (activeErrSrc != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "VLC ${if (controller.useHardwareDecoding) "HW" else "SW"} · ${activeErrSrc.quality} · ${activeErrSrc.format}",
                            color = StreamXTextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .iosPressable { controller.retryCurrent(forceSw = false) }
                                .clip(RoundedCornerShape(21.dp))
                                .background(VlcAccent)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .iosPressable { controller.retryCurrent(forceSw = true) }
                                .clip(RoundedCornerShape(21.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(21.dp))
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("SW Mode", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                        }
                        if (controller.liveSources.size > 1) {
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
                        if (activeErrSrc != null && StreamUrlUtils.isHttpUrl(activeErrSrc.url)) {
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .iosPressable {
                                        if (!StreamUrlUtils.openInExternalPlayer(context, activeErrSrc, mediaTitle)) {
                                            controller.showHud("No external player found", Icons.Default.Refresh)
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

        // Gesture HUD
        AnimatedVisibility(
            visible = controller.gestureText != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xC21C1C1E))
                    .border(0.75.dp, IosGlassBorderBrush, RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    controller.gestureIcon?.let {
                        Icon(it, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(controller.gestureText.orEmpty(), color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                if (controller.meterValue >= 0f) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x40FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(controller.meterValue.coerceIn(0f, 1f))
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(VlcAccent)
                        )
                    }
                }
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
                            listOf(Color(0xC4000000), Color.Transparent, Color.Transparent, Color(0xDF000000))
                        )
                    )
            ) {
                // Top Bar with prominent VLC Player badge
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
                            Text(mediaTitle, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = buildString {
                                    append("VLC Player · ")
                                    append(episode.title.ifBlank { "Episode ${episode.episodeNumber}" })
                                    if (controller.isResolving && controller.liveSources.isNotEmpty()) {
                                        append(" · Finding more (${controller.liveSources.size})")
                                    }
                                },
                                color = VlcAccent.copy(alpha = 0.92f),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        controller.selectedSource?.let { src ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .height(34.dp)
                                    .iosPressable(pressedScale = 0.94f) { showSourcesSheet = true }
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(VlcAccent.copy(alpha = 0.18f))
                                    .border(0.75.dp, VlcAccent.copy(alpha = 0.65f), RoundedCornerShape(17.dp))
                                    .padding(horizontal = 12.dp)
                            ) {
                                Icon(Icons.Default.HighQuality, contentDescription = "Quality", tint = VlcAccent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = buildString {
                                        append("VLC ")
                                        append(if (controller.useHardwareDecoding) "HW" else "SW")
                                        append(" · ")
                                        append(src.quality)
                                        if (controller.isUserManualSelection) append(" · Locked")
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
                        iconTint = if (isLocked) VlcAccent else Color.White,
                        onClick = { isLocked = !isLocked }
                    )
                }

                // Center Transport Controls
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
                                controller.commitSeek((controller.safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L))
                                controlsHideKey = System.currentTimeMillis()
                            }
                        )
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .iosPressable(pressedScale = 0.90f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    controller.togglePlayPause()
                                    controlsHideKey = System.currentTimeMillis()
                                }
                                .clip(CircleShape)
                                .background(VlcAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (controller.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (controller.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        IosCircularGlassButton(
                            icon = Icons.Default.Forward10,
                            contentDescription = "Forward 10s",
                            size = 50.dp,
                            onClick = {
                                val dur = controller.currentDurationMs()
                                val base = controller.safeCurrentPositionMs()
                                val t = if (dur > 0) (base + 10_000L).coerceAtMost(dur) else base + 10_000L
                                controller.commitSeek(t)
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

                    // Bottom Scrubber & Pills
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        val duration = controller.totalDurationMs.coerceAtLeast(1L)
                        val progressFrac = (controller.currentPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

                        VlcMinimalSeekbar(
                            progress = progressFrac,
                            durationMs = controller.totalDurationMs,
                            onDragStateChange = { dragging ->
                                controller.isDraggingSlider = dragging
                                if (!dragging) controlsHideKey = System.currentTimeMillis()
                            },
                            onSeekCommitted = { targetMs ->
                                controller.commitSeek(targetMs)
                                controlsHideKey = System.currentTimeMillis()
                            },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = StreamUrlUtils.formatTime(
                                    if (controller.isDraggingSlider) controller.sliderDragMs else controller.currentPositionMs
                                ),
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = StreamUrlUtils.formatTime(controller.totalDurationMs),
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
                            VlcActionPill(Icons.Default.HighQuality, "Quality (${controller.liveSources.size})") {
                                showSourcesSheet = true
                            }
                            VlcActionPill(Icons.Default.GraphicEq, "Audio") { showAudioSheet = true }
                            VlcActionPill(Icons.Default.ClosedCaption, "Subtitles") { showSubtitleSheet = true }
                            VlcActionPill(Icons.Default.Speed, "${controller.currentSpeed}x") { showSpeedSheet = true }
                            val activeForDownload = controller.selectedSource
                            if (onDownloadSource != null && activeForDownload != null && !StreamUrlUtils.isLocalFile(activeForDownload.url)) {
                                VlcActionPill(Icons.Default.Download, "Download") {
                                    onDownloadSource(activeForDownload)
                                    controller.showHud("Downloading ${activeForDownload.quality}…", Icons.Default.Download)
                                }
                            }
                            VlcActionPill(Icons.Default.AspectRatio, controller.currentResizeMode.label) {
                                val nextIdx = (controller.currentResizeMode.ordinal + 1) % PlayerResizeMode.entries.size
                                controller.currentResizeMode = PlayerResizeMode.entries[nextIdx]
                                controller.applyScale()
                                controller.showHud(controller.currentResizeMode.label, Icons.Default.AspectRatio)
                            }
                        }
                    }
                }
            }
        }
    }

    // Quality / Streams Sheet (Powered by VLC Player ONLY — HW/SW toggle + Strict Quality Lock!)
    if (showSourcesSheet) {
        ModalBottomSheet(onDismissRequest = { showSourcesSheet = false }, containerColor = StreamXSurface) {
            val sorted = SourceSelector.sortForDisplay(controller.liveSources)
            val activeSrc = controller.selectedSource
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
                    Text("VLC Streams & Quality", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    if (controller.isUserManualSelection && controller.lockedQualityLabel != null) {
                        Text(
                            text = "Locked ≤ ${controller.lockedQualityLabel} · Unlock",
                            color = VlcAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { controller.unlockQualityAuto() }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    } else if (controller.isResolving) {
                        Text("Loading more…", color = VlcAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                // VLC Hardware / Software Decoder Switcher
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isHw = controller.useHardwareDecoding
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isHw) VlcAccent.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                            .border(1.dp, if (isHw) VlcAccent else Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (activeSrc != null && !isHw) {
                                    controller.loadSource(activeSrc, maxOf(controller.safeCurrentPositionMs(), controller.currentPositionMs), hwDecode = true)
                                    controller.showHud("VLC Hardware Decode", Icons.Default.Refresh)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("HW Decode · Fast", color = if (isHw) VlcAccent else StreamXTextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (!isHw) VlcAccent.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                            .border(1.dp, if (!isHw) VlcAccent else Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (activeSrc != null && isHw) {
                                    controller.loadSource(activeSrc, maxOf(controller.safeCurrentPositionMs(), controller.currentPositionMs), hwDecode = false)
                                    controller.showHud("VLC Software Decode", Icons.Default.Refresh)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("SW Decode · Universal", color = if (!isHw) VlcAccent else StreamXTextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (activeSrc != null && StreamUrlUtils.isHttpUrl(activeSrc.url)) {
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
                                if (!StreamUrlUtils.openInExternalPlayer(context, activeSrc, mediaTitle)) {
                                    controller.showHud("No external player found", Icons.Default.Refresh)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Open in External VLC / MX Player", color = StreamXTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                sorted.forEachIndexed { idx, src ->
                    val active = activeSrc?.url == src.url
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (!active) {
                                    controller.selectSourceByUser(src)
                                } else {
                                    controller.isUserManualSelection = true
                                    controller.lockedQualityCapRank = SourceSelector.qualityRank(src.quality)
                                    controller.lockedQualityLabel = src.quality
                                    controller.showHud("Locked ${src.quality}", Icons.Default.HighQuality)
                                }
                            }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (src.quality.contains("4K", true)) VlcAccent.copy(alpha = 0.22f) else IosBlue.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = src.quality,
                                color = if (src.quality.contains("4K", true)) VlcAccent else IosBlue,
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
                        if (active) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(20.dp))
                    }
                    if (idx < sorted.lastIndex) IosInsetDivider(startIndent = 8.dp)
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Audio Tracks + VLC Volume Boost Sheet
    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }, containerColor = StreamXSurface) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("VLC Audio & Boost", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100, 125, 150).forEach { pct ->
                        val selected = controller.vlcVolumeBoost == pct
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) VlcAccent.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                                .border(1.dp, if (selected) VlcAccent else Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                                .clickable {
                                    controller.applyVolumeBoost(pct)
                                    controller.showHud("Audio ${pct}%", Icons.AutoMirrored.Filled.VolumeUp)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${pct}%", color = if (selected) VlcAccent else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text("Audio Tracks", color = StreamXTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                if (controller.audioTracks.isEmpty()) {
                    Text("Default stream audio active", color = StreamXTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                } else {
                    controller.audioTracks.forEachIndexed { idx, opt ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                runCatching { controller.mediaPlayer?.audioTrack = opt.id }
                                controller.refreshTracks()
                                showAudioSheet = false
                            }.padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(opt.label, color = if (opt.isSelected) VlcAccent else Color.White, fontSize = 15.sp, fontWeight = if (opt.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                            if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent)
                        }
                        if (idx < controller.audioTracks.lastIndex) IosInsetDivider(startIndent = 0.dp)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Subtitles Sheet
    if (showSubtitleSheet) {
        ModalBottomSheet(onDismissRequest = { showSubtitleSheet = false }, containerColor = StreamXSurface) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Subtitles", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                val noneSelected = controller.subtitleTracks.none { it.isSelected }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        runCatching { controller.mediaPlayer?.spuTrack = -1 }
                        controller.refreshTracks()
                        showSubtitleSheet = false
                    }.padding(vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Off", color = if (noneSelected) VlcAccent else Color.White, fontSize = 15.sp)
                    if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent)
                }
                controller.subtitleTracks.forEach { opt ->
                    IosInsetDivider(startIndent = 0.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            runCatching { controller.mediaPlayer?.spuTrack = opt.id }
                            controller.refreshTracks()
                            showSubtitleSheet = false
                        }.padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(opt.label, color = if (opt.isSelected) VlcAccent else Color.White, fontSize = 15.sp)
                        if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent)
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Speed Sheet
    if (showSpeedSheet) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }, containerColor = StreamXSurface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Playback Speed", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                speeds.forEachIndexed { idx, s ->
                    val selected = controller.currentSpeed == s
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            controller.applySpeed(s)
                            showSpeedSheet = false
                        }.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${s}x", color = if (selected) VlcAccent else Color.White, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent)
                    }
                    if (idx < speeds.lastIndex) IosInsetDivider(startIndent = 0.dp)
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun VlcActionPill(icon: ImageVector, label: String, onClick: () -> Unit) {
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

@Composable
private fun VlcMinimalSeekbar(
    progress: Float,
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
        label = "vlc_seekbar_height"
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
                        if (durationMs > 0L) onSeekCommitted((dragFraction * durationMs).toLong())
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
                    .border(0.5.dp, VlcAccent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = StreamUrlUtils.formatTime((displayedFraction * durationMs).toLong()),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
            val cy = size.height / 2f
            val top = cy - trackHeightPx / 2f
            val radius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

            drawRoundRect(Color(0x40FFFFFF), Offset(0f, top), Size(barWidthPx, trackHeightPx), radius)

            val playedW = (barWidthPx * displayedFraction).coerceIn(0f, barWidthPx)
            if (playedW > 0f) {
                drawRoundRect(VlcAccent, Offset(0f, top), Size(playedW, trackHeightPx), radius)
            }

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
