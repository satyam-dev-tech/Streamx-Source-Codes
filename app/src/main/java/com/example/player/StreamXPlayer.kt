@file:kotlin.OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package com.example.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.Episode
import com.example.model.StreamSource
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

enum class VlcDisplayMode(val label: String) {
    FIT("Fit to Screen"),
    COVER_EDGES("Cover Edges (Full Screen)"),
    ZOOM("Zoom"),
    CROP("Crop")
}

data class VlcTrackInfo(val id: Int, val name: String)

object StreamXPlayerLogger {
    private const val TAG = "StreamXPlayerDiagnostic"

    fun sanitizeUrl(url: String): String {
        if (url.isBlank()) return ""
        return url.replace(Regex("(key|token|auth|secret|pass|apiKey|sig|signature)=[^&]+", RegexOption.IGNORE_CASE)) {
            "${it.groupValues[1]}=REDACTED"
        }
    }

    fun logInit(source: StreamSource) {
        Log.i(TAG, "[INIT] Initializing LibVLC player - ID: ${source.id}, Name: '${source.name}', Quality: '${source.quality}', Format: '${source.format}', URL: '${sanitizeUrl(source.url)}'")
    }

    fun logMediaPrepare(source: StreamSource, headerCount: Int) {
        Log.i(TAG, "[MEDIA_PREPARE] Preparing Media - URL: '${sanitizeUrl(source.url)}', Headers: $headerCount")
    }

    fun logSeek(fromMs: Long, toMs: Long, durationMs: Long, isSeekable: Boolean) {
        Log.i(TAG, "[SEEK] Seeking from ${fromMs}ms -> ${toMs}ms (Duration: ${durationMs}ms, Seekable: $isSeekable)")
    }

    fun logState(state: String) {
        Log.d(TAG, "[PLAYBACK_STATE] State: $state")
    }

    fun logDecoder(event: String) {
        Log.d(TAG, "[DECODER] $event")
    }

    fun logError(message: String, cause: Throwable? = null) {
        if (cause != null) {
            Log.e(TAG, "[ERROR] $message - Exception: ${cause.localizedMessage}", cause)
        } else {
            Log.e(TAG, "[ERROR] $message")
        }
    }

    fun logFallback(fromSourceId: String, toSourceId: String, reason: String) {
        Log.w(TAG, "[FALLBACK] Fallback from '$fromSourceId' to '$toSourceId'. Reason: $reason")
    }

    fun logRelease() {
        Log.i(TAG, "[RELEASE] LibVLC player resources cleanly released")
    }
}

object VideoThumbnailFetcher {
    private val frameCache = androidx.collection.LruCache<Long, Bitmap>(40)

