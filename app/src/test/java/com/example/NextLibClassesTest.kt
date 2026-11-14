package com.example

import org.junit.Test

class NextLibClassesTest {

    @Test
    fun testInspectNextLibClasses() {
        val candidates = listOf(
            "com.github.anilbeesetti.nextlib.media3exoplayer.NextRenderersFactory",
            "com.github.anilbeesetti.nextlib.NextRenderersFactory",
            "com.anilbeesetti.nextlib.media3exoplayer.NextRenderersFactory",
            "com.anilbeesetti.nextlib.NextRenderersFactory",
            "com.anilbeesetti.nextlib.media3.NextRenderersFactory",
            "com.github.anilbeesetti.nextlib.media3.NextRenderersFactory"
        )
        val found = mutableListOf<String>()
        for (name in candidates) {
            try {
                val cls = Class.forName(name)
                found.add(cls.name)
            } catch (ignored: Throwable) {
            }
        }
        println("FOUND NEXTLIB CLASSES: $found")
    }
}
