package com.openstream.app.feature.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.openstream.app.R
import com.openstream.app.core.common.UiState
import com.openstream.app.core.designsystem.component.OpenStreamBadge
import com.openstream.app.core.designsystem.component.OpenStreamBadgeVariant
import com.openstream.app.core.designsystem.component.OpenStreamEmptyState
import com.openstream.app.core.designsystem.component.OpenStreamErrorState
import com.openstream.app.core.designsystem.component.OpenStreamLoadingIndicator
import com.openstream.app.core.designsystem.component.OpenStreamMovieCard
import com.openstream.app.core.designsystem.component.OpenStreamTopBar
import com.openstream.app.core.designsystem.theme.OpenStreamTheme
import com.openstream.app.domain.model.Genre
import com.openstream.app.domain.model.Movie

private val genreFilters = listOf(
    Genre.ALL to R.string.genre_all,
    Genre.SILENT to R.string.genre_silent,
    Genre.NOIR to R.string.genre_noir,
    Genre.SCIFI_HORROR to R.string.genre_scifi,
    Genre.COMEDY to R.string.genre_comedy,
    Genre.DRAMA to R.string.genre_drama,
    Genre.ACTION to R.string.genre_action,
    Genre.ANIMATION to R.string.genre_animation,
    Genre.THRILLER to R.string.genre_thriller
)

private val eraOptions = listOf(
    EraFilter.ALL to R.string.discover_era_all,
    EraFilter.SILENT to R.string.discover_era_silent,
    EraFilter.THIRTIES to R.string.discover_era_thirties,
    EraFilter.FORTIES to R.string.discover_era_forties,
    EraFilter.FIFTIES to R.string.discover_era_fifties,
    EraFilter.SIXTIES_PLUS to R.string.discover_era_sixties_plus
)

private val runtimeOptions = listOf(
    RuntimeFilter.ALL to R.string.discover_runtime_all,
    RuntimeFilter.SHORT to R.string.discover_runtime_short,
    RuntimeFilter.MEDIUM to R.string.discover_runtime_medium,
    RuntimeFilter.LONG to R.string.discover_runtime_long,
    RuntimeFilter.EPIC to R.string.discover_runtime_epic
)

private val sortOptions = listOf(
    SortOrder.YEAR_DESC to R.string.discover_sort_year_desc,
    SortOrder.YEAR_ASC to R.string.discover_sort_year_asc,
    SortOrder.TITLE_ASC to R.string.discover_sort_title_asc,
    SortOrder.TITLE_DESC to R.string.discover_sort_title_desc,
    SortOrder.RUNTIME_ASC to R.string.discover_sort_runtime_asc,
    SortOrder.RUNTIME_DESC to R.string.discover_sort_runtime_desc
)

