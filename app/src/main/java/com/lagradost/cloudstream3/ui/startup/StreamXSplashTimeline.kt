package com.lagradost.cloudstream3.ui.startup

internal object StreamXSplashTimeline {
    const val duration = 2_980f

    fun letter(elapsed: Float, index: Int): Float {
        val start = if (index == 6) 2_020f else 110f + index * 110f
        return fraction(elapsed, start, start + 230f)
    }

    fun purpleRibbon(elapsed: Float) = fraction(elapsed, 970f, 1_405f)

    fun silverRibbon(elapsed: Float) = fraction(elapsed, 1_460f, 1_960f)

    fun reflection(elapsed: Float) = fraction(elapsed, 2_155f, 2_600f)

    fun fade(elapsed: Float) = fraction(elapsed, 2_660f, duration)

    private fun fraction(elapsed: Float, start: Float, end: Float) =
        ((elapsed - start) / (end - start)).coerceIn(0f, 1f)
}
