package com.lagradost.cloudstream3.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeVisibilityTest {
    @Test
    fun clearAllHidesLegacyAndAlreadyRunningSessions() {
        val visibility = ResumeVisibility(clearedAt = 3)
        assertFalse(visibility.includes(12, 0))
        assertFalse(visibility.includes(12, 2))
        assertTrue(visibility.includes(12, 3))
    }

    @Test
    fun individualDismissalOnlyAffectsItsTitle() {
        val visibility = ResumeVisibility(clearedAt = 3, dismissedAt = mapOf(12 to 5))
        assertFalse(visibility.includes(12, 4))
        assertTrue(visibility.includes(13, 4))
        assertTrue(visibility.includes(12, 5))
    }
}
