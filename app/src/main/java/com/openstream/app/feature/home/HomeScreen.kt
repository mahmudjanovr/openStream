package com.openstream.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.openstream.app.R
import com.openstream.app.core.common.UiState
import com.openstream.app.core.designsystem.colors.HeroOverlayGradient
import com.openstream.app.core.designsystem.component.MovieCardStyle
import com.openstream.app.core.designsystem.component.OpenStreamBadge
import com.openstream.app.core.designsystem.component.OpenStreamBadgeVariant
import com.openstream.app.core.designsystem.component.OpenStreamButton
import com.openstream.app.core.designsystem.component.OpenStreamButtonVariant
import com.openstream.app.core.designsystem.component.OpenStreamEmptyState
import com.openstream.app.core.designsystem.component.OpenStreamErrorState
import com.openstream.app.core.designsystem.component.OpenStreamLoadingIndicator
import com.openstream.app.core.designsystem.component.OpenStreamMovieCard
import com.openstream.app.core.designsystem.component.OpenStreamPosterPlaceholder
import com.openstream.app.core.designsystem.component.OpenStreamSectionHeader
import com.openstream.app.core.designsystem.theme.OpenStreamTheme
import com.openstream.app.domain.model.Movie

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onMovieClick: (Movie) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val isHeroInWatchlist by viewModel.isHeroInWatchlist.collectAsState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OpenStreamTheme.colors.background)
    ) {
        when (val state = uiState) {
            is UiState.Loading -> {
                OpenStreamLoadingIndicator(message = stringResource(R.string.common_loading))
            }
            is UiState.Error -> {
                OpenStreamErrorState(
                    title = stringResource(R.string.common_error_title),
                    message = state.message,
                    onRetry = viewModel::loadHomeFeed
                )
            }
            is UiState.Success -> {
                HomeContent(
                    data = state.data,
                    isHeroInWatchlist = isHeroInWatchlist,
                    onToggleHeroWatchlist = viewModel::toggleHeroWatchlist,
                    onMovieClick = onMovieClick
                )
            }
            is UiState.Empty -> {
                OpenStreamEmptyState(
                    icon = Icons.Default.Movie,
                    title = stringResource(R.string.home_empty_title),
                    description = stringResource(R.string.home_empty_desc),
                    actionText = stringResource(R.string.common_retry),
                    onActionClick = viewModel::loadHomeFeed
                )
            }
        }
    }
}

