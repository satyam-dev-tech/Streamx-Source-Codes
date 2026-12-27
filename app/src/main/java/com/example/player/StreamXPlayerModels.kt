package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.model.StreamSource

@UnstableApi
enum class PlayerResizeMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FIXED_WIDTH("Width", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH)
}

enum class StreamEngine(val label: String) {
    EXO("ExoPlayer"),
    VLC("VLC")
}

/**
 * Diagnostic logger (keeps [sanitizeUrl] compatible with unit tests).
 */
object StreamXPlayerLogger {
    private const val TAG = "StreamXPlayer"

    fun sanitizeUrl(url: String): String {
        if (url.isBlank()) return ""
        return url.replace(
            Regex("(key|token|auth|secret|pass|apiKey|sig|signature)=[^&]+", RegexOption.IGNORE_CASE)
        ) { "${it.groupValues[1]}=REDACTED" }
    }

    fun logInit(engine: String, source: StreamSource) {
        Log.i(TAG, "[INIT] $engine - '${source.name}' [${source.quality}] (${source.format}): ${sanitizeUrl(source.url)}")
    }

    fun logError(msg: String, error: Throwable? = null) {
        Log.e(TAG, "[ERROR] $msg", error)
    }

    fun logFallback(fromId: String, toId: String, reason: String) {
        Log.w(TAG, "[FALLBACK] $fromId -> $toId ($reason)")
    }
}

/**
 * Pure, deterministic source selection and quality-locking logic.
 *
 * Strictly guarantees that when a user manually chooses 1080p (or 720p/480p),
 * automatic fallback NEVER jumps back up to a 4K stream!
 */
object SourceSelector {
    const val RANK_4K = 5000
    const val RANK_1440P = 4000
    const val RANK_1080P = 3000
    const val RANK_720P = 2000
    const val RANK_480P = 1000
    const val RANK_360P = 500
    const val RANK_UNKNOWN = 1500

    fun qualityRank(quality: String): Int {
        val q = quality.lowercase()
        return when {
            q.contains("4k") || q.contains("2160") || q.contains("uhd") -> RANK_4K
            q.contains("1440") || q.contains("2k") -> RANK_1440P
            q.contains("1080") || q.contains("fhd") -> RANK_1080P
            q.contains("720") || q.contains("hd") -> RANK_720P
            q.contains("480") || q.contains("sd") -> RANK_480P
            q.contains("360") -> RANK_360P
            else -> RANK_UNKNOWN
        }
    }

    /**
     * Picks the best initial stream honoring the user's preferred quality from Settings
     * (e.g. "1080p" prefers 1080p first, then closest lower, then higher only if none lower exist).
     */
    fun pickInitialSource(
        candidates: List<StreamSource>,
        preferredQuality: String,
        excludedUrls: Set<String> = emptySet()
    ): StreamSource? {
        val available = candidates.filter { it.url.isNotBlank() && it.url !in excludedUrls }
        if (available.isEmpty()) return null
        val prefRank = qualityRank(preferredQuality).takeIf { preferredQuality.isNotBlank() } ?: RANK_1080P

        // 1. Exact/best match at or below preferred quality (highest first).
        val atOrBelow = available
            .filter { qualityRank(it.quality) <= prefRank }
            .maxByOrNull { qualityRank(it.quality) }
        if (atOrBelow != null) return atOrBelow

        // 2. Otherwise pick the lowest quality above preferred (e.g. 1440p before 4K).
        return available.minByOrNull { qualityRank(it.quality) }
    }

    /**
     * Picks a fallback stream after an error.
     *
     * When [lockedQualityCapRank] is set (because the user manually selected 1080p, 720p, etc.),
     * fallback strictly selects ONLY streams at or below that cap — preferring the exact same
     * quality first, then stepping down (e.g. 1080p backup -> 720p -> 480p), and NEVER jumping
     * back up to 4K!
     */
    fun pickFallbackSource(
        candidates: List<StreamSource>,
        attemptedUrls: Set<String>,
        lockedQualityCapRank: Int? = null
    ): StreamSource? {
        val available = candidates.filter { it.url.isNotBlank() && it.url !in attemptedUrls }
        if (available.isEmpty()) return null

        if (lockedQualityCapRank != null) {
            return available
                .filter { qualityRank(it.quality) <= lockedQualityCapRank }
                .maxByOrNull { qualityRank(it.quality) }
        }
        return available.maxByOrNull { qualityRank(it.quality) }
    }

    fun sortForDisplay(candidates: List<StreamSource>): List<StreamSource> =
        candidates.distinctBy { it.url }.sortedByDescending { qualityRank(it.quality) }
}

object StreamUrlUtils {
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
    }

    fun isLocalFile(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        return trimmed.startsWith("/") || trimmed.startsWith("file://")
    }

    fun isHttpUrl(rawUrl: String): Boolean {
        val n = normalizeUrl(rawUrl)
        return n.startsWith("http://", ignoreCase = true) || n.startsWith("https://", ignoreCase = true)
    }

    fun isLikelyHlsUrl(rawUrl: String, format: String): Boolean {
        val fmt = format.lowercase()
        val lower = rawUrl.lowercase()
        val path = lower.substringBefore('?').substringBefore('#')
        return fmt.contains("hls") ||
            path.endsWith(".m3u8") ||
            lower.contains(".m3u8?") ||
            path.contains("/hls/") ||
            path.endsWith("/playlist") ||
            path.endsWith("/master")
    }

    fun isLikelyDashUrl(rawUrl: String, format: String): Boolean {
        val fmt = format.lowercase()
        val path = rawUrl.lowercase().substringBefore('?').substringBefore('#')
        return fmt.contains("dash") || path.endsWith(".mpd")
    }

    fun sanitizeHeaderValue(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            if (ch.code in 0x20..0x7E) sb.append(ch)
        }
        return sb.toString().trim()
    }

    fun buildSanitizedHeaders(
        rawHeaders: Map<String, String>,
        minimalHeaders: Boolean = false
    ): Pair<String, Map<String, String>> {
        val ua = rawHeaders.entries
            .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
            ?.value?.let { sanitizeHeaderValue(it) }
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_USER_AGENT

        val out = LinkedHashMap<String, String>()
        if (!minimalHeaders) {
            rawHeaders.forEach { (rawK, rawV) ->
                val k = rawK.trim()
                val v = sanitizeHeaderValue(rawV)
                val lower = k.lowercase()
                if (k.isNotBlank() && v.isNotBlank() &&
                    lower != "user-agent" && lower != "host" && lower != "range" &&
                    lower != "content-length" && lower != "accept-encoding" && lower != "accept"
                ) {
                    out[k] = v
                }
            }
        }
        out["Accept"] = "*/*"
        out["Accept-Encoding"] = "identity"
        return ua to out
    }

    fun openInExternalPlayer(context: Context, source: StreamSource, title: String): Boolean {
        val url = normalizeUrl(source.url)
        if (!isHttpUrl(url)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), "video/*")
                putExtra("title", title)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val headerArr = ArrayList<String>()
                source.headers.forEach { (k, v) ->
                    val ck = k.trim()
                    val cv = sanitizeHeaderValue(v)
                    if (ck.isNotBlank() && cv.isNotBlank()) {
                        headerArr.add(ck)
                        headerArr.add(cv)
                    }
                }
                if (headerArr.isNotEmpty()) {
                    putExtra("headers", headerArr.toTypedArray())
                }
            }
            val chooser = Intent.createChooser(intent, "Play with external player").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(java.util.Locale.US, "%02d:%02d", m, s)
        }
    }
}
