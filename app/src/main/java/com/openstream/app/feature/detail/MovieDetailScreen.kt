package com.openstream.app.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.shape.CircleShape
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.openstream.app.R
import com.openstream.app.core.common.UiState
import com.openstream.app.core.designsystem.colors.HeroOverlayGradient
import com.openstream.app.core.designsystem.component.OpenStreamBadge
import com.openstream.app.core.designsystem.component.OpenStreamBadgeVariant
import com.openstream.app.core.designsystem.component.OpenStreamButton
import com.openstream.app.core.designsystem.component.OpenStreamButtonVariant
import com.openstream.app.core.designsystem.component.OpenStreamEmptyState
import com.openstream.app.core.designsystem.component.OpenStreamErrorState
import com.openstream.app.core.designsystem.component.OpenStreamIconButton
import com.openstream.app.core.designsystem.component.OpenStreamLoadingIndicator
import com.openstream.app.core.designsystem.component.OpenStreamMovieCard
import com.openstream.app.core.designsystem.component.OpenStreamPosterPlaceholder
import com.openstream.app.core.designsystem.component.OpenStreamSectionHeader
import com.openstream.app.core.designsystem.theme.OpenStreamTheme
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.TvEpisode
import com.openstream.app.domain.model.TvSeason

internal fun buildDetailMetadataLine(
    directorLabel: String?,
    genre: String,
    country: String
): String {
    return listOfNotNull(
        directorLabel?.trim()?.takeIf { it.isNotEmpty() },
        genre.trim().takeIf { it.isNotEmpty() },
        country.trim().takeIf { it.isNotEmpty() }
    ).joinToString(" • ")
}

internal fun shouldShowPlaybackProgress(
    isPlayableDirectly: Boolean,
    playbackProgress: Float?
): Boolean {
    return isPlayableDirectly && playbackProgress != null && playbackProgress > 0f && playbackProgress < 1f
}

internal fun mergeCastMembers(
    leadCast: List<String>,
    detailCast: List<String>
): List<String> {
    val unique = linkedMapOf<String, String>()
    (detailCast + leadCast).forEach { raw ->
        val trimmed = raw.trim()
        if (trimmed.isNotEmpty()) {
            unique.putIfAbsent(trimmed.lowercase(), trimmed)
        }
    }
    return unique.values.toList()
}

internal fun resolveDirectorName(
    movieDirector: String,
    detailDirector: String?
): String? {
    return detailDirector?.trim()?.takeIf { it.isNotEmpty() }
        ?: movieDirector.trim().takeIf { it.isNotEmpty() }
}

internal fun mergeGenres(
    movieGenre: String,
    detailGenres: List<String>
): List<String> {
    val unique = linkedMapOf<String, String>()
    val splitFallback = movieGenre.split("&", ",")
    (detailGenres + splitFallback).forEach { raw ->
        val trimmed = raw.trim()
        if (trimmed.isNotEmpty()) {
            unique.putIfAbsent(trimmed.lowercase(), trimmed)
        }
    }
    return unique.values.toList()
}

internal fun filterRelatedMovies(
    currentMovieId: String,
    related: List<Movie>
): List<Movie> {
    val unique = linkedMapOf<String, Movie>()
    related.forEach { candidate ->
        if (candidate.id != currentMovieId) {
            unique.putIfAbsent(candidate.id, candidate)
        }
    }
    return unique.values.toList()
}

internal data class DetailMetadataEntry(
    val label: String,
    val value: String
)

