package com.example

import com.example.model.StreamSource
import com.example.player.SourceSelector
import com.example.player.StreamUrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceSelectorTest {

    private fun src(id: String, quality: String, url: String = "https://cdn.example/$id.mp4") =
        StreamSource(id = id, name = "Stream $quality", quality = quality, url = url, format = "MP4")

    @Test
    fun pickFallbackSource_neverJumpsUpTo4kWhenUserLocked1080p() {
        val s4k = src("4k", "4K HDR")
        val s1080a = src("1080a", "1080p")
        val s1080b = src("1080b", "1080p")
        val s720 = src("720", "720p")
        val list = listOf(s4k, s1080a, s1080b, s720)

        val lockedCap = SourceSelector.qualityRank("1080p")
        val next1 = SourceSelector.pickFallbackSource(list, setOf(s1080a.url), lockedCap)
        assertNotNull(next1)
        assertEquals("1080b", next1?.id)

        val next2 = SourceSelector.pickFallbackSource(list, setOf(s1080a.url, s1080b.url), lockedCap)
        assertNotNull(next2)
        assertEquals("720", next2?.id)

        val next3 = SourceSelector.pickFallbackSource(list, setOf(s1080a.url, s1080b.url, s720.url), lockedCap)
        assertNull("Fallback must NOT jump up to 4K when user locked 1080p", next3)
    }

    @Test
    fun pickInitialSource_respectsPreferredQuality1080p() {
        val s4k = src("4k", "2160p 4K")
        val s1080 = src("1080", "1080p FHD")
        val s720 = src("720", "720p")

        val picked = SourceSelector.pickInitialSource(listOf(s4k, s1080, s720), preferredQuality = "1080p")
        assertEquals("1080", picked?.id)
    }

    @Test
    fun pickInitialSource_selects4kWhenPreferredIs4k() {
        val s4k = src("4k", "4K")
        val s1080 = src("1080", "1080p")

        val picked = SourceSelector.pickInitialSource(listOf(s4k, s1080), preferredQuality = "4K")
        assertEquals("4k", picked?.id)
    }

    @Test
    fun streamUrlUtils_detectsHlsAndSanitizesHeaders() {
        assertTrue(StreamUrlUtils.isLikelyHlsUrl("https://cdn.example/video/master.m3u8?token=1", "MP4"))
        assertTrue(StreamUrlUtils.isLikelyHlsUrl("https://cdn.example/hls/abc", ""))
        assertTrue(StreamUrlUtils.isLikelyHlsUrl("https://cdn.example/stream/playlist", ""))
        assertFalse(StreamUrlUtils.isLikelyHlsUrl("https://cdn.example/movies/test.mp4", "MP4"))

        val (ua, headers) = StreamUrlUtils.buildSanitizedHeaders(
            mapOf(
                "User-Agent" to "  CustomUA/1.0\r\n  ",
                "Referer" to "https://site.example/\n",
                "Host" to "bad-host",
                "Range" to "bytes=0-10"
            )
        )
        assertEquals("CustomUA/1.0", ua)
        assertEquals("https://site.example/", headers["Referer"])
        assertNull(headers["Host"])
        assertNull(headers["Range"])
        assertEquals("identity", headers["Accept-Encoding"])
    }
}
