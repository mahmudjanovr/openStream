package com.openstream.app.core.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import com.openstream.app.core.designsystem.component.OpenStreamNavigationItem
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object OpenStreamDestinations {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val DISCOVER = "discover"
    const val SEARCH = "search"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val MOVIE_DETAIL = "movie_detail/{movieId}"
    const val PLAYER = "player/{movieId}"

    const val MOVIE_NAV_DEBOUNCE_MS = 500L
    const val TAB_NAV_DEBOUNCE_MS = 300L

    fun encodeMovieId(movieId: String): String {
        return try {
            Uri.encode(movieId)
        } catch (_: RuntimeException) {
            URLEncoder.encode(movieId, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
    }

    fun decodeMovieId(encodedMovieId: String?): String {
        if (encodedMovieId.isNullOrEmpty()) return ""
        return try {
            Uri.decode(encodedMovieId)
        } catch (_: RuntimeException) {
            URLDecoder.decode(encodedMovieId.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }
    }

    fun shouldAllowNavigation(
        lastNavTimeMs: Long,
        nowMs: Long,
        debounceMs: Long
    ): Boolean = lastNavTimeMs == 0L || nowMs - lastNavTimeMs >= debounceMs

    fun movieDetailRoute(movieId: String): String = "movie_detail/${encodeMovieId(movieId)}"
    fun playerRoute(movieId: String): String = "player/${encodeMovieId(movieId)}"
}

val TopLevelNavItems = listOf(
    OpenStreamNavigationItem(
        route = OpenStreamDestinations.HOME,
        label = "Home",
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home
    ),
    OpenStreamNavigationItem(
        route = OpenStreamDestinations.DISCOVER,
        label = "Discover",
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore
    ),
    OpenStreamNavigationItem(
        route = OpenStreamDestinations.SEARCH,
        label = "Search",
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search
    ),
    OpenStreamNavigationItem(
        route = OpenStreamDestinations.LIBRARY,
        label = "Library",
        selectedIcon = Icons.Filled.Bookmark,
        unselectedIcon = Icons.Outlined.BookmarkBorder
    ),
    OpenStreamNavigationItem(
        route = OpenStreamDestinations.SETTINGS,
        label = "Settings",
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings
    )
)
