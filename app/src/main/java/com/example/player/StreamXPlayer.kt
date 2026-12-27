@file:kotlin.OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.media3.common.util.UnstableApi::class
)

package com.example.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.util.Rational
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.example.StreamXApp
import com.example.model.Episode
import com.example.model.StreamSource
import com.example.model.SubtitleTrack
import com.example.network.StreamXNetwork
import com.example.ui.theme.IosBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import kotlin.math.abs

private val SheetBg = Color(0xFF141416)
private val ScrimBg = Color(0x88000000)

private data class ExoTrackOption(
    val group: Tracks.Group,
    val trackIndex: Int,
    val label: String,
    val isSelected: Boolean
)

private enum class TracksTab(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles")
}

private enum class SubSizeOption(val label: String, val fraction: Float) {
    SMALL("Small", 0.042f),
    NORMAL("Normal", 0.0533f),
    LARGE("Large", 0.068f),
    XL("XL", 0.084f)
}

private enum class SubStyleOption(val label: String) {
    OUTLINE("Outline"),
    BOXED("Boxed"),
    SHADOW("Shadow")
}

/**
 * Full CloudStream 3-style playback engine built on Media3 ExoPlayer 1.5.1 + NextLib FFmpeg.
 *
 * Features:
 * - Native SurfaceView via PlayerView (zero-copy hardware rendering, smooth 60/120 Hz).
 * - Guaranteed audio for AC-3 / E-AC-3 (DDP/Atmos) / DTS / TrueHD / 5.1 via StreamXRenderersFactory.
 * - Full HTTP header forwarding through isolated OkHttp streamClient.
 * - Adaptive Video Track override + Audio Track + Volume Boost (100/125/150/200%).
 * - Embedded + external .cs3 subtitles with live size & style customization.
 * - Strict quality lock and ZERO automatic stream switching.
 */
