package com.lagradost.cloudstream3.ui.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamXSplashTimelineTest {
    private val timeline = StreamXSplashTimeline

    @Test
    fun streamLettersStaggerAndStayRevealed() {
        for (index in 0..5) {
            val onset = 110f + 110f * index
            assertEquals(0f, timeline.letter(onset, index), 0f)
            assertTrue(timeline.letter(onset + 1f, index) > 0f)
            assertEquals(1f, timeline.letter(onset + 230f, index), 0f)
            assertEquals(1f, timeline.letter(timeline.duration, index), 0f)
        }
    }

    @Test
    fun ribbonsFinishBeforeTheWordmarkAccentAndFade() {
        assertEquals(1f, timeline.letter(970f, 5), 0f)
        assertTrue(timeline.purpleRibbon(1_200f) in 0.01f..0.99f)
        assertEquals(0f, timeline.silverRibbon(1_405f), 0f)
        assertEquals(1f, timeline.purpleRibbon(1_460f), 0f)
        assertEquals(1f, timeline.silverRibbon(2_020f), 0f)
        assertEquals(0f, timeline.letter(2_020f, 6), 0f)
        assertEquals(1f, timeline.letter(2_260f, 6), 0f)
        assertTrue(timeline.reflection(2_400f) in 0.01f..0.99f)
        assertEquals(0f, timeline.fade(2_660f), 0f)
        assertEquals(1f, timeline.fade(timeline.duration), 0f)
    }
}
