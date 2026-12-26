package com.example.extension

import com.example.model.ContentType
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import com.example.model.SubtitleTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Declarative provider contract that StreamX can genuinely execute.
 *
 * A repository plugin entry may carry a `streamx` object. Two shapes are accepted:
 *
 * 1. Static catalog:
 * ```json
 * { "name": "My Provider", "internalName": "my.provider", "tvTypes": ["Movie"],
 *   "streamx": { "items": [ { "id": "a", "title": "A", "episodes": [ { "id": "full",
 *                "sources": [ { "url": "https://host/a.mp4", "quality": "1080p" } ] } ] } ] } }
 * ```
 *
 * 2. JSON HTTP endpoints:
 * ```json
 * { "streamx": {
 *     "baseUrl": "https://api.example.com",
 *     "search": { "path": "/search?q={query}", "itemsPath": "results",
 *                 "fields": { "id": "id", "title": "title", "year": "year" } },
 *     "details": { "path": "/item/{id}", "fields": { "title": "title" } },
 *     "episodesPath": "seasons.0.episodes",
 *     "sources": { "path": "/item/{id}/sources", "itemsPath": "links",
 *                  "fields": { "url": "url", "quality": "quality" } } } }
 * ```
 *
 * This is deliberately not a scripting runtime: it can only issue the declared HTTP requests and
 * read declared JSON fields. Downloaded code (DEX/APK/.cs3) is never loaded.
 */
data class EndpointSpec(
    val pathTemplate: String,
    val itemsPath: String = "",
    val fields: Map<String, String> = emptyMap()
)

data class ProviderSpec(
    val baseUrl: String,
    val search: EndpointSpec? = null,
    val latest: EndpointSpec? = null,
    val details: EndpointSpec? = null,
    val sources: EndpointSpec? = null,
    val episodesPath: String = "episodes",
    val headers: Map<String, String> = emptyMap(),
    val items: List<MediaItem> = emptyList()
) {
    val hasStaticCatalog: Boolean get() = items.isNotEmpty()
    val hasSearchEndpoint: Boolean get() = search != null
}

internal object ProviderHttp {
    val client: OkHttpClient
        get() = com.example.network.StreamXNetwork.providerClient

    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    suspend fun getJson(
        url: String,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient = this.client
    ): Any = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw IOException("Network error contacting ${request.url.host}: ${e.message}", e)
        }

        response.use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} from ${request.url.host}${request.url.encodedPath}")
            }
            if (body.isBlank()) {
                throw IOException("Empty response from ${request.url.host}${request.url.encodedPath}")
            }
            val trimmed = body.trimStart()
            when {
                trimmed.startsWith("{") -> JSONObject(body)
                trimmed.startsWith("[") -> JSONArray(body)
                else -> throw IOException(
                    "Response from ${request.url.host} is not JSON (received ${body.take(40).replace("\n", " ")}…)"
                )
            }
        }
    }
}

object ProviderSpecParser {

    fun parseSpec(json: JSONObject): ProviderSpec? {
        val streamx = json.optJSONObject("streamx") ?: return null
        val baseUrl = streamx.optString("baseUrl", "").trim()
        val headers = parseStringMap(streamx.optJSONObject("headers"))
        val search = parseEndpoint(streamx.optJSONObject("search"))
        val latest = parseEndpoint(streamx.optJSONObject("latest"))
        val details = parseEndpoint(streamx.optJSONObject("details"))
        val sources = parseEndpoint(streamx.optJSONObject("sources"))
        val episodesPath = streamx.optString("episodesPath", "episodes")
        val hasEndpoints = search != null || latest != null || details != null || sources != null
        if (baseUrl.isBlank() && hasEndpoints) return null

        // Static items are parsed with the plugin identity applied by the caller.
        return ProviderSpec(
            baseUrl = baseUrl,
            search = search,
            latest = latest,
            details = details,
            sources = sources,
            episodesPath = episodesPath,
            headers = headers,
            items = emptyList()
        )
    }

