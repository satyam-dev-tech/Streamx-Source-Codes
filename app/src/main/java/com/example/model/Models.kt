package com.example.model

enum class ContentType(val label: String) {
    MOVIE("Movie"),
    TV_SERIES("TV Series"),
    ANIME("Anime"),
    DOCUMENTARY("Documentary")
}

/**
 * A single piece of content returned by a provider.
 *
 * [id] is a globally unique key of the form `providerId::contentId`
 * (see [com.example.extension.ProviderRef]).
 * [contentId] is the identifier the *owning provider* uses; it is the only id that may be
 * sent back to that provider when resolving details or playable sources.
 */
data class MediaItem(
    val id: String,
    val title: String,
    val overview: String,
    val posterUrl: String,
    val backdropUrl: String,
    val releaseYear: Int,
    val genres: List<String>,
    val rating: Double,
    val durationMinutes: Int,
    val type: ContentType,
    val seasonsCount: Int = 1,
    val episodes: List<Episode> = emptyList(),
    val cast: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val isFeatured: Boolean = false,
    val isTrending: Boolean = false,
    val isPopular: Boolean = false,
    val providerId: String = "",
    val providerName: String = "",
    val contentId: String = "",
    val license: String = "",
    val imdbRating: String? = null,
    val imdbVotes: String? = null,
    val imdbId: String? = null,
    val rtRating: String? = null,
    val metaRating: String? = null,
    val traktRating: String? = null,
    val tmdbRating: String? = null,
    val recommendations: List<MediaItem> = emptyList(),
    val shareUrl: String = ""
)

data class Episode(
    val id: String,
    val mediaId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val overview: String,
    val durationMinutes: Int,
    val thumbnailUrl: String,
    val streamSources: List<StreamSource> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val contentId: String = ""
)

data class StreamSource(
    val id: String,
    val name: String,
    val quality: String,
    val url: String,
    val format: String = "MP4", // MP4, HLS, DASH
    val isAuthorized: Boolean = true,
    val providerName: String = "",
    val headers: Map<String, String> = emptyMap()
)

data class SubtitleTrack(
    val id: String,
    val label: String,
    val language: String,
    val url: String,
    val isDefault: Boolean = false
)

data class ExtensionRepo(
    val id: String,
    val name: String,
    val url: String,
    val description: String,
    val pluginCount: Int,
    val isEnabled: Boolean = true,
    val isOfficial: Boolean = true
)

data class ExtensionPlugin(
    val id: String,
    val repoId: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val iconUrl: String,
    val supportedTypes: List<ContentType>,
    val isInstalled: Boolean = true,
    val isEnabled: Boolean = true,
    val state: String = "INSTALLED",
    val isSearchable: Boolean = false,
    val statusMessage: String = "",
    val lastError: String? = null,
    val updateAvailable: Boolean = false
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED
}

data class DownloadInfo(
    val id: String,
    val mediaId: String,
    val episodeId: String,
    val title: String,
    val subTitle: String,
    val posterUrl: String,
    val streamUrl: String,
    val progress: Float, // 0.0 to 1.0
    val status: DownloadStatus,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val localFilePath: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)
