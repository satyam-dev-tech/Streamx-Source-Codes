package com.lagradost.cloudstream3.utils.downloader

/** A null completion flag belongs to a legacy record with only a byte count. */
internal fun completeLocalFile(length: Long, expected: Long, completed: Boolean? = null): Boolean =
    completed != false && length > 0 && length == expected

internal fun completeTransfer(
    written: Long, received: Long, expected: Long?,
    segmentsWritten: Int, segmentsExpected: Int?,
): Boolean = written > 0 && written == received &&
    (expected == null || written == expected) &&
    (segmentsExpected == null || (segmentsExpected > 0 && segmentsWritten == segmentsExpected))