    suspend fun getFrameAtTime(
        videoUrl: String,
        headers: Map<String, String>,
        timeMs: Long
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (videoUrl.isBlank()) return@withContext null
        val bucketMs = (timeMs / 4000L) * 4000L
        frameCache.get(bucketMs)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        try {
            if (headers.isNotEmpty()) {
                retriever.setDataSource(videoUrl, headers)
            } else {
                retriever.setDataSource(videoUrl)
            }
            val frameMicros = bucketMs * 1000L
            val bitmap = retriever.getFrameAtTime(frameMicros, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (bitmap != null) {
                val scaled = Bitmap.createScaledBitmap(bitmap, 140, 78, true)
                frameCache.put(bucketMs, scaled)
                scaled
            } else null
        } catch (e: Exception) {
            null
        } finally {
            try { retriever.release() } catch (ignored: Throwable) {}
        }
    }
}

private fun selectIntelligentInitialSource(
    sources: List<StreamSource>
): StreamSource? {
    if (sources.isEmpty()) return null

    fun parseResolution(quality: String): Int = when {
        quality.contains("4K", ignoreCase = true) || quality.contains("2160", ignoreCase = true) -> 2160
        quality.contains("1080", ignoreCase = true) -> 1080
        quality.contains("720", ignoreCase = true) -> 720
        quality.contains("480", ignoreCase = true) -> 480
        quality.contains("360", ignoreCase = true) -> 360
        else -> 0
    }

    val sorted = sources.sortedByDescending { parseResolution(it.quality) }
    return sorted.first()
}

/**
 * Premium Gen-Z Cinematic Player powered EXCLUSIVELY by LibVLC internally.
 * 
 * Features:
 * - Pure AMOLED Black (#000000)
 * - Exclusive LibVLC playback engine for 360p, 480p, 720p, 1080p, and 4K
 * - Direct in-player Audio Tracks, Subtitles, and Playback Speed selection
 * - Minimal Premium Seekbar (3.dp track, StreamX Amber glowing active progress line, minimal thumb, frame preview)
 * - Auto-hide controls after 3 seconds of inactivity
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    onResolveSources: suspend () -> Result<List<StreamSource>> = {
        Result.failure(IllegalStateException("Source resolution is unavailable."))
    },
    onClosePlayer: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var resolvedSources by remember(episode.id) { mutableStateOf(sources) }
    var isResolving by remember(episode.id) { mutableStateOf(false) }
    var selectedSource by remember(episode.id, resolvedSources) {
        mutableStateOf(selectIntelligentInitialSource(resolvedSources))
    }

    val attemptedSourceIds = remember(episode.id) { mutableSetOf<String>() }
    var retryCount by remember(episode.id) { mutableIntStateOf(0) }

    var isLandscape by remember { mutableStateOf(true) }

    // Immersive Fullscreen & Orientation Management
    DisposableEffect(Unit) {
        val act = context as? Activity
        val window = act?.window
        val insetsController = if (window != null) WindowCompat.getInsetsController(window, window.decorView) else null

        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insetsController?.hide(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        isLandscape = true

        onDispose {
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                insetsController?.show(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars())
            }
            act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // LibVLC Initialization
    val libVLC = remember {
        val options = ArrayList<String>().apply {
            add("--framedrop")
            add("--rtsp-tcp")
            add("--network-caching=1500")
            add("--file-caching=1000")
            add("--live-caching=1500")
            add("--http-reconnect")
            add("--avcodec-fast")
            add("--codec=all")
        }
        try {
            LibVLC(context, options)
        } catch (e: Throwable) {
            LibVLC(context)
        }
    }

    val mediaPlayer = remember { MediaPlayer(libVLC) }
    val vlcVideoLayout = remember { VLCVideoLayout(context) }

    DisposableEffect(mediaPlayer) {
        mediaPlayer.attachViews(vlcVideoLayout, null, true, false)
        onDispose {
            StreamXPlayerLogger.logRelease()
            try {
                if (mediaPlayer.isPlaying) {
                    mediaPlayer.stop()
                }
                mediaPlayer.detachViews()
                mediaPlayer.release()
                libVLC.release()
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Error releasing player", e)
            }
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(initialPositionMs) }
    var totalDurationMs by remember { mutableLongStateOf(0L) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var showControls by remember { mutableStateOf(true) }
    var areControlsLocked by remember { mutableStateOf(false) }

    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderPositionMs by remember { mutableLongStateOf(0L) }
    var previewFrameBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastSeekTimestamp by remember { mutableLongStateOf(0L) }

    // Activity / App Lifecycle Management
    DisposableEffect(lifecycleOwner, mediaPlayer) {
        var wasPlayingBeforePause = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasPlayingBeforePause = mediaPlayer.isPlaying
                    if (wasPlayingBeforePause) {
                        mediaPlayer.pause()
                        StreamXPlayerLogger.logState("Paused via Lifecycle event")
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (wasPlayingBeforePause) {
                        mediaPlayer.play()
                        StreamXPlayerLogger.logState("Resumed via Lifecycle event")
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Thumbnail Preview Frame Extraction
    LaunchedEffect(isDraggingSlider, sliderPositionMs) {
        if (isDraggingSlider && selectedSource != null) {
            val src = selectedSource!!
            val frame = VideoThumbnailFetcher.getFrameAtTime(src.url, src.headers, sliderPositionMs)
            previewFrameBitmap = frame
        } else {
            previewFrameBitmap = null
        }
    }

    var gestureOverlayText by remember { mutableStateOf<String?>(null) }
    var gestureOverlayKey by remember { mutableLongStateOf(0L) }
    var seekJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingSeekMs by remember { mutableStateOf<Long?>(null) }
    var isSeeking by remember { mutableStateOf(false) }

    fun performSeek(targetMs: Long, label: String? = null) {
        val duration = totalDurationMs.coerceAtLeast(mediaPlayer.length).coerceAtLeast(0L)
        val clampedTargetMs = if (duration > 0L) {
            targetMs.coerceIn(0L, (duration - 4000L).coerceAtLeast(0L))
        } else {
            targetMs.coerceAtLeast(0L)
        }

        currentPositionMs = clampedTargetMs
        sliderPositionMs = clampedTargetMs
        lastSeekTimestamp = System.currentTimeMillis()
        pendingSeekMs = clampedTargetMs
        isSeeking = true
        isBuffering = true

        if (label != null) {
            gestureOverlayText = label
            gestureOverlayKey = System.currentTimeMillis()
        }

        seekJob?.cancel()
        seekJob = coroutineScope.launch {
            delay(150)
            val seekTo = pendingSeekMs ?: return@launch
            pendingSeekMs = null

            val savedAudioTrack = mediaPlayer.audioTrack
            val savedSpuTrack = mediaPlayer.spuTrack

            try {
                StreamXPlayerLogger.logSeek(currentPositionMs, seekTo, duration, mediaPlayer.isSeekable)
                val wasPlaying = mediaPlayer.isPlaying || isPlaying
                mediaPlayer.time = seekTo

                delay(200)
                if (wasPlaying && !mediaPlayer.isPlaying) {
                    mediaPlayer.play()
                }

                if (savedAudioTrack > 0 && mediaPlayer.audioTrack != savedAudioTrack) {
                    mediaPlayer.audioTrack = savedAudioTrack
                }
                if (savedSpuTrack != -1 && mediaPlayer.spuTrack != savedSpuTrack) {
                    mediaPlayer.spuTrack = savedSpuTrack
                }
            } catch (e: Exception) {
                StreamXPlayerLogger.logError("Exception during seek operation", e)
            } finally {
                isSeeking = false
            }
        }
    }

    fun seekRelative(offsetMs: Long, label: String) {
        val current = currentPositionMs.coerceAtLeast(0L)
        val target = current + offsetMs
        performSeek(target, label)
    }

    LaunchedEffect(gestureOverlayKey) {
        if (gestureOverlayText != null) {
            delay(1200)
            gestureOverlayText = null
        }
    }

    // Settings Sheets & Track Information
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showSourceSelectionSheet by remember { mutableStateOf(false) }
    var currentSpeed by remember { mutableFloatStateOf(1.0f) }
    var currentDisplayMode by remember { mutableStateOf(VlcDisplayMode.FIT) }

    val availableAudioTracks = remember(mediaPlayer.audioTracks) {
        val tracks = mediaPlayer.audioTracks
        val list = mutableListOf<VlcTrackInfo>()
        if (tracks != null) {
            for (track in tracks) {
                list.add(VlcTrackInfo(track.id, track.name.ifBlank { "Track ${track.id}" }))
            }
        }
        list
    }

    val availableSubtitleTracks = remember(mediaPlayer.spuTracks) {
        val tracks = mediaPlayer.spuTracks
        val list = mutableListOf<VlcTrackInfo>()
        if (tracks != null) {
            for (track in tracks) {
                val label = if (track.id == -1) "Off" else track.name.ifBlank { "Subtitle ${track.id}" }
                list.add(VlcTrackInfo(track.id, label))
            }
        }
        list
    }

    fun attemptSourceFallback(reason: String) {
        val currentId = selectedSource?.id ?: ""
        if (currentId.isNotEmpty()) {
            attemptedSourceIds.add(currentId)
        }

        val remainingSources = resolvedSources.filter { !attemptedSourceIds.contains(it.id) }
        if (remainingSources.isNotEmpty()) {
            val nextSource = remainingSources.first()
            StreamXPlayerLogger.logFallback(currentId, nextSource.id, reason)
            selectedSource = nextSource
            retryCount = 0
            playbackError = null
        } else {
            coroutineScope.launch {
                isResolving = true
                val refreshResult = onResolveSources()
                isResolving = false
                refreshResult.onSuccess { newSources ->
                    val unattempted = newSources.filter { !attemptedSourceIds.contains(it.id) }
                    if (unattempted.isNotEmpty()) {
                        resolvedSources = newSources
                        val selected = unattempted.first()
                        StreamXPlayerLogger.logFallback(currentId, selected.id, "Refreshed stream URLs from provider")
                        selectedSource = selected
                        retryCount = 0
                        playbackError = null
                    } else {
                        playbackError = "Unable to play video: All available stream sources failed ($reason)."
                    }
                }.onFailure { err ->
                    playbackError = "Stream Error: ${err.localizedMessage ?: reason}"
                }
            }
        }
    }

    fun prepareAndPlaySource(source: StreamSource, startPositionMs: Long) {
        try {
            playbackError = null
            isBuffering = true
            StreamXPlayerLogger.logInit(source)

            if (mediaPlayer.isPlaying) {
                mediaPlayer.stop()
            }

            val media = Media(libVLC, Uri.parse(source.url))
            val lowercaseUrl = source.url.lowercase()
            val format = source.format.lowercase()
            when {
                format.contains("hls") || lowercaseUrl.contains(".m3u8") -> media.addOption(":demux=hls")
                format.contains("dash") || lowercaseUrl.contains(".mpd") -> media.addOption(":demux=dash")
            }

            media.addOption(":http-reconnect=true")
            media.addOption(":network-caching=1500")
            media.addOption(":clock-synchro=0")
            media.addOption(":avcodec-hw=any")
            media.addOption(":avcodec-fast")
            media.addOption(":http-user-agent=StreamX/3.5 (Android; LibVLC)")

            source.headers.forEach { (key, value) ->
                when (key.lowercase()) {
                    "user-agent" -> media.addOption(":http-user-agent=$value")
                    "referer" -> media.addOption(":http-referrer=$value")
                    else -> media.addOption(":http-header=$key: $value")
                }
            }

            StreamXPlayerLogger.logMediaPrepare(source, source.headers.size)
            mediaPlayer.media = media
            media.release()

            mediaPlayer.play()
            if (startPositionMs > 0) {
                coroutineScope.launch {
                    delay(300)
                    if (mediaPlayer.isSeekable && mediaPlayer.length > 0) {
                        val clampedStart = startPositionMs.coerceIn(0L, (mediaPlayer.length - 1000L).coerceAtLeast(0L))
                        mediaPlayer.time = clampedStart
                        currentPositionMs = clampedStart
                    }
                }
            }
        } catch (e: Exception) {
            StreamXPlayerLogger.logError("Failed to prepare source: ${source.id}", e)
            attemptSourceFallback("Failed to open media stream: ${e.message}")
        }
    }

    // Media Loading Effect
    LaunchedEffect(selectedSource?.id) {
        val source = selectedSource ?: return@LaunchedEffect
        prepareAndPlaySource(source, initialPositionMs)
    }

    // LibVLC MediaPlayer Event Listener
    DisposableEffect(mediaPlayer) {
        val listener = MediaPlayer.EventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    isPlaying = true
                    isBuffering = false
                    StreamXPlayerLogger.logState("Playing")
                }
                MediaPlayer.Event.Paused -> {
                    isPlaying = false
                    isBuffering = false
                    StreamXPlayerLogger.logState("Paused")
                }
                MediaPlayer.Event.Stopped -> {
                    isPlaying = false
                    isBuffering = false
                    StreamXPlayerLogger.logState("Stopped")
                }
                MediaPlayer.Event.EndReached -> {
                    isPlaying = false
                    isBuffering = false
                    StreamXPlayerLogger.logState("EndReached")
                    val now = System.currentTimeMillis()
                    if (!isDraggingSlider && !isSeeking && (now - lastSeekTimestamp > 3000L)) {
                        val currentIndex = allEpisodes.indexOfFirst { it.id == episode.id }
                        val nextEp = if (currentIndex >= 0 && currentIndex + 1 < allEpisodes.size) allEpisodes[currentIndex + 1] else null
                        if (nextEp != null) {
                            onNextEpisode(nextEp)
                        } else {
                            onClosePlayer()
                        }
                    }
                }
                MediaPlayer.Event.Buffering -> {
                    val percent = event.buffering
                    if (percent >= 100f || mediaPlayer.isPlaying) {
                        isBuffering = false
                    } else {
                        isBuffering = true
                    }
                }
                MediaPlayer.Event.LengthChanged -> {
                    totalDurationMs = mediaPlayer.length.coerceAtLeast(0L)
                    StreamXPlayerLogger.logDecoder("Length changed: ${totalDurationMs}ms")
                }
                MediaPlayer.Event.TimeChanged -> {
                    val now = System.currentTimeMillis()
                    if (!isDraggingSlider && !isSeeking && (now - lastSeekTimestamp > 600L)) {
                        val time = mediaPlayer.time.coerceAtLeast(0L)
                        if (isBuffering && mediaPlayer.isPlaying) {
                            isBuffering = false
                        }
                        currentPositionMs = time
                        onPositionUpdate(time, totalDurationMs)
                    }
                }
                MediaPlayer.Event.EncounteredError -> {
                    isPlaying = false
                    isBuffering = false
                    StreamXPlayerLogger.logError("LibVLC EncounteredError for source: ${selectedSource?.id}")
                    if (retryCount < 2 && selectedSource != null) {
                        retryCount++
                        prepareAndPlaySource(selectedSource!!, currentPositionMs)
                    } else {
                        attemptSourceFallback("Native player encountered a playback error")
                    }
                }
            }
        }
        mediaPlayer.setEventListener(listener)
        onDispose { mediaPlayer.setEventListener(null) }
    }

    // Auto-hide controls after 3 seconds of inactivity
    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying) {
            delay(3000)
            showControls = false
        }
    }

    BackHandler { onClosePlayer() }

    val playerFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        playerFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(playerFocusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyUp) {
                    val keyCode = keyEvent.nativeKeyEvent.keyCode
                    when (keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                        android.view.KeyEvent.KEYCODE_ENTER,
                        android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            if (!areControlsLocked) {
                                if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
                            }
                            true
                        }
                        android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            if (!areControlsLocked && !mediaPlayer.isPlaying) mediaPlayer.play()
                            true
                        }
                        android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            if (!areControlsLocked && mediaPlayer.isPlaying) mediaPlayer.pause()
                            true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_LEFT,
                        android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            if (!areControlsLocked) {
                                showControls = true
                                seekRelative(-10_000L, "-10s")
                            }
                            true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
                        android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            if (!areControlsLocked) {
                                showControls = true
                                seekRelative(10_000L, "+10s")
                            }
                            true
                        }
                        android.view.KeyEvent.KEYCODE_DPAD_UP,
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (!areControlsLocked) {
                                showControls = true
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (!areControlsLocked) {
                            showControls = !showControls
                        }
                    },
                    onDoubleTap = { offset ->
                        if (!areControlsLocked) {
                            val screenWidth = size.width
                            val x = offset.x
                            when {
                                x < screenWidth * 0.33f -> seekRelative(-10_000L, "-10s")
                                x > screenWidth * 0.67f -> seekRelative(10_000L, "+10s")
                                else -> {
                                    if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
                                }
                            }
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                var isDraggingRight = false
                detectDragGestures(
                    onDragStart = { offset ->
                        isDraggingRight = offset.x > size.width / 2
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val delta = -dragAmount.y / 400f
                        if (isDraggingRight) {
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val newVol = (currentVol + (delta * maxVol)).toInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                            gestureOverlayText = "Volume ${(newVol * 100 / maxVol)}%"
                            gestureOverlayKey = System.currentTimeMillis()
                        } else {
                            val win = activity?.window
                            val lp = win?.attributes
                            val currentB = if ((lp?.screenBrightness ?: -1f) < 0) 0.5f else lp!!.screenBrightness
                            val newB = (currentB + delta).coerceIn(0.05f, 1.0f)
                            lp?.screenBrightness = newB
                            win?.attributes = lp
                            gestureOverlayText = "Brightness ${(newB * 100).toInt()}%"
                            gestureOverlayKey = System.currentTimeMillis()
                        }
                    }
                )
            }
    ) {
        val scaleFactor = when (currentDisplayMode) {
            VlcDisplayMode.COVER_EDGES -> 1.25f
            VlcDisplayMode.ZOOM -> 1.35f
            VlcDisplayMode.CROP -> 1.45f
            else -> 1.0f
        }

        // LibVLC Surface View
        AndroidView(
            factory = { vlcVideoLayout },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    this.scaleX = scaleFactor
                    this.scaleY = scaleFactor
                }
        )

        // Loading Spinner
        if ((isBuffering || isResolving) && playbackError == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = StreamXAmber, strokeWidth = 3.dp, modifier = Modifier.size(48.dp))
            }
        }

        // Actionable Error Overlay
        if (playbackError != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xEE000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text("Playback Error", color = StreamXRed, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(playbackError!!, color = StreamXTextSecondary, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.height(20.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            color = StreamXAmber,
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.clickable {
                                playbackError = null
                                selectedSource?.let { prepareAndPlaySource(it, currentPositionMs) }
                            }
                        ) {
                            Text(
                                text = "Retry Current Stream",
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }

                        if (resolvedSources.size > 1) {
                            Surface(
                                color = Color(0x33FFFFFF),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                                modifier = Modifier.clickable { showSourceSelectionSheet = true }
                            ) {
                                Text(
                                    text = "Switch Source",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }

                        Surface(
                            color = Color(0x33FFFFFF),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                            modifier = Modifier.clickable {
                                coroutineScope.launch {
                                    isResolving = true
                                    val res = onResolveSources()
                                    isResolving = false
                                    res.onSuccess { newSources ->
                                        if (newSources.isNotEmpty()) {
                                            resolvedSources = newSources
                                            attemptedSourceIds.clear()
                                            selectedSource = selectIntelligentInitialSource(newSources)
                                            playbackError = null
                                        }
                                    }
                                }
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Refresh Links",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Gesture Overlay Feedback
        AnimatedVisibility(
            visible = gestureOverlayText != null,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                color = Color(0xDD14101A),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0x33FFFFFF))
            ) {
                Text(
                    text = gestureOverlayText ?: "",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }

        // Player Controls Overlay
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Gradient Scrim
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                )
                // Bottom Gradient Scrim
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                )

                // TOP BAR
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .align(Alignment.TopStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0x44000000))
                            .clickable { onClosePlayer() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mediaTitle,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val epSubtitle = if (episode.seasonNumber > 0 && episode.episodeNumber > 0) {
                            "S${episode.seasonNumber}:E${episode.episodeNumber} • ${episode.title}"
                        } else {
                            episode.title
                        }
                        Text(
                            text = epSubtitle,
                            color = StreamXTextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Settings Gear Button
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0x44000000))
                            .clickable { showSettingsSheet = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // CENTER CONTROLS
                if (!areControlsLocked) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Rewind 10s
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0x44000000))
                                .clickable { seekRelative(-10_000L, "-10s") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Rewind 10s",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        // Play / Pause Button
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(StreamXAmber)
                                .clickable {
                                    if (mediaPlayer.isPlaying) mediaPlayer.pause() else mediaPlayer.play()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        // Forward 10s
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0x44000000))
                                .clickable { seekRelative(10_000L, "+10s") },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Forward 10s",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }

                // BOTTOM CONTROLS
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    // Floating Thumbnail Preview Overlay
                    if (isDraggingSlider) {
                        val activePos = sliderPositionMs
                        val sliderFraction = if (totalDurationMs > 0) {
                            (activePos.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(bottom = 6.dp)
                        ) {
                            val offsetBias = ((sliderFraction * 2f) - 1f).coerceIn(-0.85f, 0.85f)
                            Surface(
                                color = Color(0xEE14101A),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color.White),
                                shadowElevation = 12.dp,
                                modifier = Modifier.align(BiasAlignment(horizontalBias = offsetBias, verticalBias = 0f))
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(4.dp)
                                ) {
                                    val bitmap = previewFrameBitmap
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap.asImageBitmap(),
                                            contentDescription = "Seek Preview",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .width(140.dp)
                                                .height(78.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    }
                                    Text(
                                        text = formatDuration(sliderPositionMs),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Minimal Premium Seekbar
                    StreamXMinimalSeekbar(
                        positionMs = currentPositionMs,
                        durationMs = totalDurationMs,
                        isDragging = isDraggingSlider,
                        onSeekStarted = { isDraggingSlider = true },
                        onSeekProgress = { targetMs -> sliderPositionMs = targetMs },
                        onSeekFinished = { targetMs ->
                            if (totalDurationMs > 0) {
                                performSeek(targetMs)
                            }
                            isDraggingSlider = false
                        },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )

                    // Action buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            IconButton(
                                onClick = { areControlsLocked = !areControlsLocked },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (areControlsLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = "Lock controls",
                                    tint = if (areControlsLocked) StreamXAmber else Color(0xAAFFFFFF),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            // Aspect Ratio Toggle Button
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x33FFFFFF))
                                    .clickable {
                                        currentDisplayMode = when (currentDisplayMode) {
                                            VlcDisplayMode.FIT -> VlcDisplayMode.COVER_EDGES
                                            VlcDisplayMode.COVER_EDGES -> VlcDisplayMode.ZOOM
                                            VlcDisplayMode.ZOOM -> VlcDisplayMode.CROP
                                            else -> VlcDisplayMode.FIT
                                        }
                                        mediaPlayer.aspectRatio = null
                                        gestureOverlayText = currentDisplayMode.label
                                        gestureOverlayKey = System.currentTimeMillis()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AspectRatio,
                                    contentDescription = "Aspect ratio",
                                    tint = StreamXAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            // Subtitle Toggle Button
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (mediaPlayer.spuTrack != -1) StreamXAmber.copy(alpha = 0.3f) else Color(0x33FFFFFF))
                                    .clickable {
                                        val spuTracks = mediaPlayer.spuTracks
                                        val currentSpu = mediaPlayer.spuTrack
                                        if (currentSpu != -1) {
                                            mediaPlayer.spuTrack = -1
                                            gestureOverlayText = "Subtitles Off"
                                        } else {
                                            val firstTrack = spuTracks?.firstOrNull { it.id != -1 }
                                            if (firstTrack != null) {
                                                mediaPlayer.spuTrack = firstTrack.id
                                                gestureOverlayText = "Subtitles On (${firstTrack.name})"
                                            } else {
                                                gestureOverlayText = "No Subtitles Available"
                                            }
                                        }
                                        gestureOverlayKey = System.currentTimeMillis()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ClosedCaption,
                                    contentDescription = "Closed Captions",
                                    tint = if (mediaPlayer.spuTrack != -1) StreamXAmber else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        val currentIndex = allEpisodes.indexOfFirst { it.id == episode.id }
                        val nextEpisode = if (currentIndex >= 0 && currentIndex + 1 < allEpisodes.size) {
                            allEpisodes[currentIndex + 1]
                        } else null

                        if (nextEpisode != null) {
                            Surface(
                                color = StreamXAmber.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(0.5.dp, StreamXAmber.copy(alpha = 0.6f)),
                                modifier = Modifier.clickable { onNextEpisode(nextEpisode) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = "Next Ep",
                                        color = StreamXAmber,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = "Next episode",
                                        tint = StreamXAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // IN-PLAYER SETTINGS PANEL (BOTTOM SHEET)
    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = Color(0xFF14101A)
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Player Controls & Settings",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                // DISPLAY / ASPECT RATIO
                Text("DISPLAY / ASPECT RATIO", color = StreamXAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                VlcDisplayMode.entries.forEach { mode ->
                    PickerRow(
                        label = mode.label,
                        selected = currentDisplayMode == mode,
                        onClick = {
                            currentDisplayMode = mode
                            mediaPlayer.aspectRatio = null
                            showSettingsSheet = false
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // PLAYBACK & QUALITY
                Text("PLAYBACK & QUALITY", color = StreamXAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))

                PickerRow(
                    label = "Restart Playback",
                    selected = false,
                    onClick = {
                        performSeek(0L)
                        showSettingsSheet = false
                    }
                )

                resolvedSources.forEach { source ->
                    PickerRow(
                        label = "Quality: ${source.quality} • ${source.name}",
                        selected = selectedSource?.id == source.id,
                        onClick = {
                            selectedSource = source
                            playbackError = null
                            showSettingsSheet = false
                        }
                    )
                }

                // AUDIO TRACKS
                Spacer(modifier = Modifier.height(16.dp))
                Text("AUDIO TRACKS", color = StreamXAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))

                if (availableAudioTracks.isNotEmpty()) {
                    availableAudioTracks.forEach { track ->
                        PickerRow(
                            label = track.name,
                            selected = mediaPlayer.audioTrack == track.id,
                            onClick = {
                                mediaPlayer.audioTrack = track.id
                                gestureOverlayText = "Audio: ${track.name}"
                                gestureOverlayKey = System.currentTimeMillis()
                                showSettingsSheet = false
                            }
                        )
                    }
                } else {
                    Text("Standard Audio Track", color = StreamXTextMuted, fontSize = 13.sp)
                }

                // SUBTITLE TRACKS
                Spacer(modifier = Modifier.height(16.dp))
                Text("SUBTITLE TRACKS", color = StreamXAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))

                if (availableSubtitleTracks.isNotEmpty()) {
                    availableSubtitleTracks.forEach { track ->
                        PickerRow(
                            label = track.name,
                            selected = mediaPlayer.spuTrack == track.id,
                            onClick = {
                                mediaPlayer.spuTrack = track.id
                                gestureOverlayText = "Subtitle: ${track.name}"
                                gestureOverlayKey = System.currentTimeMillis()
                                showSettingsSheet = false
                            }
                        )
                    }
                } else {
                    Text("No Subtitles Available", color = StreamXTextMuted, fontSize = 13.sp)
                }

                // PLAYBACK SPEED
                Spacer(modifier = Modifier.height(16.dp))
                Text("PLAYBACK SPEED", color = StreamXAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { speed ->
                    PickerRow(
                        label = if (speed == 1.0f) "1.0x (Normal)" else "${speed}x",
                        selected = currentSpeed == speed,
                        onClick = {
                            currentSpeed = speed
                            mediaPlayer.rate = speed
                            gestureOverlayText = "Speed: ${speed}x"
                            gestureOverlayKey = System.currentTimeMillis()
                            showSettingsSheet = false
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // SOURCE SELECTION SHEET
    if (showSourceSelectionSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSourceSelectionSheet = false },
            containerColor = Color(0xFF14101A)
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Select Stream Source",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Spacer(modifier = Modifier.height(16.dp))

                resolvedSources.forEach { source ->
                    PickerRow(
                        label = "Quality: ${source.quality} • ${source.name} [${source.format}]",
                        selected = selectedSource?.id == source.id,
                        onClick = {
                            selectedSource = source
                            playbackError = null
                            showSourceSelectionSheet = false
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PickerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (selected) StreamXAmber else StreamXTextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            fontSize = 14.sp
        )
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = StreamXAmber, modifier = Modifier.size(18.dp))
        }
    }
}

private fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val hours = minutes / 60
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes % 60, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * Minimal Premium Cinematic Seekbar Component for StreamX.
 *
 * Design: Extremely thin 3.dp track with rounded edges, glowing StreamX Amber active progress line,
 * minimal circular thumb indicator, smooth dynamic thumbnail preview overlay, and high-contrast typography.
 */
@Composable
fun StreamXMinimalSeekbar(
    positionMs: Long,
    durationMs: Long,
    isDragging: Boolean,
    onSeekStarted: () -> Unit,
    onSeekProgress: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var touchFraction by remember { mutableFloatStateOf(0f) }
    val currentFraction = if (isDragging) touchFraction else {
        if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(durationMs) {
                    detectTapGestures(
                        onPress = { offset ->
                            if (durationMs > 0) {
                                onSeekStarted()
                                val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                touchFraction = fraction
                                val target = (fraction * durationMs).toLong()
                                onSeekProgress(target)
                                onSeekFinished(target)
                            }
                        }
                    )
                }
                .pointerInput(durationMs) {
                    var isDragStarted = false
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (durationMs > 0) {
                                isDragStarted = true
                                onSeekStarted()
                                val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                touchFraction = fraction
                                onSeekProgress((fraction * durationMs).toLong())
                            }
                        },
                        onDrag = { change, _ ->
                            if (durationMs > 0) {
                                change.consume()
                                val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                touchFraction = fraction
                                onSeekProgress((fraction * durationMs).toLong())
                            }
                        },
                        onDragEnd = {
                            if (isDragStarted && durationMs > 0) {
                                onSeekFinished((touchFraction * durationMs).toLong())
                                isDragStarted = false
                            }
                        },
                        onDragCancel = {
                            if (isDragStarted && durationMs > 0) {
                                onSeekFinished((touchFraction * durationMs).toLong())
                                isDragStarted = false
                            }
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Background Thin Track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Color(0x33FFFFFF))
            )

            // Active Progress Track with StreamX Amber Gradient
            Box(
                modifier = Modifier
                    .fillMaxWidth(currentFraction)
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(Brush.horizontalGradient(listOf(StreamXAmber, Color(0xFFFFD54F))))
            )

            // Minimal Thumb Indicator
            Box(
                modifier = Modifier
                    .align(BiasAlignment(horizontalBias = (currentFraction * 2f) - 1f, verticalBias = 0f))
                    .size(if (isDragging) 12.dp else 8.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }

        // Sleek Minimal Timestamps Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val displayPos = if (isDragging) (touchFraction * durationMs).toLong() else positionMs
            Text(
                text = formatDuration(displayPos),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = formatDuration(durationMs),
                color = StreamXTextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
