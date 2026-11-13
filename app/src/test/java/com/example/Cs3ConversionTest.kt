package com.example

import com.example.extension.ProviderRef
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.SubtitleFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DummyMainApi : MainAPI() {
    override var name = "DummyApi"
    override var mainUrl = "https://dummy.example"
}

class Cs3ConversionTest {

    private val mainApi = DummyMainApi()

    @Test
    fun testProviderRefEncodingAndDecoding() {
        val providerId = "provider.test.hd"
        val contentId = "/movie/avatar-2022"
        val encoded = ProviderRef.encode(providerId, contentId)

        assertEquals("provider.test.hd::/movie/avatar-2022", encoded)
        assertEquals(providerId, ProviderRef.providerId(encoded))
        assertEquals(contentId, ProviderRef.contentId(encoded))
    }

    @Test
    fun testMovieSearchResponseMapping() {
        val search = mainApi.newMovieSearchResponse("Inception", "https://phisher.example/movie/inception") {
            posterUrl = "https://phisher.example/inception.jpg"
        }

        assertEquals("Inception", search.name)
        assertEquals("https://phisher.example/movie/inception", search.url)
        assertEquals("https://phisher.example/inception.jpg", search.posterUrl)
    }

    @Test
    fun testMovieLoadResponseMapping() = runBlocking {
        val movie = mainApi.newMovieLoadResponse("Inception", "https://phisher.example/movie/inception", TvType.Movie, "https://phisher.example/movie/inception") {
            posterUrl = "https://phisher.example/inception.jpg"
            year = 2010
            plot = "A thief who steals corporate secrets."
            tags = listOf("Action", "Sci-Fi")
            duration = 148
        }

        assertEquals("Inception", movie.name)
        assertEquals(2010, movie.year)
        assertEquals("A thief who steals corporate secrets.", movie.plot)
        assertEquals(listOf("Action", "Sci-Fi"), movie.tags)
        assertEquals(148, movie.duration)
    }

    @Test
    fun testTvSeriesLoadResponseEpisodeMapping() = runBlocking {
        val ep1 = mainApi.newEpisode("https://phisher.example/watch/series-s1e1") {
            name = "Pilot"
            season = 1
            episode = 1
            posterUrl = "https://phisher.example/thumb1.jpg"
            description = "Series premiere"
            runTime = 45
        }

        val series = mainApi.newTvSeriesLoadResponse("Breaking Bad", "https://phisher.example/series/bb", TvType.TvSeries, listOf(ep1)) {
            posterUrl = "https://phisher.example/bb.jpg"
            year = 2008
            plot = "A chemistry teacher turned manufacturer."
            tags = listOf("Drama", "Crime")
        }

        assertEquals(1, series.episodes.size)
        val extractedEp = series.episodes.single()
        assertEquals("Pilot", extractedEp.name)
        assertEquals(1, extractedEp.season)
        assertEquals(1, extractedEp.episode)
        assertEquals("Series premiere", extractedEp.description)
        assertEquals("https://phisher.example/watch/series-s1e1", extractedEp.data)
    }

    @Test
    fun testSubtitleFile() {
        @Suppress("DEPRECATION")
        val subtitle = SubtitleFile("English", "https://phisher.example/subs/en.vtt")
        assertEquals("English", subtitle.lang)
        assertEquals("https://phisher.example/subs/en.vtt", subtitle.url)
    }
}
