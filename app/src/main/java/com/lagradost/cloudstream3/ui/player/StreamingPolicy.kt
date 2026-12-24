package com.lagradost.cloudstream3.ui.player

internal data class StreamBuffer(val minimum: Int, val maximum: Int, val startup: Int, val recovery: Int)

internal fun streamBuffer(mobile: Boolean, configuredMaximum: Long): StreamBuffer {
    val profile = if (mobile) StreamBuffer(30_000, 60_000, 3_000, 5_000)
        else StreamBuffer(15_000, 50_000, 2_000, 3_000)
    if (configuredMaximum <= 0) return profile
    val max = configuredMaximum.coerceIn(profile.recovery.toLong(), Int.MAX_VALUE.toLong()).toInt()
    return profile.copy(minimum = minOf(profile.minimum, max), maximum = max)
}

/** Recover in steps after sustained playback. Pauses and seeks never earn headroom. */
internal fun recoveredBitrate(cap: Int, estimate: Long): Int {
    if (cap == Int.MAX_VALUE || estimate <= 0L) return cap
    val safe = (estimate * 0.80).toInt()
    return maxOf(cap, minOf(safe, (cap * 1.5).toInt()))
}

internal fun countsAsStall(started: Boolean, playing: Boolean, seeking: Boolean) =
    started && playing && !seeking
