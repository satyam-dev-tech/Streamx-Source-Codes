package com.lagradost.cloudstream3.plugins

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

internal fun shouldEnterCrashRecovery(restartAlreadyAttempted: Boolean, extensionQuarantined: Boolean): Boolean =
    restartAlreadyAttempted && !extensionQuarantined

internal suspend fun <T> runExtensionInitialization(
    timeoutMillis: Long = 15_000,
    initialize: () -> T,
): T? = withTimeoutOrNull(timeoutMillis) {
    runInterruptible(Dispatchers.IO, initialize)
}
