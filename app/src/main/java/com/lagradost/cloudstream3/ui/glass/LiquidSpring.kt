package com.lagradost.cloudstream3.ui.glass

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

// Closed-form underdamped oscillator. Its current velocity survives a new target.
internal class LiquidSpring(
    private val attenuation: Float = 13f,
    private val frequency: Float = 24f,
) {
    var position = 0f
    var velocity = 0f

    fun step(target: Float, seconds: Float) {
        val t = seconds.coerceIn(0f, 0.05f)
        val displacement = position - target
        val sineCoefficient = (velocity + attenuation * displacement) / frequency
        val wave = cos(frequency * t)
        val phase = sin(frequency * t)
        val decay = exp(-attenuation * t)
        val displacementNow = decay * (displacement * wave + sineCoefficient * phase)
        velocity = decay * frequency * (-displacement * phase + sineCoefficient * wave) -
            attenuation * displacementNow
        position = target + displacementNow
    }
}
