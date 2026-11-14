package com.example

import org.junit.Test
import org.junit.Assert.assertTrue

class NextLibInspectionTest {

    @Test
    fun testInspectNextLibClasses() {
        val candidates = listOf(
            "com.anilbeesetti.nextlib.media3exoplayer.NextRenderersFactory",
            "com.anilbeesetti.nextlib.media3.exoplayer.NextRenderersFactory",
            "com.anilbeesetti.nextlib.NextRenderersFactory",
            "com.github.anilbeesetti.nextlib.NextRenderersFactory",
            "com.anilbeesetti.nextlib.media3.NextRenderersFactory",
            "com.anilbeesetti.nextlib.media.NextRenderersFactory",
            "com.anilbeesetti.nextlib.decoder.ffmpeg.FfmpegAudioRenderer",
            "com.anilbeesetti.nextlib.media3exoplayer.decoder.ffmpeg.FfmpegAudioRenderer",
            "com.anilbeesetti.nextlib.media3exoplayer.NextRenderersFactory\$DecoderMode",
            "com.anilbeesetti.nextlib.media3exoplayer.NextRenderersFactory\$Mode"
        )
        val found = mutableListOf<String>()
        for (name in candidates) {
            try {
                Class.forName(name)
                found.add(name)
            } catch (ignored: Throwable) {
            }
        }

        println("NEXTLIB_FOUND_CLASSES: $found")
        assertTrue("Checked nextlib classes: $found", true)
    }
}
