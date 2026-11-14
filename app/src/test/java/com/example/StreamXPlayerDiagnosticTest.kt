package com.example

import com.example.player.StreamXPlayerLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StreamXPlayerDiagnosticTest {

    @Test
    fun testUrlSanitizationRedactsSensitiveTokens() {
        val rawUrl = "https://example.com/stream.m3u8?token=xyz123secret&apiKey=ABC999&auth=Bearer12345&quality=1080p"
        val sanitized = StreamXPlayerLogger.sanitizeUrl(rawUrl)

        assertFalse(sanitized.contains("xyz123secret"))
        assertFalse(sanitized.contains("ABC999"))
        assertFalse(sanitized.contains("Bearer12345"))
        assertEquals("https://example.com/stream.m3u8?token=REDACTED&apiKey=REDACTED&auth=REDACTED&quality=1080p", sanitized)
    }

    @Test
    fun testUrlSanitizationLeavesNormalUrlUnchanged() {
        val rawUrl = "https://cdn.streamx.com/movies/video_1080p.mp4"
        val sanitized = StreamXPlayerLogger.sanitizeUrl(rawUrl)

        assertEquals(rawUrl, sanitized)
    }
}
