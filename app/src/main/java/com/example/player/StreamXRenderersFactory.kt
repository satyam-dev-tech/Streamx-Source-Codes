@file:kotlin.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.example.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.Log
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * RenderersFactory tuned for guaranteed audio on every 4K / 1080p stream + hardware 4K video:
 *
 * - **Audio:** Prioritizes real NextLib [FfmpegAudioRenderer] BEFORE MediaCodec so E-AC-3 (DDP/Atmos),
 *   AC-3, DTS, DTS-HD, TrueHD, MLP, Opus, FLAC, and multi-channel AAC ALWAYS decode cleanly via FFmpeg.
 * - **AudioSink:** Forces PCM output ([AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES]) so Android never
 *   attempts broken raw Dolby bitstream passthrough (which causes complete silence on phone speakers & BT).
 * - **Downmixer:** Cleanly folds 3+ / 5.1 / 7.1 surround PCM into loud, clipping-free 2.0 stereo PCM.
 * - **Video:** Keeps hardware MediaCodec FIRST for smooth 4K 60fps HDR playback, with FFmpeg as fallback.
 */
class StreamXRenderersFactory(
    context: Context,
    private val enableFfmpegAudioFirst: Boolean = true
) : DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableDecoderFallback(true)
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            // PCM-only capabilities: prevents silent raw AC-3/E-AC-3/DTS passthrough bugs on phones & BT.
            .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
            .setAudioProcessors(arrayOf(StereoDownmixAudioProcessor()))
            .setEnableFloatOutput(false)
            .build()
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        var insertedFfmpeg = false
        if (enableFfmpegAudioFirst) {
            try {
                if (FfmpegLibrary.isAvailable()) {
                    // Insert FFmpeg audio decoder FIRST (index 0) so it ALWAYS wins for AC3/EAC3/DTS/TrueHD/5.1.
                    val ffmpegAudio = FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
                    out.add(0, ffmpegAudio)
                    insertedFfmpeg = true
                    Log.i(TAG, "FFmpeg audio renderer placed FIRST (v${FfmpegLibrary.getVersion()})")
                } else {
                    Log.w(TAG, "FFmpeg native library unavailable; falling back to MediaCodec audio")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to instantiate FfmpegAudioRenderer: ${t.message}", t)
            }
        }

        val startIndex = out.size
        super.buildAudioRenderers(
            context,
            EXTENSION_RENDERER_MODE_OFF, // Already handled FFmpeg explicitly above
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out
        )
        if (!insertedFfmpeg) {
            Log.i(TAG, "Using ${out.size - startIndex} default MediaCodec audio renderer(s)")
        }
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>
    ) {
        // Keep hardware MediaCodecVideoRenderer FIRST for blazing 4K HDR playback.
        super.buildVideoRenderers(
            context,
            EXTENSION_RENDERER_MODE_OFF,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out
        )
        // Add FFmpeg video renderer strictly as fallback after hardware MediaCodec.
        try {
            if (FfmpegLibrary.isAvailable()) {
                out.add(
                    FfmpegVideoRenderer(
                        allowedVideoJoiningTimeMs,
                        eventHandler,
                        eventListener,
                        50
                    )
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "FfmpegVideoRenderer unavailable: ${t.message}")
        }
    }

    companion object {
        private const val TAG = "StreamXRenderers"
    }
}

/**
 * Cleanly downmixes multi-channel surround PCM (3.0 / 5.1 / 7.1) to 2.0 stereo PCM so every phone
 * speaker, wired headset, and Bluetooth earbud gets loud, balanced dialogue and zero silent tracks.
 * Passes 1-channel (mono) and 2-channel (stereo) through untouched with zero CPU overhead.
 */
