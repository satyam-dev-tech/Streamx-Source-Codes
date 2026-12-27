@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs

private val VlcAccent = Color(0xFFFF8800)
private val SheetBg = Color(0xFF141416)
private val ScrimBg = Color(0x88000000)

private data class VlcTrackOption(
    val id: Int,
    val label: String,
    val isSelected: Boolean
)

/**
 * Minimal, zero-lag LibVLC 3.6.5 playback controller.
 *
 * Design principles:
 * - Zero automatic stream switching (plays the selected stream and stays on it).
 * - Zero stall watchdog restarts or background refreshes behind the user's back.
 * - Uses native SurfaceView hardware overlay (textureView = false) for smooth, zero-copy rendering.
 * - Dispatches LibVLC events on the main thread and avoids unnecessary JNI polling.
 */
private class MinimalVlcController(
    private val context: Context,
    initialSources: List<StreamSource>,
    private val onPositionUpdate: (Long, Long) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    val liveSources = mutableStateListOf<StreamSource>().apply {
        addAll(initialSources.distinctBy { it.url })
    }

    var selectedSource by mutableStateOf<StreamSource?>(null)
    var useHardwareDecoding by mutableStateOf(true)
    var vlcVolumeBoost by mutableIntStateOf(100)
    var currentSpeed by mutableFloatStateOf(1.0f)
    var currentResizeMode by mutableStateOf(PlayerResizeMode.FIT)

    var isResolving by mutableStateOf(initialSources.isEmpty())
    var hasStartedPlayback by mutableStateOf(false)
    var playbackError by mutableStateOf<String?>(null)
    var isBuffering by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)

    // Kept separate so only the minimal bottom bar recomposes on playback ticks.
    var currentPositionMs by mutableLongStateOf(0L)
    var totalDurationMs by mutableLongStateOf(0L)
    var isDraggingSlider by mutableStateOf(false)
    var sliderDragMs by mutableLongStateOf(0L)

    // HUD feedback (brief, lightweight).
    var hudText by mutableStateOf<String?>(null)
    var hudIcon by mutableStateOf<ImageVector?>(null)
    var hudMeter by mutableFloatStateOf(-1f)
    var hudKey by mutableLongStateOf(0L)

    // Reactive surface/player references so attaching is always deterministic.
    var libVlc: LibVLC? = null
    var mediaPlayer by mutableStateOf<VlcMediaPlayer?>(null)
    var videoLayout by mutableStateOf<VLCVideoLayout?>(null)

    var audioTracks by mutableStateOf<List<VlcTrackOption>>(emptyList())
    var subtitleTracks by mutableStateOf<List<VlcTrackOption>>(emptyList())

    @Volatile var lastKnownPosMs: Long = 0L
    @Volatile var lastKnownDurMs: Long = 0L
    @Volatile var controlsVisibleFlag: Boolean = true
    private var lastUiPosPushMs: Long = 0L
    private var lastSavedPosMs: Long = -1L
    private var lastSaveTimeMs: Long = 0L
    private var pendingStartSeekMs: Long = -1L
    private var pendingSeekTargetMs: Long = -1L
    private var pendingSeekUntilMs: Long = 0L
    var lastSeekAtMs: Long = 0L
    var pendingStartPlay: Boolean = false
    private var tracksLoaded = false
    private var isReleased = false

    fun postMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!isReleased) block()
        } else {
            mainHandler.post {
                if (!isReleased) block()
            }
        }
    }

    fun showHud(text: String, icon: ImageVector? = null, meter: Float = -1f) {
        hudText = text
        hudIcon = icon
        hudMeter = meter
        hudKey = System.currentTimeMillis()
    }

    fun ensureVlc(): Result<Pair<LibVLC, VlcMediaPlayer>> {
        val existingLib = libVlc
        val existingMp = mediaPlayer
        if (existingLib != null && existingMp != null) return Result.success(existingLib to existingMp)

        val appCtx = context.applicationContext
        val safeOptions = arrayListOf(
            "--network-caching=2000",
            "--file-caching=1500",
            "--live-caching=2000",
            "--drop-late-frames"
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
        return lastKnownPosMs.coerceAtLeast(0L)
    }

    fun currentDurationMs(): Long = lastKnownDurMs.coerceAtLeast(totalDurationMs).coerceAtLeast(0L)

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
            tracksLoaded = validAudio.isNotEmpty()
        }
    }

    fun addDiscoveredSource(source: StreamSource) {
        if (liveSources.none { it.url == source.url }) {
            liveSources.add(source)
        }
    }

    fun loadSource(
        source: StreamSource,
        seekPosMs: Long,
        hwDecode: Boolean = useHardwareDecoding
    ) {
        val initResult = ensureVlc()
        val pair = initResult.getOrNull()
        if (pair == null) {
            val err = initResult.exceptionOrNull()
            playbackError = "VLC init failed: ${err?.javaClass?.simpleName ?: "Error"}"
            isBuffering = false
            return
        }
        val (lib, mp) = pair
        useHardwareDecoding = hwDecode
        StreamXPlayerLogger.logInit(if (hwDecode) "HW" else "SW", source)

        playbackError = null
        isBuffering = true
        selectedSource = source
        hasStartedPlayback = true
        tracksLoaded = false
        audioTracks = emptyList()
        subtitleTracks = emptyList()

        val safeStart = seekPosMs.coerceAtLeast(0L)
        pendingStartSeekMs = if (safeStart > 0L) safeStart else -1L
        lastKnownPosMs = safeStart
        currentPositionMs = safeStart
        sliderDragMs = safeStart
        if (safeStart > 0L) {
            pendingSeekTargetMs = safeStart
            pendingSeekUntilMs = System.currentTimeMillis() + 4_000L
        } else {
            pendingSeekTargetMs = -1L
            lastKnownDurMs = 0L
            totalDurationMs = 0L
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

            media.setHWDecoderEnabled(hwDecode, false)

            if (!isLocal) {
                val pathOnly = normalized.lowercase().substringBefore('?').substringBefore('#')
                if (pathOnly.endsWith(".m3u8")) {
                    media.addOption(":demux=hls")
                } else if (pathOnly.endsWith(".mpd")) {
                    media.addOption(":demux=dash")
                }
                media.addOption(":network-caching=2000")

                val (ua, sanitized) = StreamUrlUtils.buildSanitizedHeaders(source.headers)
                media.addOption(":http-user-agent=$ua")
                sanitized.entries.firstOrNull { it.key.equals("referer", true) }?.value?.let { ref ->
                    media.addOption(":http-referrer=$ref")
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
            playbackError = t.localizedMessage ?: "Failed to load stream."
            isBuffering = false
        }
    }

    fun commitSeek(targetMs: Long, feedback: Pair<String, ImageVector>? = null) {
        val mp = mediaPlayer ?: return
        val dur = currentDurationMs()
        val clamped = if (dur > 0L) {
            targetMs.coerceIn(0L, (dur - 1_000L).coerceAtLeast(0L))
        } else {
            targetMs.coerceAtLeast(0L)
        }
        val now = System.currentTimeMillis()
        pendingSeekTargetMs = clamped
        pendingSeekUntilMs = now + 2_200L
        lastSeekAtMs = now
        lastKnownPosMs = clamped
        currentPositionMs = clamped
        sliderDragMs = clamped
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

    fun handlePlaying(mp: VlcMediaPlayer) {
        isPlaying = true
        isBuffering = false
        playbackError = null
        val len = runCatching { mp.length }.getOrDefault(0L)
        if (len > 0L) {
            lastKnownDurMs = len
            totalDurationMs = len
        }
        val startSeek = pendingStartSeekMs
        if (startSeek > 0L) {
            pendingStartSeekMs = -1L
            val target = if (len > 0L) startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L)) else startSeek
            lastSeekAtMs = System.currentTimeMillis()
            pendingSeekTargetMs = target
            pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
            runCatching {
                mp.time = target
                if (len > 0L && target >= 10_000L && mp.time < 3_000L) {
                    mp.position = (target.toFloat() / len.toFloat()).coerceIn(0f, 0.995f)
                }
            }
        }
        if (!tracksLoaded) refreshTracks()
    }

    fun handleLengthChanged(mp: VlcMediaPlayer, newLen: Long) {
        val len = if (newLen > 0L) newLen else runCatching { mp.length }.getOrDefault(0L)
        if (len > 0L) {
            lastKnownDurMs = len
            totalDurationMs = len
            val startSeek = pendingStartSeekMs
            if (startSeek > 0L && isPlaying) {
                pendingStartSeekMs = -1L
                val target = startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L))
                lastSeekAtMs = System.currentTimeMillis()
                pendingSeekTargetMs = target
                pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                runCatching { mp.time = target }
            }
        }
    }

    fun handleTimeChanged(timeMs: Long) {
        if (timeMs < 0L) return
        val now = System.currentTimeMillis()
        if (isDraggingSlider || now < pendingSeekUntilMs || now - lastSeekAtMs < 600L) return

        lastKnownPosMs = timeMs
        pendingSeekTargetMs = -1L
        if (isBuffering) isBuffering = false

        // Only push state into Compose when controls are actually visible (~3 Hz max),
        // keeping video playback completely free of unnecessary recompositions!
        if (controlsVisibleFlag && now - lastUiPosPushMs >= 300L) {
            lastUiPosPushMs = now
            currentPositionMs = timeMs
            sliderDragMs = timeMs
        }

        // Throttle watch-history saves to at most once every 4 seconds.
        val dur = lastKnownDurMs
        if (dur > 0L && now - lastSaveTimeMs >= 4_000L && abs(timeMs - lastSavedPosMs) >= 2_000L) {
            lastSaveTimeMs = now
            lastSavedPosMs = timeMs
            onPositionUpdate(timeMs, dur)
        }
    }

    fun syncPositionToUiNow() {
        currentPositionMs = safeCurrentPositionMs()
        sliderDragMs = currentPositionMs
        if (lastKnownDurMs > 0L) totalDurationMs = lastKnownDurMs
    }

    fun releaseAll() {
        if (isReleased) return
        isReleased = true
        mainHandler.removeCallbacksAndMessages(null)
        val pos = safeCurrentPositionMs()
        val dur = currentDurationMs()
        if (dur > 0L) onPositionUpdate(pos, dur)
        val mp = mediaPlayer
        val lib = libVlc
        mediaPlayer = null
        libVlc = null
        videoLayout = null
        runCatching {
            mp?.setEventListener(null)
            mp?.stop()
            mp?.detachViews()
            mp?.release()
        }
        runCatching { lib?.release() }
    }
}

