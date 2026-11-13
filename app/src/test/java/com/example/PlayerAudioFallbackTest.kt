package com.example

import com.example.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerAudioFallbackTest {

    private fun findNextCompatibleSource(
        allSources: List<StreamSource>,
        attemptedIds: Set<String>
    ): StreamSource? {
        val remaining = allSources.filter { !attemptedIds.contains(it.id) }
        if (remaining.isEmpty()) return null

        // 1. Prefer sources mentioning AAC, Stereo, 720p, 480p or 360p
        val aacOrStereo = remaining.firstOrNull { source ->
            val text = "${source.name} ${source.quality} ${source.format}".lowercase()
            text.contains("aac") || text.contains("stereo") || text.contains("720p") || text.contains("480p") || text.contains("360p")
        }
        return aacOrStereo ?: remaining.first()
    }

    @Test
    fun testAutomaticSourceFallback() {
        val s1 = StreamSource("src_1", "1080p DDP5", "1080p", "https://example.com/s1.mp4", "MP4", true, "HDHub4U")
        val s2 = StreamSource("src_2", "720p AAC", "720p", "https://example.com/s2.mp4", "MP4", true, "HDHub4U")
        val s3 = StreamSource("src_3", "480p AAC", "480p", "https://example.com/s3.mp4", "MP4", true, "HDHub4U")

        val sources = listOf(s1, s2, s3)
        val attempted = mutableSetOf("src_1")

        val next = findNextCompatibleSource(sources, attempted)
        assertNotNull(next)
        assertEquals("src_2", next?.id)
    }

    @Test
    fun testAllSourcesAttemptedReturnsNull() {
        val s1 = StreamSource("src_1", "1080p DDP5", "1080p", "https://example.com/s1.mp4", "MP4", true, "HDHub4U")
        val attempted = setOf("src_1")

        val next = findNextCompatibleSource(listOf(s1), attempted)
        assertNull(next)
    }
}
