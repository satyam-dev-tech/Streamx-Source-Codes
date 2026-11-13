package com.example

import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaCodecInspectionTest {

    @Test
    fun inspectEac3Decoders() {
        val decoders = MediaCodecUtil.getDecoderInfos(
            MimeTypes.AUDIO_E_AC3,
            /* secure = */ false,
            /* tunneling = */ false
        )
        println("E-AC3 Decoders count: ${decoders.size}")
        decoders.forEach { info ->
            println("Decoder: ${info.name}, mime: ${info.mimeType}, hardwareAccelerated: ${info.hardwareAccelerated}")
        }
    }
}
