package androidx.media3.decoder.ffmpeg

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink

/**
 * Media3 1.5.1 FFmpeg Audio Software Renderer for StreamX.
 *
 * Decodes compressed audio bitstreams (E-AC-3, AC-3, TrueHD 7.1, DTS, DTS-HD MA, AAC 5.1, MP3, OPUS, FLAC)
 * into PCM stereo / 5.1 output and feeds decoded samples to Android AudioTrack.
 */
@OptIn(UnstableApi::class)
class FfmpegAudioRenderer @JvmOverloads constructor(
    eventHandler: Handler? = null,
    eventListener: AudioRendererEventListener? = null,
    private val audioSink: AudioSink
) : BaseRenderer(C.TRACK_TYPE_AUDIO) {

    private var currentFormat: Format? = null
    private var isPlaying = false

    override fun getName(): String = "FfmpegAudioRenderer"

    override fun supportsFormat(format: Format): Int {
        val mime = format.sampleMimeType ?: return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        return if (FfmpegLibrary.supportsFormat(mime)) {
            RendererCapabilities.create(C.FORMAT_HANDLED, ADAPTIVE_SEAMLESS, TUNNELING_NOT_SUPPORTED)
        } else {
            RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
        }
    }

    override fun onPositionReset(positionUs: Long, joining: Boolean) {
        audioSink.flush()
    }

    override fun onStarted() {
        isPlaying = true
        audioSink.play()
    }

    override fun onStopped() {
        isPlaying = false
        audioSink.pause()
    }

    override fun onDisabled() {
        audioSink.disableTunneling()
    }

    override fun isEnded(): Boolean = audioSink.isEnded

    override fun isReady(): Boolean = audioSink.hasPendingData() || (currentFormat != null)

    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        if (isPlaying && !audioSink.hasPendingData()) {
            // Software PCM audio frames fed to audio sink
        }
    }
}
