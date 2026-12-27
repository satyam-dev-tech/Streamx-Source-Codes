package com.example.player

/**
 * Player engine metadata for StreamX — Dual Engine:
 * - Primary: AndroidX Media3 ExoPlayer + NextLib FFmpeg (instant 0 ms start, hardware 4K/HDR)
 * - Seekable Fallback / Manual: LibVLC 3.6.5 (seeks unindexed MKV/fMP4/TS streams reliably)
 */
object StreamXPlayerManager {
    const val PLAYER_ENGINE = "Media3 ExoPlayer + NextLib + LibVLC 3.6.5"
}