private class CloudStreamExoController(
    private val context: Context,
    initialSources: List<StreamSource>,
    initialSubtitles: List<SubtitleTrack>,
    private val getLatestSubtitles: (() -> List<SubtitleTrack>)?,
    private val onPositionUpdate: (Long, Long) -> Unit,
    private val onEpisodeEnded: () -> Unit
) {
    val liveSources = mutableStateListOf<StreamSource>().apply {
        addAll(initialSources.distinctBy { it.url })
    }
    private var cachedSubtitles: List<SubtitleTrack> = initialSubtitles

    var selectedSource by mutableStateOf<StreamSource?>(null)
    var currentSpeed by mutableFloatStateOf(1.0f)
    var currentResizeMode by mutableStateOf(PlayerResizeMode.FIT)
    var volumeBoostPercent by mutableIntStateOf(100) // 100 / 125 / 150 / 200
    var subSize by mutableStateOf(SubSizeOption.NORMAL)
    var subStyle by mutableStateOf(SubStyleOption.OUTLINE)

    var isResolving by mutableStateOf(initialSources.isEmpty())
    var hasStartedPlayback by mutableStateOf(false)
    var playbackError by mutableStateOf<String?>(null)
    var isBuffering by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)

    // Isolated seekbar state so progress ticks never recompose the video surface or full screen.
    var currentPositionMs by mutableLongStateOf(0L)
    var bufferedPositionMs by mutableLongStateOf(0L)
    var totalDurationMs by mutableLongStateOf(0L)
    var isDraggingSlider by mutableStateOf(false)
    var sliderDragMs by mutableLongStateOf(0L)

    var videoTracks by mutableStateOf<List<ExoTrackOption>>(emptyList())
    var audioTracks by mutableStateOf<List<ExoTrackOption>>(emptyList())
    var subtitleTracks by mutableStateOf<List<ExoTrackOption>>(emptyList())

    var hudText by mutableStateOf<String?>(null)
    var hudIcon by mutableStateOf<ImageVector?>(null)
    var hudMeter by mutableFloatStateOf(-1f)
    var hudKey by mutableLongStateOf(0L)

    val player: ExoPlayer = buildExoPlayer(context)
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var lastSeekAtMs: Long = 0L
    private var lastSavedPosMs: Long = -1L
    private var isReleased = false

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isReleased) return
            when (playbackState) {
                Player.STATE_BUFFERING -> isBuffering = true
                Player.STATE_READY -> {
                    isBuffering = false
                    playbackError = null
                    val dur = player.duration
                    if (dur > 0L && dur != C.TIME_UNSET) totalDurationMs = dur
                }
                Player.STATE_ENDED -> {
                    isBuffering = false
                    isPlaying = false
                    val dur = player.duration
                    val pos = player.currentPosition
                    val trulyFinished = dur > 30_000L && dur != C.TIME_UNSET && pos >= dur - 15_000L
                    if (trulyFinished && !isDraggingSlider && (System.currentTimeMillis() - lastSeekAtMs > 3_000L)) {
                        onEpisodeEnded()
                    }
                }
                Player.STATE_IDLE -> isBuffering = false
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            if (isReleased) return
            isPlaying = playing
            if (playing) isBuffering = false
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (isReleased) return
            rebuildTrackLists(tracks)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (isReleased) return
            attachLoudnessEnhancer(audioSessionId)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isReleased) return
            isPlaying = false
            isBuffering = false
            val cur = selectedSource
            val code = error.errorCodeName
            StreamXPlayerLogger.logError("ExoPlayer error ($code) on ${cur?.quality}: ${error.message}", error)
            playbackError = if (cur != null) {
                "Could not play ${cur.quality} ($code)."
            } else {
                "Playback error ($code)."
            }
        }
    }

    init {
        player.addListener(playerListener)
        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            attachLoudnessEnhancer(player.audioSessionId)
        }
    }

    private fun buildExoPlayer(ctx: Context): ExoPlayer {
        val appCtx = ctx.applicationContext
        val renderersFactory = StreamXRenderersFactory(appCtx, enableFfmpegAudioFirst = true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 2_000, 4_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(appCtx, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build().apply {
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                playWhenReady = true
            }
    }

    private fun attachLoudnessEnhancer(sessionId: Int) {
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        runCatching {
            loudnessEnhancer = LoudnessEnhancer(sessionId).apply {
                val gainMb = gainMbForPercent(volumeBoostPercent)
                setTargetGain(gainMb)
                enabled = gainMb > 0
            }
        }
    }

    private fun gainMbForPercent(percent: Int): Int = when {
        percent >= 200 -> 800
        percent >= 150 -> 500
        percent >= 125 -> 250
        else -> 0
    }

    fun applyVolumeBoost(percent: Int) {
        volumeBoostPercent = percent.coerceIn(100, 200)
        val gainMb = gainMbForPercent(volumeBoostPercent)
        runCatching {
            if (loudnessEnhancer == null && player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                attachLoudnessEnhancer(player.audioSessionId)
            }
            loudnessEnhancer?.setTargetGain(gainMb)
            loudnessEnhancer?.enabled = gainMb > 0
        }
    }

    fun showHud(text: String, icon: ImageVector? = null, meter: Float = -1f) {
        hudText = text
        hudIcon = icon
        hudMeter = meter
        hudKey = System.currentTimeMillis()
    }

    fun safeCurrentPositionMs(): Long = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(currentPositionMs)

    fun currentDurationMs(): Long {
        val d = runCatching { player.duration }.getOrDefault(0L)
        return if (d > 0L && d != C.TIME_UNSET) d else totalDurationMs.coerceAtLeast(0L)
    }

    fun togglePlayPause() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun applySpeed(speed: Float) {
        currentSpeed = speed
        player.playbackParameters = PlaybackParameters(speed)
    }

    fun applyTempSpeed(speed: Float) {
        player.playbackParameters = PlaybackParameters(speed)
    }

    fun addDiscoveredSource(source: StreamSource) {
        if (liveSources.none { it.url == source.url }) {
            liveSources.add(source)
        }
    }

    private fun subtitleMimeType(url: String): String {
        val clean = url.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        return when {
            clean.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun buildSubtitleConfigs(): List<MediaItem.SubtitleConfiguration> {
        val latest = getLatestSubtitles?.invoke().orEmpty()
        if (latest.isNotEmpty()) cachedSubtitles = latest
        return cachedSubtitles
            .distinctBy { it.url }
            .filter { it.url.isNotBlank() }
            .mapIndexed { idx, sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(StreamUrlUtils.normalizeUrl(sub.url)))
                    .setMimeType(subtitleMimeType(sub.url))
                    .setLanguage(sub.language.ifBlank { null })
                    .setLabel(sub.label.ifBlank { "Subtitle ${idx + 1}" })
                    .setSelectionFlags(if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
    }

    fun loadSource(source: StreamSource, seekPosMs: Long) {
        StreamXPlayerLogger.logInit("Exo+FFmpeg", source)
        playbackError = null
        isBuffering = true
        selectedSource = source
        hasStartedPlayback = true
        videoTracks = emptyList()
        audioTracks = emptyList()
        subtitleTracks = emptyList()

        val safeStart = seekPosMs.coerceAtLeast(0L)
        currentPositionMs = safeStart
        sliderDragMs = safeStart
        bufferedPositionMs = 0L

        val normalized = StreamUrlUtils.normalizeUrl(source.url)
        val isLocal = StreamUrlUtils.isLocalFile(normalized)
        val uri = if (normalized.startsWith("/")) Uri.fromFile(File(normalized)) else Uri.parse(normalized)

        val mediaItemBuilder = MediaItem.Builder().setUri(uri)
        if (!isLocal) {
            val lowerPath = normalized.lowercase(Locale.US).substringBefore('?').substringBefore('#')
            when {
                StreamUrlUtils.isLikelyHlsUrl(normalized, source.format) ->
                    mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                source.format.equals("DASH", true) || lowerPath.endsWith(".mpd") ->
                    mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
            }
            val subConfigs = buildSubtitleConfigs()
            if (subConfigs.isNotEmpty()) {
                mediaItemBuilder.setSubtitleConfigurations(subConfigs)
            }
        }
        val mediaItem = mediaItemBuilder.build()

        val mediaSource = if (isLocal) {
            val localFactory = DefaultDataSource.Factory(context.applicationContext)
            DefaultMediaSourceFactory(localFactory).createMediaSource(mediaItem)
        } else {
            val (ua, sanitizedHeaders) = StreamUrlUtils.buildSanitizedHeaders(source.headers)
            val httpFactory = OkHttpDataSource.Factory(StreamXNetwork.streamClient)
                .setUserAgent(ua)
                .setDefaultRequestProperties(sanitizedHeaders)
            val lowerPath = normalized.lowercase(Locale.US).substringBefore('?').substringBefore('#')
            when {
                StreamUrlUtils.isLikelyHlsUrl(normalized, source.format) ->
                    HlsMediaSource.Factory(httpFactory)
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(mediaItem)
                source.format.equals("DASH", true) || lowerPath.endsWith(".mpd") ->
                    DashMediaSource.Factory(httpFactory)
                        .createMediaSource(mediaItem)
                else ->
                    DefaultMediaSourceFactory(httpFactory)
                        .createMediaSource(mediaItem)
            }
        }

        player.setMediaSource(mediaSource, safeStart)
        player.playbackParameters = PlaybackParameters(currentSpeed)
        player.prepare()
        player.playWhenReady = true
    }

    fun commitSeek(targetMs: Long, feedback: Pair<String, ImageVector>? = null) {
        val dur = currentDurationMs()
        val clamped = if (dur > 0L) {
            targetMs.coerceIn(0L, (dur - 1_000L).coerceAtLeast(0L))
        } else {
            targetMs.coerceAtLeast(0L)
        }
        lastSeekAtMs = System.currentTimeMillis()
        currentPositionMs = clamped
        sliderDragMs = clamped
        player.seekTo(clamped)
        if (feedback != null) showHud(feedback.first, feedback.second)
    }

    private fun rebuildTrackLists(tracks: Tracks) {
        val video = mutableListOf<ExoTrackOption>()
        val audio = mutableListOf<ExoTrackOption>()
        val subs = mutableListOf<ExoTrackOption>()

        for (group in tracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val fmt = group.getTrackFormat(i)
                        val res = if (fmt.height > 0) "${fmt.height}p" else "Video ${video.size + 1}"
                        val fps = if (fmt.frameRate > 0f) " ${fmt.frameRate.toInt()}fps" else ""
                        val mbps = if (fmt.bitrate > 0) String.format(Locale.US, " · %.1f Mbps", fmt.bitrate / 1_000_000f) else ""
                        video.add(ExoTrackOption(group, i, "$res$fps$mbps", group.isTrackSelected(i)))
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val fmt = group.getTrackFormat(i)
                        val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                            ?.let { Locale(it).displayLanguage.ifBlank { it } }
                        val channels = when (fmt.channelCount) {
                            1 -> "Mono"
                            2 -> "Stereo"
                            6 -> "5.1"
                            8 -> "7.1"
                            else -> if (fmt.channelCount > 0) "${fmt.channelCount}ch" else null
                        }
                        val codec = fmt.sampleMimeType?.substringAfter('/')?.uppercase(Locale.US)
                        val label = listOfNotNull(
                            fmt.label?.takeIf { it.isNotBlank() } ?: lang ?: "Audio ${audio.size + 1}",
                            channels,
                            codec
                        ).joinToString(" · ")
                        audio.add(ExoTrackOption(group, i, label, group.isTrackSelected(i)))
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                            ?.let { Locale(it).displayLanguage.ifBlank { it } }
                        val label = fmt.label?.takeIf { it.isNotBlank() } ?: lang ?: "Subtitle ${subs.size + 1}"
                        subs.add(ExoTrackOption(group, i, label, group.isTrackSelected(i)))
                    }
                }
            }
        }
        videoTracks = video.sortedByDescending { it.group.getTrackFormat(it.trackIndex).height }
        audioTracks = audio
        subtitleTracks = subs
    }

    fun selectVideoTrack(option: ExoTrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            builder.setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
    }

    fun selectAudioTrack(option: ExoTrackOption) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .build()
    }

    fun selectSubtitleTrack(option: ExoTrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
    }

    fun syncProgressFromPlayer() {
        if (isDraggingSlider || isReleased) return
        val pos = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(currentPositionMs)
        val buf = runCatching { player.bufferedPosition.coerceAtLeast(0L) }.getOrDefault(bufferedPositionMs)
        val dur = runCatching { player.duration }.getOrDefault(0L)
        currentPositionMs = pos
        sliderDragMs = pos
        bufferedPositionMs = buf
        if (dur > 0L && dur != C.TIME_UNSET) totalDurationMs = dur
    }

    fun maybePersistProgress() {
        val dur = currentDurationMs()
        if (dur <= 0L) return
        val pos = safeCurrentPositionMs()
        if (abs(pos - lastSavedPosMs) >= 2_000L) {
            lastSavedPosMs = pos
            onPositionUpdate(pos, dur)
        }
    }

    fun releaseAll() {
        if (isReleased) return
        isReleased = true
        val pos = safeCurrentPositionMs()
        val dur = currentDurationMs()
        if (dur > 0L) onPositionUpdate(pos, dur)
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        runCatching {
            player.removeListener(playerListener)
            player.release()
        }
    }
}