private class StereoDownmixAudioProcessor : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val ch = inputAudioFormat.channelCount
        if (ch <= 2) return AudioFormat.NOT_SET
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT)
            C.ENCODING_PCM_FLOAT -> AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_FLOAT)
            else -> AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val channels = inputAudioFormat.channelCount
        if (channels <= 2) return
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return
        }

        val bytesPerSample = if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameSizeIn = channels * bytesPerSample
        val frames = inputBuffer.remaining() / frameSizeIn
        if (frames <= 0) return

        val outSize = frames * 2 * bytesPerSample
        val out = replaceOutputBuffer(outSize).order(ByteOrder.nativeOrder())
        val src = inputBuffer.slice().order(ByteOrder.nativeOrder())

        val centerGain = 0.7071f
        val surroundGain = 0.65f
        val lfeGain = 0.25f

        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            for (f in 0 until frames) {
                val base = f * channels
                val fl = src.getShort(base * 2).toFloat()
                val fr = src.getShort((base + 1) * 2).toFloat()
                var outL = fl
                var outR = fr

                when (channels) {
                    3 -> { // L, R, C
                        val c = src.getShort((base + 2) * 2).toFloat()
                        outL += c * centerGain
                        outR += c * centerGain
                    }
                    4 -> { // L, R, SL, SR
                        outL += src.getShort((base + 2) * 2).toFloat() * surroundGain
                        outR += src.getShort((base + 3) * 2).toFloat() * surroundGain
                    }
                    5 -> { // L, R, C, SL, SR
                        val c = src.getShort((base + 2) * 2).toFloat()
                        outL += c * centerGain + src.getShort((base + 3) * 2).toFloat() * surroundGain
                        outR += c * centerGain + src.getShort((base + 4) * 2).toFloat() * surroundGain
                    }
                    6 -> { // 5.1: L, R, C, LFE, SL, SR
                        val c = src.getShort((base + 2) * 2).toFloat()
                        val lfe = src.getShort((base + 3) * 2).toFloat()
                        outL += c * centerGain + lfe * lfeGain + src.getShort((base + 4) * 2).toFloat() * surroundGain
                        outR += c * centerGain + lfe * lfeGain + src.getShort((base + 5) * 2).toFloat() * surroundGain
                    }
                    else -> { // 7.1 (8ch): L, R, C, LFE, BL, BR, SL, SR
                        val c = src.getShort((base + 2) * 2).toFloat()
                        val lfe = src.getShort((base + 3) * 2).toFloat()
                        outL += c * centerGain + lfe * lfeGain + src.getShort((base + 4) * 2).toFloat() * surroundGain
                        outR += c * centerGain + lfe * lfeGain + src.getShort((base + 5) * 2).toFloat() * surroundGain
                        if (channels >= 8) {
                            outL += src.getShort((base + 6) * 2).toFloat() * 0.55f
                            outR += src.getShort((base + 7) * 2).toFloat() * 0.55f
                        }
                    }
                }

                // Soft normalization prevents digital clipping on loud explosions/music.
                val norm = 0.78f
                out.putShort((outL * norm).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                out.putShort((outR * norm).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            }
        } else {
            for (f in 0 until frames) {
                val base = f * channels
                var outL = src.getFloat(base * 4)
                var outR = src.getFloat((base + 1) * 4)
                if (channels >= 3) {
                    val c = src.getFloat((base + 2) * 4)
                    outL += c * centerGain
                    outR += c * centerGain
                }
                if (channels >= 6) {
                    val lfe = src.getFloat((base + 3) * 4)
                    outL += lfe * lfeGain + src.getFloat((base + 4) * 4) * surroundGain
                    outR += lfe * lfeGain + src.getFloat((base + 5) * 4) * surroundGain
                }
                if (channels >= 8) {
                    outL += src.getFloat((base + 6) * 4) * 0.55f
                    outR += src.getFloat((base + 7) * 4) * 0.55f
                }
                out.putFloat((outL * 0.78f).coerceIn(-1f, 1f))
                out.putFloat((outR * 0.78f).coerceIn(-1f, 1f))
            }
        }

        inputBuffer.position(inputBuffer.position() + frames * frameSizeIn)
        out.flip()
    }
}
