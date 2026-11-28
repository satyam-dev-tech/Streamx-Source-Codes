package com.lagradost.cloudstream3.ui.glass

import kotlin.math.roundToInt

/** Shared, allocation-free geometry for the glass, foreground and native hit targets. */
internal class AdaptiveNavGeometry {
    var left = 0f
        private set
    var top = 0f
        private set
    var right = 0f
        private set
    var bottom = 0f
        private set
    var iconY = 0f
        private set
    var labelY = 0f
        private set
    var labelAlpha = 1f
        private set
    var labelScale = 1f
        private set
    var expandedLabelWidth = 1
        private set
    private var slots = 1

    fun update(width: Float, height: Float, dp: Float, count: Int, position: Float, velocity: Float) {
        slots = count.coerceAtLeast(1)
        val progress = position.coerceIn(0f, 1f)
        val compactWidth = maxOf(width * .86f, slots * 48 * dp).coerceAtMost(width)
        val flex = (velocity * dp * .42f).coerceIn(-2.5f * dp, 2.5f * dp)
        val capsuleWidth = (width + (compactWidth - width) * progress - flex).coerceIn(compactWidth, width)
        bottom = height - dp
        val expandedHeight = height - 2 * dp
        val compactHeight = minOf(54 * dp, expandedHeight)
        val capsuleHeight = (expandedHeight + (compactHeight - expandedHeight) * progress + flex * .22f)
            .coerceIn(compactHeight, expandedHeight)
        left = (width - capsuleWidth) / 2f
        right = left + capsuleWidth
        top = bottom - capsuleHeight
        val center = (top + bottom) / 2f
        iconY = center - (1f - progress) * 12f * dp
        labelY = center + (14f - progress * 6f) * dp
        labelAlpha = (1f - progress / .82f).coerceIn(0f, 1f)
        labelScale = 1f - .10f * progress
        expandedLabelWidth = (width / slots - 3 * dp).roundToInt().coerceAtLeast(1)
    }

    fun slotEdge(index: Int): Float = left + (right - left) * index / slots
}
