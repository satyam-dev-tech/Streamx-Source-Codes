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
import androidx.media3.ui.PlayerView
import com.example.StreamXApp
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
import com.example.ui.theme.StreamXSurface
import com.example.ui.theme.StreamXTextPrimary
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer as VlcMediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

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
 * Clean, state-driven dual-engine playback controller (Zero circular `lateinit var` references!).
 *
 * Key guarantees:
 * 1. **Strict Quality Lock:** Honors Settings `preferredQuality` on initial load AND permanently
 *    locks `lockedQualityCapRank` when the user manually chooses 1080p/720p/480p — auto-fallback
 *    and the stall watchdog NEVER jump back up to 4K behind the user's back!
 * 2. **Smart Recovery Chain:** HTTP 400/403 minimal-header retry -> extensionless HLS retry ->
 *    transient I/O retry -> LibVLC 3.6.5 (`TextureView` mode) -> backup stream at ≤ locked quality
 *    -> fresh link refresh -> crystal-clear diagnostic error overlay with External Player option.
 */
private class StreamXPlayerController(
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
    val retriedUrls = mutableSetOf<String>()
    val forcedHlsUrls = mutableSetOf<String>()
    val minimalHeaderUrls = mutableSetOf<String>()
    val vlcRetriedUrls = mutableSetOf<String>()
    val vlcFailedUrls = mutableSetOf<String>()

    var activeEngine by mutableStateOf(StreamEngine.EXO)
    var selectedSource by mutableStateOf<StreamSource?>(null)
    var isUserManualSelection by mutableStateOf(false)
    var lockedQualityCapRank by mutableStateOf<Int?>(null)
    var lockedQualityLabel by mutableStateOf<String?>(null)

    var isResolving by mutableStateOf(initialSources.isEmpty())
    var hasStartedPlayback by mutableStateOf(false)
    var hasRefreshedStaleSources by mutableStateOf(false)
    var playbackError by mutableStateOf<String?>(null)
    var isBuffering by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)
    var exoSeekable by mutableStateOf(true)

    var currentPositionMs by mutableLongStateOf(0L)
    var bufferedPositionMs by mutableLongStateOf(0L)
    var totalDurationMs by mutableLongStateOf(0L)
    var isDraggingSlider by mutableStateOf(false)
    var sliderDragMs by mutableLongStateOf(0L)
    var pendingSeekTargetMs by mutableLongStateOf(-1L)
    var pendingSeekUntilMs by mutableLongStateOf(0L)

    var currentSpeed by mutableFloatStateOf(1.0f)
    var currentResizeMode by mutableStateOf(PlayerResizeMode.FIT)

    var audioTracks by mutableStateOf<List<ExoTrackOption>>(emptyList())
    var subtitleTracks by mutableStateOf<List<ExoTrackOption>>(emptyList())
    var vlcAudioTracks by mutableStateOf<List<VlcTrackOption>>(emptyList())
    var vlcSubtitleTracks by mutableStateOf<List<VlcTrackOption>>(emptyList())

    var gestureText by mutableStateOf<String?>(null)
    var gestureIcon by mutableStateOf<ImageVector?>(null)
    var gestureKey by mutableLongStateOf(0L)
    var meterValue by mutableFloatStateOf(-1f) // 0..1 when showing vertical brightness/volume meter

    // LibVLC lazy state
    var vlcInstance: LibVLC? = null
    var vlcPlayer: VlcMediaPlayer? = null
    var vlcLayout: VLCVideoLayout? = null
    var vlcPendingStartSeekMs: Long = -1L
    var vlcPendingStartPlay: Boolean = false
    var vlcLastSeekTimestamp: Long = 0L

    private var lastSeekBounceTargetMs: Long = -1L
    private var lastSeekBounceAtMs: Long = 0L
    private var startedAtMs: Long = 0L

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context, StreamXRenderersFactory(context))
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 60_000, 800, 2_000)
                .setTargetBufferBytes(64 * 1024 * 1024)
                .setBackBuffer(15_000, true)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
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

    fun showHud(text: String, icon: ImageVector? = null, meter: Float = -1f) {
        gestureText = text
        gestureIcon = icon
        meterValue = meter
        gestureKey = System.currentTimeMillis()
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

    fun currentDurationMs(): Long {
        return if (activeEngine == StreamEngine.VLC) {
            maxOf(totalDurationMs, runCatching { vlcPlayer?.length ?: 0L }.getOrDefault(0L)).coerceAtLeast(0L)
        } else {
            maxOf(totalDurationMs, exoPlayer.duration.coerceAtLeast(0L))
        }
    }

    fun applySpeed(speed: Float) {
        currentSpeed = speed
        exoPlayer.setPlaybackSpeed(speed)
        runCatching { vlcPlayer?.rate = speed }
    }

    fun applyTempSpeed(speed: Float) {
        exoPlayer.setPlaybackSpeed(speed)
        runCatching { vlcPlayer?.rate = speed }
    }

    fun togglePlayPause() {
        if (activeEngine == StreamEngine.VLC) {
            val mp = vlcPlayer ?: return
            if (mp.isPlaying) mp.pause() else mp.play()
        } else {
            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
        }
    }

    fun applyVlcScale(mode: PlayerResizeMode = currentResizeMode) {
        val mp = vlcPlayer ?: return
        runCatching {
            mp.videoScale = when (mode) {
                PlayerResizeMode.FIT -> VlcMediaPlayer.ScaleType.SURFACE_BEST_FIT
                PlayerResizeMode.FILL -> VlcMediaPlayer.ScaleType.SURFACE_FILL
                PlayerResizeMode.ZOOM -> VlcMediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                PlayerResizeMode.FIXED_WIDTH -> VlcMediaPlayer.ScaleType.SURFACE_FIT_SCREEN
            }
        }
    }

    fun refreshVlcTracks() {
        val mp = vlcPlayer ?: return
        runCatching {
            val activeAudioId = mp.audioTrack
            vlcAudioTracks = mp.audioTracks?.filter { it.id != -1 }?.map { t ->
                VlcTrackOption(t.id, t.name.ifBlank { "Track ${t.id}" }, t.id == activeAudioId)
            } ?: emptyList()

            val activeSpuId = mp.spuTrack
            vlcSubtitleTracks = mp.spuTracks?.filter { it.id != -1 }?.map { t ->
                VlcTrackOption(t.id, t.name.ifBlank { "Subtitle ${t.id}" }, t.id == activeSpuId)
            } ?: emptyList()
        }
    }

    fun ensureVlcPlayer(): Result<Pair<LibVLC, VlcMediaPlayer>> {
        val lib = vlcInstance
        val mp = vlcPlayer
        if (lib != null && mp != null) return Result.success(lib to mp)

        val appCtx = context.applicationContext
        val safeOpts = arrayListOf(
            "--drop-late-frames",
            "--skip-frames",
            "--network-caching=2000",
            "--file-caching=2000",
            "--live-caching=2000"
        )
        var lastErr: Throwable? = null
        for (factory in listOf<() -> LibVLC>(
            { LibVLC(appCtx, safeOpts) },
            { LibVLC(appCtx) },
            { LibVLC(context) }
        )) {
            try {
                val createdLib = factory()
                val createdMp = VlcMediaPlayer(createdLib).apply {
                    volume = 100
                    rate = currentSpeed
                }
                vlcInstance = createdLib
                vlcPlayer = createdMp
                applyVlcScale(currentResizeMode)
                return Result.success(createdLib to createdMp)
            } catch (t: Throwable) {
                lastErr = t
                StreamXPlayerLogger.logError("LibVLC init attempt failed", t)
            }
        }
        return Result.failure(lastErr ?: IllegalStateException("LibVLC init failed"))
    }

    /**
     * User explicitly tapped a stream/quality (e.g. 1080p) inside the Sources sheet.
     * Permanently locks fallback to <= this stream's quality rank so it NEVER jumps back to 4K!
     */
    fun selectSourceByUser(source: StreamSource) {
        val keepPos = maxOf(safeCurrentPositionMs(), currentPositionMs)
        val newRank = SourceSelector.qualityRank(source.quality)
        isUserManualSelection = true
        lockedQualityCapRank = newRank
        lockedQualityLabel = source.quality
        // Reset per-URL failure flags for the user's chosen source so it gets a clean fresh start.
        attemptedUrls.clear()
        retriedUrls.remove(source.url)
        forcedHlsUrls.remove(source.url)
        minimalHeaderUrls.remove(source.url)
        vlcRetriedUrls.remove(source.url)
        vlcFailedUrls.remove(source.url)
        // Always start a newly chosen quality on the fast ExoPlayer engine (unless already on VLC manually).
        loadSource(source, keepPos, forceEngine = activeEngine)
        showHud("Locked ${source.quality}", Icons.Default.HighQuality)
    }

    fun unlockQualityAuto() {
        isUserManualSelection = false
        lockedQualityCapRank = null
        lockedQualityLabel = null
        showHud("Auto quality unlocked", Icons.Default.HighQuality)
    }

    /**
     * Called when a background-resolved source arrives while playing.
     * If the user hasn't manually picked a stream yet and we just auto-started an off-target quality
     * (e.g. 4K arrived before preferred 1080p within the first 2.5s), smoothly switch to preferred quality.
     */
    fun onDiscoveredSource(source: StreamSource, preferredQuality: String, initialPositionMs: Long) {
        if (liveSources.none { it.url == source.url }) {
            liveSources.add(source)
        }
        if (!hasStartedPlayback) {
            loadSourceExo(source, initialPositionMs)
            return
        }
        if (!isUserManualSelection &&
            System.currentTimeMillis() - startedAtMs < 2_500L &&
            currentPositionMs < 3_000L
        ) {
            val cur = selectedSource ?: return
            val prefRank = SourceSelector.qualityRank(preferredQuality)
            val curRank = SourceSelector.qualityRank(cur.quality)
            val newRank = SourceSelector.qualityRank(source.quality)
            if (curRank != prefRank && newRank == prefRank) {
                StreamXPlayerLogger.logFallback(cur.id, source.id, "preferred quality $preferredQuality arrived")
                lockedQualityCapRank = prefRank
                lockedQualityLabel = preferredQuality
                loadSourceExo(source, maxOf(safeCurrentPositionMs(), initialPositionMs))
            }
        }
    }

    fun loadSource(source: StreamSource, seekPosMs: Long, forceEngine: StreamEngine = activeEngine) {
        if (forceEngine == StreamEngine.VLC) {
            loadSourceVlc(source, seekPosMs)
        } else {
            loadSourceExo(source, seekPosMs)
        }
    }

    fun loadSourceExo(
        source: StreamSource,
        seekPosMs: Long,
        forceHls: Boolean = forcedHlsUrls.contains(source.url),
        minimalHeaders: Boolean = minimalHeaderUrls.contains(source.url)
    ) {
        StreamXPlayerLogger.logInit("ExoPlayer", source)
        playbackError = null
        isBuffering = true
        selectedSource = source
        if (!hasStartedPlayback) startedAtMs = System.currentTimeMillis()
        hasStartedPlayback = true
        activeEngine = StreamEngine.EXO
        exoSeekable = true
        lastSeekBounceTargetMs = -1L
        runCatching { vlcPlayer?.stop() }

        try {
            val dataSourceFactory = buildDataSourceFactory(source, minimalHeaders)
            val mediaItem = buildMedia3Item(source, forceHls)
            val errorPolicy = DefaultLoadErrorHandlingPolicy(4)
            val extractors = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES)

            val mediaSource = when {
                forceHls || StreamUrlUtils.isLikelyHlsUrl(source.url, source.format) -> {
                    HlsMediaSource.Factory(dataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
                StreamUrlUtils.isLikelyDashUrl(source.url, source.format) -> {
                    DashMediaSource.Factory(dataSourceFactory)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
                else -> {
                    DefaultMediaSourceFactory(dataSourceFactory, extractors)
                        .setLoadErrorHandlingPolicy(errorPolicy)
                        .createMediaSource(mediaItem)
                }
            }

            val safeStart = seekPosMs.coerceAtLeast(0L)
            if (safeStart > 0L) {
                pendingSeekTargetMs = safeStart
                pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                currentPositionMs = safeStart
                sliderDragMs = safeStart
            } else {
                pendingSeekTargetMs = -1L
            }
            exoPlayer.setMediaSource(mediaSource, safeStart)
            exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
            exoPlayer.setPlaybackSpeed(currentSpeed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } catch (t: Throwable) {
            StreamXPlayerLogger.logError("ExoPlayer prepare failed", t)
            playbackError = "${t.javaClass.simpleName}: ${t.localizedMessage ?: "Failed to load stream."}"
            isBuffering = false
        }
    }

    fun loadSourceVlc(source: StreamSource, seekPosMs: Long) {
        val initResult = ensureVlcPlayer()
        val pair = initResult.getOrNull()
        if (pair == null) {
            val err = initResult.exceptionOrNull()
            playbackError = "VLC unavailable: ${err?.javaClass?.simpleName}: ${err?.message ?: "unknown"}"
            isBuffering = false
            return
        }
        val (lib, mp) = pair
        StreamXPlayerLogger.logInit("LibVLC", source)
        playbackError = null
        isBuffering = true
        selectedSource = source
        if (!hasStartedPlayback) startedAtMs = System.currentTimeMillis()
        hasStartedPlayback = true
        activeEngine = StreamEngine.VLC
        vlcAudioTracks = emptyList()
        vlcSubtitleTracks = emptyList()
        runCatching { exoPlayer.pause(); exoPlayer.stop() }

        val safeStart = seekPosMs.coerceAtLeast(0L)
        vlcPendingStartSeekMs = if (safeStart > 0L) safeStart else -1L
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
            media.setHWDecoderEnabled(true, false)
            if (!isLocal) {
                val pathOnly = normalized.lowercase().substringBefore('?').substringBefore('#')
                if (pathOnly.endsWith(".m3u8")) media.addOption(":demux=hls")
                else if (pathOnly.endsWith(".mpd")) media.addOption(":demux=dash")
                media.addOption(":network-caching=2000")

                val (ua, sanitized) = StreamUrlUtils.buildSanitizedHeaders(source.headers)
                media.addOption(":http-user-agent=$ua")
                sanitized.entries.firstOrNull { it.key.equals("referer", true) }?.value?.let { ref ->
                    media.addOption(":http-referrer=$ref")
                }
            }

            mp.media = media
            media.release()
            mp.rate = currentSpeed
            applyVlcScale(currentResizeMode)
            if (vlcLayout != null) {
                vlcPendingStartPlay = false
                mp.play()
            } else {
                vlcPendingStartPlay = true
            }
        } catch (t: Throwable) {
            StreamXPlayerLogger.logError("VLC prepare failed", t)
            vlcFailedUrls.add(source.url)
            playbackError = "${t.javaClass.simpleName}: ${t.localizedMessage ?: "Failed to load stream in VLC."}"
            isBuffering = false
        }
    }

    fun switchToVlc(source: StreamSource, targetMs: Long, reason: String) {
        StreamXPlayerLogger.logFallback("${source.id}[EXO]", "${source.id}[VLC]", reason)
        showHud("Switching to VLC…", Icons.Default.Refresh)
        loadSourceVlc(source, targetMs)
    }

    fun switchToExo(source: StreamSource, targetMs: Long) {
        StreamXPlayerLogger.logFallback("${source.id}[VLC]", "${source.id}[EXO]", "manual switch")
        showHud("Switched to ExoPlayer", Icons.Default.Refresh)
        loadSourceExo(source, targetMs)
    }

    fun commitSeek(targetMs: Long, feedback: Pair<String, ImageVector>? = null) {
        if (activeEngine == StreamEngine.VLC) {
            val mp = vlcPlayer ?: return
            val dur = currentDurationMs()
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
            }
            if (feedback != null) showHud(feedback.first, feedback.second)
            return
        }

        val dur = exoPlayer.duration.coerceAtLeast(totalDurationMs)
        val clamped = if (dur > 0L) targetMs.coerceIn(0L, dur) else targetMs.coerceAtLeast(0L)
        val cur = selectedSource
        if (exoPlayer.playbackState == Player.STATE_READY && !exoPlayer.isCurrentMediaItemSeekable) {
            exoSeekable = false
            if (cur != null && !vlcFailedUrls.contains(cur.url)) {
                switchToVlc(cur, clamped, "Unindexed stream in ExoPlayer")
                return
            }
            exoPlayer.seekTo(clamped)
            showHud("Host does not support skipping", Icons.Default.Refresh)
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
        if (feedback != null) showHud(feedback.first, feedback.second)
    }

    fun handleExoError(error: PlaybackException) {
        val current = selectedSource
        val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs).coerceAtLeast(0L)
        val diag = current?.let { StreamXNetwork.getStreamDiag(it.url) }
        StreamXPlayerLogger.logError("ExoPlayer error: ${error.errorCodeName}", error)

        // 1. Retry once with minimal headers on HTTP 400/403.
        if (current != null &&
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
            (diag?.statusCode == 400 || diag?.statusCode == 403 || current.headers.isNotEmpty()) &&
            minimalHeaderUrls.add(current.url)
        ) {
            loadSourceExo(current, resumeAt, minimalHeaders = true)
            return
        }

        // 2. Retry extensionless HLS playlists detected as unsupported progressive containers.
        if (current != null &&
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
            !StreamUrlUtils.isLikelyHlsUrl(current.url, current.format) &&
            forcedHlsUrls.add(current.url)
        ) {
            showHud("Trying HLS mode…", Icons.Default.Refresh)
            loadSourceExo(current, resumeAt, forceHls = true)
            return
        }

        // 3. One-time retry for transient network glitches.
        val isTransient = error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT
        if (current != null && isTransient && retriedUrls.add(current.url)) {
            loadSourceExo(current, resumeAt)
            return
        }

        // 4. Hand container/decoder/audio errors to LibVLC (TextureView) at the exact timestamp.
        val isFormatOrDecoder = error.errorCodeName.startsWith("ERROR_CODE_PARSING") ||
            error.errorCodeName.startsWith("ERROR_CODE_DECODER") ||
            error.errorCodeName.startsWith("ERROR_CODE_AUDIO_TRACK")
        if (current != null && isFormatOrDecoder && !vlcFailedUrls.contains(current.url)) {
            switchToVlc(current, resumeAt, error.errorCodeName)
            return
        }

        // 5. Try next backup source strictly respecting lockedQualityCapRank (NEVER jumps back to 4K!).
        if (current != null) attemptedUrls.add(current.url)
        val next = SourceSelector.pickFallbackSource(liveSources, attemptedUrls, lockedQualityCapRank)
        if (next != null) {
            StreamXPlayerLogger.logFallback(current?.id ?: "none", next.id, error.errorCodeName)
            showHud("Switching to ${next.quality}…", Icons.Default.Refresh)
            loadSourceExo(next, resumeAt)
            return
        }

        // 6. If no capped backup left and user hadn't locked quality, refresh stale signed links once.
        if (!hasRefreshedStaleSources && onForceRefreshSourcesStreaming != null && !isUserManualSelection) {
            showHud("Refreshing links…", Icons.Default.Refresh)
            refreshFreshSources()
            return
        }

        val lockNote = lockedQualityLabel?.let { " (locked ≤ $it)" }.orEmpty()
        val detail = buildString {
            append(error.errorCodeName)
            if (diag != null) append(" · HTTP ${diag.statusCode}")
        }
        playbackError = "Playback failed ($detail)$lockNote. Try VLC, another source, or External Player."
        isBuffering = false
    }

    fun handleVlcError() {
        isPlaying = false
        isBuffering = false
        val cur = selectedSource
        val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs)
        if (cur != null && vlcRetriedUrls.add(cur.url)) {
            loadSourceVlc(cur, resumeAt)
            return
        }
        if (cur != null) {
            vlcFailedUrls.add(cur.url)
            attemptedUrls.add(cur.url)
        }
        val next = SourceSelector.pickFallbackSource(liveSources, attemptedUrls, lockedQualityCapRank)
        if (next != null) {
            showHud("Switching to ${next.quality}…", Icons.Default.Refresh)
            loadSourceExo(next, resumeAt)
        } else {
            val lockNote = lockedQualityLabel?.let { " (locked ≤ $it)" }.orEmpty()
            playbackError = "Unable to play this stream$lockNote. Try ExoPlayer, another source, or External Player."
        }
    }

    fun handleStallTimeout() {
        val cur = selectedSource ?: return
        val resumeAt = maxOf(safeCurrentPositionMs(), currentPositionMs)
        if (activeEngine == StreamEngine.EXO && !vlcFailedUrls.contains(cur.url)) {
            switchToVlc(cur, resumeAt, "Buffering timeout (18s)")
            return
        }
        attemptedUrls.add(cur.url)
        val next = SourceSelector.pickFallbackSource(liveSources, attemptedUrls, lockedQualityCapRank)
        if (next != null) {
            showHud("Stalled, trying ${next.quality}…", Icons.Default.Refresh)
            loadSourceExo(next, resumeAt)
        } else if (!hasRefreshedStaleSources && onForceRefreshSourcesStreaming != null && !isUserManualSelection) {
            refreshFreshSources()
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
                        val rank = SourceSelector.qualityRank(newSrc.quality)
                        val cap = lockedQualityCapRank
                        if (cap == null || rank <= cap) {
                            started = true
                            loadSource(newSrc, safeCurrentPositionMs(), StreamEngine.EXO)
                        }
                    }
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Fresh source refresh failed", e)
            } finally {
                isResolving = false
                if (!started && playbackError == null && !hasStartedPlayback) {
                    playbackError = "Unable to play this video. Try another source or check connection."
                }
            }
        }
    }

    fun retryCurrent() {
        attemptedUrls.clear()
        retriedUrls.clear()
        forcedHlsUrls.clear()
        minimalHeaderUrls.clear()
        vlcRetriedUrls.clear()
        vlcFailedUrls.clear()
        val src = selectedSource ?: liveSources.firstOrNull()
        if (src != null) {
            loadSource(src, maxOf(safeCurrentPositionMs(), currentPositionMs), activeEngine)
        } else if (onForceRefreshSourcesStreaming != null) {
            refreshFreshSources()
        }
    }

    fun createExoListener(): Player.Listener = object : Player.Listener {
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
                if (idx in 0 until allEpisodes.lastIndex) onNextEpisode(allEpisodes[idx + 1])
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
                val cur = selectedSource
                if (target >= 15_000L && elapsed in 0..4_500L && np < 3_000L &&
                    cur != null && !vlcFailedUrls.contains(cur.url)
                ) {
                    lastSeekBounceTargetMs = -1L
                    switchToVlc(cur, target, "Seek bounced to 0:00 in ExoPlayer")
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
                    val fmt: Format = group.getTrackFormat(i)
                    val selected = group.isTrackSelected(i)
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            val lang = fmt.language?.uppercase() ?: "UND"
                            val ch = if (fmt.channelCount > 0) "${fmt.channelCount}ch" else ""
                            val label = listOfNotNull(
                                fmt.label?.takeIf { it.isNotBlank() } ?: lang,
                                ch.takeIf { it.isNotBlank() },
                                fmt.sampleMimeType?.substringAfter('/')?.uppercase()
                            ).joinToString(" · ")
                            aList.add(ExoTrackOption(group.mediaTrackGroup, i, label, selected))
                        }
                        C.TRACK_TYPE_TEXT -> {
                            val lang = fmt.language?.uppercase() ?: "SUB"
                            val label = fmt.label?.takeIf { it.isNotBlank() } ?: lang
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
            if (activeEngine == StreamEngine.EXO) handleExoError(error)
        }
    }

    fun releaseAll() {
        val pos = safeCurrentPositionMs()
        val dur = maxOf(totalDurationMs, exoPlayer.duration.coerceAtLeast(0L))
        if (dur > 0L) onPositionUpdate(pos, dur)
        runCatching { exoPlayer.release() }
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

    private fun buildMedia3Item(source: StreamSource, forceHls: Boolean): Media3Item {
        val normalized = StreamUrlUtils.normalizeUrl(source.url)
        val uri = if (normalized.startsWith("/")) Uri.fromFile(File(normalized)) else Uri.parse(normalized)
        val mime = when {
            forceHls || StreamUrlUtils.isLikelyHlsUrl(normalized, source.format) -> MimeTypes.APPLICATION_M3U8
            StreamUrlUtils.isLikelyDashUrl(normalized, source.format) -> MimeTypes.APPLICATION_MPD
            else -> null
        }
        return Media3Item.Builder()
            .setMediaId(source.id)
            .setUri(uri)
            .apply { if (mime != null) setMimeType(mime) }
            .build()
    }

    private fun buildDataSourceFactory(source: StreamSource, minimalHeaders: Boolean): DataSource.Factory {
        if (StreamUrlUtils.isLocalFile(source.url)) {
            return DefaultDataSource.Factory(context)
        }
        val (ua, sanitized) = StreamUrlUtils.buildSanitizedHeaders(source.headers, minimalHeaders)
        val okFactory = OkHttpDataSource.Factory(StreamXNetwork.streamClient)
            .setUserAgent(ua)
            .setDefaultRequestProperties(sanitized)
        return DefaultDataSource.Factory(context, okFactory)
    }
}

