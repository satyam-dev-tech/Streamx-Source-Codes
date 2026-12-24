package com.lagradost.cloudstream3.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong
import okhttp3.Call
import okhttp3.EventListener

internal data class StreamNetwork(val type: String, val cellular: Boolean, val metered: Boolean, val dataSaver: Boolean)

internal fun streamNetwork(context: Context): StreamNetwork {
    val manager = context.getSystemService(ConnectivityManager::class.java)
        ?: return StreamNetwork("Unknown", false, true, false)
    val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
    val cellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val type = when {
        capabilities == null -> "Offline"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        cellular -> "Cellular"
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "Other"
    }
    val metered = manager.isActiveNetworkMetered
    val restricted = android.os.Build.VERSION.SDK_INT >= 24 &&
        manager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    return StreamNetwork(type, cellular, metered, restricted && metered)
}

internal fun httpStatus(error: Throwable): Int? =
    generateSequence(error) { it.cause }.take(12)
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode

@UnstableApi
internal class StreamLoadErrorPolicy : DefaultLoadErrorHandlingPolicy(3) {
    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val status = httpStatus(info.exception)
        val transient = status in listOf(408, 500, 502, 503, 504) ||
            generateSequence<Throwable>(info.exception) { it.cause }.take(12).any {
                it is SocketTimeoutException || it is ConnectException || it is UnknownHostException
            }
        if (status in listOf(401, 403, 404, 410, 429)) return C.TIME_UNSET
        if (!transient) return super.getRetryDelayMsFor(info)
        return when (info.errorCount) {
            1 -> 750L
            2 -> 1_500L
            3 -> 3_000L
            else -> C.TIME_UNSET
        }
    }
}

