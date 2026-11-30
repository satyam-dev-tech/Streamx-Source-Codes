package com.lagradost.cloudstream3.ui.startup

internal object StreamXSplashTimeline {
    const val duration = 2_350f

    fun letter(elapsed: Float, index: Int): Float {
        val start = if (index == 6) 1_410f else 1_100f + index * 48f
        return fraction(elapsed, start, start + 150f)
    }

    fun purpleRibbon(elapsed: Float) = fraction(elapsed, 475f, 1_055f)

    fun silverRibbon(elapsed: Float) = fraction(elapsed, 100f, 535f)

    fun reflection(elapsed: Float) = fraction(elapsed, 140f, 880f)

    fun fade(elapsed: Float) = fraction(elapsed, 2_070f, duration)

    fun tagline(elapsed: Float) = fraction(elapsed, 1_550f, 1_830f)

    private fun fraction(elapsed: Float, start: Float, end: Float) =
        ((elapsed - start) / (end - start)).coerceIn(0f, 1f)
}
