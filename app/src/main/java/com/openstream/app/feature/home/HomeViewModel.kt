package com.openstream.app.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.openstream.app.core.common.UiState
import com.openstream.app.data.local.UserPreferencesRepository
import com.openstream.app.domain.model.Genre
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.MovieCategory
import com.openstream.app.domain.model.UserProfile
import com.openstream.app.domain.recommendation.MovieRecommendationEngine
import com.openstream.app.domain.recommendation.RecommendationRails
import com.openstream.app.domain.repository.LibraryRepository
import com.openstream.app.domain.repository.MovieCatalogRepository
import com.openstream.app.domain.repository.PlaybackHistoryRepository
import com.openstream.app.domain.repository.UserProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Immutable
data class HomeFeedData(
    val heroMovie: Movie?,
    val trendingMovies: List<Movie> = emptyList(),
    val popularMovies: List<Movie> = emptyList(),
    val nowPlayingMovies: List<Movie> = emptyList(),
    val recentlyReleased: List<Movie> = emptyList(),
    val upcomingMovies: List<Movie> = emptyList(),
    val topRatedMovies: List<Movie> = emptyList(),
    val popularTvSeries: List<Movie> = emptyList(),
    val classicCinema: List<Movie> = emptyList(),
    val continueWatching: List<Movie> = emptyList(),
    val collections: List<MovieCategory> = emptyList(),
    val trendingClassics: List<Movie> = emptyList(),
    val recommendations: RecommendationRails? = null
) {
    fun isEmpty(): Boolean {
        return heroMovie == null &&
            trendingMovies.isEmpty() &&
            popularMovies.isEmpty() &&
            nowPlayingMovies.isEmpty() &&
            recentlyReleased.isEmpty() &&
            upcomingMovies.isEmpty() &&
            topRatedMovies.isEmpty() &&
            popularTvSeries.isEmpty() &&
            classicCinema.isEmpty() &&
            continueWatching.isEmpty() &&
            collections.isEmpty()
    }
}

private data class UserFeedSignals(
    val activeProfile: UserProfile,
    val watchlistIds: Set<String>,
    val favoriteIds: Set<String>,
    val playbackHistory: List<Movie>,
    val playbackPositions: Map<String, Long>
)

