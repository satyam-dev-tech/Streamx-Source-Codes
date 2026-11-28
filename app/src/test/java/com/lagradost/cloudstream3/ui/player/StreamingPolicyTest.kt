package com.lagradost.cloudstream3.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingPolicyTest {
    @Test
    fun selectsDistinctWifiAndMobileBufferTargets() {
        assertEquals(StreamBuffer(15_000, 50_000, 2_000, 3_000), streamBuffer(false, 0))
        assertEquals(StreamBuffer(30_000, 60_000, 3_000, 5_000), streamBuffer(true, 0))
    }

    @Test
    fun respectsCustomMaximumWithoutInvalidMedia3Thresholds() {
        assertEquals(StreamBuffer(20_000, 20_000, 3_000, 5_000), streamBuffer(true, 20_000))
        assertEquals(StreamBuffer(5_000, 5_000, 3_000, 5_000), streamBuffer(true, 1_000))
        assertEquals(Int.MAX_VALUE, streamBuffer(false, Long.MAX_VALUE).maximum)
    }
}