/** Session metrics store timings and status codes only. */
@UnstableApi
internal class StreamingSession(
    private val context: Context,
    private val player: ExoPlayer,
    private val bandwidth: DefaultBandwidthMeter,
    private val mode: String,
    private val baseHeight: Int,
    private val dnsMs: AtomicLong?,
) : Player.Listener, AnalyticsListener {
    private val startedAt = SystemClock.elapsedRealtime()
    private var startupMs: Long? = null
    private var bufferStartedAt: Long? = null
    private var readyAt = 0L
    private var seeking = false
    private var lastStallAt = 0L
    private var recentStalls = 0
    private var stallCount = 0
    private var bufferMs = 0L
    private var dropped = 0
    private var errors = 0
    private var lastHttp: Int? = null
    private var stabilityCap = Int.MAX_VALUE
    var manualSelection = false
        private set
    private val handler = Handler(player.applicationLooper)
    private val qualityUpdate = object : Runnable {
        override fun run() {
            applyQuality()
            handler.postDelayed(this, 5_000)
        }
    }

    init {
        player.addListener(this)
        player.addAnalyticsListener(this)
        applyQuality()
        handler.postDelayed(qualityUpdate, 5_000)
    }

    @SuppressLint("UnsafeOptInUsageError")
    fun applyQuality() {
        val params = player.trackSelectionParameters
        if (manualSelection || params.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }) return

        val now = SystemClock.elapsedRealtime()
        if (stabilityCap != Int.MAX_VALUE && readyAt > 0 && now - readyAt >= 45_000 && now - lastStallAt >= 45_000) {
            stabilityCap = if (player.isPlaying) recoveredBitrate(stabilityCap, bandwidth.bitrateEstimate)
                else stabilityCap
            readyAt = now
            recentStalls = 0
        }
        val network = streamNetwork(context)
        val saveData = mode == "data_saver" || network.dataSaver
        val ceiling = when {
            saveData -> 480
            mode == "balanced" -> 1080
            else -> Int.MAX_VALUE
        }
        val bitrate = minOf(if (saveData) 1_500_000 else Int.MAX_VALUE, stabilityCap)
        val height = minOf(ceiling, baseHeight)
        if (params.maxVideoHeight != height || params.maxVideoBitrate != bitrate) {
            player.trackSelectionParameters = params.buildUpon()
                .setMaxVideoSize(Int.MAX_VALUE, height)
                .setMaxVideoBitrate(bitrate)
                .build()
        }
    }

    fun setManualSelection(manual: Boolean) {
        manualSelection = manual
        if (!manual) applyQuality()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
            seeking = true
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        readyAt = if (isPlaying) SystemClock.elapsedRealtime() else 0L
    }

    // Media3 batches callbacks. Inspect the whole batch so a seek cannot count as a network stall.
    override fun onEvents(player: Player, events: Player.Events) {
        val seekInBatch = seeking
        seeking = false
        if (!events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) return
        val playbackState = player.playbackState
        val now = SystemClock.elapsedRealtime()
        if (playbackState == Player.STATE_BUFFERING) {
            readyAt = 0
            if (countsAsStall(startupMs != null, player.playWhenReady, seekInBatch)) {
                bufferStartedAt = now
                stallCount++
                recentStalls = if (now - lastStallAt <= 45_000) recentStalls + 1 else 1
                lastStallAt = now
                if (recentStalls >= 2 && mode != "high" && player.currentTracks.groups.any {
                        it.type == C.TRACK_TYPE_VIDEO && it.isAdaptiveSupported
                    }
                ) {
                    val estimate = bandwidth.bitrateEstimate
                    val current = this.player.videoFormat?.bitrate?.takeIf { it > 0 }?.toLong() ?: estimate
                    stabilityCap = minOf(stabilityCap, (minOf(current, estimate) * 0.72)
                        .toInt().coerceIn(350_000, 8_000_000))
                    applyQuality()
                }
            }
        } else {
            bufferStartedAt?.let { bufferMs += now - it }
            bufferStartedAt = null
            readyAt = if (player.isPlaying) now else 0
        }
    }

    override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
        if (startupMs == null) startupMs = SystemClock.elapsedRealtime() - startedAt
    }

    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
        dropped += droppedFrames
    }

    override fun onLoadError(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData, error: IOException, wasCanceled: Boolean) {
        if (wasCanceled) return
        httpStatus(error)?.let {
            errors++
            lastHttp = it
        }
    }

    fun summary(): String {
        val format = player.videoFormat
        val state = when (player.playbackState) {
            Player.STATE_BUFFERING -> "Buffering"
            Player.STATE_READY -> if (player.isPlaying) "Playing" else "Ready"
            Player.STATE_ENDED -> "Ended"
            else -> "Idle"
        }
        val buffer = bufferMs + (bufferStartedAt?.let { SystemClock.elapsedRealtime() - it } ?: 0)
        return buildString {
            append("${streamNetwork(context).type} · $state · ${bandwidth.bitrateEstimate / 1000} kbps estimate\n")
            append("${format?.height?.takeIf { it > 0 }?.let { "${it}p" } ?: "—"} · ")
            append("${format?.bitrate?.takeIf { it > 0 }?.let { it / 1000 } ?: "—"} kbps · ")
            append("${player.totalBufferedDuration / 1000}s buffered\n")
            append("Rebuffers $stallCount · ${buffer}ms · Dropped $dropped\n")
            append("HTTP errors $errors (last ${lastHttp ?: "—"}) · Startup ${startupMs ?: "—"} ms")
            dnsMs?.get()?.takeIf { it >= 0 }?.let { append(" · DNS ${it}ms") }
        }
    }

    fun close() {
        handler.removeCallbacks(qualityUpdate)
        player.removeListener(this)
        player.removeAnalyticsListener(this)
    }
}

internal class StreamingDnsTiming(private val elapsed: AtomicLong) : EventListener() {
    private var start = 0L

    override fun dnsStart(call: Call, domainName: String) {
        start = SystemClock.elapsedRealtime()
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<java.net.InetAddress>) {
        elapsed.set(SystemClock.elapsedRealtime() - start)
    }
}