/**
 * Minimal pure LibVLC 3.6.5 Video Player Screen.
 * Zero ExoPlayer, zero auto-switching, zero unnecessary blur/recomposition overhead.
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = context as? Activity

    val preferredQuality by StreamXApp.instance.preferences.preferredQuality
        .collectAsState(initial = "1080p")

    val controller = remember(episode.id) {
        MinimalVlcController(
            context = context,
            initialSources = sources,
            onPositionUpdate = onPositionUpdate
        ).apply {
            currentPositionMs = initialPositionMs
            sliderDragMs = initialPositionMs
            lastKnownPosMs = initialPositionMs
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

    // Keep controller aware of overlay visibility so ticks don't recompose while hidden.
    LaunchedEffect(showControls) {
        controller.controlsVisibleFlag = showControls
        if (showControls) controller.syncPositionToUiNow()
    }

    // Landscape + immersive full-screen.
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

    // Release LibVLC on exit.
    DisposableEffect(controller) {
        onDispose { controller.releaseAll() }
    }

    // Attach VLCVideoLayout with native SurfaceView hardware overlay (textureView = false)
    // for zero-copy, stutter-free playback, and dispatch all events on the main thread.
    val activeMp = controller.mediaPlayer
    val activeLayout = controller.videoLayout
    DisposableEffect(activeMp, activeLayout) {
        val mp = activeMp ?: return@DisposableEffect onDispose {}
        val layout = activeLayout
        if (layout != null) {
            runCatching { mp.attachViews(layout, null, true, false) }
            controller.applyScale()
        }
        val listener = VlcMediaPlayer.EventListener { event ->
            when (event.type) {
                VlcMediaPlayer.Event.Opening -> controller.postMain {
                    controller.isBuffering = true
                }
                VlcMediaPlayer.Event.Playing -> controller.postMain {
                    controller.handlePlaying(mp)
                }
                VlcMediaPlayer.Event.Paused, VlcMediaPlayer.Event.Stopped -> controller.postMain {
                    controller.isPlaying = false
                    controller.isBuffering = false
                }
                VlcMediaPlayer.Event.Buffering -> {
                    val pct = event.buffering
                    controller.postMain {
                        if (pct >= 100f) {
                            controller.isBuffering = false
                        } else if (!controller.isPlaying) {
                            controller.isBuffering = true
                        }
                    }
                }
                VlcMediaPlayer.Event.LengthChanged -> {
                    val len = event.lengthChanged
                    controller.postMain {
                        controller.handleLengthChanged(mp, len)
                    }
                }
                VlcMediaPlayer.Event.TimeChanged -> {
                    val t = event.timeChanged
                    controller.postMain {
                        controller.handleTimeChanged(t)
                    }
                }
                VlcMediaPlayer.Event.EndReached -> controller.postMain {
                    controller.isPlaying = false
                    controller.isBuffering = false
                    val dur = controller.lastKnownDurMs
                    val pos = controller.lastKnownPosMs
                    val trulyFinished = dur > 30_000L && pos >= dur - 15_000L
                    if (trulyFinished &&
                        !controller.isDraggingSlider &&
                        (System.currentTimeMillis() - controller.lastSeekAtMs > 3_000L)
                    ) {
                        val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                        if (idx in 0 until allEpisodes.lastIndex) onNextEpisode(allEpisodes[idx + 1])
                    }
                }
                VlcMediaPlayer.Event.EncounteredError -> controller.postMain {
                    // Never silently switch streams on error — show clear manual controls.
                    controller.isPlaying = false
                    controller.isBuffering = false
                    val cur = controller.selectedSource
                    controller.playbackError = if (cur != null) {
                        "Could not play ${cur.quality} (${if (controller.useHardwareDecoding) "HW" else "SW"})."
                    } else {
                        "Playback error."
                    }
                }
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

    // Lifecycle pause/resume.
    DisposableEffect(lifecycleOwner, controller) {
        var wasPlaying = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasPlaying = controller.isPlaying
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

    // Resolve and start ONE stream — never switches automatically after playback begins.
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
            val prefRank = SourceSelector.qualityRank(preferredQuality).takeIf { preferredQuality.isNotBlank() }
                ?: SourceSelector.RANK_1080P
            val startWaitMs = System.currentTimeMillis()
            try {
                streamingFn().collect { newSrc ->
                    controller.addDiscoveredSource(newSrc)
                    if (!controller.hasStartedPlayback) {
                        val rank = SourceSelector.qualityRank(newSrc.quality)
                        val waitedEnough = System.currentTimeMillis() - startWaitMs >= 1_200L
                        if (rank <= prefRank || waitedEnough) {
                            val chosen = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
                                ?: newSrc
                            controller.loadSource(chosen, initialPositionMs)
                        }
                    }
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Streaming source error", e)
                if (controller.liveSources.isEmpty()) {
                    controller.playbackError = e.localizedMessage ?: "Failed to load sources."
                }
            } finally {
                controller.isResolving = false
                if (!controller.hasStartedPlayback) {
                    val best = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
                    if (best != null) {
                        controller.loadSource(best, initialPositionMs)
                    } else if (controller.playbackError == null) {
                        controller.playbackError = "No playable sources found."
                    }
                }
            }
        } else {
            val res = onResolveSources()
            controller.isResolving = false
            res.onSuccess { fetched ->
                fetched.forEach { controller.addDiscoveredSource(it) }
                val best = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
                if (best != null) controller.loadSource(best, initialPositionMs)
                else controller.playbackError = "No playable sources found."
            }.onFailure { err ->
                controller.playbackError = err.localizedMessage ?: "Failed to load sources."
            }
        }
    }

    // Auto-hide HUD message.
    LaunchedEffect(controller.hudKey) {
        if (controller.hudText != null) {
            delay(850)
            controller.hudText = null
            controller.hudMeter = -1f
        }
    }

    // Auto-hide controls while playing.
    LaunchedEffect(showControls, controlsHideKey, controller.isPlaying, controller.isDraggingSlider) {
        if (showControls && controller.isPlaying && !isLocked && !controller.isDraggingSlider &&
            !showSourcesSheet && !showAudioSheet && !showSubtitleSheet && !showSpeedSheet
        ) {
            delay(3_200)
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
        // Pure LibVLC SurfaceView video surface (zero compositor overhead, no update spam).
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
            modifier = Modifier.fillMaxSize()
        )

        // Lightweight touch gesture layer.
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
                            if (isLocked || !controller.hasStartedPlayback || controller.playbackError != null) {
                                return@detectTapGestures
                            }
                            isHolding2x = true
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
                                offset.x < w * 0.4f -> {
                                    controller.commitSeek(
                                        (controller.safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L),
                                        "-10s" to Icons.Default.Replay10
                                    )
                                }
                                offset.x > w * 0.6f -> {
                                    val dur = controller.currentDurationMs()
                                    val base = controller.safeCurrentPositionMs()
                                    val target = if (dur > 0L) (base + 10_000L).coerceAtMost(dur) else base + 10_000L
                                    controller.commitSeek(target, "+10s" to Icons.Default.Forward10)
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
                            val nextB = (curB + delta * 1.3f).coerceIn(0.03f, 1.0f)
                            lp.screenBrightness = nextB
                            activity.window.attributes = lp
                            controller.showHud("${(nextB * 100).toInt()}%", Icons.Default.BrightnessHigh, nextB)
                        } else {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            if (abs(delta) > 0.015f) {
                                val nextVol = (curVol + if (delta > 0) 1 else -1).coerceIn(0, maxVol)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                val frac = nextVol.toFloat() / maxVol.toFloat()
                                controller.showHud("${(frac * 100).toInt()}%", Icons.AutoMirrored.Filled.VolumeUp, frac)
                            }
                        }
                    }
                }
        )

        // 2x hold pill.
        if (isHolding2x) {
            Text(
                text = "2× Speed",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        val showInitialLoading = !controller.hasStartedPlayback && controller.playbackError == null
        if (showInitialLoading) {
            CircularProgressIndicator(
                color = VlcAccent,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp).align(Alignment.Center)
            )
        } else if (controller.isBuffering && controller.playbackError == null) {
            CircularProgressIndicator(
                color = VlcAccent,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp).align(Alignment.Center)
            )
        }

        // Minimal error overlay (no auto-switching — user chooses what to do).
        controller.playbackError?.let { errorMsg ->
            val errSrc = controller.selectedSource ?: controller.liveSources.firstOrNull()
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = errorMsg,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MinimalButton(label = "Retry", accent = true) {
                            if (errSrc != null) {
                                controller.loadSource(errSrc, controller.safeCurrentPositionMs(), controller.useHardwareDecoding)
                            }
                        }
                        if (errSrc != null && controller.useHardwareDecoding) {
                            MinimalButton(label = "SW Decode") {
                                controller.loadSource(errSrc, controller.safeCurrentPositionMs(), hwDecode = false)
                            }
                        }
                        if (controller.liveSources.size > 1) {
                            MinimalButton(label = "Sources") { showSourcesSheet = true }
                        }
                        if (errSrc != null && StreamUrlUtils.isHttpUrl(errSrc.url)) {
                            MinimalButton(label = "External") {
                                if (!StreamUrlUtils.openInExternalPlayer(context, errSrc, mediaTitle)) {
                                    controller.showHud("No external player found")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimal HUD feedback (seek / brightness / volume).
        if (controller.hudText != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xAA000000))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    controller.hudIcon?.let {
                        Icon(it, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(controller.hudText.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                if (controller.hudMeter >= 0f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0x44FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(controller.hudMeter.coerceIn(0f, 1f))
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(VlcAccent)
                        )
                    }
                }
            }
        }

        // Minimal controls overlay.
        AnimatedVisibility(
            visible = showControls && !showInitialLoading,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(ScrimBg)) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isLocked) {
                        IconButton(onClick = onClosePlayer) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(
                                text = mediaTitle,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = episode.title.ifBlank { "Episode ${episode.episodeNumber}" },
                                color = Color(0xBBFFFFFF),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        controller.selectedSource?.let { src ->
                            Text(
                                text = "${if (controller.useHardwareDecoding) "HW" else "SW"} · ${src.quality}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x55000000))
                                    .clickable { showSourcesSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    IconButton(onClick = { isLocked = !isLocked }) {
                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (isLocked) "Unlock" else "Lock",
                            tint = if (isLocked) VlcAccent else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (!isLocked) {
                    // Center transport controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasPrev) {
                            IconButton(onClick = { onPreviousEpisode(allEpisodes[currentEpIdx - 1]) }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                        IconButton(onClick = {
                            controller.commitSeek((controller.safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L))
                            controlsHideKey = System.currentTimeMillis()
                        }) {
                            Icon(Icons.Default.Replay10, contentDescription = "Back 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(VlcAccent)
                                .clickable {
                                    controller.togglePlayPause()
                                    controlsHideKey = System.currentTimeMillis()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (controller.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (controller.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        IconButton(onClick = {
                            val dur = controller.currentDurationMs()
                            val base = controller.safeCurrentPositionMs()
                            val t = if (dur > 0L) (base + 10_000L).coerceAtMost(dur) else base + 10_000L
                            controller.commitSeek(t)
                            controlsHideKey = System.currentTimeMillis()
                        }) {
                            Icon(Icons.Default.Forward10, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        if (hasNext) {
                            IconButton(onClick = { onNextEpisode(allEpisodes[currentEpIdx + 1]) }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                    }

                    // Bottom bar (isolated seekbar & action row)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        MinimalSeekSection(
                            controller = controller,
                            onInteraction = { controlsHideKey = System.currentTimeMillis() }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MinimalAction(Icons.Default.HighQuality, "Sources") { showSourcesSheet = true }
                            MinimalAction(Icons.Default.GraphicEq, "Audio") { showAudioSheet = true }
                            MinimalAction(Icons.Default.ClosedCaption, "Subs") { showSubtitleSheet = true }
                            MinimalAction(Icons.Default.Speed, "${controller.currentSpeed}x") { showSpeedSheet = true }
                            val dlSrc = controller.selectedSource
                            if (onDownloadSource != null && dlSrc != null && !StreamUrlUtils.isLocalFile(dlSrc.url)) {
                                MinimalAction(Icons.Default.Download, "Save") {
                                    onDownloadSource(dlSrc)
                                    controller.showHud("Downloading ${dlSrc.quality}", Icons.Default.Download)
                                }
                            }
                            MinimalAction(Icons.Default.AspectRatio, controller.currentResizeMode.label) {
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

    // Sources & Decoder Sheet
    if (showSourcesSheet) {
        ModalBottomSheet(onDismissRequest = { showSourcesSheet = false }, containerColor = SheetBg) {
            val sorted = SourceSelector.sortForDisplay(controller.liveSources)
            val activeSrc = controller.selectedSource
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Sources", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isHw = controller.useHardwareDecoding
                    MinimalToggleChip("HW Decode", isHw, Modifier.weight(1f)) {
                        showSourcesSheet = false
                        if (activeSrc != null && !isHw) {
                            controller.loadSource(activeSrc, controller.safeCurrentPositionMs(), hwDecode = true)
                        }
                    }
                    MinimalToggleChip("SW Decode", !isHw, Modifier.weight(1f)) {
                        showSourcesSheet = false
                        if (activeSrc != null && isHw) {
                            controller.loadSource(activeSrc, controller.safeCurrentPositionMs(), hwDecode = false)
                        }
                    }
                }
                if (activeSrc != null && StreamUrlUtils.isHttpUrl(activeSrc.url)) {
                    Spacer(modifier = Modifier.height(8.dp))
                    MinimalToggleChip("Open in External Player", false, Modifier.fillMaxWidth()) {
                        showSourcesSheet = false
                        if (!StreamUrlUtils.openInExternalPlayer(context, activeSrc, mediaTitle)) {
                            controller.showHud("No external player found")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                sorted.forEachIndexed { idx, src ->
                    val active = activeSrc?.url == src.url
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showSourcesSheet = false
                                if (!active) {
                                    controller.loadSource(src, controller.safeCurrentPositionMs(), controller.useHardwareDecoding)
                                }
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = src.quality,
                            color = if (active) VlcAccent else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(62.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(src.name, color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${src.format} · ${src.providerName}", color = Color(0x99FFFFFF), fontSize = 11.5.sp)
                        }
                        if (active) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(18.dp))
                    }
                    if (idx < sorted.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Audio Sheet
    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }, containerColor = SheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Audio", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100, 125, 150).forEach { pct ->
                        MinimalToggleChip("${pct}%", controller.vlcVolumeBoost == pct, Modifier.weight(1f)) {
                            controller.applyVolumeBoost(pct)
                            controller.showHud("Audio ${pct}%", Icons.AutoMirrored.Filled.VolumeUp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (controller.audioTracks.isEmpty()) {
                    Text("Default audio track", color = Color(0x99FFFFFF), fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 10.dp))
                } else {
                    controller.audioTracks.forEachIndexed { idx, opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching { controller.mediaPlayer?.audioTrack = opt.id }
                                    controller.refreshTracks()
                                    showAudioSheet = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(opt.label, color = if (opt.isSelected) VlcAccent else Color.White, fontSize = 14.sp)
                            if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(18.dp))
                        }
                        if (idx < controller.audioTracks.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Subtitles Sheet
    if (showSubtitleSheet) {
        ModalBottomSheet(onDismissRequest = { showSubtitleSheet = false }, containerColor = SheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Subtitles", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                val noneSelected = controller.subtitleTracks.none { it.isSelected }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching { controller.mediaPlayer?.spuTrack = -1 }
                            controller.refreshTracks()
                            showSubtitleSheet = false
                        }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Off", color = if (noneSelected) VlcAccent else Color.White, fontSize = 14.sp)
                    if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(18.dp))
                }
                controller.subtitleTracks.forEach { opt ->
                    HorizontalDivider(color = Color(0x18FFFFFF))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                runCatching { controller.mediaPlayer?.spuTrack = opt.id }
                                controller.refreshTracks()
                                showSubtitleSheet = false
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(opt.label, color = if (opt.isSelected) VlcAccent else Color.White, fontSize = 14.sp)
                        if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Speed Sheet
    if (showSpeedSheet) {
        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }, containerColor = SheetBg) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text("Speed", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                speeds.forEachIndexed { idx, s ->
                    val selected = controller.currentSpeed == s
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                controller.applySpeed(s)
                                showSpeedSheet = false
                            }
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${s}x", color = if (selected) VlcAccent else Color.White, fontSize = 14.sp)
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = VlcAccent, modifier = Modifier.size(18.dp))
                    }
                    if (idx < speeds.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

/**
 * Isolated seekbar + timestamps so position updates ONLY recompose this tiny section.
 */
