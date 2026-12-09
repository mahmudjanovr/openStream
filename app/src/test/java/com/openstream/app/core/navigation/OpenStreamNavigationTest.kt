package com.openstream.app.core.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenStreamNavigationTest {

    @Test
    fun primaryDestinations_countIsFive() {
        assertEquals(5, TopLevelNavItems.size)
    }

    @Test
    fun primaryDestinations_routesAreUnique() {
        val routes = TopLevelNavItems.map { it.route }.toSet()
        assertEquals(5, routes.size)
        assertTrue(routes.contains(OpenStreamDestinations.HOME))
        assertTrue(routes.contains(OpenStreamDestinations.DISCOVER))
        assertTrue(routes.contains(OpenStreamDestinations.SEARCH))
        assertTrue(routes.contains(OpenStreamDestinations.LIBRARY))
        assertTrue(routes.contains(OpenStreamDestinations.SETTINGS))
    }

    @Test
    fun splashAndOnboardingDestinations_areDefined() {
        assertEquals("splash", OpenStreamDestinations.SPLASH)
        assertEquals("onboarding", OpenStreamDestinations.ONBOARDING)
        assertEquals("movie_detail/{movieId}", OpenStreamDestinations.MOVIE_DETAIL)
        assertEquals("movie_detail/movie-123", OpenStreamDestinations.movieDetailRoute("movie-123"))
        assertEquals("player/{movieId}", OpenStreamDestinations.PLAYER)
        assertEquals("player/movie-123", OpenStreamDestinations.playerRoute("movie-123"))
    }

    @Test
    fun movieIdEncoding_roundTripsSpecialCharactersSafely() {
        val specialIds = listOf(
            "archive/item/1927",
            "movie?lang=en&hd=1",
            "title#fragment",
            "100% restored",
            "space and + plus / ? # %"
        )

        for (rawId in specialIds) {
            val detailRoute = OpenStreamDestinations.movieDetailRoute(rawId)
            val detailSegment = detailRoute.removePrefix("movie_detail/")
            assertFalse("Encoded detail segment must not contain '/'", detailSegment.contains('/'))
            assertFalse("Encoded detail segment must not contain '?'", detailSegment.contains('?'))
            assertFalse("Encoded detail segment must not contain '#'", detailSegment.contains('#'))
            assertFalse("Encoded detail segment must not contain spaces", detailSegment.contains(' '))
            assertEquals(rawId, OpenStreamDestinations.decodeMovieId(detailSegment))

            val playerRoute = OpenStreamDestinations.playerRoute(rawId)
            val playerSegment = playerRoute.removePrefix("player/")
            assertEquals(rawId, OpenStreamDestinations.decodeMovieId(playerSegment))
        }
    }

    @Test
    fun decodeMovieId_handlesNullAndEmpty() {
        assertEquals("", OpenStreamDestinations.decodeMovieId(null))
        assertEquals("", OpenStreamDestinations.decodeMovieId(""))
    }

    @Test
    fun shouldAllowNavigation_enforcesDebounceWindow() {
        assertTrue(
            "Initial navigation should always be allowed",
            OpenStreamDestinations.shouldAllowNavigation(
                lastNavTimeMs = 0L,
                nowMs = 100L,
                debounceMs = OpenStreamDestinations.MOVIE_NAV_DEBOUNCE_MS
            )
        )
        assertFalse(
            "Navigation within debounce window should be blocked",
            OpenStreamDestinations.shouldAllowNavigation(
                lastNavTimeMs = 1_000L,
                nowMs = 1_499L,
                debounceMs = OpenStreamDestinations.MOVIE_NAV_DEBOUNCE_MS
            )
        )
        assertTrue(
            "Navigation at debounce boundary should be allowed",
            OpenStreamDestinations.shouldAllowNavigation(
                lastNavTimeMs = 1_000L,
                nowMs = 1_500L,
                debounceMs = OpenStreamDestinations.MOVIE_NAV_DEBOUNCE_MS
            )
        )
        assertFalse(
            "Tab navigation within tab debounce window should be blocked",
            OpenStreamDestinations.shouldAllowNavigation(
                lastNavTimeMs = 2_000L,
                nowMs = 2_250L,
                debounceMs = OpenStreamDestinations.TAB_NAV_DEBOUNCE_MS
            )
        )
        assertTrue(
            "Tab navigation after tab debounce window should be allowed",
            OpenStreamDestinations.shouldAllowNavigation(
                lastNavTimeMs = 2_000L,
                nowMs = 2_300L,
                debounceMs = OpenStreamDestinations.TAB_NAV_DEBOUNCE_MS
            )
        )
    }
}
