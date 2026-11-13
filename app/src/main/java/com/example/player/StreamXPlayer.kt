package com.example.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.Episode
import com.example.model.StreamSource
import com.example.ui.theme.StreamXAmber
import com.example.ui.theme.StreamXBorder
import com.example.ui.theme.StreamXCyan
import com.example.ui.theme.StreamXDarkBg
import com.example.ui.theme.StreamXRed
import com.example.ui.theme.StreamXSurfaceElevated
import com.example.ui.theme.StreamXTextMuted
import com.example.ui.theme.StreamXTextPrimary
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

private data class VlcTrackInfo(val id: Int, val name: String)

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
 * Ultra-Minimal Premium Gen-Z Cinematic Player powered EXCLUSIVELY by LibVLC internally.
 * 
 * Design: Pure AMOLED Black (#000000), minimal floating controls, 3-second auto-hide,
 * full gesture controls (Volume, Brightness, Seek, Double-Tap), and clean bottom sheet settings.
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
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var resolvedSources by remember(episode.id) { mutableStateOf(sources) }
    var isResolving by remember(episode.id) { mutableStateOf(false) }
    var resolutionError by remember(episode.id) { mutableStateOf<String?>(null) }
    var selectedSource by remember(episode.id, resolvedSources) {
        mutableStateOf(selectIntelligentInitialSource(resolvedSources))
    }

    var isLandscape by remember { mutableStateOf(true) }

    // Automatic Immersive Sticky Fullscreen (Hides Notification & Nav Gesture Bars) & Landscape Orientation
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

    // LibVLC Engine Initialization
    val libVLC = remember {
        val options = ArrayList<String>().apply {
            add("--no-drop-late-frames")
            add("--no-skip-frames")
            add("--rtsp-tcp")
            add("--network-caching=1500")
            add("--file-caching=1500")
            add("--codec=all")
            add(":http-user-agent=StreamX/3.5 (Android; LibVLC)")
        }
        LibVLC(context, options)
    }

    val mediaPlayer = remember { MediaPlayer(libVLC) }
    val vlcVideoLayout = remember { VLCVideoLayout(context) }

    DisposableEffect(mediaPlayer) {
        mediaPlayer.attachViews(vlcVideoLayout, null, true, false)
        onDispose {
            mediaPlayer.stop()
            mediaPlayer.detachViews()
            mediaPlayer.release()
            libVLC.release()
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

    // Asynchronous thumbnail extraction when scrubbing seekbar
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

    fun seekRelative(offsetMs: Long, label: String) {
        val duration = totalDurationMs.coerceAtLeast(0L)
        val current = mediaPlayer.time.coerceAtLeast(0L)
        val target = if (duration > 0) {
            (current + offsetMs).coerceIn(0L, duration)
        } else {
            (current + offsetMs).coerceAtLeast(0L)
        }
        mediaPlayer.time = target
        currentPositionMs = target
        gestureOverlayText = label
        gestureOverlayKey = System.currentTimeMillis()
    }

    LaunchedEffect(gestureOverlayKey) {
        if (gestureOverlayText != null) {
            delay(1200)
            gestureOverlayText = null
        }
    }

    // Settings Sheets
    var showSettingsSheet by remember { mutableStateOf(false) }
    var currentSpeed by remember { mutableFloatStateOf(1.0f) }
    var currentDisplayMode by remember { mutableStateOf(VlcDisplayMode.FIT) }
    var isCaptionsEnabled by remember { mutableStateOf(false) }

    // Load media URL into LibVLC
    LaunchedEffect(selectedSource?.id) {
        val source = selectedSource ?: return@LaunchedEffect
        playbackError = null
        isBuffering = true
        Log.d("StreamXLibVLC", "[LibVLC Init] Loading media URL: '${source.url}'")

        try {
            val media = Media(libVLC, Uri.parse(source.url))
            source.headers.forEach { (k, v) ->
                media.addOption(":http-$k=$v")
            }
            mediaPlayer.media = media
            media.release()
            mediaPlayer.play()
            if (initialPositionMs > 0) {
                mediaPlayer.time = initialPositionMs
            }
        } catch (e: Exception) {
            Log.e("StreamXLibVLC", "[LibVLC ERROR] Failed to load stream: ${e.message}", e)
            playbackError = "LibVLC failed to open stream: ${e.message}"
        }
    }

    // LibVLC MediaPlayer Event Listener with False Buffering Prevention
    DisposableEffect(mediaPlayer) {
        val listener = MediaPlayer.EventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Playing -> {
                    isPlaying = true
                    isBuffering = false
                }
                MediaPlayer.Event.Paused, MediaPlayer.Event.Stopped -> {
                    isPlaying = false
                    isBuffering = false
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
                }
                MediaPlayer.Event.TimeChanged -> {
                    if (isBuffering && mediaPlayer.isPlaying) {
                        isBuffering = false
                    }
                    if (!isDraggingSlider) {
                        currentPositionMs = mediaPlayer.time.coerceAtLeast(0L)
                        onPositionUpdate(currentPositionMs, totalDurationMs)
                    }
                }
                MediaPlayer.Event.EncounteredError -> {
                    isPlaying = false
                    isBuffering = false
                    playbackError = "LibVLC playback error encountered."
                }
            }
        }
        mediaPlayer.setEventListener(listener)
        onDispose { mediaPlayer.setEventListener(null) }
    }

    // Auto-hide controls after 3 seconds of inactivity while playing
    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying) {
            delay(3000)
            showControls = false
        }
    }

    BackHandler { onClosePlayer() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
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
            VlcDisplayMode.COVER_EDGES -> 1.25f  // Uniform proportional scale covering all phone display edges with zero stretching
            VlcDisplayMode.ZOOM -> 1.35f
            VlcDisplayMode.CROP -> 1.45f
            else -> 1.0f
        }

        // LibVLC Render View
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

        // Playback Error State
        if (playbackError != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xEE000000)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text("Playback error", color = StreamXRed, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(playbackError!!, color = StreamXTextSecondary, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        color = StreamXAmber,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable {
                            playbackError = null
                            mediaPlayer.play()
                        }
                    ) {
                        Text(
                            text = "Retry",
                            color = Color.Black,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        // Gesture Overlay Feedback (Brightness / Volume / Seek)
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

        // ULTRA-MINIMAL CINEMATIC PLAYER CONTROLS OVERLAY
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

                // TOP BAR (Top-Left: Back & Title, Top-Right: Settings Gear Icon)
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

                    // Settings Gear Icon on Top-Right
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

                // CENTER CONTROLS (-10s, Large Play/Pause, +10s)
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

                // BOTTOM CONTROLS (Progress bar, Timestamps, Next Episode)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    val activePos = if (isDraggingSlider) sliderPositionMs else currentPositionMs
                    val sliderFraction = if (totalDurationMs > 0) {
                        (activePos.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    // FLOATING PREVIEW OVERLAY FOLLOWING THE SCRUBBED THUMB POSITION DYNAMICALLY
                    if (isDraggingSlider) {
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = formatDuration(activePos),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )

                        Slider(
                            value = sliderFraction,
                            onValueChange = { fraction ->
                                isDraggingSlider = true
                                if (totalDurationMs > 0) {
                                    sliderPositionMs = (fraction * totalDurationMs).toLong()
                                }
                            },
                            onValueChangeFinished = {
                                if (totalDurationMs > 0) {
                                    mediaPlayer.time = sliderPositionMs
                                    currentPositionMs = sliderPositionMs
                                }
                                isDraggingSlider = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color(0x33FFFFFF)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp)
                        )

                        Text(
                            text = formatDuration(totalDurationMs),
                            color = StreamXTextMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // Bottom Row Episode & Lock Controls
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

                            // Individual Direct Aspect Ratio Toggle Button (Fit, Fill, Zoom, Crop)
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

                            // Individual Direct Subtitle / ClosedCaption Button
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (isCaptionsEnabled) StreamXAmber.copy(alpha = 0.3f) else Color(0x33FFFFFF))
                                    .clickable {
                                        isCaptionsEnabled = !isCaptionsEnabled
                                        val spuTracks = mediaPlayer.spuTracks
                                        if (isCaptionsEnabled) {
                                            val validTrack = spuTracks?.firstOrNull { it.id != -1 }
                                            if (validTrack != null) {
                                                mediaPlayer.spuTrack = validTrack.id
                                                gestureOverlayText = "Captions On (${validTrack.name})"
                                            } else {
                                                gestureOverlayText = "Captions Enabled"
                                            }
                                        } else {
                                            mediaPlayer.spuTrack = -1
                                            gestureOverlayText = "Captions Off"
                                        }
                                        gestureOverlayKey = System.currentTimeMillis()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ClosedCaption,
                                    contentDescription = "Closed Captions",
                                    tint = if (isCaptionsEnabled) StreamXAmber else Color.White,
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

    // MINIMAL CLEAN SETTINGS PANEL (BOTTOM SHEET)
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
                    text = "Player Settings",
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
                    label = "Restart / Resume Playback",
                    selected = false,
                    onClick = {
                        mediaPlayer.time = 0L
                        currentPositionMs = 0L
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

                Spacer(modifier = Modifier.height(16.dp))

                // PLAYBACK SPEED
                Text("PLAYBACK SPEED", color = StreamXAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                    PickerRow(
                        label = if (speed == 1.0f) "1.0x (Normal)" else "${speed}x",
                        selected = currentSpeed == speed,
                        onClick = {
                            currentSpeed = speed
                            mediaPlayer.rate = speed
                            showSettingsSheet = false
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
        String.format("%d:%02d:%02d", hours, minutes % 60, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