@Composable
private fun MinimalSeekSection(
    controller: MinimalVlcController,
    onInteraction: () -> Unit
) {
    val dur = controller.totalDurationMs.coerceAtLeast(1L)
    val progress = (controller.currentPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

    MinimalSeekbar(
        progress = progress,
        durationMs = controller.totalDurationMs,
        onDragStateChange = { dragging ->
            controller.isDraggingSlider = dragging
            if (!dragging) onInteraction()
        },
        onDragPosition = { ms -> controller.sliderDragMs = ms },
        onSeekCommitted = { targetMs ->
            controller.commitSeek(targetMs)
            onInteraction()
        },
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = StreamUrlUtils.formatTime(
                if (controller.isDraggingSlider) controller.sliderDragMs else controller.currentPositionMs
            ),
            color = Color.White,
            fontSize = 11.sp
        )
        Text(
            text = StreamUrlUtils.formatTime(controller.totalDurationMs),
            color = Color(0xAAFFFFFF),
            fontSize = 11.sp
        )
    }
}

@Composable
private fun MinimalSeekbar(
    progress: Float,
    durationMs: Long,
    onDragStateChange: (Boolean) -> Unit,
    onDragPosition: (Long) -> Unit,
    onSeekCommitted: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }
    val displayed = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .height(30.dp)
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
                        val f = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        dragFraction = f
                        onDragPosition((f * durationMs).toLong())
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
                        val f = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        dragFraction = f
                        onDragPosition((f * durationMs).toLong())
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }
        val trackHeightPx = with(density) { (if (isDragging) 5.dp else 3.dp).toPx() }

        if (isDragging && durationMs > 0L) {
            val bubbleW = 54.dp
            val clampedX = (maxWidth * displayed - bubbleW / 2)
                .coerceIn(0.dp, (maxWidth - bubbleW).coerceAtLeast(0.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = clampedX, y = (-24).dp)
                    .width(bubbleW)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC000000))
                    .padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = StreamUrlUtils.formatTime((displayed * durationMs).toLong()),
                    color = Color.White,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }

        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
            val cy = size.height / 2f
            val top = cy - trackHeightPx / 2f
            val radius = CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)
            drawRoundRect(Color(0x44FFFFFF), Offset(0f, top), Size(barWidthPx, trackHeightPx), radius)
            val playedW = (barWidthPx * displayed).coerceIn(0f, barWidthPx)
            if (playedW > 0f) {
                drawRoundRect(VlcAccent, Offset(0f, top), Size(playedW, trackHeightPx), radius)
            }
            if (isDragging) {
                drawCircle(Color.White, radius = (trackHeightPx * 1.15f).coerceAtLeast(6f), center = Offset(playedW, cy))
            }
        }
    }
}

@Composable
private fun MinimalAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(17.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(label, color = Color.White, fontSize = 11.5.sp)
    }
}

@Composable
private fun MinimalButton(label: String, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (accent) VlcAccent else Color(0x28FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (accent) Color.Black else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MinimalToggleChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) VlcAccent.copy(alpha = 0.22f) else Color(0x16FFFFFF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) VlcAccent else Color.White,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
