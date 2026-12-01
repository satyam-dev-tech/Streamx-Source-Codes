package com.lagradost.cloudstream3.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameQualityPolicyTest {
    @Test fun qualityDropsOnlyAfterThreeSlowWindows() {
        val policy = FrameQualityPolicy()
        repeat(89) { assertEquals(0, policy.record(12_000_000L, 8_333_333L)) }
        assertEquals(1, policy.record(12_000_000L, 8_333_333L))
    }

    @Test fun recoveryRequiresEightHealthyWindowsAndUsesTheDisplayBudget() {
        val policy = FrameQualityPolicy()
        repeat(239) { assertEquals(0, policy.record(12_000_000L, 16_666_667L)) }
        assertEquals(-1, policy.record(12_000_000L, 16_666_667L))
    }

    @Test fun missingTimingSamplesCannotChangeQuality() {
        val policy = FrameQualityPolicy()
        repeat(300) { assertEquals(0, policy.record(16_000_000L, 0L)) }
    }
}
