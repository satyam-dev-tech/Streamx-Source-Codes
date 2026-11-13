package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class MdbRating(
    @Json(name = "source") val source: String? = null,
    @Json(name = "value") val value: Double? = null,
    @Json(name = "votes") val votes: Long? = null,
    @Json(name = "score") val score: Double? = null
)

@JsonClass(generateAdapter = true)
data class MdbListResponse(
    @Json(name = "id") val id: Long? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "year") val year: Int? = null,
    @Json(name = "released") val released: String? = null,
    @Json(name = "description") val description: String? = null,
    @Json(name = "runtime") val runtime: Int? = null,
    @Json(name = "type") val type: String? = null,
    @Json(name = "imdbid") val imdbid: String? = null,
    @Json(name = "tmdbid") val tmdbid: Long? = null,
    @Json(name = "poster") val poster: String? = null,
    @Json(name = "backdrop") val backdrop: String? = null,
    @Json(name = "ratings") val ratings: List<MdbRating>? = null,
    @Json(name = "response") val response: Boolean? = true,
    @Json(name = "error") val error: String? = null
)

class MdbListRepository private constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(MdbListResponse::class.java)

    // In-memory cache to prevent duplicate network calls & respect daily 1000 limit
    private val memoryCache = ConcurrentHashMap<String, MdbListResponse>()

    @Volatile
    private var isQuotaExhausted = false

    @Volatile
    private var quotaResetTimeMs = 0L

    private val imdbIdRegex = Regex("tt\\d{7,8}")
    private val tmdbIdRegex = Regex("tmdb:?(\\d+)", RegexOption.IGNORE_CASE)

    suspend fun getMediaMetadata(
        title: String,
        year: Int = 0,
        imdbId: String? = null,
        tmdbId: Long? = null,
        mediaId: String = ""
    ): MdbListResponse? = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.MDBLIST_API_KEY
        if (apiKey.isBlank()) {
            Log.d("MdbListRepository", "MDBList API key is missing in local.properties")
            return@withContext null
        }

        // Check rate limit quota expiry
        if (isQuotaExhausted) {
            if (System.currentTimeMillis() > quotaResetTimeMs) {
                isQuotaExhausted = false
            } else {
                Log.w("MdbListRepository", "MDBList API daily quota is currently exhausted. Using local cache.")
                return@withContext null
            }
        }

        // Extract IMDb ID or TMDB ID from mediaId / contentId
        val extractedImdbId = imdbId ?: imdbIdRegex.find(mediaId)?.value
        val extractedTmdbId = tmdbId ?: tmdbIdRegex.find(mediaId)?.groupValues?.getOrNull(1)?.toLongOrNull()

        val cacheKey = when {
            !extractedImdbId.isNullOrBlank() -> "imdb::$extractedImdbId"
            extractedTmdbId != null && extractedTmdbId > 0 -> "tmdb::$extractedTmdbId"
            year > 0 -> "title::${title.lowercase().trim()}::$year"
            else -> "title::${title.lowercase().trim()}"
        }

        memoryCache[cacheKey]?.let { return@withContext it }

        try {
            val url = when {
                !extractedImdbId.isNullOrBlank() -> {
                    "https://api.mdblist.com/?apikey=$apiKey&i=$extractedImdbId"
                }
                extractedTmdbId != null && extractedTmdbId > 0 -> {
                    "https://api.mdblist.com/?apikey=$apiKey&m=$extractedTmdbId"
                }
                year > 0 -> {
                    val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8")
                    "https://api.mdblist.com/search?apikey=$apiKey&s=$encodedTitle&y=$year"
                }
                else -> {
                    val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8")
                    "https://api.mdblist.com/search?apikey=$apiKey&s=$encodedTitle"
                }
            }

            val request = Request.Builder()
                .url(url)
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                // Check Rate-Limit headers
                val remaining = resp.header("X-RateLimit-Remaining")?.toIntOrNull()
                val reset = resp.header("X-RateLimit-Reset")?.toLongOrNull()

                if (remaining != null && remaining <= 0) {
                    isQuotaExhausted = true
                    if (reset != null) {
                        quotaResetTimeMs = System.currentTimeMillis() + (reset * 1000L)
                    }
                }

                if (resp.code == 429) { // Too Many Requests
                    isQuotaExhausted = true
                    val retryAfter = resp.header("Retry-After")?.toLongOrNull() ?: 3600L
                    quotaResetTimeMs = System.currentTimeMillis() + (retryAfter * 1000L)
                    Log.w("MdbListRepository", "MDBList API 429 Rate limit reached. Reset in ${retryAfter}s")
                    return@withContext null
                }

                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null

                // Parse Json response
                val parsed = if (url.contains("/search")) {
                    val searchAdapter = moshi.adapter(MdbListSearchResponse::class.java)
                    val searchResults = searchAdapter.fromJson(body)
                    val firstHit = searchResults?.search?.firstOrNull()
                    if (firstHit != null) {
                        val hitImdb = firstHit.imdbid
                        val hitTmdb = firstHit.tmdbid
                        val hitId = firstHit.id
                        val detailUrl = when {
                            !hitImdb.isNullOrBlank() -> "https://api.mdblist.com/?apikey=$apiKey&i=$hitImdb"
                            hitTmdb != null && hitTmdb > 0 -> "https://api.mdblist.com/?apikey=$apiKey&m=$hitTmdb"
                            hitId != null && hitId > 0 -> "https://api.mdblist.com/?apikey=$apiKey&id=$hitId"
                            else -> null
                        }
                        if (detailUrl != null) {
                            val detailReq = Request.Builder().url(detailUrl).get().build()
                            client.newCall(detailReq).execute().use { detailResp ->
                                if (detailResp.isSuccessful) {
                                    val detailBody = detailResp.body?.string()
                                    if (detailBody != null) {
                                        adapter.fromJson(detailBody) ?: firstHit
                                    } else firstHit
                                } else firstHit
                            }
                        } else firstHit
                    } else null
                } else {
                    adapter.fromJson(body)
                }

                if (parsed != null && (parsed.title != null || parsed.imdbid != null)) {
                    Log.d(
                        "MdbListDiag",
                        "[MDBList Success] Title='$title', IMDbId='${parsed.imdbid}', " +
                                "Runtime=${parsed.runtime}m, Ratings=${parsed.ratings?.map { "${it.source}=${it.value}" }}"
                    )
                    memoryCache[cacheKey] = parsed
                    return@withContext parsed
                } else {
                    Log.d("MdbListDiag", "[MDBList Miss] No metadata found for title='$title', year=$year")
                }
            }
        } catch (e: Exception) {
            Log.d("MdbListRepository", "MDBList fetch failed for '$title': ${e.message}")
        }
        null
    }

    companion object {
        val instance by lazy { MdbListRepository() }

        fun formatRuntime(minutes: Int): String {
            if (minutes <= 0) return ""
            val hrs = minutes / 60
            val mins = minutes % 60
            return when {
                hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
                hrs > 0 -> "${hrs}h"
                else -> "${mins}m"
            }
        }

        fun formatVoteCount(votes: Long): String = when {
            votes >= 1_000_000 -> String.format("%.1fM", votes / 1_000_000.0)
            votes >= 1_000 -> String.format("%.1fK", votes / 1_000.0)
            votes > 0 -> "$votes"
            else -> ""
        }
    }
}

@JsonClass(generateAdapter = true)
data class MdbListSearchResponse(
    @Json(name = "search") val search: List<MdbListResponse>? = null
)
