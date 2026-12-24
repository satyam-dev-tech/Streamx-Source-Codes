package com.lagradost.cloudstream3.ui.startup

internal object StreamXSplashTimeline {
    const val duration = 2_200f
    fun piece(elapsed: Float, index: Int) = fraction(elapsed, index * 45f, index * 45f + 100f)
    fun jump(elapsed: Float, index: Int) = fraction(elapsed, 200f + index * 55f, 510f + index * 55f)
    fun assembly(elapsed: Float) = fraction(elapsed, 650f, 1050f)
    fun letter(elapsed: Float, index: Int) = fraction(elapsed, 1050f + index * 65f, 1200f + index * 65f)
    fun signature(elapsed: Float, stroke: Int) = fraction(elapsed, 1550f + stroke * 120f, 1730f + stroke * 120f)
    fun fade(elapsed: Float) = fraction(elapsed, 2000f, duration)

    private fun fraction(elapsed: Float, start: Float, end: Float) =
        ((elapsed - start) / (end - start)).coerceIn(0f, 1f)
}
