package com.lagradost.cloudstream3.utils.downloader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineIntegrityTest {
    @Test fun validatesRangesBeforeWriting() {
        assertTrue(validRange("bytes 20-39/100", 20, 40, 100))
        assertTrue(validRange("bytes 40-99/100", 40, null, null))
        assertFalse(validRange("bytes 0-19/100", 20, 40, 100))
        assertFalse(validRange("bytes 20-39/101", 20, 40, 100))
        assertFalse(validRange("bytes 20-38/100", 20, 40, 100))
        assertFalse(validRange(null, 20, 40, 100))
    }
    @Test fun legacyDownloadsRequireExactNonemptyLength() {
        assertTrue(completeLocalFile(5000, 5000))
        assertFalse(completeLocalFile(4999, 5000))
        assertFalse(completeLocalFile(5001, 5000))
        assertFalse(completeLocalFile(0, 0))
    }

    @Test fun interruptedFilesRemainIncompleteEvenWhenEstimateMatches() {
        assertFalse(completeLocalFile(10000, 10000, false))
        assertFalse(completeLocalFile(9900, 10000, true))
        assertTrue(completeLocalFile(10000, 10000, true))
    }

    @Test fun progressiveTransferRequiresAllBytesWritten() {
        assertFalse(completeTransfer(9900, 10000, 10000, 0, null))
        assertFalse(completeTransfer(9900, 9900, 10000, 0, null))
        assertTrue(completeTransfer(10000, 10000, 10000, 0, null))
    }

    @Test fun unknownLengthStillRequiresContiguousWrites() {
        assertFalse(completeTransfer(0, 0, null, 0, null))
        assertFalse(completeTransfer(4000, 5000, null, 0, null))
        assertTrue(completeTransfer(5000, 5000, null, 0, null))
    }

    @Test fun hlsRequiresEverySegmentIncludingAfterResume() {
        assertFalse(completeTransfer(10000, 10000, null, 99, 100))
        assertFalse(completeTransfer(10000, 10000, null, 0, 0))
        assertTrue(completeTransfer(10000, 10000, null, 100, 100))
    }
}
