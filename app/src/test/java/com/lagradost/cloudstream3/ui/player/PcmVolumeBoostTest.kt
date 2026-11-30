package com.lagradost.cloudstream3.ui.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PcmVolumeBoostTest {
    @Test
    fun normalVolumeIsUnchangedAndQuietAudioRampsToDoubleAmplitude() {
        val processor = processor(1)
        assertEquals(4_000, render(processor, 4_000).single())
        processor.boostEnabled = true
        assertTrue(render(processor, 4_000).single() in 7_980..8_000)
        processor.boostEnabled = false
        assertTrue(render(processor, 4_000).single() in 4_000..4_020)
    }

    @Test
    fun stereoPeakLimitingProtectsBothChannelsAndPreservesBalance() {
        val processor = processor(2)
        processor.boostEnabled = true
        val (left, right) = render(processor, 8_000, 24_000)
        assertTrue(right in 31_950..32_120)
        assertTrue(left in 10_650..10_710)
    }

    private fun processor(channels: Int) = DynamicRangeCompressor().apply {
        configure(AudioProcessor.AudioFormat(48_000, channels, C.ENCODING_PCM_16BIT))
    }

    private fun render(processor: DynamicRangeCompressor, vararg samples: Int): List<Int> {
        val input = ByteBuffer.allocateDirect(24_000 * samples.size * 2).order(ByteOrder.nativeOrder())
        repeat(24_000) { for (sample in samples) input.putShort(sample.toShort()) }
        input.flip()
        processor.queueInput(input)
        val output = processor.getOutput().order(ByteOrder.nativeOrder())
        output.position(output.limit() - samples.size * 2)
        return List(samples.size) { output.short.toInt() }
    }
}
