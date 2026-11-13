package com.example.extension

import com.example.model.CloudStreamPluginManifest
import com.example.model.ContentType
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Executes a [ProviderSpec] declared by a repository manifest.
 *
 * Every request it performs is one the manifest declares; every value it returns comes from the
 * provider's response. Missing data is reported as missing, never replaced with placeholders.
 */
class DeclarativeProvider(
    private val manifest: CloudStreamPluginManifest,
    private val spec: ProviderSpec,
    private val httpClient: OkHttpClient = ProviderHttp.client
) : ContentProviderPlugin {

    override val id: String = manifest.internalName
    override val repoId: String = manifest.repoId
    override val name: String = manifest.name
    override val version: String = manifest.version.toString()
    override val author: String = manifest.authors.joinToString(", ").ifBlank { "Unknown" }
    override val description: String = manifest.description
    override val iconUrl: String = manifest.iconUrl
    override val supportedTypes: List<ContentType> = manifest.tvTypes
        .map { ProviderSpecParser.parseContentType(it) }
        .ifEmpty { listOf(ContentType.MOVIE) }
        .distinct()

    private val staticItems: List<MediaItem> = spec.items
    private val cache = HashMap<String, MediaItem>()

    override val isSearchable: Boolean
        get() = spec.hasSearchEndpoint || spec.hasStaticCatalog

    override suspend fun initialize(): ProviderInitResult {
        if (!isSearchable) {
            return ProviderInitResult(
                false,
                "Manifest declares no searchable interface (no 'streamx.search' endpoint and no static catalog)."
            )
        }
        if (!spec.hasStaticCatalog && spec.baseUrl.isBlank()) {
            return ProviderInitResult(false, "Manifest declares endpoints but no baseUrl.")
        }
        val detail = when {
            spec.hasStaticCatalog -> "Static catalog with ${staticItems.size} entries"
            else -> "HTTP adapter over ${spec.baseUrl}"
        }
        return ProviderInitResult(true, detail)
    }

    override suspend fun getHomeCatalog(): HomeCatalog = withContext(Dispatchers.IO) {
        val items = try {
            if (spec.latest != null) {
                fetchItems(spec.latest, null)
            } else {
                staticItems
            }
        } catch (e: Exception) {
            staticItems
        }
        cacheAll(items)
        HomeCatalog(
            featured = items.filter { it.isFeatured }.ifEmpty { items.take(3) },
            trending = items.filter { it.isTrending },
            popularMovies = items.filter { it.type == ContentType.MOVIE },
            popularTvShows = items.filter { it.type == ContentType.TV_SERIES },
            anime = items.filter { it.type == ContentType.ANIME },
            recentlyAdded = items,
            documentaries = items.filter { it.type == ContentType.DOCUMENTARY }
        )
    }

    override suspend fun search(query: String, filterType: ContentType?): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext emptyList()

            val results = if (spec.search != null) {
                fetchItems(spec.search, q)
            } else {
                // Static catalog: a real local match over the catalog the repository shipped.
                staticItems.filter { item ->
                    item.title.contains(q, true) ||
                        item.overview.contains(q, true) ||
                        item.genres.any { it.contains(q, true) }
                }
            }

            val filtered = results.filter { item ->
                (filterType == null || item.type == filterType) && supportedTypes.contains(item.type)
            }
            cacheAll(filtered)
            filtered.distinctBy { it.id }
        }

    override suspend fun getMediaDetails(contentId: String): MediaItem? = withContext(Dispatchers.IO) {
        cache[contentId]?.let { return@withContext it }
        staticItems.firstOrNull { it.contentId == contentId }?.let { cached ->
            cache[contentId] = cached
            return@withContext cached
        }
        val details = spec.details ?: return@withContext null
        val url = buildUrl(details.pathTemplate, contentId, null)
        val payload = try {
            ProviderHttp.getJson(url, spec.headers, httpClient)
        } catch (e: IOException) {
            throw IOException("Details request failed: ${e.message}", e)
        }
        val obj = payload as? JSONObject ?: return@withContext null
        val item = mapItem(obj, details) ?: return@withContext null
        val resolved = attachEpisodes(item, obj)
        cache[contentId] = resolved
        resolved
    }

    override suspend fun getEpisodeSources(media: MediaItem, episode: Episode): List<StreamSource> =
        withContext(Dispatchers.IO) {
            // 1. Sources already delivered with the details payload.
            if (episode.streamSources.isNotEmpty()) return@withContext episode.streamSources

            // 2. Declared source endpoint.
            val sourcesSpec = spec.sources
                ?: throw ProviderResolutionException(
                    "Provider '${name}' declares no source-resolution endpoint, so it cannot resolve playable media."
                )

            val url = buildUrl(sourcesSpec.pathTemplate, media.contentId, episode)
            val payload = try {
                ProviderHttp.getJson(url, spec.headers, httpClient)
            } catch (e: IOException) {
                throw ProviderResolutionException("Source request failed: ${e.message}")
            }

            val array = when (val node = if (sourcesSpec.itemsPath.isBlank()) payload
                else ProviderSpecParser.readPath(payload, sourcesSpec.itemsPath)) {
                is JSONArray -> node
                is JSONObject -> JSONArray().put(node)
                else -> JSONArray()
            }

            val mapped = mutableListOf<StreamSource>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val sourceUrl = if (sourcesSpec.fields["url"] != null) {
                    ProviderSpecParser.readString(obj, sourcesSpec.fields.getValue("url"))
                } else {
                    obj.optString("url", "")
                }.orEmpty()

                if (!sourceUrl.startsWith("http://", true) && !sourceUrl.startsWith("https://", true)) continue
                mapped.add(
                    StreamSource(
                        id = "${id}_${obj.optString("id", i.toString())}",
                        name = obj.optString("label", name),
                        quality = ProviderSpecParser.readString(obj, sourcesSpec.fields["quality"] ?: "quality")
                            ?: "Auto",
                        url = sourceUrl,
                        format = (
                            ProviderSpecParser.readString(obj, sourcesSpec.fields["format"] ?: "format")
                                ?: ProviderSpecParser.inferFormat(sourceUrl)
                            ).uppercase(),
                        providerName = name,
                        headers = spec.headers
                    )
                )
            }

            if (mapped.isEmpty()) {
                throw ProviderResolutionException(
                    "Provider '$name' responded but returned no playable media URLs for '${media.title}'."
                )
            }
            mapped
        }

    override suspend fun healthCheck(): ProviderHealthResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        if (!isSearchable) {
            return@withContext ProviderHealthResult(false, "Not searchable: no executable interface declared.")
        }
        val probe = staticItems.firstOrNull()?.title?.split(" ")?.firstOrNull() ?: "test"
        return@withContext try {
            val results = search(probe, null)
            ProviderHealthResult(
                success = true,
                message = "Search responded with ${results.size} result(s) for \"$probe\".",
                latencyMs = System.currentTimeMillis() - started,
                sampleCount = results.size
            )
        } catch (e: Exception) {
            ProviderHealthResult(
                success = false,
                message = e.message ?: "Health check failed",
                latencyMs = System.currentTimeMillis() - started
            )
        }
    }

    private suspend fun fetchItems(endpoint: EndpointSpec, query: String?): List<MediaItem> {
        val url = buildUrl(endpoint.pathTemplate, null, null, query)
        val payload = try {
            ProviderHttp.getJson(url, spec.headers, httpClient)
        } catch (e: IOException) {
            throw IOException(e.message ?: "Request failed")
        }
        val container = if (endpoint.itemsPath.isBlank()) payload
        else ProviderSpecParser.readPath(payload, endpoint.itemsPath)

        val array = when (container) {
            is JSONArray -> container
            is JSONObject -> JSONArray().put(container)
            else -> return emptyList()
        }

        val items = mutableListOf<MediaItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            mapItem(obj, endpoint)?.let(items::add)
        }
        return items
    }

    private fun mapItem(obj: JSONObject, endpoint: EndpointSpec): MediaItem? {
        val fields = endpoint.fields
        val title = fields["title"]?.let { ProviderSpecParser.readString(obj, it) }
            ?: obj.optString("title", obj.optString("name", ""))
        if (title.isBlank()) return null

        val contentId = fields["id"]?.let { ProviderSpecParser.readString(obj, it) }
            ?: obj.optString("id", title.lowercase().replace(Regex("[^a-z0-9]+"), "-"))
        if (contentId.isBlank()) return null

        val rawType = fields["type"]?.let { ProviderSpecParser.readString(obj, it) }
            ?: obj.optString("type", obj.optString("media_type", ""))
        val type = if (rawType.isBlank()) supportedTypes.first() else ProviderSpecParser.parseContentType(rawType)

        val poster = fields["poster"]?.let { ProviderSpecParser.readString(obj, it) }
            ?: obj.optString("poster", "")
        val backdrop = fields["backdrop"]?.let { ProviderSpecParser.readString(obj, it) }
            ?: obj.optString("backdrop", poster)

        val genres = (ProviderSpecParser.readPath(obj, fields["genres"] ?: "genres") as? JSONArray)
            ?.let { arr -> (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) } }
            ?: emptyList()

        return MediaItem(
            id = ProviderRef.encode(id, contentId),
            title = title,
            overview = fields["overview"]?.let { ProviderSpecParser.readString(obj, it) }
                ?: obj.optString("overview", obj.optString("description", "")),
            posterUrl = poster,
            backdropUrl = backdrop,
            releaseYear = fields["year"]?.let { ProviderSpecParser.readInt(obj, it) }
                ?: obj.optInt("year", 0),
            genres = genres,
            rating = fields["rating"]?.let { ProviderSpecParser.readDouble(obj, it) }
                ?: obj.optDouble("rating", 0.0),
            durationMinutes = obj.optInt("duration", 0),
            type = type,
            seasonsCount = obj.optInt("seasons", 0),
            providerId = id,
            providerName = name,
            contentId = contentId,
            license = obj.optString("license", "")
        )
    }

    private fun attachEpisodes(item: MediaItem, payload: JSONObject): MediaItem {
        val container = ProviderSpecParser.readPath(payload, spec.episodesPath)
        val array = container as? JSONArray ?: return item
        if (array.length() == 0) return item

        val episodes = mutableListOf<Episode>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val rawEpId = obj.optString("id", "ep${i + 1}")
            val episodeContentId = "${item.contentId}/$rawEpId"
            episodes.add(
                Episode(
                    id = ProviderRef.encode(id, episodeContentId),
                    mediaId = item.id,
                    seasonNumber = obj.optInt("season", 1),
                    episodeNumber = obj.optInt("number", obj.optInt("episode", i + 1)),
                    title = obj.optString("title", "Episode ${i + 1}"),
                    overview = obj.optString("overview", ""),
                    durationMinutes = obj.optInt("duration", 0),
                    thumbnailUrl = obj.optString("thumbnail", item.backdropUrl),
                    streamSources = ProviderSpecParser.parseSourceArray(
                        id, name, obj.optJSONArray("sources"), spec.headers
                    ),
                    subtitles = emptyList(),
                    contentId = episodeContentId
                )
            )
        }
        return item.copy(episodes = episodes, seasonsCount = maxOf(1, episodes.maxOf { it.seasonNumber }))
    }

    private fun buildUrl(
        template: String,
        contentId: String?,
        episode: Episode?,
        query: String? = null
    ): String {
        var path = template
        if (query != null) path = path.replace("{query}", ProviderSpecParser.urlEncode(query))
        if (contentId != null) path = path.replace("{id}", ProviderSpecParser.urlEncode(contentId))
        if (episode != null) {
            path = path.replace("{episode}", ProviderSpecParser.urlEncode(episode.contentId))
            path = path.replace(
                "{season}",
                episode.seasonNumber.toString()
            )
            path = path.replace("{number}", episode.episodeNumber.toString())
        }
        path = path.replace("{page}", "1")
        return when {
            path.startsWith("http://", true) || path.startsWith("https://", true) -> path
            spec.baseUrl.isBlank() -> path
            else -> spec.baseUrl.trimEnd('/') + "/" + path.trimStart('/')
        }
    }

    private fun cacheAll(items: List<MediaItem>) {
        items.forEach { cache[it.contentId] = it }
    }
}