@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onMovieClick: (Movie) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OpenStreamTheme.colors.background)
    ) {
        OpenStreamTopBar(
            title = stringResource(R.string.discover_title),
            eyebrow = stringResource(R.string.discover_eyebrow)
        )

        // Genre Filter Capsules
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = OpenStreamTheme.spacing.small),
            contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small)
        ) {
            items(genreFilters, key = { it.first.name }) { (genre, labelRes) ->
                val isSelected = uiState.selectedGenre == genre
                val label = stringResource(labelRes)
                DiscoverFilterChip(
                    label = label,
                    isSelected = isSelected,
                    onClick = { viewModel.selectGenre(genre) }
                )
            }
        }

        // Compact Era, Runtime, Sort, and Reset Controls
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = OpenStreamTheme.spacing.small),
            contentPadding = PaddingValues(horizontal = OpenStreamTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item(key = "era_filter") {
                val eraLabel = stringResource(
                    eraOptions.first { it.first == uiState.selectedEra }.second
                )
                FilterDropdownChip(
                    prefix = stringResource(R.string.discover_filter_era),
                    selectedLabel = eraLabel,
                    isActive = uiState.selectedEra != EraFilter.ALL,
                    options = eraOptions,
                    selectedOption = uiState.selectedEra,
                    onSelect = viewModel::selectEra
                )
            }

            item(key = "runtime_filter") {
                val runtimeLabel = stringResource(
                    runtimeOptions.first { it.first == uiState.selectedRuntime }.second
                )
                FilterDropdownChip(
                    prefix = stringResource(R.string.discover_filter_runtime),
                    selectedLabel = runtimeLabel,
                    isActive = uiState.selectedRuntime != RuntimeFilter.ALL,
                    options = runtimeOptions,
                    selectedOption = uiState.selectedRuntime,
                    onSelect = viewModel::selectRuntime
                )
            }

            item(key = "sort_order") {
                val sortLabel = stringResource(
                    sortOptions.first { it.first == uiState.sortOrder }.second
                )
                FilterDropdownChip(
                    prefix = stringResource(R.string.discover_filter_sort),
                    selectedLabel = sortLabel,
                    isActive = uiState.sortOrder != SortOrder.YEAR_DESC,
                    options = sortOptions,
                    selectedOption = uiState.sortOrder,
                    onSelect = viewModel::selectSortOrder
                )
            }

            if (uiState.hasActiveFilters) {
                item(key = "reset_filters") {
                    val resetLabel = stringResource(R.string.discover_reset_filters)
                    val shape = CircleShape
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(shape)
                            .background(OpenStreamTheme.colors.surface)
                            .border(1.dp, OpenStreamTheme.colors.accent, shape)
                            .semantics {
                                contentDescription = resetLabel
                            }
                            .clickable(
                                role = Role.Button,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = rememberRipple(bounded = true),
                                onClick = viewModel::resetFilters
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = OpenStreamTheme.colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = resetLabel,
                            style = OpenStreamTheme.typography.labelMedium,
                            color = OpenStreamTheme.colors.accent
                        )
                    }
                }
            }
        }

        // Movies Content Grid with Archival Spotlight Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (val state = uiState.moviesState) {
                is UiState.Loading -> {
                    OpenStreamLoadingIndicator(message = stringResource(R.string.common_loading))
                }
                is UiState.Error -> {
                    OpenStreamErrorState(
                        title = stringResource(R.string.common_error_title),
                        message = state.message,
                        onRetry = viewModel::retryLoad
                    )
                }
                is UiState.Empty -> {
                    OpenStreamEmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.discover_empty_title),
                        description = stringResource(R.string.discover_empty_desc),
                        actionText = if (uiState.hasActiveFilters) {
                            stringResource(R.string.discover_reset_filters)
                        } else {
                            stringResource(R.string.common_retry)
                        },
                        onActionClick = {
                            if (uiState.hasActiveFilters) {
                                viewModel.resetFilters()
                            } else {
                                viewModel.retryLoad()
                            }
                        }
                    )
                }
                is UiState.Success -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 144.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = OpenStreamTheme.spacing.medium,
                            end = OpenStreamTheme.spacing.medium,
                            bottom = 24.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium),
                        verticalArrangement = Arrangement.spacedBy(OpenStreamTheme.spacing.medium)
                    ) {
                        // Curated Banner Card at the top of the grid when viewing unfiltered All
                        if (!uiState.hasActiveFilters) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                ArchivalMovementBanner(
                                    title = stringResource(R.string.discover_spotlight_title),
                                    description = stringResource(R.string.discover_spotlight_desc)
                                )
                            }
                        }

                        items(state.data, key = { "discover_${it.id}" }) { movie ->
                            OpenStreamMovieCard(
                                movie = movie,
                                onClick = { onMovieClick(movie) },
                                cardWidth = null
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverFilterChip(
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
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = rememberRipple(bounded = true),
                onClick = onClick
            )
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
private fun <T> FilterDropdownChip(
    prefix: String,
    selectedLabel: String,
    isActive: Boolean,
    options: List<Pair<T, Int>>,
    selectedOption: T,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val shape = CircleShape
    val background = if (isActive) OpenStreamTheme.colors.accent.copy(alpha = 0.16f) else OpenStreamTheme.colors.surface
    val borderColor = if (isActive) OpenStreamTheme.colors.accent else OpenStreamTheme.colors.border
    val textColor = if (isActive) OpenStreamTheme.colors.accent else OpenStreamTheme.colors.textPrimary
    val chipText = "$prefix: $selectedLabel"

    Box {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(shape)
                .background(background)
                .border(1.dp, borderColor, shape)
                .semantics {
                    selected = isActive
                    contentDescription = chipText
                }
                .clickable(
                    role = Role.Button,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = rememberRipple(bounded = true),
                    onClick = { expanded = true }
                )
                .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = chipText,
                style = OpenStreamTheme.typography.labelMedium,
                color = textColor
            )
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(18.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(OpenStreamTheme.colors.surfaceElevated)
        ) {
            options.forEach { (option, labelRes) ->
                val isCurrent = option == selectedOption
                val optionLabel = stringResource(labelRes)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = optionLabel,
                            style = OpenStreamTheme.typography.bodyMedium,
                            color = if (isCurrent) OpenStreamTheme.colors.accent else OpenStreamTheme.colors.textPrimary
                        )
                    },
                    trailingIcon = if (isCurrent) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = OpenStreamTheme.colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun ArchivalMovementBanner(
    title: String,
    description: String,
    modifier: Modifier = Modifier
) {
    val shape = OpenStreamTheme.shapes.large
    val gradient = Brush.horizontalGradient(
        colors = listOf(
            OpenStreamTheme.colors.surfaceElevated,
            OpenStreamTheme.colors.surface
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(gradient)
            .border(1.dp, OpenStreamTheme.colors.accent.copy(alpha = 0.4f), shape)
            .padding(OpenStreamTheme.spacing.large)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = OpenStreamTheme.colors.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(OpenStreamTheme.spacing.small))
                OpenStreamBadge(
                    text = stringResource(R.string.discover_curated_movement),
                    variant = OpenStreamBadgeVariant.Gold
                )
            }

            Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

            Text(
                text = title,
                style = OpenStreamTheme.typography.displaySmall,
                color = OpenStreamTheme.colors.textPrimary
            )

            Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.extraSmall))

            Text(
                text = description,
                style = OpenStreamTheme.typography.bodyMedium,
                color = OpenStreamTheme.colors.textSecondary
            )
        }
    }
}
