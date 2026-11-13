package com.example

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackTest {

    @Test
    fun testAudioCodecLabelFormatting() {
        fun formatCodec(mimeType: String, codecs: String): String {
            return when {
                mimeType.contains("eac3", ignoreCase = true) || codecs.contains("ec-3", ignoreCase = true) -> "E-AC3"
                mimeType.contains("ac3", ignoreCase = true) || codecs.contains("ac-3", ignoreCase = true) -> "AC3"
                mimeType.contains("aac", ignoreCase = true) || codecs.contains("mp4a", ignoreCase = true) -> "AAC"
                mimeType.contains("mpeg", ignoreCase = true) || mimeType.contains("mp3", ignoreCase = true) -> "MP3"
                mimeType.contains("opus", ignoreCase = true) -> "Opus"
                mimeType.contains("flac", ignoreCase = true) -> "FLAC"
                mimeType.contains("dts", ignoreCase = true) -> "DTS"
                else -> mimeType.substringAfterLast('/').uppercase().ifBlank { "Audio" }
            }
        }

        assertEquals("AC3", formatCodec("audio/ac3", "ac-3"))
        assertEquals("E-AC3", formatCodec("audio/eac3", "ec-3"))
        assertEquals("AAC", formatCodec("audio/mp4a-latm", "mp4a.40.2"))
        assertEquals("Opus", formatCodec("audio/opus", ""))
        assertEquals("FLAC", formatCodec("audio/flac", ""))
        assertEquals("MP3", formatCodec("audio/mpeg", ""))
    }

    @Test
    fun testAudioChannelFormatting() {
        fun formatChannels(channels: Int): String {
            return when (channels) {
                6 -> "5.1 Surround"
                8 -> "7.1 Surround"
                2 -> "Stereo"
                1 -> "Mono"
                else -> if (channels > 0) "${channels}ch" else ""
            }
        }

        assertEquals("5.1 Surround", formatChannels(6))
        assertEquals("7.1 Surround", formatChannels(8))
        assertEquals("Stereo", formatChannels(2))
        assertEquals("Mono", formatChannels(1))
    }
}
