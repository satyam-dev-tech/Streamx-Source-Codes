package com.lagradost.cloudstream3.ui.glass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveNavScrollTest {
    @Test
    fun collapsesAndExpandsOnlyAfterDirectionThreshold() {
        val scroll = AdaptiveNavScroll(34f, 30f)
        assertFalse(scroll.accept(20f, false))
        assertFalse(scroll.accept(-2f, false))
        assertFalse(scroll.accept(20f, false))
        assertTrue(scroll.accept(14f, false))
        assertTrue(scroll.compact)
        assertFalse(scroll.accept(-29f, false))
        assertTrue(scroll.accept(-1f, false))
        assertFalse(scroll.compact)
    }

    @Test
    fun topExpandsAndGesturesCannotAccumulatePastRelease() {
        val scroll = AdaptiveNavScroll(34f, 30f)
        assertFalse(scroll.accept(30f, false))
        scroll.finishGesture()
        assertFalse(scroll.accept(10f, false))
        assertTrue(scroll.accept(24f, false))
        assertTrue(scroll.accept(0f, true))
        assertFalse(scroll.compact)
    }
}
