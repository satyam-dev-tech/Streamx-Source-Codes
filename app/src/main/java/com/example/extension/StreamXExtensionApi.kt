package com.example.extension

import com.example.model.ContentType
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource

/**
 * Lifecycle of an installed provider. Only [ProviderState.REGISTERED] providers are searched.
 */
enum class ProviderState {
    /** Record persisted, provider object not yet constructed. */
    INSTALLED,

    /** Provider object constructed and its contract validated, but not registered for search. */
    INITIALIZED,

    /** Initialized, registered with the search engine and reported as searchable. */
    REGISTERED,

    /** Installed but initialization failed. [ProviderStatus.lastError] says why. */
    FAILED,

    /** Installed but the manifest declares nothing StreamX can execute (e.g. .cs3 bytecode). */
    UNSUPPORTED,

    /** Explicitly disabled by the user. */
    DISABLED
}

data class ProviderInitResult(val success: Boolean, val message: String)

data class ProviderHealthResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L,
    val sampleCount: Int = 0
)

data class ProviderStatus(
    val providerId: String,
    val name: String,
    val state: ProviderState,
    val isSearchable: Boolean,
    val message: String,
    val lastError: String? = null,
    val lastCheckedAt: Long = 0L
)

data class HomeCatalog(
    val featured: List<MediaItem> = emptyList(),
    val trending: List<MediaItem> = emptyList(),
    val popularMovies: List<MediaItem> = emptyList(),
    val popularTvShows: List<MediaItem> = emptyList(),
    val anime: List<MediaItem> = emptyList(),
    val recentlyAdded: List<MediaItem> = emptyList(),
    val documentaries: List<MediaItem> = emptyList()
) {
    val isEmpty: Boolean
        get() = featured.isEmpty() && trending.isEmpty() && popularMovies.isEmpty() &&
                popularTvShows.isEmpty() && anime.isEmpty() && recentlyAdded.isEmpty() &&
                documentaries.isEmpty()

    companion object {
        val EMPTY = HomeCatalog()
    }
}

/**
 * A provider StreamX can actually execute.
 *
 * Implementations must return only data they really obtained: no placeholder titles, no
 * synthesized stream URLs. When a provider cannot resolve a playable source it must throw
 * [ProviderResolutionException] with an accurate explanation.
 */
interface ContentProviderPlugin {
    val id: String
    val repoId: String
    val name: String
    val version: String
    val author: String
    val description: String
    val supportedTypes: List<ContentType>
    val iconUrl: String

    /** True only when this provider can perform a genuine catalog/search request. */
    val isSearchable: Boolean

    /** Validates the provider contract. Must not invent data. */
    suspend fun initialize(): ProviderInitResult

    suspend fun getHomeCatalog(): HomeCatalog

    suspend fun search(query: String, filterType: ContentType?): List<MediaItem>

    /** [contentId] is the provider's own identifier, never a StreamX composite id. */
    suspend fun getMediaDetails(contentId: String): MediaItem?

    suspend fun getEpisodeSources(media: MediaItem, episode: Episode): List<StreamSource>

    /**
     * CloudStream-style progressive source resolution: emits each [StreamSource] as soon as it is
     * extracted so the player can open immediately and support "Skip Loading".
     */
    fun getEpisodeSourcesStreaming(media: MediaItem, episode: Episode): kotlinx.coroutines.flow.Flow<StreamSource> =
        kotlinx.coroutines.flow.flow {
            getEpisodeSources(media, episode).forEach { emit(it) }
        }

    suspend fun healthCheck(): ProviderHealthResult
}

class ProviderResolutionException(message: String) : Exception(message)

/**
 * Stable key helpers. A [MediaItem.id] is always `providerId::contentId`, so a result can never be
 * resolved through a different provider that happens to carry the same title.
 */
object ProviderRef {
    private const val SEP = "::"

    fun encode(providerId: String, contentId: String): String = "$providerId$SEP$contentId"

    fun providerId(stableId: String): String =
        if (stableId.contains(SEP)) stableId.substringBefore(SEP) else ""

    fun contentId(stableId: String): String =
        if (stableId.contains(SEP)) stableId.substringAfter(SEP) else stableId
}

data class ProviderSearchReport(
    val providerId: String,
    val providerName: String,
    val resultCount: Int,
    val latencyMs: Long = 0L,
    val isSuccessful: Boolean = true,
    val errorMessage: String? = null
)

sealed class SearchUpdate {
    data class ProviderStarted(val providerId: String, val providerName: String) : SearchUpdate()
    data class ProviderFinished(
        val report: ProviderSearchReport,
        val items: List<MediaItem>
    ) : SearchUpdate()

    data class Completed(
        val totalResults: Int,
        val reports: List<ProviderSearchReport>
    ) : SearchUpdate()
}