/**
 * Full CloudStream 3 Player inside StreamX:
 * PiP, In-Player Episodes Drawer, Tabbed Video/Audio/Subtitles Tracks + Subtitle Size/Style,
 * Volume Boost (100-200%), Refresh Fresh Links, Skip Intro (+85s), Swipe-to-Seek,
 * Rotate, Hold-for-2× Speed, Download, and External Player fallback.
 */
@Composable
fun StreamXPlayerScreen(
    mediaTitle: String,
    episode: Episode,
    sources: List<StreamSource>,
    initialPositionMs: Long = 0L,
    allEpisodes: List<Episode> = emptyList(),
    externalSubtitles: List<SubtitleTrack> = emptyList(),
    onGetLatestSubtitles: (() -> List<SubtitleTrack>)? = null,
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
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = context as? Activity
    // Re-read PiP mode whenever configuration changes
    val configuration = LocalConfiguration.current
    val isInPip = remember(configuration) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity?.isInPictureInPictureMode == true
        } else false
    }

    val preferredQuality by StreamXApp.instance.preferences.preferredQuality
        .collectAsState(initial = "1080p")

    val controller = remember(episode.id) {
        CloudStreamExoController(
            context = context,
            initialSources = sources,
            initialSubtitles = externalSubtitles,
            getLatestSubtitles = onGetLatestSubtitles,
            onPositionUpdate = onPositionUpdate,
            onEpisodeEnded = {
                val idx = allEpisodes.indexOfFirst { it.id == episode.id }
                if (idx in 0 until allEpisodes.lastIndex) onNextEpisode(allEpisodes[idx + 1])
            }
        ).apply {
            currentPositionMs = initialPositionMs
            sliderDragMs = initialPositionMs
        }
    }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isLandscapeLocked by remember { mutableStateOf(true) }
    var controlsHideKey by remember { mutableLongStateOf(0L) }
    var isHolding2x by remember { mutableStateOf(false) }

    var showSourcesSheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var activeTracksTab by remember { mutableStateOf(TracksTab.VIDEO) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showEpisodesSheet by remember { mutableStateOf(false) }

    // Landscape + immersive full-screen
    DisposableEffect(activity, isLandscapeLocked, isInPip) {
        val window = activity?.window
        val insets = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!isInPip) {
            insets?.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            activity?.requestedOrientation = if (isLandscapeLocked) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.releaseAll() }
    }

    DisposableEffect(lifecycleOwner, controller) {
        var wasPlaying = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    val inPipNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity?.isInPictureInPictureMode == true
                    if (!inPipNow) {
                        wasPlaying = controller.player.isPlaying
                        if (wasPlaying) controller.player.pause()
                    }
                    controller.maybePersistProgress()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPlaying) controller.player.play()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Resolve and start ONE stream honoring preferredQuality (default 1080p). Never auto-switches!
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

    // Update seekbar ONLY while controls are visible & not in PiP.
    LaunchedEffect(showControls, controller.isPlaying, isInPip) {
        if (showControls && !isInPip) {
            controller.syncProgressFromPlayer()
            while (controller.isPlaying) {
                delay(350)
                controller.syncProgressFromPlayer()
            }
        }
    }

    LaunchedEffect(controller.isPlaying) {
        while (controller.isPlaying) {
            delay(4_000)
            controller.maybePersistProgress()
        }
    }

    LaunchedEffect(controller.hudKey) {
        if (controller.hudText != null) {
            delay(850)
            controller.hudText = null
            controller.hudMeter = -1f
        }
    }

    LaunchedEffect(showControls, controlsHideKey, controller.isPlaying, controller.isDraggingSlider) {
        if (showControls && controller.isPlaying && !isLocked && !controller.isDraggingSlider &&
            !showSourcesSheet && !showTracksSheet && !showSpeedSheet && !showEpisodesSheet
        ) {
            delay(3_500)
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
        // CloudStream 3 native PlayerView (SurfaceView hardware overlay + live subtitle style).
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = controller.player
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    resizeMode = controller.currentResizeMode.exoResizeMode
                    keepScreenOn = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== controller.player) view.player = controller.player
                val desired = controller.currentResizeMode.exoResizeMode
                if (view.resizeMode != desired) view.resizeMode = desired
                view.subtitleView?.let { sv ->
                    sv.setFractionalTextSize(controller.subSize.fraction)
                    val style = when (controller.subStyle) {
                        SubStyleOption.OUTLINE -> CaptionStyleCompat(
                            AndroidColor.WHITE,
                            AndroidColor.TRANSPARENT,
                            AndroidColor.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            AndroidColor.BLACK,
                            null
                        )
                        SubStyleOption.BOXED -> CaptionStyleCompat(
                            AndroidColor.WHITE,
                            AndroidColor.argb(180, 0, 0, 0),
                            AndroidColor.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_NONE,
                            AndroidColor.TRANSPARENT,
                            null
                        )
                        SubStyleOption.SHADOW -> CaptionStyleCompat(
                            AndroidColor.WHITE,
                            AndroidColor.TRANSPARENT,
                            AndroidColor.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                            AndroidColor.BLACK,
                            null
                        )
                    }
                    sv.setStyle(style)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (!isInPip) {
            // Touch gesture layer: Tap, Hold-2x, Double-Tap ±10s, Vertical Brightness/Volume, Horizontal Swipe-to-Seek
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
                                    offset.x < w * 0.4f -> controller.commitSeek(
                                        (controller.safeCurrentPositionMs() - 10_000L).coerceAtLeast(0L),
                                        "-10s" to Icons.Default.Replay10
                                    )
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
                        var startPosMs = 0L
                        var accumulatedPx = 0f
                        var targetSeekMs = -1L
                        detectHorizontalDragGestures(
                            onDragStart = {
                                startPosMs = controller.safeCurrentPositionMs()
                                accumulatedPx = 0f
                                targetSeekMs = -1L
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val dur = controller.currentDurationMs()
                                if (dur <= 0L || size.width <= 0) return@detectHorizontalDragGestures
                                change.consume()
                                accumulatedPx += dragAmount
                                // Full screen width swipe = ±90 seconds (CloudStream feel)
                                val deltaMs = ((accumulatedPx / size.width.toFloat()) * 90_000f).toLong()
                                targetSeekMs = (startPosMs + deltaMs).coerceIn(0L, (dur - 1_000L).coerceAtLeast(0L))
                                val sign = if (deltaMs >= 0) "+" else "-"
                                controller.showHud(
                                    "${StreamUrlUtils.formatTime(targetSeekMs)} ($sign${abs(deltaMs) / 1000}s)",
                                    if (deltaMs >= 0) Icons.Default.Forward10 else Icons.Default.Replay10
                                )
                            },
                            onDragEnd = {
                                if (targetSeekMs >= 0L) controller.commitSeek(targetSeekMs)
                                targetSeekMs = -1L
                            },
                            onDragCancel = { targetSeekMs = -1L }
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
        }

        if (isHolding2x && !isInPip) {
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
        if (showInitialLoading || (controller.isBuffering && controller.playbackError == null)) {
            CircularProgressIndicator(
                color = IosBlue,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp).align(Alignment.Center)
            )
        }

        // Error Overlay
        controller.playbackError?.let { errorMsg ->
            val errSrc = controller.selectedSource ?: controller.liveSources.firstOrNull()
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xCC000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(errorMsg, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MinimalPlayerButton(label = "Retry", accent = true) {
                            if (errSrc != null) controller.loadSource(errSrc, controller.safeCurrentPositionMs())
                        }
                        if (controller.liveSources.size > 1) {
                            MinimalPlayerButton(label = "Sources") { showSourcesSheet = true }
                        }
                        if (errSrc != null && StreamUrlUtils.isHttpUrl(errSrc.url)) {
                            MinimalPlayerButton(label = "External") {
                                if (!StreamUrlUtils.openInExternalPlayer(context, errSrc, mediaTitle)) {
                                    controller.showHud("No external player found")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Gesture HUD
        if (controller.hudText != null && !isInPip) {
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
                        Icon(it, contentDescription = null, tint = IosBlue, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(controller.hudText.orEmpty(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
                if (controller.hudMeter >= 0f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(modifier = Modifier.width(96.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x44FFFFFF))) {
                        Box(modifier = Modifier.fillMaxWidth(controller.hudMeter.coerceIn(0f, 1f)).height(3.dp).clip(RoundedCornerShape(2.dp)).background(IosBlue))
                    }
                }
            }
        }

        // CloudStream-feature-complete Controls Overlay
        AnimatedVisibility(
            visible = showControls && !showInitialLoading && !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize().background(ScrimBg)) {
                // Top Bar: Back, Title, Quality, Rotate, PiP, Lock
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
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
                                text = src.quality,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0x55000000))
                                    .clickable { showSourcesSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        IconButton(onClick = {
                            isLandscapeLocked = !isLandscapeLocked
                            controller.showHud(if (isLandscapeLocked) "Landscape" else "Auto-Rotate", Icons.Default.ScreenRotation)
                        }) {
                            Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                            IconButton(onClick = {
                                runCatching {
                                    val params = PictureInPictureParams.Builder()
                                        .setAspectRatio(Rational(16, 9))
                                        .build()
                                    activity.enterPictureInPictureMode(params)
                                }
                            }) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    IconButton(onClick = { isLocked = !isLocked }) {
                        Icon(
                            imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (isLocked) "Unlock" else "Lock",
                            tint = if (isLocked) IosBlue else Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (!isLocked) {
                    // Center Transport Controls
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
                                .background(Color.White)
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

                    // Bottom Bar: Skip +85s pill, isolated seekbar, CloudStream full action row
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        // CloudStream Skip OP / Intro (+85s) button
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(bottom = 4.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x88000000))
                                    .clickable {
                                        val dur = controller.currentDurationMs()
                                        val base = controller.safeCurrentPositionMs()
                                        val target = if (dur > 0L) (base + 85_000L).coerceAtMost(dur) else base + 85_000L
                                        controller.commitSeek(target, "+85s" to Icons.Default.FastForward)
                                        controlsHideKey = System.currentTimeMillis()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(Icons.Default.FastForward, contentDescription = "Skip 85s", tint = Color.White, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("+85s", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        MinimalExoSeekSection(
                            controller = controller,
                            onInteraction = { controlsHideKey = System.currentTimeMillis() }
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MinimalPlayerAction(Icons.Default.HighQuality, "Links") { showSourcesSheet = true }
                            MinimalPlayerAction(Icons.Default.Tune, "Tracks") {
                                activeTracksTab = TracksTab.VIDEO
                                showTracksSheet = true
                            }
                            MinimalPlayerAction(Icons.Default.ClosedCaption, "Subs") {
                                activeTracksTab = TracksTab.SUBTITLES
                                showTracksSheet = true
                            }
                            MinimalPlayerAction(Icons.Default.Speed, "${controller.currentSpeed}x") { showSpeedSheet = true }
                            if (allEpisodes.size > 1) {
                                MinimalPlayerAction(Icons.AutoMirrored.Filled.PlaylistPlay, "Episodes") { showEpisodesSheet = true }
                            }
                            val dlSrc = controller.selectedSource
                            if (onDownloadSource != null && dlSrc != null && !StreamUrlUtils.isLocalFile(dlSrc.url)) {
                                MinimalPlayerAction(Icons.Default.Download, "Save") {
                                    onDownloadSource(dlSrc)
                                    controller.showHud("Downloading ${dlSrc.quality}", Icons.Default.Download)
                                }
                            }
                            MinimalPlayerAction(Icons.Default.AspectRatio, controller.currentResizeMode.label) {
                                val nextIdx = (controller.currentResizeMode.ordinal + 1) % PlayerResizeMode.entries.size
                                controller.currentResizeMode = PlayerResizeMode.entries[nextIdx]
                                controller.showHud(controller.currentResizeMode.label, Icons.Default.AspectRatio)
                            }
                        }
                    }
                }
            }
        }
    }

    // Sources / Links Sheet (with Reload Fresh Links + External Player)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Links (${sorted.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (controller.isResolving) {
                            CircularProgressIndicator(color = IosBlue, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else if (onForceRefreshSourcesStreaming != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        controller.isResolving = true
                                        scope.launch {
                                            try {
                                                onForceRefreshSourcesStreaming().collect { s ->
                                                    controller.addDiscoveredSource(s)
                                                }
                                            } catch (_: Exception) {
                                            } finally {
                                                controller.isResolving = false
                                            }
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Reload links", tint = IosBlue, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reload", color = IosBlue, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                if (activeSrc != null && StreamUrlUtils.isHttpUrl(activeSrc.url)) {
                    Spacer(modifier = Modifier.height(10.dp))
                    MinimalPlayerChip("Open in External Player (VLC / MX)", false, Modifier.fillMaxWidth()) {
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
                                if (!active) controller.loadSource(src, controller.safeCurrentPositionMs())
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = src.quality,
                            color = if (active) IosBlue else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(62.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(src.name, color = Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${src.format} · ${src.providerName}", color = Color(0x99FFFFFF), fontSize = 11.5.sp)
                        }
                        if (active) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                    }
                    if (idx < sorted.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // CloudStream 3 Tabbed Tracks Sheet (Video / Audio / Subtitles + Style & Volume Boost)
    if (showTracksSheet) {
        ModalBottomSheet(onDismissRequest = { showTracksSheet = false }, containerColor = SheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Tracks & Subtitles", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TracksTab.entries.forEach { tab ->
                        MinimalPlayerChip(tab.label, activeTracksTab == tab, Modifier.weight(1f)) {
                            activeTracksTab = tab
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                when (activeTracksTab) {
                    TracksTab.VIDEO -> {
                        val anyOverride = controller.videoTracks.any { it.isSelected } &&
                            controller.player.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    controller.selectVideoTrack(null)
                                    showTracksSheet = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Auto (Adaptive)", color = if (!anyOverride) IosBlue else Color.White, fontSize = 14.sp)
                            if (!anyOverride) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                        }
                        controller.videoTracks.forEach { opt ->
                            HorizontalDivider(color = Color(0x18FFFFFF))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        controller.selectVideoTrack(opt)
                                        showTracksSheet = false
                                    }
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 14.sp)
                                if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    TracksTab.AUDIO -> {
                        Text("Volume Boost", color = Color(0xAAFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(100, 125, 150, 200).forEach { pct ->
                                MinimalPlayerChip("${pct}%", controller.volumeBoostPercent == pct, Modifier.weight(1f)) {
                                    controller.applyVolumeBoost(pct)
                                    controller.showHud("Audio ${pct}%", Icons.AutoMirrored.Filled.VolumeUp)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        if (controller.audioTracks.isEmpty()) {
                            Text("Default FFmpeg/PCM audio active", color = Color(0x99FFFFFF), fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 10.dp))
                        } else {
                            controller.audioTracks.forEachIndexed { idx, opt ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            controller.selectAudioTrack(opt)
                                            showTracksSheet = false
                                        }
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 14.sp)
                                    if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                                }
                                if (idx < controller.audioTracks.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                            }
                        }
                    }
                    TracksTab.SUBTITLES -> {
                        Text("Text Size", color = Color(0xAAFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SubSizeOption.entries.forEach { sz ->
                                MinimalPlayerChip(sz.label, controller.subSize == sz, Modifier.weight(1f)) {
                                    controller.subSize = sz
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Style", color = Color(0xAAFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SubStyleOption.entries.forEach { st ->
                                MinimalPlayerChip(st.label, controller.subStyle == st, Modifier.weight(1f)) {
                                    controller.subStyle = st
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        val noneSelected = controller.subtitleTracks.none { it.isSelected }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    controller.selectSubtitleTrack(null)
                                    showTracksSheet = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Off", color = if (noneSelected) IosBlue else Color.White, fontSize = 14.sp)
                            if (noneSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                        }
                        controller.subtitleTracks.forEach { opt ->
                            HorizontalDivider(color = Color(0x18FFFFFF))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        controller.selectSubtitleTrack(opt)
                                        showTracksSheet = false
                                    }
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(opt.label, color = if (opt.isSelected) IosBlue else Color.White, fontSize = 14.sp)
                                if (opt.isSelected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // In-Player Episodes Drawer (CloudStream 3 style)
    if (showEpisodesSheet && allEpisodes.size > 1) {
        val seasons = remember(allEpisodes) { allEpisodes.map { it.seasonNumber }.distinct().sorted() }
        var pickedSeason by remember(episode.seasonNumber) { mutableIntStateOf(episode.seasonNumber) }
        val filtered = remember(allEpisodes, pickedSeason) {
            if (seasons.size <= 1) allEpisodes else allEpisodes.filter { it.seasonNumber == pickedSeason }
        }
        ModalBottomSheet(onDismissRequest = { showEpisodesSheet = false }, containerColor = SheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Text("Episodes (${filtered.size})", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (seasons.size > 1) {
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(seasons) { s ->
                            MinimalPlayerChip("S$s", s == pickedSeason, Modifier.width(60.dp)) {
                                pickedSeason = s
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                filtered.forEachIndexed { idx, ep ->
                    val isCurrent = ep.id == episode.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showEpisodesSheet = false
                                if (!isCurrent) onNextEpisode(ep)
                            }
                            .padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "E${ep.episodeNumber}",
                            color = if (isCurrent) IosBlue else Color(0xAAFFFFFF),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(46.dp)
                        )
                        Text(
                            text = ep.title.ifBlank { "Episode ${ep.episodeNumber}" },
                            color = if (isCurrent) IosBlue else Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isCurrent) {
                            Text("Playing", color = IosBlue, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (idx < filtered.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }
    }

    // Speed Sheet (0.25x – 3.0x)
    if (showSpeedSheet) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }, containerColor = SheetBg) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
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
                        Text("${s}x", color = if (selected) IosBlue else Color.White, fontSize = 14.sp)
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = IosBlue, modifier = Modifier.size(18.dp))
                    }
                    if (idx < speeds.lastIndex) HorizontalDivider(color = Color(0x18FFFFFF))
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun MinimalExoSeekSection(
    controller: CloudStreamExoController,
    onInteraction: () -> Unit
) {
    val dur = controller.totalDurationMs.coerceAtLeast(1L)
    val progress = (controller.currentPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
    val buffered = (controller.bufferedPositionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

    MinimalExoSeekbar(
        progress = progress,
        buffered = buffered,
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
private fun MinimalExoSeekbar(
    progress: Float,
    buffered: Float,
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
            drawRoundRect(Color(0x33FFFFFF), Offset(0f, top), Size(barWidthPx, trackHeightPx), radius)
            val bufW = (barWidthPx * buffered.coerceIn(0f, 1f)).coerceIn(0f, barWidthPx)
            if (bufW > 0f) {
                drawRoundRect(Color(0x66FFFFFF), Offset(0f, top), Size(bufW, trackHeightPx), radius)
            }
            val playedW = (barWidthPx * displayed).coerceIn(0f, barWidthPx)
            if (playedW > 0f) {
                drawRoundRect(IosBlue, Offset(0f, top), Size(playedW, trackHeightPx), radius)
            }
            if (isDragging) {
                drawCircle(Color.White, radius = (trackHeightPx * 1.15f).coerceAtLeast(6f), center = Offset(playedW, cy))
            }
        }
    }
}

@Composable
private fun MinimalPlayerAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(17.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, color = Color.White, fontSize = 11.sp)
    }
}

@Composable
private fun MinimalPlayerButton(label: String, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (accent) IosBlue else Color(0x28FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MinimalPlayerChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) IosBlue.copy(alpha = 0.24f) else Color(0x16FFFFFF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) IosBlue else Color.White,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
