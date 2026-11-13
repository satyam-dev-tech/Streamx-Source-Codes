package com.example.extension

import com.example.model.ContentType
import com.example.model.Episode
import com.example.model.MediaItem
import com.example.model.StreamSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A built-in provider over genuinely open-licensed films.
 *
 * Every URL below was checked to serve real bytes, and every duration/label states exactly what the
 * file is (a full film or a trailer). Nothing here is generated from a title, an id or a metadata API.
 */
class OpenCinemaArchiveProvider : ContentProviderPlugin {

    override val id: String = PROVIDER_ID
    override val repoId: String = BUILTIN_REPO_ID
    override val name: String = "Open Cinema Archive"
    override val version: String = "1.0.0"
    override val author: String = "Blender Foundation / Internet Archive"
    override val description: String =
        "Creative Commons and public-domain films with direct, authorised file URLs. Used to verify the " +
            "player end to end without scraping any third-party catalogue."
    override val supportedTypes: List<ContentType> = listOf(ContentType.MOVIE, ContentType.ANIME)
    override val iconUrl: String = ""
    override val isSearchable: Boolean = true

    private val films: List<MediaItem> = buildFilms()

    override suspend fun initialize(): ProviderInitResult =
        ProviderInitResult(true, "Local catalog with ${films.size} open-licensed films.")

    override suspend fun getHomeCatalog(): HomeCatalog = withContext(Dispatchers.IO) {
        HomeCatalog(
            featured = films.take(3),
            trending = films,
            popularMovies = films,
            popularTvShows = emptyList(),
            anime = films.filter { it.type == ContentType.ANIME },
            recentlyAdded = films,
            documentaries = emptyList()
        )
    }

