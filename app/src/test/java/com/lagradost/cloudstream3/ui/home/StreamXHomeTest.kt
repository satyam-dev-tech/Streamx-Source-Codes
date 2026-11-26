package com.lagradost.cloudstream3.ui.home

import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.ui.glass.LiquidSpring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamXHomeTest {
    @Test
    fun mergesMatchingTitlesFromMultipleProvidersWithinRecognizedCategories() {
        val first = card("Example  Film", "A", 2025)
        val duplicate = card("example film", "B", 2025)
        val remake = card("Example Film", "B", 2001)
        val shelves = groupShelves(
            listOf(
                HomeShelf("A", "Trending this week", listOf(first)),
                HomeShelf("B", "Trending", listOf(duplicate, remake)),
            ),
            selected = null,
        )
        assertEquals(R.string.streamx_home_trending, shelves.single().labelRes)
        assertEquals(listOf(first, remake), shelves.single().cards)
    }

    @Test
    fun keepsUnknownVersionsAndDifferentMediaTypesDistinct() {
        assertNotEquals(card("Example", "A", null).identity, card("Example", "B", null).identity)
        val movie = card("Example", "A", 2025)
        assertNotEquals(movie.identity, movie.copy(type = TvType.TvSeries).identity)
    }

    @Test
    fun preservesCustomCategoriesWithoutInventingTrendingOrPopular() {
        val first = card("Example", "A", 2025)
        val row = HomeShelf("A", "Director retrospectives", listOf(first))
        val combined = groupShelves(listOf(row), selected = null).single()
        assertEquals("Director retrospectives · A", combined.label)
        assertEquals(null, combined.labelRes)
        assertEquals("Director retrospectives", groupShelves(listOf(row), selected = "A").single().label)
    }

    @Test
    fun liquidIndicatorOvershootsAndSettles() {
        val spring = LiquidSpring()
        val positions = List(120) {
            spring.step(100f, 1f / 120)
            spring.position
        }
        assertTrue(positions.first() in 0f..10f)
        assertTrue(positions.max() > 105f)
        assertEquals(100f, positions.last(), 0.01f)
    }

    @Test
    fun interruptedSpringKeepsMomentumAndThenRedirects() {
        val spring = LiquidSpring()
        repeat(6) { spring.step(100f, 1f / 120) }
        val beforeRedirect = spring.position
        assertTrue(spring.velocity > 0f)
        spring.step(-100f, 1f / 240)
        assertTrue(spring.position > beforeRedirect)
        repeat(120) { spring.step(-100f, 1f / 120) }
        assertEquals(-100f, spring.position, 0.01f)
    }

    @Test
    fun springTrajectoryIsIndependentOfRefreshRate() {
        val positions = listOf(60, 90, 120).map { rate ->
            val spring = LiquidSpring()
            repeat(rate / 3) { spring.step(100f, 1f / rate) }
            spring.position
        }
        assertEquals(positions.first(), positions[1], 0.001f)
        assertEquals(positions.first(), positions[2], 0.001f)
    }

    private fun card(name: String, provider: String, year: Int?) = CatalogCard(
        name = name,
        url = "https://example.invalid/${provider}/$year",
        apiName = provider,
        type = TvType.Movie,
        posterUrl = null,
        year = year,
        horizontal = false,
        score = null,
        quality = null,
    )
}