internal fun buildMetadataEntries(
    genresLabel: String,
    genres: List<String>,
    releaseLabel: String,
    releaseDate: String?,
    year: Int,
    runtimeLabel: String,
    formattedRuntime: String?,
    ratingLabel: String,
    voteAverage: Double?,
    contentRating: String,
    countryLabel: String,
    country: String,
    productionLabel: String,
    productionCompanies: List<String>,
    sourceLabel: String,
    sourceName: String
): List<DetailMetadataEntry> {
    val entries = mutableListOf<DetailMetadataEntry>()

    genres.joinToString(", ").takeIf { it.isNotBlank() }?.let {
        entries.add(DetailMetadataEntry(genresLabel, it))
    }

    val releaseValue = releaseDate?.trim()?.takeIf { it.isNotEmpty() }
        ?: year.takeIf { it > 0 }?.toString()
    if (releaseValue != null) {
        entries.add(DetailMetadataEntry(releaseLabel, releaseValue))
    }

    formattedRuntime?.trim()?.takeIf { it.isNotEmpty() }?.let {
        entries.add(DetailMetadataEntry(runtimeLabel, it))
    }

    val scorePart = voteAverage?.takeIf { it > 0.0 }?.let {
        String.format(java.util.Locale.US, "%.1f / 10", it)
    }
    val certPart = contentRating.trim().takeIf { it.isNotEmpty() && !it.equals("NR", ignoreCase = true) }
    val ratingValue = listOfNotNull(scorePart, certPart).distinct().joinToString(" • ")
    if (ratingValue.isNotBlank()) {
        entries.add(DetailMetadataEntry(ratingLabel, ratingValue))
    }

    country.trim().takeIf { it.isNotEmpty() }?.let {
        entries.add(DetailMetadataEntry(countryLabel, it))
    }

    val companies = productionCompanies.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (companies.isNotEmpty()) {
        entries.add(DetailMetadataEntry(productionLabel, companies.joinToString(", ")))
    }

    sourceName.trim().takeIf { it.isNotEmpty() }?.let {
        entries.add(DetailMetadataEntry(sourceLabel, it))
    }

    return entries
}

