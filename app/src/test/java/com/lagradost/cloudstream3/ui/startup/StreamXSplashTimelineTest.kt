package com.lagradost.cloudstream3.ui.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamXSplashTimelineTest {
    private val timeline = StreamXSplashTimeline

    @Test
    fun streamLettersStaggerAndStayRevealed() {
        for (index in 0..5) {
            val onset = 1_100f + 48f * index
            assertEquals(0f, timeline.letter(onset, index), 0f)
            assertTrue(timeline.letter(onset + 1f, index) > 0f)
            assertEquals(1f, timeline.letter(onset + 150f, index), 0f)
            assertEquals(1f, timeline.letter(timeline.duration, index), 0f)
        }
    }

    @Test
    fun ribbonsFinishBeforeTheWordmarkAccentAndFade() {
        assertEquals(0f, timeline.silverRibbon(0f), 0f)
        assertTrue(timeline.silverRibbon(250f) in 0.01f..0.99f)
        assertEquals(0f, timeline.purpleRibbon(475f), 0f)
        assertTrue(timeline.purpleRibbon(700f) in 0.01f..0.99f)
        assertEquals(1f, timeline.purpleRibbon(1_100f), 0f)
        assertEquals(0f, timeline.letter(1_410f, 6), 0f)
        assertEquals(1f, timeline.letter(1_560f, 6), 0f)
        assertTrue(timeline.tagline(1_700f) in 0.01f..0.99f)
        assertEquals(0f, timeline.fade(2_070f), 0f)
        assertEquals(1f, timeline.fade(timeline.duration), 0f)
    }
}
