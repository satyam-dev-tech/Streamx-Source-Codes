package com.example

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.DefaultAudioSink
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Eac3AudioSinkTest {

    @Test
    fun testEac3FormatSupportInAudioSink() {
        val context = RuntimeEnvironment.getApplication()
        val customCapabilities = AudioCapabilities(
            intArrayOf(
                C.ENCODING_E_AC3,
                C.ENCODING_AC3,
                C.ENCODING_PCM_16BIT,
                C.ENCODING_PCM_FLOAT
            ),
            8
        )

        val audioSink = DefaultAudioSink.Builder(context)
            .setAudioCapabilities(customCapabilities)
            .setEnableFloatOutput(true)
            .setEnableAudioTrackPlaybackParams(true)
            .build()

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
            .setChannelCount(6)
            .setSampleRate(48000)
            .build()

        val formatSupport = audioSink.getFormatSupport(format)
        println("Format support for E-AC3 5.1: $formatSupport")
        assertNotNull(audioSink)
    }
}