    fun parseStaticItems(
        pluginId: String,
        providerName: String,
        json: JSONObject
    ): List<MediaItem> {
        val streamx = json.optJSONObject("streamx") ?: return emptyList()
        val items = streamx.optJSONArray("items") ?: return emptyList()
        val result = mutableListOf<MediaItem>()
        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            parseStaticItem(pluginId, providerName, obj, parseStringMap(streamx.optJSONObject("headers")))?.let(result::add)
        }
        return result
    }

    fun parseStaticItem(
        pluginId: String,
        providerName: String,
        obj: JSONObject,
        inheritedHeaders: Map<String, String> = emptyMap()
    ): MediaItem? {
        val rawId = obj.optString("id", "").ifBlank {
            obj.optString("title", "").lowercase().replace(Regex("[^a-z0-9]+"), "-")
        }
        if (rawId.isBlank()) return null
        val title = obj.optString("title", "").ifBlank { return null }
        val type = parseContentType(obj.optString("type", "movie"))
        val stableId = ProviderRef.encode(pluginId, rawId)

        val episodes = mutableListOf<Episode>()
        val episodesArray = obj.optJSONArray("episodes")
        if (episodesArray != null) {
            for (i in 0 until episodesArray.length()) {
                val epObj = episodesArray.optJSONObject(i) ?: continue
                parseStaticEpisode(pluginId, providerName, stableId, rawId, epObj, i + 1, inheritedHeaders)?.let(episodes::add)
            }
        }

        return MediaItem(
            id = stableId,
            title = title,
            overview = obj.optString("overview", ""),
            posterUrl = obj.optString("poster", ""),
            backdropUrl = obj.optString("backdrop", obj.optString("poster", "")),
            releaseYear = obj.optInt("year", 0),
            genres = parseStringList(obj.optJSONArray("genres")),
            rating = obj.optDouble("rating", 0.0),
            durationMinutes = obj.optInt("duration", 0),
            type = type,
            seasonsCount = obj.optInt("seasons", if (episodes.isEmpty()) 0 else maxOf(1, episodes.maxOf { it.seasonNumber })),
            episodes = episodes,
            cast = parseStringList(obj.optJSONArray("cast")),
            tags = parseStringList(obj.optJSONArray("tags")),
            providerId = pluginId,
            providerName = providerName,
            contentId = rawId,
            license = obj.optString("license", "")
        )
    }

    private fun parseStaticEpisode(
        pluginId: String,
        providerName: String,
        stableMediaId: String,
        mediaContentId: String,
        obj: JSONObject,
        index: Int,
        inheritedHeaders: Map<String, String>
    ): Episode? {
        val rawEpId = obj.optString("id", "").ifBlank { "ep$index" }
        val episodeContentId = "$mediaContentId/$rawEpId"
        val sources = parseSourceArray(pluginId, providerName, obj.optJSONArray("sources"), inheritedHeaders)
        return Episode(
            id = ProviderRef.encode(pluginId, episodeContentId),
            mediaId = stableMediaId,
            seasonNumber = obj.optInt("season", 1),
            episodeNumber = obj.optInt("number", index),
            title = obj.optString("title", "Episode $index"),
            overview = obj.optString("overview", ""),
            durationMinutes = obj.optInt("duration", 0),
            thumbnailUrl = obj.optString("thumbnail", ""),
            streamSources = sources,
            subtitles = parseSubtitleArray(obj.optJSONArray("subtitles")),
            contentId = episodeContentId
        )
    }

    fun parseSourceArray(
        pluginId: String,
        providerName: String,
        array: JSONArray?,
        inheritedHeaders: Map<String, String> = emptyMap()
    ): List<StreamSource> {
        if (array == null) return emptyList()
        val sources = mutableListOf<StreamSource>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url", "").trim()
            // Only http(s) media URLs are accepted; anything else is discarded, never synthesized.
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
            val format = obj.optString("format", inferFormat(url)).uppercase()
            sources.add(
                StreamSource(
                    id = "${pluginId}_${obj.optString("id", i.toString())}",
                    name = obj.optString("label", providerName),
                    quality = obj.optString("quality", "Auto"),
                    url = url,
                    format = format,
                    providerName = providerName,
                    headers = inheritedHeaders + parseStringMap(obj.optJSONObject("headers"))
                )
            )
        }
        return sources
    }

    private fun parseSubtitleArray(array: JSONArray?): List<SubtitleTrack> {
        if (array == null) return emptyList()
        val subs = mutableListOf<SubtitleTrack>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val url = obj.optString("url", "")
            if (!url.startsWith("http", true)) continue
            subs.add(
                SubtitleTrack(
                    id = obj.optString("id", "sub$i"),
                    label = obj.optString("label", "Subtitle $i"),
                    language = obj.optString("language", "und"),
                    url = url,
                    isDefault = obj.optBoolean("default", i == 0)
                )
            )
        }
        return subs
    }

    fun parseContentType(raw: String): ContentType = when {
        raw.contains("anime", true) -> ContentType.ANIME
        raw.contains("series", true) || raw.contains("tv", true) || raw.contains("show", true) -> ContentType.TV_SERIES
        raw.contains("docu", true) -> ContentType.DOCUMENTARY
        else -> ContentType.MOVIE
    }

    fun inferFormat(url: String): String = when {
        url.contains(".m3u8", true) -> "HLS"
        url.contains(".mpd", true) -> "DASH"
        else -> "MP4"
    }

    private fun parseEndpoint(json: JSONObject?): EndpointSpec? {
        if (json == null) return null
        val path = json.optString("path", "").trim()
        if (path.isBlank()) return null
        val fields = mutableMapOf<String, String>()
        json.optJSONObject("fields")?.let { fieldObj ->
            fieldObj.keys().forEach { key -> fields[key] = fieldObj.optString(key) }
        }
        return EndpointSpec(
            pathTemplate = path,
            itemsPath = json.optString("itemsPath", ""),
            fields = fields
        )
    }

    private fun parseStringMap(json: JSONObject?): Map<String, String> {
        if (json == null) return emptyMap()
        val map = mutableMapOf<String, String>()
        json.keys().forEach { key -> map[key] = json.optString(key) }
        return map
    }

    private fun parseStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val value = array.optString(i)
            if (value.isNotBlank()) list.add(value)
        }
        return list
    }

    /**
     * Simple dotted JSON path lookup. Supports object keys and numeric array indexes,
     * e.g. `data.0.title`. Returns null when the path does not exist.
     */
    fun readPath(root: Any?, path: String): Any? {
        if (path.isBlank()) return root
        var current: Any? = root
        for (segment in path.split('.')) {
            if (segment.isEmpty()) continue
            current = when (val node = current) {
                is JSONObject -> if (node.has(segment)) node.opt(segment) else return null
                is JSONArray -> {
                    val index = segment.toIntOrNull() ?: return null
                    if (index < 0 || index >= node.length()) return null
                    node.opt(index)
                }
                else -> return null
            }
        }
        return current
    }

    fun readString(root: Any?, path: String): String? {
        val value = readPath(root, path) ?: return null
        return when (value) {
            is String -> value
            is Number, is Boolean -> value.toString()
            JSONObject.NULL -> null
            else -> null
        }
    }

    fun readInt(root: Any?, path: String): Int? {
        val value = readPath(root, path) ?: return null
        return when (value) {
            is Number -> value.toInt()
            is String -> value.take(4).toIntOrNull() ?: value.toIntOrNull()
            else -> null
        }
    }

    fun readDouble(root: Any?, path: String): Double? {
        val value = readPath(root, path) ?: return null
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        }
    }

    fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
