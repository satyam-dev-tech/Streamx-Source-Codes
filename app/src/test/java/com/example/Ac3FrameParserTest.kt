package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Ac3FrameParserTest {

    private fun isAc3Syncword(b0: Byte, b1: Byte): Boolean {
        return (b0.toInt() and 0xFF) == 0x0B && (b1.toInt() and 0xFF) == 0x77
    }

    private fun parseAc3SampleRate(fscod: Int): Int {
        return when (fscod) {
            0 -> 48000
            1 -> 44100
            2 -> 32000
            else -> 48000
        }
    }

    private fun downmix51ToStereo(
        l: Float, r: Float, c: Float, lfe: Float, ls: Float, rs: Float
    ): Pair<Float, Float> {
        val centerGain = 0.707f
        val surroundGain = 0.5f
        val leftOut = (l + c * centerGain + ls * surroundGain).coerceIn(-1.0f, 1.0f)
        val rightOut = (r + c * centerGain + rs * surroundGain).coerceIn(-1.0f, 1.0f)
        return Pair(leftOut, rightOut)
    }

    @Test
    fun testSyncwordDetection() {
        assertTrue(isAc3Syncword(0x0B.toByte(), 0x77.toByte()))
    }

    @Test
    fun testSampleRateParsing() {
        assertEquals(48000, parseAc3SampleRate(0))
        assertEquals(44100, parseAc3SampleRate(1))
        assertEquals(32000, parseAc3SampleRate(2))
    }

    @Test
    fun testDownmixMath() {
        val (left, right) = downmix51ToStereo(0.5f, 0.5f, 0.4f, 0.1f, 0.2f, 0.2f)
        assertTrue(left > 0.5f)
        assertTrue(right > 0.5f)
        assertTrue(left <= 1.0f)
        assertTrue(right <= 1.0f)
    }
}