@Composable
fun MovieDetailScreen(
    viewModel: MovieDetailViewModel,
    onNavigateBack: () -> Unit,
    onRelatedMovieClick: (Movie) -> Unit,
    onWatchClick: (Movie) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val downloadState by viewModel.downloadState.collectAsState()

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
                    message = state.message.ifBlank { stringResource(R.string.common_error_desc) },
                    onRetry = viewModel::loadMovieDetail
                )
            }
            is UiState.Empty -> {
                OpenStreamEmptyState(
                    icon = Icons.Default.Movie,
                    title = stringResource(R.string.detail_not_found_title),
                    description = stringResource(R.string.detail_not_found_desc),
                    actionText = stringResource(R.string.detail_action_go_back),
                    onActionClick = onNavigateBack
                )
            }
            is UiState.Success -> {
                MovieDetailContent(
                    data = state.data,
                    downloadItem = downloadState,
                    onWatchClick = { onWatchClick(state.data.movie) },
                    onToggleWatchlist = { viewModel.toggleWatchlist(state.data.movie) },
                    onToggleFavorite = { viewModel.toggleFavorite(state.data.movie) },
                    onDownloadClick = { viewModel.startDownload(state.data.movie) },
                    onDeleteDownload = { viewModel.deleteDownload(state.data.movie.id) },
                    onSelectSeason = viewModel::selectSeason,
                    onRelatedMovieClick = onRelatedMovieClick
                )
            }
        }

        // Consistent Floating Back Button across Loading, Error, Empty, and Success states
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(OpenStreamTheme.spacing.medium)
        ) {
            OpenStreamIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.content_desc_back),
                onClick = onNavigateBack,
                containerColor = OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.85f),
                borderColor = OpenStreamTheme.colors.border,
                isCircle = true,
                tint = OpenStreamTheme.colors.textPrimary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovieDetailContent(
    data: MovieDetailData,
    downloadItem: com.openstream.app.domain.model.DownloadedMovie?,
    onWatchClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownloadClick: () -> Unit,
    onDeleteDownload: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onRelatedMovieClick: (Movie) -> Unit
) {
    val movie = data.movie
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val heroHeight = (configuration.screenHeightDp * 0.40f).dp.coerceIn(240.dp, 360.dp)
    val posterWidth = if (configuration.screenWidthDp < 360) 84.dp else 100.dp

    val backdropImage = movie.backdropUrl.ifBlank { movie.posterUrl }
    val backdropRequest = remember(context, backdropImage) {
        if (backdropImage.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(backdropImage)
                .crossfade(250)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        } else {
            null
        }
    }

    val posterImage = movie.posterUrl.ifBlank { movie.backdropUrl }
    val posterRequest = remember(context, posterImage) {
        if (posterImage.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(posterImage)
                .crossfade(250)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        } else {
            null
        }
    }

    val resolvedDirector = movie.director.trim().ifBlank { data.details?.director?.trim().orEmpty() }
    val directorLabel = if (resolvedDirector.isNotBlank()) {
        stringResource(R.string.detail_director, resolvedDirector)
    } else {
        null
    }
    val metadataLine = buildDetailMetadataLine(
        directorLabel = directorLabel,
        genre = movie.genre,
        country = movie.country
    )
    val showProgress = shouldShowPlaybackProgress(movie.isPlayableDirectly, data.playbackProgress)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        // Responsive Cinematic Backdrop & Overlapping Poster Header
        item(key = "detail_hero", contentType = "detail_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
            ) {
                OpenStreamPosterPlaceholder(
                    title = movie.title,
                    modifier = Modifier.fillMaxSize()
                )
                if (backdropRequest != null) {
                    AsyncImage(
                        model = backdropRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Scrim gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(HeroOverlayGradient)
                )

                // Overlapping luxury poster badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = OpenStreamTheme.spacing.medium, bottom = 16.dp)
                        .width(posterWidth)
                        .aspectRatio(2f / 3f)
                        .shadow(8.dp, OpenStreamTheme.shapes.medium)
                        .clip(OpenStreamTheme.shapes.medium)
                        .background(OpenStreamTheme.colors.surfaceElevated)
                        .border(1.dp, OpenStreamTheme.colors.accent.copy(alpha = 0.5f), OpenStreamTheme.shapes.medium)
                ) {
                    OpenStreamPosterPlaceholder(
                        title = movie.title,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (posterRequest != null) {
                        AsyncImage(
                            model = posterRequest,
                            contentDescription = stringResource(R.string.content_desc_movie_poster, movie.title),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // Movie Information & Badges
        item(key = "detail_body", contentType = "detail_body") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = OpenStreamTheme.spacing.medium)
            ) {
                // Responsive wrapping badges row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (movie.voteAverage != null && movie.voteAverage > 0) {
                        OpenStreamBadge(
                            text = "★ ${String.format(java.util.Locale.US, "%.1f", movie.voteAverage)}",
                            variant = OpenStreamBadgeVariant.Gold
                        )
                    } else if (movie.isPublicDomain) {
                        OpenStreamBadge(
                            text = stringResource(R.string.detail_badge_public_domain),
                            variant = OpenStreamBadgeVariant.Gold
                        )
                    }
                    if (movie.mediaType == "tv") {
                        OpenStreamBadge(
                            text = stringResource(R.string.detail_badge_tv_series),
                            variant = OpenStreamBadgeVariant.Subtle
                        )
                    }
                    if (movie.year > 0) {
                        OpenStreamBadge(
                            text = stringResource(R.string.detail_badge_year, movie.year),
                            variant = OpenStreamBadgeVariant.Subtle
                        )
                    }
                    if (movie.durationMinutes > 0) {
                        OpenStreamBadge(
                            text = stringResource(R.string.common_duration, movie.durationMinutes),
                            variant = OpenStreamBadgeVariant.Subtle
                        )
                    }
                    OpenStreamBadge(
                        text = movie.movieSource.displayName,
                        variant = OpenStreamBadgeVariant.Subtle
                    )
                }

                Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

                Text(
                    text = movie.title,
                    style = OpenStreamTheme.typography.displayLarge,
                    color = OpenStreamTheme.colors.textPrimary
                )

                if (metadataLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = metadataLine,
                        style = OpenStreamTheme.typography.bodyMedium,
                        color = OpenStreamTheme.colors.accent
                    )
                }

                Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.medium))

                // Primary Action: WATCH NOW / RESUME (for directly playable stream)
                if (movie.isPlayableDirectly) {
                    OpenStreamButton(
                        text = stringResource(
                            if (showProgress) R.string.detail_action_resume else R.string.detail_action_watch_now
                        ),
                        onClick = onWatchClick,
                        leadingIcon = Icons.Default.PlayArrow,
                        variant = OpenStreamButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (showProgress && data.playbackProgress != null) {
                        val percent = (data.playbackProgress * 100).toInt()
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LinearProgressIndicator(
                                progress = { data.playbackProgress },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = OpenStreamTheme.colors.accent,
                                trackColor = OpenStreamTheme.colors.surfaceElevated
                            )
                            Text(
                                text = stringResource(R.string.home_progress_label, percent),
                                style = OpenStreamTheme.typography.labelSmall,
                                color = OpenStreamTheme.colors.textSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                }

                // Official Trailer Action
                val trailerKey = movie.trailerYoutubeKey ?: data.details?.trailerYoutubeKey
                val trailerUrl = data.details?.trailerUrl ?: trailerKey?.let { "https://www.youtube.com/watch?v=$it" }
                if (!trailerUrl.isNullOrBlank()) {
                    OpenStreamButton(
                        text = stringResource(R.string.detail_action_official_trailer),
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl))
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        leadingIcon = Icons.Default.PlayCircleOutline,
                        variant = if (movie.isPlayableDirectly) OpenStreamButtonVariant.Outlined else OpenStreamButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                }

                // Secondary Actions: Watchlist & Favorite Toggles with selected semantics
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small)
                ) {
                    OpenStreamButton(
                        text = stringResource(
                            if (data.isInWatchlist) R.string.detail_action_in_watchlist else R.string.detail_action_watchlist
                        ),
                        onClick = onToggleWatchlist,
                        leadingIcon = if (data.isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        variant = if (data.isInWatchlist) OpenStreamButtonVariant.Primary else OpenStreamButtonVariant.Outlined,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { selected = data.isInWatchlist }
                    )

                    OpenStreamButton(
                        text = stringResource(
                            if (data.isFavorite) R.string.detail_action_in_favorite else R.string.detail_action_favorite
                        ),
                        onClick = onToggleFavorite,
                        leadingIcon = if (data.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        variant = if (data.isFavorite) OpenStreamButtonVariant.Primary else OpenStreamButtonVariant.Outlined,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { selected = data.isFavorite }
                    )
                }

                // Offline Download Action (if eligible)
                if (com.openstream.app.domain.model.DownloadedMovie.isDownloadEligible(movie)) {
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                    val isDownloaded = downloadItem?.isCompleted == true
                    val isDownloading = downloadItem?.isDownloading == true

                    val buttonText = when {
                        isDownloaded -> stringResource(R.string.download_status_completed)
                        isDownloading -> "${stringResource(R.string.download_status_downloading)} (${((downloadItem?.progressPercentage ?: 0f) * 100).toInt()}%)"
                        else -> stringResource(R.string.download_button)
                    }

                    val buttonIcon = when {
                        isDownloaded -> Icons.Default.CheckCircle
                        isDownloading -> Icons.Default.Download
                        else -> Icons.Default.Download
                    }

                    OpenStreamButton(
                        text = buttonText,
                        onClick = {
                            if (isDownloaded) {
                                onDeleteDownload()
                            } else if (!isDownloading) {
                                onDownloadClick()
                            }
                        },
                        leadingIcon = buttonIcon,
                        variant = if (isDownloaded) OpenStreamButtonVariant.Pill else OpenStreamButtonVariant.Outlined,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Where to Stream (Commercial Availability) - responsive FlowRow
                val providers = (data.details?.watchProviders ?: emptyList())
                    .ifEmpty { movie.watchProviders }
                if (providers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))
                    OpenStreamSectionHeader(title = stringResource(R.string.detail_section_where_to_stream))
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        providers.forEach { provider ->
                            Box(
                                modifier = Modifier
                                    .clip(OpenStreamTheme.shapes.small)
                                    .background(OpenStreamTheme.colors.surfaceElevated)
                                    .border(1.dp, OpenStreamTheme.colors.border, OpenStreamTheme.shapes.small)
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = provider.name
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = provider.name,
                                    style = OpenStreamTheme.typography.labelMedium,
                                    color = OpenStreamTheme.colors.accent
                                )
                            }
                        }
                    }
                }

                // Interactive TV Series Seasons & Episodes Guide
                if (data.seasons.isNotEmpty() || movie.mediaType == "tv") {
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))
                    SeriesEpisodesSection(
                        seasons = data.seasons,
                        selectedSeason = data.selectedSeason,
                        onSelectSeason = onSelectSeason
                    )
                }

                Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))

                // Archival / Playback Notice Card
                if (movie.isPublicDomain) {
                    ArchivalAvailabilityNotice()
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))
                }

                // Synopsis & Context Section
                if (movie.synopsis.isNotBlank()) {
                    OpenStreamSectionHeader(title = stringResource(R.string.detail_section_synopsis))
                    Text(
                        text = movie.synopsis,
                        style = OpenStreamTheme.typography.bodyLarge,
                        color = OpenStreamTheme.colors.textSecondary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))
                }

                // Cast & Crew Section (merged, deduplicated, director shown separately)
                val directorName = remember(movie.director, data.details?.director) {
                    resolveDirectorName(movie.director, data.details?.director)
                }
                val mergedCast = remember(movie.leadCast, data.details?.cast) {
                    mergeCastMembers(
                        leadCast = movie.leadCast,
                        detailCast = data.details?.cast ?: emptyList()
                    )
                }
                if (directorName != null || mergedCast.isNotEmpty()) {
                    OpenStreamSectionHeader(title = stringResource(R.string.detail_section_cast_crew))
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

                    if (directorName != null) {
                        DirectorCrewRow(
                            roleLabel = stringResource(R.string.detail_crew_director_label),
                            name = directorName
                        )
                        if (mergedCast.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                        }
                    }

                    if (mergedCast.isNotEmpty()) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small)
                        ) {
                            items(mergedCast, key = { "cast_${it.lowercase()}" }) { actor ->
                                CastMemberCard(name = actor)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))
                }

                // Structured Metadata Details Section (only real, non-empty fields)
                val mergedGenres = remember(movie.genre, data.details?.genres) {
                    mergeGenres(movie.genre, data.details?.genres ?: emptyList())
                }
                val formattedRuntime = movie.durationMinutes.takeIf { it > 0 }?.let {
                    stringResource(R.string.common_duration, it)
                }
                val metadataEntries = buildMetadataEntries(
                    genresLabel = stringResource(R.string.detail_meta_genres),
                    genres = mergedGenres,
                    releaseLabel = stringResource(R.string.detail_meta_release),
                    releaseDate = movie.releaseDate,
                    year = movie.year,
                    runtimeLabel = stringResource(R.string.detail_meta_runtime),
                    formattedRuntime = formattedRuntime,
                    ratingLabel = stringResource(R.string.detail_meta_rating),
                    voteAverage = movie.voteAverage,
                    contentRating = movie.rating,
                    countryLabel = stringResource(R.string.detail_meta_country),
                    country = movie.country,
                    productionLabel = stringResource(R.string.detail_meta_production),
                    productionCompanies = data.details?.productionCompanies ?: emptyList(),
                    sourceLabel = stringResource(R.string.detail_meta_source),
                    sourceName = movie.movieSource.displayName
                )
                if (metadataEntries.isNotEmpty()) {
                    OpenStreamSectionHeader(title = stringResource(R.string.detail_section_details))
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                    MetadataDetailsCard(entries = metadataEntries)
                    Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.large))
                }

                // Public Domain & Archival Status Card / Metadata Source Card
                OpenStreamSectionHeader(
                    title = if (movie.isPublicDomain) {
                        stringResource(R.string.detail_section_preservation)
                    } else {
                        stringResource(R.string.detail_section_metadata_source)
                    }
                )
                Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))
                PreservationCard(
                    licenseStatus = movie.licenseStatus,
                    restorationNote = movie.restorationNote.ifBlank {
                        stringResource(R.string.detail_metadata_verified_source, movie.movieSource.displayName)
                    },
                    sourceName = movie.movieSource.displayName
                )
            }
        }

        // Similar / Related Titles Section
        item(key = "detail_related", contentType = "detail_related") {
            val relatedMovies = remember(movie.id, data.relatedMovies) {
                filterRelatedMovies(movie.id, data.relatedMovies)
            }
            val relatedCardWidth = if (configuration.screenWidthDp < 360) 128.dp else 144.dp

            Column(modifier = Modifier.padding(top = OpenStreamTheme.spacing.sectionSpacing)) {
                OpenStreamSectionHeader(
                    title = stringResource(R.string.detail_section_related),
                    modifier = Modifier.padding(horizontal = OpenStreamTheme.spacing.medium)
                )
                if (relatedMovies.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        items(relatedMovies, key = { "related_${it.id}" }) { related ->
                            OpenStreamMovieCard(
                                movie = related,
                                onClick = { onRelatedMovieClick(related) },
                                cardWidth = relatedCardWidth
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = OpenStreamTheme.spacing.medium)
                            .clip(OpenStreamTheme.shapes.medium)
                            .background(OpenStreamTheme.colors.surface)
                            .border(1.dp, OpenStreamTheme.colors.border, OpenStreamTheme.shapes.medium)
                            .padding(OpenStreamTheme.spacing.medium)
                    ) {
                        Text(
                            text = stringResource(R.string.detail_related_empty),
                            style = OpenStreamTheme.typography.bodyMedium,
                            color = OpenStreamTheme.colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivalAvailabilityNotice() {
    val shape = OpenStreamTheme.shapes.medium
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(OpenStreamTheme.colors.surface)
            .border(1.dp, OpenStreamTheme.colors.accent.copy(alpha = 0.35f), shape)
            .semantics(mergeDescendants = true) {}
            .padding(OpenStreamTheme.spacing.medium)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = OpenStreamTheme.colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(OpenStreamTheme.spacing.small))
            Text(
                text = stringResource(R.string.detail_playback_notice),
                style = OpenStreamTheme.typography.bodySmall,
                color = OpenStreamTheme.colors.textSecondary
            )
        }
    }
}

@Composable
private fun DirectorCrewRow(
    roleLabel: String,
    name: String
) {
    val shape = OpenStreamTheme.shapes.medium
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(OpenStreamTheme.colors.surface)
            .border(1.dp, OpenStreamTheme.colors.border, shape)
            .semantics(mergeDescendants = true) {
                contentDescription = "$roleLabel: $name"
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(OpenStreamTheme.colors.surfaceElevated)
                .border(1.dp, OpenStreamTheme.colors.accent.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = OpenStreamTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = roleLabel,
                style = OpenStreamTheme.typography.labelSmall,
                color = OpenStreamTheme.colors.accent
            )
            Text(
                text = name,
                style = OpenStreamTheme.typography.bodyMedium,
                color = OpenStreamTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CastMemberCard(name: String) {
    val shape = OpenStreamTheme.shapes.medium
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(shape)
            .background(OpenStreamTheme.colors.surfaceElevated)
            .border(1.dp, OpenStreamTheme.colors.border, shape)
            .semantics(mergeDescendants = true) {
                contentDescription = name
            }
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(OpenStreamTheme.colors.surface)
                .border(1.dp, OpenStreamTheme.colors.accent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = OpenStreamTheme.colors.accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = name,
            style = OpenStreamTheme.typography.labelMedium,
            color = OpenStreamTheme.colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MetadataDetailsCard(entries: List<DetailMetadataEntry>) {
    val shape = OpenStreamTheme.shapes.medium
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(OpenStreamTheme.colors.surface)
            .border(1.dp, OpenStreamTheme.colors.border, shape)
            .padding(OpenStreamTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        entries.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${entry.label}: ${entry.value}"
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = entry.label,
                    style = OpenStreamTheme.typography.labelMedium,
                    color = OpenStreamTheme.colors.textSecondary,
                    modifier = Modifier.padding(end = 12.dp)
                )
                Text(
                    text = entry.value,
                    style = OpenStreamTheme.typography.bodyMedium,
                    color = OpenStreamTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }
    }
}

@Composable
private fun PreservationCard(
    licenseStatus: String,
    restorationNote: String,
    sourceName: String = "Internet Archive"
) {
    val shape = OpenStreamTheme.shapes.medium
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(OpenStreamTheme.colors.surface)
            .border(1.dp, OpenStreamTheme.colors.border, shape)
            .semantics(mergeDescendants = true) {}
            .padding(OpenStreamTheme.spacing.medium)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.VerifiedUser,
                contentDescription = null,
                tint = OpenStreamTheme.colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(OpenStreamTheme.spacing.small))
            Text(
                text = "$licenseStatus • $sourceName",
                style = OpenStreamTheme.typography.labelLarge,
                color = OpenStreamTheme.colors.accent
            )
        }

        Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

        Text(
            text = restorationNote,
            style = OpenStreamTheme.typography.bodyMedium,
            color = OpenStreamTheme.colors.textSecondary
        )
    }
}

@Composable
private fun SeriesEpisodesSection(
    seasons: List<TvSeason>,
    selectedSeason: TvSeason?,
    onSelectSeason: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OpenStreamSectionHeader(title = stringResource(R.string.detail_section_episodes_guide))
        Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

        if (seasons.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(OpenStreamTheme.shapes.medium)
                    .background(OpenStreamTheme.colors.surface)
                    .border(1.dp, OpenStreamTheme.colors.border, OpenStreamTheme.shapes.medium)
                    .padding(OpenStreamTheme.spacing.medium)
            ) {
                Text(
                    text = stringResource(R.string.detail_series_episodes_unavailable),
                    style = OpenStreamTheme.typography.bodyMedium,
                    color = OpenStreamTheme.colors.textSecondary
                )
            }
            return
        }

        // Interactive Season Selector
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small)
        ) {
            items(seasons, key = { "season_${it.seasonNumber}" }) { season ->
                val isSelected = season.seasonNumber == selectedSeason?.seasonNumber
                SeasonSelectorChip(
                    label = stringResource(R.string.detail_season_title, season.seasonNumber),
                    isSelected = isSelected,
                    onClick = { onSelectSeason(season.seasonNumber) }
                )
            }
        }

        Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.medium))

        val episodes = selectedSeason?.episodes ?: emptyList()
        if (episodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(OpenStreamTheme.shapes.medium)
                    .background(OpenStreamTheme.colors.surface)
                    .border(1.dp, OpenStreamTheme.colors.border, OpenStreamTheme.shapes.medium)
                    .padding(OpenStreamTheme.spacing.medium)
            ) {
                Text(
                    text = stringResource(R.string.detail_season_no_episodes),
                    style = OpenStreamTheme.typography.bodyMedium,
                    color = OpenStreamTheme.colors.textSecondary
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small)
            ) {
                episodes.forEach { episode ->
                    EpisodeGuideCard(episode = episode)
                }
            }
        }
    }
}

