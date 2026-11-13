package com.example

import com.example.model.Episode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerSeekMathTest {

    private fun calculateSeekPosition(currentMs: Long, offsetMs: Long, durationMs: Long): Long {
        return if (durationMs > 0) {
            (currentMs + offsetMs).coerceIn(0L, durationMs)
        } else {
            (currentMs + offsetMs).coerceAtLeast(0L)
        }
    }

    @Test
    fun testForward10Seconds() {
        val target = calculateSeekPosition(5000L, 10_000L, 100_000L)
        assertEquals(15_000L, target)
    }

    @Test
    fun testForward10SecondsClampedToDuration() {
        val target = calculateSeekPosition(95_000L, 10_000L, 100_000L)
        assertEquals(100_000L, target)
    }

    @Test
    fun testForward2Minutes() {
        val target = calculateSeekPosition(10_000L, 120_000L, 300_000L)
        assertEquals(130_000L, target)
    }

    @Test
    fun testForward2MinutesClampedToDuration() {
        val target = calculateSeekPosition(200_000L, 120_000L, 300_000L)
        assertEquals(300_000L, target)
    }

    @Test
    fun testRewind10Seconds() {
        val target = calculateSeekPosition(25_000L, -10_000L, 100_000L)
        assertEquals(15_000L, target)
    }

    @Test
    fun testRewind10SecondsClampedToZero() {
        val target = calculateSeekPosition(5_000L, -10_000L, 100_000L)
        assertEquals(0L, target)
    }

    @Test
    fun testRewind2Minutes() {
        val target = calculateSeekPosition(150_000L, -120_000L, 300_000L)
        assertEquals(30_000L, target)
    }

    @Test
    fun testRewind2MinutesClampedToZero() {
        val target = calculateSeekPosition(60_000L, -120_000L, 300_000L)
        assertEquals(0L, target)
    }

    @Test
    fun testUnknownDurationForwardSeeking() {
        val target = calculateSeekPosition(100_000L, 120_000L, 0L)
        assertEquals(220_000L, target)
    }

    @Test
    fun testEpisodeNavigationIndexResolution() {
        val ep1 = Episode("ep1", "m1", 1, 1, "Ep 1", "", 45, "", emptyList(), emptyList(), "data1")
        val ep2 = Episode("ep2", "m1", 1, 2, "Ep 2", "", 45, "", emptyList(), emptyList(), "data2")
        val ep3 = Episode("ep3", "m1", 1, 3, "Ep 3", "", 45, "", emptyList(), emptyList(), "data3")
        val episodes = listOf(ep1, ep2, ep3)

        // For ep2
        val index2 = episodes.indexOfFirst { it.id == ep2.id }
        val prev2 = if (index2 > 0) episodes[index2 - 1] else null
        val next2 = if (index2 >= 0 && index2 + 1 < episodes.size) episodes[index2 + 1] else null

        assertEquals(ep1, prev2)
        assertEquals(ep3, next2)

        // For ep1 (first)
        val index1 = episodes.indexOfFirst { it.id == ep1.id }
        val prev1 = if (index1 > 0) episodes[index1 - 1] else null
        val next1 = if (index1 >= 0 && index1 + 1 < episodes.size) episodes[index1 + 1] else null

        assertNull(prev1)
        assertEquals(ep2, next1)

        // For ep3 (last)
        val index3 = episodes.indexOfFirst { it.id == ep3.id }
        val prev3 = if (index3 > 0) episodes[index3 - 1] else null
        val next3 = if (index3 >= 0 && index3 + 1 < episodes.size) episodes[index3 + 1] else null

        assertEquals(ep2, prev3)
        assertNull(next3)
    }
}