/**
 * Brand-new StreamX Cinema Video Player:
 * - Strict quality locking (choosing 1080p NEVER bounces back to 4K!)
 * - Clean dual-engine architecture: Media3 ExoPlayer + NextLib FFmpeg & LibVLC 3.6.5 (TextureView)
 * - Smart recovery chain + External Player intent + 18s stall watchdog
 * - Apple TV+ / Netflix gestures (tap, double-tap ±10s, hold 2× speed, vertical meter drag)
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
        StreamXPlayerController(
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

    // Landscape + immersive bars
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

    // ExoPlayer listener + full resource release on dispose
    DisposableEffect(controller) {
        val listener = controller.createExoListener()
        controller.exoPlayer.addListener(listener)
        onDispose {
            controller.exoPlayer.removeListener(listener)
            controller.releaseAll()
        }
    }

    // VLC TextureView attach & event listener
    DisposableEffect(controller.vlcPlayer, controller.vlcLayout) {
        val mp = controller.vlcPlayer ?: return@DisposableEffect onDispose {}
        val layout = controller.vlcLayout
        if (layout != null) {
            runCatching { mp.attachViews(layout, null, true, true) }
            controller.applyVlcScale()
        }
        val listener = VlcMediaPlayer.EventListener { event ->
            if (controller.activeEngine != StreamEngine.VLC) return@EventListener
            when (event.type) {
                VlcMediaPlayer.Event.Playing -> {
                    controller.isPlaying = true
                    controller.isBuffering = false
                    controller.playbackError = null
                    val len = runCatching { mp.length }.getOrDefault(0L)
                    if (len > 0L) controller.totalDurationMs = len
                    val startSeek = controller.vlcPendingStartSeekMs
                    if (startSeek > 0L) {
                        controller.vlcPendingStartSeekMs = -1L
                        val target = if (len > 0L) startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L)) else startSeek
                        controller.vlcLastSeekTimestamp = System.currentTimeMillis()
                        controller.pendingSeekTargetMs = target
                        controller.pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                        runCatching {
                            mp.time = target
                            if (len > 0L && target >= 10_000L && mp.time < 3_000L) {
                                mp.position = (target.toFloat() / len.toFloat()).coerceIn(0f, 0.995f)
                            }
                        }
                    }
                    controller.refreshVlcTracks()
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
                    val startSeek = controller.vlcPendingStartSeekMs
                    if (startSeek > 0L && len > 0L && mp.isPlaying) {
                        controller.vlcPendingStartSeekMs = -1L
                        val target = startSeek.coerceIn(0L, (len - 1_000L).coerceAtLeast(0L))
                        controller.vlcLastSeekTimestamp = System.currentTimeMillis()
                        controller.pendingSeekTargetMs = target
                        controller.pendingSeekUntilMs = System.currentTimeMillis() + 2_500L
                        runCatching { mp.time = target }
                    }
                }
                VlcMediaPlayer.Event.TimeChanged -> {
                    val now = System.currentTimeMillis()
                    if (!controller.isDraggingSlider &&
                        now >= controller.pendingSeekUntilMs &&
                        now - controller.vlcLastSeekTimestamp > 700L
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
                    if (!controller.isDraggingSlider && (System.currentTimeMillis() - controller.vlcLastSeekTimestamp > 3_000L)) {
                        val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                        if (idx in 0 until allEpisodes.lastIndex) onNextEpisode(allEpisodes[idx + 1])
                    }
                }
                VlcMediaPlayer.Event.EncounteredError -> controller.handleVlcError()
            }
        }
        mp.setEventListener(listener)
        if (layout != null && controller.vlcPendingStartPlay) {
            controller.vlcPendingStartPlay = false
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
                    if (controller.activeEngine == StreamEngine.VLC) {
                        wasPlaying = runCatching { controller.vlcPlayer?.isPlaying == true }.getOrDefault(false)
                        if (wasPlaying) runCatching { controller.vlcPlayer?.pause() }
                    } else {
                        wasPlaying = controller.exoPlayer.isPlaying
                        controller.exoPlayer.pause()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPlaying) {
                        if (controller.activeEngine == StreamEngine.VLC) {
                            runCatching { controller.vlcPlayer?.play() }
                        } else {
                            controller.exoPlayer.play()
                        }
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Auto-start playback respecting Settings preferredQuality (default 1080p!)
    LaunchedEffect(episode.id) {
        if (sources.isNotEmpty()) {
            val initial = SourceSelector.pickInitialSource(controller.liveSources, preferredQuality)
            if (initial != null) {
                controller.loadSourceExo(initial, initialPositionMs)
            }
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
                    if (best != null) controller.loadSourceExo(best, initialPositionMs)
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
                if (best != null) controller.loadSourceExo(best, initialPositionMs)
                else controller.playbackError = "No playable sources found for this episode."
            }.onFailure { err ->
                controller.playbackError = err.localizedMessage ?: "Failed to resolve sources."
            }
        }
    }

    // Position ticker (500 ms, never overwrites in-flight seeks)
    LaunchedEffect(controller) {
        while (true) {
            if (!controller.isDraggingSlider) {
                val now = System.currentTimeMillis()
                val seekPending = controller.pendingSeekTargetMs >= 0L && now < controller.pendingSeekUntilMs
                if (controller.activeEngine == StreamEngine.VLC) {
                    val mp = controller.vlcPlayer
                    val pos = if (seekPending) controller.pendingSeekTargetMs
                    else runCatching { mp?.time?.coerceAtLeast(0L) ?: controller.currentPositionMs }.getOrDefault(controller.currentPositionMs)
                    val dur = runCatching { mp?.length?.coerceAtLeast(0L) ?: 0L }.getOrDefault(0L)
                    controller.currentPositionMs = pos
                    controller.sliderDragMs = pos
                    if (dur > 0L) controller.totalDurationMs = dur
                    controller.bufferedPositionMs = 0L
                    if (dur > 0L && !seekPending) onPositionUpdate(pos, dur)
                    if (controller.vlcAudioTracks.isEmpty() && mp?.isPlaying == true) controller.refreshVlcTracks()
                } else {
                    val pos = if (seekPending) controller.pendingSeekTargetMs
                    else controller.exoPlayer.currentPosition.coerceAtLeast(0L)
                    val dur = controller.exoPlayer.duration.coerceAtLeast(0L)
                    val buf = controller.exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    controller.currentPositionMs = pos
                    controller.sliderDragMs = pos
                    controller.totalDurationMs = dur
                    controller.bufferedPositionMs = buf
                    if (controller.exoPlayer.playbackState == Player.STATE_READY) {
                        controller.exoSeekable = controller.exoPlayer.isCurrentMediaItemSeekable
                    }
                    if (dur > 0L && !seekPending) onPositionUpdate(pos, dur)
                }
            }
            kotlinx.coroutines.delay(500)
        }
    }

    // 18s stuck-buffer watchdog (respects lockedQualityCapRank!)
    LaunchedEffect(
        controller.isBuffering,
        controller.hasStartedPlayback,
        controller.playbackError,
        controller.selectedSource?.url,
        controller.activeEngine,
        controller.isDraggingSlider
    ) {
        if (controller.hasStartedPlayback && controller.isBuffering &&
            controller.playbackError == null && !controller.isDraggingSlider
        ) {
            kotlinx.coroutines.delay(18_000L)
            if (controller.isBuffering && controller.playbackError == null) {
                controller.handleStallTimeout()
            }
        }
    }

    // Auto-hide gesture HUD
    LaunchedEffect(controller.gestureKey) {
        if (controller.gestureText != null) {
            kotlinx.coroutines.delay(950)
            controller.gestureText = null
            controller.meterValue = -1f
        }
    }

    // Auto-hide controls after 3.8s
    LaunchedEffect(showControls, controlsHideKey, controller.isPlaying, controller.isDraggingSlider) {
        if (showControls && controller.isPlaying && !isLocked && !controller.isDraggingSlider &&
            !showSourcesSheet && !showAudioSheet && !showSubtitleSheet && !showSpeedSheet
        ) {
            kotlinx.coroutines.delay(3_800)
            showControls = false
        }
    }

    BackHandler {
        if (isLocked) showControls = true else onClosePlayer()
    }

    val currentEpIdx = allEpisodes.indexOfFirst { it.id == episode.id }
    val hasPrev = currentEpIdx > 0
    val hasNext = currentEpIdx in 0 until allEpisodes.lastIndex

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video surface (ExoPlayer SurfaceView with black shutter, LibVLC TextureView for zero Compose black screen)
        if (controller.activeEngine == StreamEngine.VLC) {
            AndroidView(
                factory = { ctx ->
                    VLCVideoLayout(ctx).apply {
                        keepScreenOn = true
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        controller.vlcLayout = this
                    }
                },
                update = { layout ->
                    if (controller.vlcLayout !== layout) controller.vlcLayout = layout
                    controller.applyVlcScale()
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = controller.exoPlayer
                        useController = false
                        keepScreenOn = true
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        resizeMode = controller.currentResizeMode.resizeMode
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== controller.exoPlayer) view.player = controller.exoPlayer
                    if (view.resizeMode != controller.currentResizeMode.resizeMode) {
                        view.resizeMode = controller.currentResizeMode.resizeMode
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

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
                                    val t = (controller.safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L)
                                    controller.commitSeek(t, "-10s" to Icons.Default.Replay10)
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

        // 2x Hold Speed badge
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

        // Initial loading state
        val showInitialLoading = !controller.hasStartedPlayback && controller.playbackError == null
        if (showInitialLoading) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(38.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Starting playback…", color = StreamXTextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Mid-playback buffering spinner
        if (controller.hasStartedPlayback && controller.isBuffering && controller.playbackError == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.size(42.dp).align(Alignment.Center)
            )
        }

        // Diagnostic Error Overlay
        if (controller.playbackError != null) {
            val activeErrSrc = controller.selectedSource ?: controller.liveSources.firstOrNull()
            val errDiag = activeErrSrc?.let { StreamXNetwork.getStreamDiag(it.url) }
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xDB000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(28.dp)
                ) {
                    Text(
                        text = controller.playbackError ?: "Playback error",
                        color = StreamXTextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (activeErrSrc != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = buildString {
                                append("${controller.activeEngine.label} · ${activeErrSrc.quality} · ${activeErrSrc.format}")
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
                                .iosPressable { controller.retryCurrent() }
                                .clip(RoundedCornerShape(21.dp))
                                .background(Color.White)
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Retry", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        }
                        if (activeErrSrc != null) {
                            val altLabel = if (controller.activeEngine == StreamEngine.EXO) "Try VLC" else "Try ExoPlayer"
                            Box(
                                modifier = Modifier
                                    .height(42.dp)
                                    .iosPressable {
                                        val keepPos = maxOf(controller.safeCurrentPositionMs(), controller.currentPositionMs)
                                        if (controller.activeEngine == StreamEngine.EXO) {
                                            controller.vlcFailedUrls.remove(activeErrSrc.url)
                                            controller.vlcRetriedUrls.remove(activeErrSrc.url)
                                            controller.switchToVlc(activeErrSrc, keepPos, "manual error retry")
                                        } else {
                                            controller.switchToExo(activeErrSrc, keepPos)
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

        // Glass Gesture HUD (with slim live bar meter for Brightness / Volume)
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
                        Icon(it, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = controller.gestureText.orEmpty(),
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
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
                                .background(Color.White)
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
                            listOf(
                                Color(0xBC000000),
                                Color.Transparent,
                                Color.Transparent,
                                Color(0xDC000000)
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
                                    if (controller.isResolving && controller.liveSources.isNotEmpty()) {
                                        append(" · Finding more (${controller.liveSources.size})")
                                    }
                                },
                                color = StreamXTextSecondary,
                                fontSize = 12.sp,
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
                                        if (controller.isUserManualSelection) append(" · Locked")
                                        if (controller.activeEngine == StreamEngine.VLC) append(" · VLC")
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
                                .size(66.dp)
                                .iosPressable(pressedScale = 0.90f) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    controller.togglePlayPause()
                                    controlsHideKey = System.currentTimeMillis()
                                }
                                .clip(CircleShape)
                                .background(Color(0xE8FFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (controller.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (controller.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(36.dp)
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

                    // Bottom Scrubber & Quick Pills
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 12.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        val duration = controller.totalDurationMs.coerceAtLeast(1L)
                        val progressFrac = (controller.currentPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        val bufferedFrac = (controller.bufferedPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

                        MinimalIosSeekbar(
                            progress = progressFrac,
                            buffered = bufferedFrac,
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
                                color = Color.White.copy(alpha = 0.88f),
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
                            PlayerActionPill(Icons.Default.HighQuality, "Sources (${controller.liveSources.size})") {
                                showSourcesSheet = true
                            }
                            PlayerActionPill(Icons.Default.GraphicEq, "Audio") { showAudioSheet = true }
                            PlayerActionPill(Icons.Default.ClosedCaption, "Subtitles") { showSubtitleSheet = true }
                            PlayerActionPill(Icons.Default.Speed, "${controller.currentSpeed}x") { showSpeedSheet = true }
                            val activeForDownload = controller.selectedSource
                            if (onDownloadSource != null && activeForDownload != null && !StreamUrlUtils.isLocalFile(activeForDownload.url)) {
                                PlayerActionPill(Icons.Default.Download, "Download") {
                                    onDownloadSource(activeForDownload)
                                    controller.showHud("Downloading ${activeForDownload.quality}…", Icons.Default.Download)
                                }
                            }
                            PlayerActionPill(Icons.Default.AspectRatio, controller.currentResizeMode.label) {
                                val nextIdx = (controller.currentResizeMode.ordinal + 1) % PlayerResizeMode.entries.size
                                controller.currentResizeMode = PlayerResizeMode.entries[nextIdx]
                                controller.applyVlcScale()
                                controller.showHud(controller.currentResizeMode.label, Icons.Default.AspectRatio)
                            }
                        }
                    }
                }
            }
        }
    }

    // Sources & Quality Selector Sheet (STRICT Quality Lock!)
    if (showSourcesSheet) {
        ModalBottomSheet(onDismissRequest = { showSourcesSheet = false }, containerColor = StreamXSurface) {
            val sorted = SourceSelector.sortForDisplay(controller.liveSources)
            val activeSrc = controller.selectedSource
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
                    if (controller.isUserManualSelection && controller.lockedQualityLabel != null) {
                        Text(
                            text = "Locked ≤ ${controller.lockedQualityLabel} · Unlock",
                            color = IosBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { controller.unlockQualityAuto() }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    } else if (controller.isResolving) {
                        Text("Loading more…", color = IosBlue, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                // Engine Switcher
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val isExo = controller.activeEngine == StreamEngine.EXO
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isExo) IosBlue.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                            .border(1.dp, if (isExo) IosBlue else Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (!isExo && activeSrc != null) {
                                    controller.switchToExo(activeSrc, maxOf(controller.safeCurrentPositionMs(), controller.currentPositionMs))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("ExoPlayer · Fast", color = if (isExo) IosBlue else StreamXTextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (!isExo) IosOrange.copy(alpha = 0.22f) else Color(0x1AFFFFFF))
                            .border(1.dp, if (!isExo) IosOrange else Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                            .clickable {
                                showSourcesSheet = false
                                if (isExo && activeSrc != null) {
                                    controller.switchToVlc(activeSrc, maxOf(controller.safeCurrentPositionMs(), controller.currentPositionMs), "manual switch")
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("VLC · Universal", color = if (!isExo) IosOrange else StreamXTextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
                        Text("Open in External Player (VLC / MX / Just Player)", color = StreamXTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                if (activeSrc != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = buildString {
                            append(controller.activeEngine.label)
                            append(" · seek:")
                            append(if (controller.activeEngine == StreamEngine.VLC) "vlc" else if (controller.exoSeekable) "yes" else "no")
                            if (diag != null) append(" · ${diag.summary()}")
                        },
                        color = StreamXTextSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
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
                                    // Tapping active source also locks its quality so fallback stays <= this quality.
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
                        if (active) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(20.dp))
                    }
                    if (idx < sorted.lastIndex) IosInsetDivider(startIndent = 8.dp)
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Audio Track Sheet
    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }, containerColor = StreamXSurface) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Audio Track", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                if (controller.activeEngine == StreamEngine.VLC) {
                    if (controller.vlcAudioTracks.isEmpty()) {
                        Text("Default stream audio active", color = StreamXTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                    } else {
                        controller.vlcAudioTracks.forEachIndexed { idx, opt ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    runCatching { controller.vlcPlayer?.audioTrack = opt.id }
                                    controller.refreshVlcTracks()
                                    showAudioSheet = false
                                }.padding(vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp, fontWeight = if (opt.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                                if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                            }
                            if (idx < controller.vlcAudioTracks.lastIndex) IosInsetDivider(startIndent = 0.dp)
                        }
                    }
                } else {
                    if (controller.audioTracks.isEmpty()) {
                        Text("Default stream audio active", color = StreamXTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                    } else {
                        controller.audioTracks.forEachIndexed { idx, opt ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    controller.exoPlayer.trackSelectionParameters = controller.exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                        .build()
                                    showAudioSheet = false
                                }.padding(vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp, fontWeight = if (opt.isSelected) FontWeight.SemiBold else FontWeight.Normal)
                                if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                            }
                            if (idx < controller.audioTracks.lastIndex) IosInsetDivider(startIndent = 0.dp)
                        }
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
                if (controller.activeEngine == StreamEngine.VLC) {
                    val noneSelected = controller.vlcSubtitleTracks.none { it.isSelected }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            runCatching { controller.vlcPlayer?.spuTrack = -1 }
                            controller.refreshVlcTracks()
                            showSubtitleSheet = false
                        }.padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Off", color = if (noneSelected) IosBlue else Color.White, fontSize = 15.sp)
                        if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                    }
                    controller.vlcSubtitleTracks.forEach { opt ->
                        IosInsetDivider(startIndent = 0.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                runCatching { controller.vlcPlayer?.spuTrack = opt.id }
                                controller.refreshVlcTracks()
                                showSubtitleSheet = false
                            }.padding(vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 15.sp)
                            if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                        }
                    }
                } else {
                    val noneSelected = controller.subtitleTracks.none { it.isSelected }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            controller.exoPlayer.trackSelectionParameters = controller.exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .build()
                            showSubtitleSheet = false
                        }.padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Off", color = if (noneSelected) IosBlue else Color.White, fontSize = 15.sp)
                        if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue)
                    }
                    controller.subtitleTracks.forEach { opt ->
                        IosInsetDivider(startIndent = 0.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                controller.exoPlayer.trackSelectionParameters = controller.exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                    .build()
                                showSubtitleSheet = false
                            }.padding(vertical = 13.dp),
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
private fun PlayerActionPill(icon: ImageVector, label: String, onClick: () -> Unit) {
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
                    .border(0.5.dp, Color(0x44FFFFFF), RoundedCornerShape(10.dp))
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

            val bufW = barWidthPx * buffered.coerceIn(0f, 1f)
            if (bufW > 0f) {
                drawRoundRect(Color(0x55FFFFFF), Offset(0f, top), Size(bufW, trackHeightPx), radius)
            }

            val playedW = (barWidthPx * displayedFraction).coerceIn(0f, barWidthPx)
            if (playedW > 0f) {
                drawRoundRect(Color.White, Offset(0f, top), Size(playedW, trackHeightPx), radius)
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