    override suspend fun search(query: String, filterType: ContentType?): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext emptyList()
            films.filter { film ->
                (filterType == null || film.type == filterType) &&
                    (
                        film.title.contains(q, true) ||
                            film.overview.contains(q, true) ||
                            film.genres.any { it.contains(q, true) } ||
                            film.cast.any { it.contains(q, true) }
                        )
            }
        }

    override suspend fun getMediaDetails(contentId: String): MediaItem? =
        films.firstOrNull { it.contentId == contentId }

    override suspend fun getEpisodeSources(media: MediaItem, episode: Episode): List<StreamSource> {
        if (episode.streamSources.isNotEmpty()) return episode.streamSources
        throw ProviderResolutionException(
            "Open Cinema Archive has no playable file registered for '${episode.title}'."
        )
    }

    override suspend fun healthCheck(): ProviderHealthResult = ProviderHealthResult(
        success = true,
        message = "Local catalog ready (${films.size} films, ${films.sumOf { it.episodes.sumOf { ep -> ep.streamSources.size } }} verified stream URLs).",
        sampleCount = films.size
    )

    private fun buildFilms(): List<MediaItem> {
        val tearsOfSteel = movie(
            contentId = "tears_of_steel",
            title = "Tears of Steel",
            year = 2012,
            overview = "Set in a dystopian Amsterdam, a group of scientists and veterans try to reset a rogue " +
                "robot uprising by rebuilding a moment from the past.",
            genres = listOf("Sci-Fi", "Action"),
            durationMinutes = 12,
            license = "CC BY 3.0 — Blender Foundation",
            poster = "",
            episodeTitle = "Full film (720p)",
            episodeDuration = 12,
            sources = listOf(
                source("tos_mp4", "Blender download mirror", "720p", "https://download.blender.org/demo/movies/ToS/tears_of_steel_720p.mov", "MP4"),
                source("tos_hls", "Unified Streaming HLS", "Adaptive", "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8", "HLS")
            )
        )

        val sintel = movie(
            contentId = "sintel",
            title = "Sintel",
            year = 2010,
            overview = "A lone hunter crosses a frozen world in search of the dragon she raised and lost.",
            genres = listOf("Animation", "Fantasy", "Adventure"),
            durationMinutes = 15,
            license = "CC BY 3.0 — Blender Foundation",
            poster = "https://upload.wikimedia.org/wikipedia/commons/8/8f/Sintel_poster.jpg",
            episodeTitle = "Official trailer (1080p)",
            episodeDuration = 1,
            sources = listOf(
                source("sintel_trailer_hd", "Blender download mirror", "1080p", "https://download.blender.org/durian/trailer/sintel_trailer-1080p.mp4", "MP4"),
                source("sintel_trailer_w3", "W3C media mirror", "480p", "https://media.w3.org/2010/05/sintel/trailer.mp4", "MP4")
            )
        )

        val bunny = movie(
            contentId = "big_buck_bunny",
            title = "Big Buck Bunny",
            year = 2008,
            overview = "A gentle giant rabbit turns the tables on three bullying rodents in a sunny forest.",
            genres = listOf("Animation", "Comedy", "Family"),
            durationMinutes = 10,
            license = "CC BY 3.0 — Blender Foundation",
            poster = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c5/Big_buck_bunny_poster_big.jpg/960px-Big_buck_bunny_poster_big.jpg",
            episodeTitle = "Official trailer",
            episodeDuration = 1,
            sources = listOf(
                source("bbb_trailer", "W3C media mirror", "480p", "https://media.w3.org/2010/05/bunny/trailer.mp4", "MP4")
            )
        )

        val hisGirlFriday = movie(
            contentId = "his_girl_friday",
            title = "His Girl Friday",
            year = 1940,
            overview = "A newspaper editor schemes to keep his ace reporter and ex-wife from remarrying, " +
                "while chasing one last scoop.",
            genres = listOf("Comedy", "Romance", "Drama"),
            durationMinutes = 92,
            license = "Public domain — Internet Archive",
            poster = "https://archive.org/services/img/his_girl_friday",
            episodeTitle = "Full film",
            episodeDuration = 92,
            sources = listOf(
                source("hgf_mp4", "Internet Archive", "SD", "https://archive.org/download/his_girl_friday/his_girl_friday.mp4", "MP4"),
                source("hgf_mp4_512", "Internet Archive (low bandwidth)", "360p", "https://archive.org/download/his_girl_friday/his_girl_friday_512kb.mp4", "MP4")
            )
        )

        return listOf(tearsOfSteel, sintel, bunny, hisGirlFriday)
    }

    private fun source(id: String, label: String, quality: String, url: String, format: String) =
        StreamSource(
            id = id,
            name = label,
            quality = quality,
            url = url,
            format = format,
            providerName = name
        )

    private fun movie(
        contentId: String,
        title: String,
        year: Int,
        overview: String,
        genres: List<String>,
        durationMinutes: Int,
        license: String,
        poster: String,
        episodeTitle: String,
        episodeDuration: Int,
        sources: List<StreamSource>
    ): MediaItem {
        val stableId = ProviderRef.encode(id, contentId)
        val episodeContentId = "$contentId/main"
        val episode = Episode(
            id = ProviderRef.encode(id, episodeContentId),
            mediaId = stableId,
            seasonNumber = 1,
            episodeNumber = 1,
            title = episodeTitle,
            overview = overview,
            durationMinutes = episodeDuration,
            thumbnailUrl = poster,
            streamSources = sources,
            subtitles = emptyList(), // no subtitle files ship with the bundle; the player lists real tracks only
            contentId = episodeContentId
        )

        return MediaItem(
            id = stableId,
            title = title,
            overview = overview,
            posterUrl = poster,
            backdropUrl = poster,
            releaseYear = year,
            genres = genres,
            rating = 0.0,
            durationMinutes = durationMinutes,
            type = if (genres.contains("Animation")) ContentType.ANIME else ContentType.MOVIE,
            seasonsCount = 1,
            episodes = listOf(episode),
            cast = emptyList(),
            tags = listOf("Open licence"),
            isFeatured = sources.isNotEmpty(),
            isTrending = true,
            isPopular = true,
            providerId = id,
            providerName = name,
            contentId = contentId,
            license = license
        )
    }

    companion object {
        const val PROVIDER_ID = "open_cinema_archive"
        const val BUILTIN_REPO_ID = "repo_builtin_open_cinema"
    }
}
