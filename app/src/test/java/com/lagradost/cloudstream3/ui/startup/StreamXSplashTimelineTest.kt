package com.lagradost.cloudstream3.ui.startup

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamXSplashTimelineTest {
    @Test fun sequence() = with(StreamXSplashTimeline) {
        for (i in 0..2) {
            assertEquals(1f, piece(200f, i), 0f)
            assertEquals(0f, jump(200f, i), 0f)
            assertEquals(1f, jump(650f, i), 0f)
        }
        assertEquals(1f, assembly(1050f), 0f)
        for (i in 0..5) {
            assertEquals(0f, letter(1050f + 65f * i, i), 0f)
            assertEquals(1f, letter(1550f, i), 0f)
        }
        assertEquals(1f, signature(1850f, 1), 0f)
        assertEquals(0f, fade(2000f), 0f)
        assertEquals(1f, fade(2200f), 0f)
    }
}