class HomeViewModel(
    private val catalogRepository: MovieCatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val userProfileRepository: UserProfileRepository? = null,
    private val userPreferencesRepository: UserPreferencesRepository? = null,
    private val playbackHistoryRepository: PlaybackHistoryRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<HomeFeedData>>(UiState.Loading)
    val uiState: StateFlow<UiState<HomeFeedData>> = _uiState.asStateFlow()

    private val _isHeroInWatchlist = MutableStateFlow(false)
    val isHeroInWatchlist: StateFlow<Boolean> = _isHeroInWatchlist.asStateFlow()

    private var feedJob: Job? = null
    private var heroWatchlistJob: Job? = null
    private var lastObservedHeroId: String? = null
    private var isTogglingHero = false

    init {
        loadHomeFeed()
    }

    private fun observeHeroWatchlist(heroId: String) {
        if (lastObservedHeroId == heroId && heroWatchlistJob?.isActive == true) return
        lastObservedHeroId = heroId
        heroWatchlistJob?.cancel()
        heroWatchlistJob = viewModelScope.launch {
            libraryRepository.isInWatchlist(heroId).collect { inWatchlist ->
                _isHeroInWatchlist.value = inWatchlist
            }
        }
    }

    fun loadHomeFeed() {
        feedJob?.cancel()
        feedJob = viewModelScope.launch {
            _uiState.value = UiState.Loading
            try {
                val heroFlow = catalogRepository.getHeroMovie()
                val trendingFlow = catalogRepository.getTrendingMovies()
                val popularFlow = catalogRepository.getPopularMovies()
                val nowPlayingFlow = catalogRepository.getNowPlayingMovies()
                val recentReleasedFlow = catalogRepository.getRecentlyReleasedMovies()
                val upcomingFlow = catalogRepository.getUpcomingMovies()
                val topRatedFlow = catalogRepository.getTopRatedMovies()
                val tvSeriesFlow = catalogRepository.getPopularTvSeries()
                val classicsFlow = catalogRepository.getClassicCinema()
                val collectionsFlow = catalogRepository.getFeaturedCollections()
                val allMoviesFlow = catalogRepository.getMoviesByGenre(Genre.ALL)

                val activeProfileFlow = userProfileRepository?.activeProfile
                    ?: flowOf(UserProfile.createDefault())
                val watchlistIdsFlow = combine(
                    userPreferencesRepository?.watchlistMovieIds ?: flowOf(emptySet()),
                    libraryRepository.getWatchlist().map { list -> list.mapTo(mutableSetOf()) { it.id } }
                ) { prefIds, libraryIds -> prefIds + libraryIds }
                val favoriteIdsFlow = combine(
                    userPreferencesRepository?.favoriteMovieIds ?: flowOf(emptySet()),
                    libraryRepository.getFavorites().map { list -> list.mapTo(mutableSetOf()) { it.id } }
                ) { prefIds, libraryIds -> prefIds + libraryIds }
                val playbackHistoryFlow = playbackHistoryRepository?.getPlaybackHistory()
                    ?: flowOf(emptyList())
                val playbackPositionsFlow = userPreferencesRepository?.playbackPositions
                    ?: flowOf(emptyMap())

                val userSignalsFlow = combine(
                    activeProfileFlow,
                    watchlistIdsFlow,
                    favoriteIdsFlow,
                    playbackHistoryFlow,
                    playbackPositionsFlow
                ) { profile, watchlistIds, favoriteIds, history, positions ->
                    UserFeedSignals(
                        activeProfile = profile,
                        watchlistIds = watchlistIds,
                        favoriteIds = favoriteIds,
                        playbackHistory = history,
                        playbackPositions = positions
                    )
                }.distinctUntilChanged()

                val groupA = combine(heroFlow, trendingFlow, popularFlow) { hero, trending, popular ->
                    Triple(hero, trending, popular)
                }
                val groupB = combine(nowPlayingFlow, recentReleasedFlow, upcomingFlow) { nowPlaying, recentReleased, upcoming ->
                    Triple(nowPlaying, recentReleased, upcoming)
                }
                val groupC = combine(topRatedFlow, tvSeriesFlow, classicsFlow) { topRated, tvSeries, classics ->
                    Triple(topRated, tvSeries, classics)
                }
                val groupD = combine(collectionsFlow, allMoviesFlow, userSignalsFlow) { collections, allMovies, signals ->
                    Triple(collections, allMovies, signals)
                }

                combine(groupA, groupB, groupC, groupD) { (hero, trending, popular),
                                                          (nowPlaying, recentReleased, upcoming),
                                                          (topRated, tvSeries, classics),
                                                          (collections, allMovies, signals) ->

                    val resolvedHistory = resolvePlaybackHistory(
                        allMovies = allMovies,
                        historyEntries = signals.playbackHistory,
                        playbackPositions = signals.playbackPositions
                    )
                    val continueWatching = deriveContinueWatching(
                        resolvedHistory = resolvedHistory,
                        playbackPositions = signals.playbackPositions
                    )

                    val rails = MovieRecommendationEngine.generateRecommendations(
                        allMovies = allMovies,
                        activeProfile = signals.activeProfile,
                        watchlistIds = signals.watchlistIds,
                        favoriteIds = signals.favoriteIds,
                        playbackHistory = resolvedHistory
                    )

                    HomeFeedData(
                        heroMovie = hero,
                        trendingMovies = trending,
                        popularMovies = popular,
                        nowPlayingMovies = nowPlaying,
                        recentlyReleased = recentReleased,
                        upcomingMovies = upcoming,
                        topRatedMovies = topRated,
                        popularTvSeries = tvSeries,
                        classicCinema = classics,
                        continueWatching = continueWatching,
                        collections = collections,
                        trendingClassics = classics.take(6),
                        recommendations = rails
                    )
                }.distinctUntilChanged().collect { feedData ->
                    if (feedData.isEmpty()) {
                        _uiState.value = UiState.Empty()
                    } else {
                        _uiState.value = UiState.Success(feedData)
                        feedData.heroMovie?.id?.let { observeHeroWatchlist(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.value = UiState.Error(t.message ?: "Failed to load home feed", t)
            }
        }
    }

    fun toggleHeroWatchlist(heroMovie: Movie) {
        if (isTogglingHero) return
        isTogglingHero = true
        viewModelScope.launch {
            try {
                libraryRepository.toggleWatchlist(heroMovie)
            } finally {
                isTogglingHero = false
            }
        }
    }

    private fun resolvePlaybackHistory(
        allMovies: List<Movie>,
        historyEntries: List<Movie>,
        playbackPositions: Map<String, Long>
    ): List<Movie> {
        val resolved = linkedMapOf<String, Movie>()
        val catalogById = allMovies.associateBy { it.id }

        historyEntries.forEach { entry ->
            val progress = computeProgress(entry, playbackPositions[entry.id])
            resolved.putIfAbsent(entry.id, entry.copy(playbackProgressPercentage = progress))
        }

        playbackPositions.forEach { (movieId, positionMs) ->
            if (positionMs > 0L && movieId !in resolved) {
                val catalogMovie = catalogById[movieId]
                if (catalogMovie != null) {
                    val progress = computeProgressFromPosition(catalogMovie.durationMinutes, positionMs)
                    if (progress != null) {
                        resolved[movieId] = catalogMovie.copy(playbackProgressPercentage = progress)
                    }
                }
            }
        }

        return resolved.values.toList()
    }

    private fun deriveContinueWatching(
        resolvedHistory: List<Movie>,
        playbackPositions: Map<String, Long>
    ): List<Movie> {
        return resolvedHistory.mapNotNull { movie ->
            val progress = computeProgress(movie, playbackPositions[movie.id])
            if (progress != null && progress > MIN_PROGRESS_THRESHOLD && progress < COMPLETED_PROGRESS_THRESHOLD) {
                movie.copy(playbackProgressPercentage = progress)
            } else {
                null
            }
        }
    }

    private fun computeProgress(movie: Movie, positionMs: Long?): Float? {
        if (positionMs != null) {
            return computeProgressFromPosition(movie.durationMinutes, positionMs)
        }
        val existing = movie.playbackProgressPercentage ?: return null
        return if (existing.isFinite() && existing > MIN_PROGRESS_THRESHOLD) {
            existing.coerceIn(0f, 1f)
        } else {
            null
        }
    }

    private fun computeProgressFromPosition(durationMinutes: Int, positionMs: Long): Float? {
        if (durationMinutes <= 0 || positionMs <= 0L) return null
        val totalMs = durationMinutes * 60_000L
        return (positionMs.toFloat() / totalMs).coerceIn(0f, 1f)
    }

    companion object {
        private const val MIN_PROGRESS_THRESHOLD = 0f
        internal const val COMPLETED_PROGRESS_THRESHOLD = 0.95f

        fun provideFactory(
            catalogRepository: MovieCatalogRepository,
            libraryRepository: LibraryRepository,
            userProfileRepository: UserProfileRepository? = null,
            userPreferencesRepository: UserPreferencesRepository? = null,
            playbackHistoryRepository: PlaybackHistoryRepository? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        catalogRepository,
                        libraryRepository,
                        userProfileRepository,
                        userPreferencesRepository,
                        playbackHistoryRepository
                    ) as T
                }
            }
    }
}
