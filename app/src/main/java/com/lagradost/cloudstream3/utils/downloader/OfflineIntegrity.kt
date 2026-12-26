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

private val byteRange = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

// Validate absolute offsets before any chunk reaches the shared output file.
internal fun validRange(header: String?, start: Long, endExclusive: Long?, length: Long?): Boolean {
    val fields = byteRange.matchEntire(header?.trim() ?: return false)?.groupValues ?: return false
    val first = fields[1].toLongOrNull() ?: return false
    val last = fields[2].toLongOrNull() ?: return false
    val total = fields[3].toLongOrNull() ?: return false
    return first == start && last >= first && last < total &&
        (length == null || length == total) && last + 1 == (endExclusive ?: total)
}
