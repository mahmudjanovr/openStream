package com.openstream.app.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.openstream.app.core.common.UiState
import com.openstream.app.data.local.UserPreferencesRepository
import com.openstream.app.domain.model.DownloadedMovie
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.MovieDetails
import com.openstream.app.domain.model.TvSeason
import com.openstream.app.domain.repository.LibraryRepository
import com.openstream.app.domain.repository.MovieCatalogRepository
import com.openstream.app.domain.repository.MovieDownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MovieDetailData(
    val movie: Movie,
    val details: MovieDetails? = null,
    val relatedMovies: List<Movie>,
    val isInWatchlist: Boolean,
    val isFavorite: Boolean,
    val playbackProgress: Float? = null,
    val selectedSeasonNumber: Int? = null
) {
    val seasons: List<TvSeason>
        get() = details?.seasons ?: emptyList()

    val selectedSeason: TvSeason?
        get() = seasons.firstOrNull { it.seasonNumber == selectedSeasonNumber } ?: seasons.firstOrNull()
}

private data class CatalogDetailSnapshot(
    val details: MovieDetails?,
    val fallbackMovie: Movie?,
    val related: List<Movie>
)

private data class UserDetailSignals(
    val isInWatchlist: Boolean,
    val isFavorite: Boolean,
    val playbackPositions: Map<String, Long>,
    val requestedSeasonNumber: Int?
)

class MovieDetailViewModel(
    private val movieId: String,
    private val catalogRepository: MovieCatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val downloadManager: MovieDownloadManager? = null,
    private val userPreferencesRepository: UserPreferencesRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<MovieDetailData>>(UiState.Loading)
    val uiState: StateFlow<UiState<MovieDetailData>> = _uiState.asStateFlow()

    private val _selectedSeasonNumber = MutableStateFlow<Int?>(null)
    val selectedSeasonNumber: StateFlow<Int?> = _selectedSeasonNumber.asStateFlow()

    val downloadState: StateFlow<DownloadedMovie?> = (downloadManager?.getDownload(movieId) ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private var loadJob: Job? = null

    init {
        loadMovieDetail()
    }

    fun loadMovieDetail() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = UiState.Loading
            try {
                val catalogFlow = combine(
                    catalogRepository.getMovieDetails(movieId),
                    catalogRepository.getMovieById(movieId),
                    catalogRepository.getRelatedMovies(movieId)
                ) { details, fallbackMovie, related ->
                    CatalogDetailSnapshot(details, fallbackMovie, related)
                }

                val userSignalsFlow = combine(
                    libraryRepository.isInWatchlist(movieId),
                    libraryRepository.isFavorite(movieId),
                    userPreferencesRepository?.playbackPositions ?: flowOf(emptyMap()),
                    _selectedSeasonNumber
                ) { inWatchlist, isFav, positions, requestedSeason ->
                    UserDetailSignals(inWatchlist, isFav, positions, requestedSeason)
                }

                combine(catalogFlow, userSignalsFlow) { catalog, signals ->
                    val resolvedMovie = catalog.details?.movie ?: catalog.fallbackMovie
                    if (resolvedMovie != null) {
                        val seasons = catalog.details?.seasons ?: emptyList()
                        val resolvedSeason = resolveSelectedSeason(
                            availableSeasonNumbers = seasons.map { it.seasonNumber },
                            requestedSeasonNumber = signals.requestedSeasonNumber
                        )
                        if (resolvedSeason != _selectedSeasonNumber.value) {
                            _selectedSeasonNumber.value = resolvedSeason
                        }

                        val progress = computePlaybackProgress(
                            movie = resolvedMovie,
                            positionMs = signals.playbackPositions[resolvedMovie.id]
                                ?: signals.playbackPositions[movieId]
                        )

                        UiState.Success(
                            MovieDetailData(
                                movie = resolvedMovie.copy(
                                    isInWatchlist = signals.isInWatchlist,
                                    isFavorite = signals.isFavorite,
                                    playbackProgressPercentage = progress
                                ),
                                details = catalog.details,
                                relatedMovies = catalog.related,
                                isInWatchlist = signals.isInWatchlist,
                                isFavorite = signals.isFavorite,
                                playbackProgress = progress,
                                selectedSeasonNumber = resolvedSeason
                            )
                        )
                    } else {
                        _selectedSeasonNumber.value = null
                        UiState.Empty("Movie not found")
                    }
                }.collect { state ->
                    _uiState.value = state
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.value = UiState.Error(t.message ?: "Failed to load movie details", t)
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        val currentSeasons = (_uiState.value as? UiState.Success)?.data?.details?.seasons ?: return
        if (currentSeasons.any { it.seasonNumber == seasonNumber }) {
            _selectedSeasonNumber.value = seasonNumber
        }
    }

    private fun resolveSelectedSeason(
        availableSeasonNumbers: List<Int>,
        requestedSeasonNumber: Int?
    ): Int? {
        if (availableSeasonNumbers.isEmpty()) return null
        return if (requestedSeasonNumber != null && requestedSeasonNumber in availableSeasonNumbers) {
            requestedSeasonNumber
        } else {
            availableSeasonNumbers.first()
        }
    }

    private fun computePlaybackProgress(movie: Movie, positionMs: Long?): Float? {
        if (positionMs == null || positionMs <= 0L || movie.durationMinutes <= 0) return null
        val totalMs = movie.durationMinutes * 60_000L
        val progress = (positionMs.toFloat() / totalMs).coerceIn(0f, 1f)
        return if (progress > MIN_PROGRESS_THRESHOLD && progress < COMPLETED_PROGRESS_THRESHOLD) {
            progress
        } else {
            null
        }
    }

    private var isTogglingWatchlist = false
    private var isTogglingFavorite = false
    private var isManagingDownload = false

    fun toggleWatchlist(movie: Movie) {
        if (isTogglingWatchlist) return
        isTogglingWatchlist = true
        viewModelScope.launch {
            try {
                libraryRepository.toggleWatchlist(movie)
            } finally {
                isTogglingWatchlist = false
            }
        }
    }

    fun toggleFavorite(movie: Movie) {
        if (isTogglingFavorite) return
        isTogglingFavorite = true
        viewModelScope.launch {
            try {
                libraryRepository.toggleFavorite(movie)
            } finally {
                isTogglingFavorite = false
            }
        }
    }

    fun startDownload(movie: Movie) {
        if (isManagingDownload) return
        isManagingDownload = true
        viewModelScope.launch {
            try {
                downloadManager?.startDownload(movie)
            } finally {
                isManagingDownload = false
            }
        }
    }

    fun deleteDownload(movieId: String) {
        if (isManagingDownload) return
        isManagingDownload = true
        viewModelScope.launch {
            try {
                downloadManager?.deleteDownload(movieId)
            } finally {
                isManagingDownload = false
            }
        }
    }

    companion object {
        private const val MIN_PROGRESS_THRESHOLD = 0f
        internal const val COMPLETED_PROGRESS_THRESHOLD = 0.95f

        fun provideFactory(
            movieId: String,
            catalogRepository: MovieCatalogRepository,
            libraryRepository: LibraryRepository,
            downloadManager: MovieDownloadManager? = null,
            userPreferencesRepository: UserPreferencesRepository? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MovieDetailViewModel(
                        movieId = movieId,
                        catalogRepository = catalogRepository,
                        libraryRepository = libraryRepository,
                        downloadManager = downloadManager,
                        userPreferencesRepository = userPreferencesRepository
                    ) as T
                }
            }
    }
}