@Composable
private fun SeasonSelectorChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val shape = CircleShape
    val background = if (isSelected) OpenStreamTheme.colors.accent else OpenStreamTheme.colors.surfaceElevated
    val textColor = if (isSelected) OpenStreamTheme.colors.background else OpenStreamTheme.colors.textPrimary
    val borderColor = if (isSelected) OpenStreamTheme.colors.accent else OpenStreamTheme.colors.border

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
            .semantics {
                selected = isSelected
                contentDescription = label
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = OpenStreamTheme.typography.labelMedium,
            color = textColor
        )
    }
}

@Composable
private fun EpisodeGuideCard(episode: TvEpisode) {
    val context = LocalContext.current
    val shape = OpenStreamTheme.shapes.medium
    val titleLine = stringResource(R.string.detail_episode_item, episode.episodeNumber, episode.name)
    val runtimeLabel = episode.runtimeMinutes?.takeIf { it > 0 }?.let {
        stringResource(R.string.common_duration, it)
    }
    val airDateLabel = episode.airDate?.trim()?.takeIf { it.isNotEmpty() }
    val metaLine = listOfNotNull(airDateLabel, runtimeLabel).joinToString(" • ")
    val overviewText = episode.overview.trim().takeIf { it.isNotEmpty() }
    val stillUrl = episode.stillImageUrl?.trim()?.takeIf { it.isNotEmpty() }
    val stillRequest = remember(context, stillUrl) {
        stillUrl?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(200)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }
    val cardDescription = listOfNotNull(titleLine, metaLine.takeIf { it.isNotBlank() }, overviewText)
        .joinToString(". ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(OpenStreamTheme.colors.surface)
            .border(1.dp, OpenStreamTheme.colors.border, shape)
            .semantics(mergeDescendants = true) {
                contentDescription = cardDescription
            }
            .padding(OpenStreamTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium),
        verticalAlignment = Alignment.Top
    ) {
        if (stillRequest != null) {
            Box(
                modifier = Modifier
                    .width(108.dp)
                    .aspectRatio(16f / 9f)
                    .clip(OpenStreamTheme.shapes.small)
                    .background(OpenStreamTheme.colors.surfaceElevated)
                    .border(1.dp, OpenStreamTheme.colors.border, OpenStreamTheme.shapes.small)
            ) {
                OpenStreamPosterPlaceholder(
                    title = episode.name,
                    modifier = Modifier.fillMaxSize()
                )
                AsyncImage(
                    model = stillRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = titleLine,
                style = OpenStreamTheme.typography.titleSmall,
                color = OpenStreamTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (metaLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metaLine,
                    style = OpenStreamTheme.typography.labelSmall,
                    color = OpenStreamTheme.colors.accent
                )
            }

            if (overviewText != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = overviewText,
                    style = OpenStreamTheme.typography.bodySmall,
                    color = OpenStreamTheme.colors.textSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
