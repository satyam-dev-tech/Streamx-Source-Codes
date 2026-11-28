package com.lagradost.cloudstream3.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturedDeckPolicyTest {
    @Test
    fun wrapsInBothDirections() {
        assertEquals(4, featuredIndex(-1, 5))
        assertEquals(0, featuredIndex(5, 5))
        assertEquals(1, featuredIndex(16, 5))
    }

    @Test
    fun slowShortGesturesSnapBackAndFlingsAdvance() {
        assertEquals(0, featuredSwipeStep(.21f, 0f))
        assertEquals(1, featuredSwipeStep(.40f, 0f))
        assertEquals(-1, featuredSwipeStep(-.40f, 0f))
        assertEquals(1, featuredSwipeStep(.10f, 2f))
        assertEquals(-1, featuredSwipeStep(-.10f, -2f))
    }

    @Test
    fun ambientLightFadesBeforeTheHeroLeavesTheViewport() {
        assertEquals(1f, ambientStrength(0, 0, 500), 0f)
        assertEquals(0f, ambientStrength(0, 500, 500), 0f)
        assertEquals(0f, ambientStrength(1, 0, 500), 0f)
        assertTrue(ambientStrength(0, 499, 500) < .001f)
        for (offset in 1..500) {
            assertTrue(ambientStrength(0, offset, 500) <= ambientStrength(0, offset - 1, 500))
        }
    }
}
