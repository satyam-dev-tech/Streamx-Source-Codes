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
data class OmdbResponse(
    @Json(name = "Title") val title: String? = null,
    @Json(name = "Year") val year: String? = null,
    @Json(name = "Rated") val rated: String? = null,
    @Json(name = "Released") val released: String? = null,
    @Json(name = "Runtime") val runtime: String? = null,
    @Json(name = "Genre") val genre: String? = null,
    @Json(name = "Director") val director: String? = null,
    @Json(name = "Writer") val writer: String? = null,
    @Json(name = "Actors") val actors: String? = null,
    @Json(name = "Plot") val plot: String? = null,
    @Json(name = "Poster") val poster: String? = null,
    @Json(name = "imdbRating") val imdbRating: String? = null,
    @Json(name = "imdbVotes") val imdbVotes: String? = null,
    @Json(name = "imdbID") val imdbID: String? = null,
    @Json(name = "Type") val type: String? = null,
    @Json(name = "Response") val response: String? = "False",
    @Json(name = "Error") val error: String? = null
)

class OmdbRepository private constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val adapter = moshi.adapter(OmdbResponse::class.java)

    // In-memory cache to prevent duplicate network calls & respect daily API limits
    private val memoryCache = ConcurrentHashMap<String, OmdbResponse>()

    private val imdbIdRegex = Regex("tt\\d{7,8}")

    suspend fun getMovieDetails(
        title: String,
        year: Int = 0,
        imdbId: String? = null,
        mediaId: String = ""
    ): OmdbResponse? = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.OMDB_API_KEY
        if (apiKey.isBlank()) {
            Log.d("OmdbRepository", "OMDb API key is missing in local.properties")
            return@withContext null
        }

        // Check if mediaId or contentId contains a direct IMDb ID (tt1234567)
        val extractedImdbId = imdbId ?: imdbIdRegex.find(mediaId)?.value

        val cacheKey = when {
            !extractedImdbId.isNullOrBlank() -> extractedImdbId
            year > 0 -> "${title.lowercase().trim()}::$year"
            else -> title.lowercase().trim()
        }

        memoryCache[cacheKey]?.let { return@withContext it }

        try {
            val url = when {
                !extractedImdbId.isNullOrBlank() -> {
                    "https://www.omdbapi.com/?apikey=$apiKey&i=$extractedImdbId&plot=full"
                }
                year > 0 -> {
                    val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8")
                    "https://www.omdbapi.com/?apikey=$apiKey&t=$encodedTitle&y=$year&plot=full"
                }
                else -> {
                    val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8")
                    "https://www.omdbapi.com/?apikey=$apiKey&t=$encodedTitle&plot=full"
                }
            }

            val request = Request.Builder()
                .url(url)
                .get()
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val parsed = adapter.fromJson(body)
                if (parsed != null && parsed.response.equals("True", ignoreCase = true)) {
                    memoryCache[cacheKey] = parsed
                    return@withContext parsed
                }
            }
        } catch (e: Exception) {
            Log.d("OmdbRepository", "OMDb fetch failed for '$title': ${e.message}")
        }
        null
    }

    companion object {
        val instance by lazy { OmdbRepository() }
    }
}
