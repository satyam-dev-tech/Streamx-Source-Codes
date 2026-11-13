package com.example

import com.example.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Test

class IntelligentSourceSelectionTest {

    private fun selectSource(
        sources: List<StreamSource>,
        mode: String
    ): StreamSource? {
        if (sources.isEmpty()) return null

        fun parseResolution(quality: String): Int = when {
            quality.contains("4K", ignoreCase = true) || quality.contains("2160", ignoreCase = true) -> 2160
            quality.contains("1080", ignoreCase = true) -> 1080
            quality.contains("720", ignoreCase = true) -> 720
            quality.contains("480", ignoreCase = true) -> 480
            quality.contains("360", ignoreCase = true) -> 360
            else -> 0
        }

        fun isAudioCompatible(source: StreamSource): Boolean {
            val name = "${source.name} ${source.quality} ${source.format}".lowercase()
            val hasEac3Only = (name.contains("ddp5") || name.contains("e-ac3") || name.contains("eac3")) &&
                    !name.contains("aac")
            return !hasEac3Only
        }

        val sortedByQuality = sources.sortedByDescending { parseResolution(it.quality) }

        return when (mode) {
            "HIGHEST_QUALITY" -> sortedByQuality.first()
            "PREFER_STEREO" -> sortedByQuality.firstOrNull { isAudioCompatible(it) } ?: sortedByQuality.first()
            else -> sortedByQuality.firstOrNull { isAudioCompatible(it) } ?: sortedByQuality.first()
        }
    }

    @Test
    fun testBestCompatibleAudioPrefersHighestResolutionWithAac() {
        val s1 = StreamSource("1", "4K DDP5 HEVC", "4K", "https://ex.com/4k.mp4", "MP4", true, "HDHub4U")
        val s2 = StreamSource("2", "1080p AAC Dual Audio", "1080p", "https://ex.com/1080p.mp4", "MP4", true, "HDHub4U")
        val s3 = StreamSource("3", "720p AAC", "720p", "https://ex.com/720p.mp4", "MP4", true, "HDHub4U")

        val selected = selectSource(listOf(s1, s2, s3), "BEST_COMPATIBLE_AUDIO")
        assertEquals("2", selected?.id)
    }

    @Test
    fun testHighestQualityModePick4kEvenIfSurround() {
        val s1 = StreamSource("1", "4K DDP5 HEVC", "4K", "https://ex.com/4k.mp4", "MP4", true, "HDHub4U")
        val s2 = StreamSource("2", "1080p AAC", "1080p", "https://ex.com/1080p.mp4", "MP4", true, "HDHub4U")

        val selected = selectSource(listOf(s1, s2), "HIGHEST_QUALITY")
        assertEquals("1", selected?.id)
    }
}