@Composable
private fun HomeContent(
    data: HomeFeedData,
    isHeroInWatchlist: Boolean,
    onToggleHeroWatchlist: (Movie) -> Unit,
    onMovieClick: (Movie) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // 1. Featured Movie Hero Section
        item(key = "home_hero", contentType = "hero_banner") {
            data.heroMovie?.let { hero ->
                HomeHeroBanner(
                    movie = hero,
                    isInWatchlist = isHeroInWatchlist,
                    onToggleWatchlist = { onToggleHeroWatchlist(hero) },
                    onExploreClick = { onMovieClick(hero) }
                )
            }
        }

        // Continue Watching (if user has active playback progress)
        if (data.continueWatching.isNotEmpty()) {
            item(key = "section_continue_watching", contentType = "movie_rail_landscape") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_continue),
                        eyebrow = stringResource(R.string.home_continue_eyebrow),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.continueWatching, key = { "continue_${it.id}" }, contentType = { "landscape_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Landscape,
                                cardWidth = 240.dp,
                                showProgress = true
                            )
                        }
                    }
                }
            }
        }

        // 2. Trending Now (with Luxury Gold Rank Badges)
        if (data.trendingMovies.isNotEmpty()) {
            item(key = "section_trending", contentType = "movie_rail_ranked") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_trending),
                        eyebrow = stringResource(R.string.home_eyebrow_trending),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        itemsIndexed(data.trendingMovies, key = { _, movie -> "trending_${movie.id}" }, contentType = { _, _ -> "ranked_card" }) { index, movie ->
                            Box {
                                OpenStreamMovieCard(
                                    movie = movie,
                                    onClick = { onMovieClick(movie) },
                                    cardStyle = MovieCardStyle.Portrait,
                                    cardWidth = 144.dp
                                )
                                // Luxury Gold Rank Badge
                                Box(
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.9f))
                                        .border(1.dp, OpenStreamTheme.colors.accent, CircleShape)
                                        .align(Alignment.TopStart),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = OpenStreamTheme.typography.labelSmall,
                                        color = OpenStreamTheme.colors.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Popular Movies
        if (data.popularMovies.isNotEmpty()) {
            item(key = "section_popular_movies", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_popular_movies),
                        eyebrow = stringResource(R.string.home_eyebrow_popular_movies),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.popularMovies, key = { "popular_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // 4. Now Playing in Cinemas
        if (data.nowPlayingMovies.isNotEmpty()) {
            item(key = "section_now_playing", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_now_playing),
                        eyebrow = stringResource(R.string.home_eyebrow_now_playing),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.nowPlayingMovies, key = { "now_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // 5. Recently Released (2020–2026)
        if (data.recentlyReleased.isNotEmpty()) {
            item(key = "section_recently_released", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_recently_released),
                        eyebrow = stringResource(R.string.home_eyebrow_recently_released),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.recentlyReleased, key = { "recent_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // 6. Upcoming Movies
        if (data.upcomingMovies.isNotEmpty()) {
            item(key = "section_upcoming", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_upcoming),
                        eyebrow = stringResource(R.string.home_eyebrow_upcoming),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.upcomingMovies, key = { "upcoming_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // 7. Top Rated Masterpieces
        if (data.topRatedMovies.isNotEmpty()) {
            item(key = "section_top_rated", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_top_rated),
                        eyebrow = stringResource(R.string.home_eyebrow_top_rated),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.topRatedMovies, key = { "top_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // 8. Popular TV Series (Powered by TVmaze & TMDB)
        if (data.popularTvSeries.isNotEmpty()) {
            item(key = "section_popular_tv", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_popular_tv),
                        eyebrow = stringResource(R.string.home_eyebrow_popular_tv),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.popularTvSeries, key = { "tv_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // 9. Classic Cinema (Verified Direct Streams from Internet Archive)
        if (data.classicCinema.isNotEmpty()) {
            item(key = "section_classic_cinema", contentType = "movie_rail_portrait") {
                Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                    OpenStreamSectionHeader(
                        title = stringResource(R.string.home_section_classic_cinema),
                        eyebrow = stringResource(R.string.home_eyebrow_classic_cinema),
                        modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(data.classicCinema, key = { "classic_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardStyle = MovieCardStyle.Portrait,
                                cardWidth = 144.dp
                            )
                        }
                    }
                }
            }
        }

        // Curated Collections
        items(data.collections, key = { "collection_${it.id}" }, contentType = { "movie_rail_portrait" }) { category ->
            Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                OpenStreamSectionHeader(
                    title = category.title,
                    eyebrow = if (category.subtitle.isNotBlank()) category.subtitle else null,
                    modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                    horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                ) {
                    items(category.movies, key = { "coll_${category.id}_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                        OpenStreamMovieCard(
                            movie = movie,
                            onClick = { onMovieClick(movie) },
                            cardStyle = MovieCardStyle.Portrait,
                            cardWidth = 144.dp
                        )
                    }
                }
            }
        }

        // Recommendations Engine
        data.recommendations?.let { rails ->
            if (rails.recommendedForYou.isNotEmpty()) {
                item(key = "section_recommended_for_you", contentType = "movie_rail_portrait") {
                    Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                        OpenStreamSectionHeader(
                            title = stringResource(R.string.home_section_recommended_for_you),
                            eyebrow = stringResource(R.string.home_eyebrow_recommended),
                            modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                            horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                        ) {
                            items(rails.recommendedForYou, key = { "rec_${it.id}" }, contentType = { "portrait_card" }) { movie ->
                                OpenStreamMovieCard(
                                    movie = movie,
                                    onClick = { onMovieClick(movie) },
                                    cardStyle = MovieCardStyle.Portrait,
                                    cardWidth = 144.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroBanner(
    movie: Movie,
    isInWatchlist: Boolean,
    onToggleWatchlist: () -> Unit,
    onExploreClick: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val heroHeight = (configuration.screenHeightDp * 0.55f).dp.coerceIn(320.dp, 460.dp)
    val heroWidthPx = remember(configuration.screenWidthDp, density) {
        with(density) { configuration.screenWidthDp.dp.roundToPx().coerceAtLeast(1) }
    }
    val heroHeightPx = remember(heroHeight, density) {
        with(density) { heroHeight.roundToPx().coerceAtLeast(1) }
    }
    val heroImageUrl = movie.heroImageUrl.ifBlank { movie.backdropUrl.ifBlank { movie.posterUrl } }
    val heroImageRequest = remember(context, heroImageUrl, heroWidthPx, heroHeightPx) {
        if (heroImageUrl.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(heroImageUrl)
                .size(heroWidthPx, heroHeightPx)
                .precision(Precision.INEXACT)
                .crossfade(250)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        } else {
            null
        }
    }
    var isHeroLoaded by remember(heroImageUrl) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .background(OpenStreamTheme.colors.surfaceElevated)
    ) {
        if (heroImageRequest == null || !isHeroLoaded) {
            OpenStreamPosterPlaceholder(
                title = movie.title,
                modifier = Modifier.fillMaxSize()
            )
        }

        // High quality hero image
        if (heroImageRequest != null) {
            AsyncImage(
                model = heroImageRequest,
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                onSuccess = { isHeroLoaded = true },
                onError = { isHeroLoaded = false },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Multi-stop cinematic gradient scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HeroOverlayGradient)
        )

        // Brand header integrated on top of the hero banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = OpenStreamTheme.spacing.medium, vertical = OpenStreamTheme.spacing.small)
                .align(Alignment.TopStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.85f))
                    .border(1.dp, OpenStreamTheme.colors.accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = stringResource(R.string.content_desc_logo),
                    tint = OpenStreamTheme.colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(OpenStreamTheme.spacing.small))
            Text(
                text = stringResource(R.string.app_name),
                style = OpenStreamTheme.typography.displaySmall,
                color = OpenStreamTheme.colors.textPrimary
            )
        }

        // Hero narrative and action controls at the bottom of the banner
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(horizontal = OpenStreamTheme.spacing.medium, vertical = OpenStreamTheme.spacing.medium)
        ) {
            // Badges row
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenStreamBadge(
                    text = stringResource(R.string.home_featured_tag),
                    variant = OpenStreamBadgeVariant.Gold
                )
                OpenStreamBadge(
                    text = "${movie.year}",
                    variant = OpenStreamBadgeVariant.Subtle
                )
                OpenStreamBadge(
                    text = stringResource(R.string.common_duration, movie.durationMinutes),
                    variant = OpenStreamBadgeVariant.Subtle
                )
            }

            Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

            Text(
                text = movie.title,
                style = OpenStreamTheme.typography.displayLarge,
                color = OpenStreamTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = "${movie.director} • ${movie.genre} • ${movie.country}",
                style = OpenStreamTheme.typography.bodyMedium,
                color = OpenStreamTheme.colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

            Text(
                text = movie.synopsis,
                style = OpenStreamTheme.typography.bodySmall,
                color = OpenStreamTheme.colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.medium))

            // Action buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small)
            ) {
                OpenStreamButton(
                    text = stringResource(R.string.home_hero_watch),
                    onClick = onExploreClick,
                    leadingIcon = Icons.Default.Info,
                    modifier = Modifier.weight(1.2f)
                )

                OpenStreamButton(
                    text = stringResource(
                        if (isInWatchlist) R.string.home_hero_in_watchlist else R.string.home_hero_watchlist
                    ),
                    onClick = onToggleWatchlist,
                    leadingIcon = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    variant = OpenStreamButtonVariant.Outlined,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
