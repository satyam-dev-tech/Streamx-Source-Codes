package com.lagradost.cloudstream3.plugins

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionRecoveryTest {
    @Test
    fun onlyRepeatedUnattributedCrashesEnterAutomaticRecovery() {
        assertFalse(shouldEnterCrashRecovery(false, false))
        assertFalse(shouldEnterCrashRecovery(false, true))
        assertFalse(shouldEnterCrashRecovery(true, true))
        assertTrue(shouldEnterCrashRecovery(true, false))
    }

    @Test
    fun interruptibleTimeoutAllowsTheNextInitializerToRun() = runBlocking {
        val timedOut = runExtensionInitialization(timeoutMillis = 250) {
            Thread.sleep(10_000)
            "slow extension"
        }
        assertNull(timedOut)
        assertEquals("healthy extension", runExtensionInitialization { "healthy extension" })
    }
}
