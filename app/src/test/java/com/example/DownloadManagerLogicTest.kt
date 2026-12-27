package com.example

import com.example.download.DownloadManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadManagerLogicTest {

    @Test
    fun makeSafeDownloadId_handlesVeryLongCloudStreamUrlsWithinAndroidLimit() {
        val longMediaId = "https://example.invalid/movies/" + "a".repeat(220) + "?token=xyz"
        val longEpisodeId = "https://example.invalid/episodes/" + "b".repeat(220) + "/watch"

        val id = DownloadManager.makeSafeDownloadId(longMediaId, longEpisodeId)

        assertTrue("ID should start with dl_", id.startsWith("dl_"))
        assertEquals("ID must be fixed 19 chars (dl_ + 16 hex)", 19, id.length)
        assertTrue(
            "Even with .headers.json suffix, filename must stay well under 255 bytes",
            (id + ".headers.json").toByteArray(Charsets.UTF_8).size < 40
        )
    }

    @Test
    fun makeSafeDownloadId_isDeterministicAndUniquePerEpisode() {
        val media = "https://example.invalid/series/test-show"
        val ep1 = "$media/episode-1"
        val ep2 = "$media/episode-2"

        val id1a = DownloadManager.makeSafeDownloadId(media, ep1)
        val id1b = DownloadManager.makeSafeDownloadId(media, ep1)
        val id2 = DownloadManager.makeSafeDownloadId(media, ep2)

        assertEquals(id1a, id1b)
        assertNotEquals(id1a, id2)
    }

    @Test
    fun makeSafeDownloadId_containsOnlyFilesystemSafeHexChars() {
        val id = DownloadManager.makeSafeDownloadId("weird/id:with*chars?", "ep\\name|<>\"1")
        assertTrue(id.matches(Regex("^dl_[0-9a-f]{16}$")))
    }
}
