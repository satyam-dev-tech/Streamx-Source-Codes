package com.lagradost.cloudstream3.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveNavGeometryTest {
    @Test
    fun endpointsKeepFiveSlotsAndFadeOnlyLabels() {
        val geometry = AdaptiveNavGeometry()
        geometry.update(336f, 72f, 1f, 5, 0f, 0f)
        val expandedWidth = geometry.right - geometry.left
        val expandedHeight = geometry.bottom - geometry.top
        assertEquals(1f, geometry.labelAlpha, 0f)
        assertTrue(geometry.labelY > geometry.iconY + 12f)

        geometry.update(336f, 72f, 1f, 5, 1f, 0f)
        assertEquals(0f, geometry.labelAlpha, 0f)
        assertEquals((geometry.top + geometry.bottom) / 2, geometry.iconY, 0f)
        assertTrue(geometry.right - geometry.left < expandedWidth)
        assertTrue(geometry.bottom - geometry.top < expandedHeight)
        assertSlots(geometry)
    }

    @Test
    fun intermediateAndReversedFramesAlwaysFitIconsAndTouchTargets() {
        val geometry = AdaptiveNavGeometry()
        for (width in listOf(280f, 336f, 435f)) {
            for (height in listOf(72f, 94f)) {
                for (velocity in listOf(-24f, 0f, 24f)) {
                    for (step in -3..23) {
                        geometry.update(width, height, 1f, 5, step / 20f, velocity)
                        assertSlots(geometry)
                        assertTrue(geometry.iconY - 12 >= geometry.top)
                        assertTrue(geometry.iconY + 12 <= geometry.bottom)
                        assertTrue(geometry.labelAlpha in 0f..1f)
                    }
                }
            }
        }
    }

    private fun assertSlots(geometry: AdaptiveNavGeometry) {
        assertEquals(geometry.left, geometry.slotEdge(0), .001f)
        assertEquals(geometry.right, geometry.slotEdge(5), .001f)
        for (slot in 0..4) {
            assertTrue(geometry.slotEdge(slot + 1) - geometry.slotEdge(slot) >= 47.999f)
        }
    }
}
