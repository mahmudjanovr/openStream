package com.openstream.app.feature.home

import com.openstream.app.core.common.UiState
import com.openstream.app.data.repository.LibraryRepositoryImpl
import com.openstream.app.data.repository.MovieCatalogRepositoryImpl
import com.openstream.app.data.repository.PlaybackHistoryRepositoryImpl
import com.openstream.app.domain.model.Genre
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.MovieCategory
import com.openstream.app.domain.model.MovieDetails
import com.openstream.app.domain.repository.MovieCatalogRepository
import com.openstream.app.fake.FakeArchiveApiService
import com.openstream.app.fake.TestUserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var catalogRepo: MovieCatalogRepositoryImpl
    private lateinit var libraryRepo: LibraryRepositoryImpl
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        catalogRepo = MovieCatalogRepositoryImpl(apiService = FakeArchiveApiService(), ioDispatcher = testDispatcher)
        libraryRepo = LibraryRepositoryImpl()
        viewModel = HomeViewModel(catalogRepo, libraryRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadHomeFeed_emitsSuccessWithData() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("Expected UiState.Success but got $state", state is UiState.Success)
        val data = (state as UiState.Success).data
        assertNotNull(data.heroMovie)
        assertTrue(data.trendingMovies.isNotEmpty())
        assertTrue(data.popularMovies.isNotEmpty())
        assertTrue(data.nowPlayingMovies.isNotEmpty())
        assertTrue(data.upcomingMovies.isNotEmpty())
        assertTrue(data.topRatedMovies.isNotEmpty())
        assertTrue(data.popularTvSeries.isNotEmpty())
        assertTrue(data.classicCinema.isNotEmpty())
        assertTrue("Continue Watching should be hidden when there is no playback history", data.continueWatching.isEmpty())
        assertTrue(data.collections.isNotEmpty())
    }

    @Test
    fun toggleHeroWatchlist_updatesState() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        val hero = (viewModel.uiState.value as UiState.Success).data.heroMovie
        assertNotNull(hero)

        viewModel.toggleHeroWatchlist(hero!!)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.isHeroInWatchlist.value)
    }

    @Test
    fun loadHomeFeed_usesWatchlistAndFavoritesForRecommendations() = runTest(testDispatcher) {
        val prefs = TestUserPreferencesRepository(
            initialWatchlist = setOf("dune-part-two-2024"),
            initialFavorites = setOf("metropolis-1927")
        )
        val vm = HomeViewModel(
            catalogRepository = catalogRepo,
            libraryRepository = libraryRepo,
            userPreferencesRepository = prefs
        )

        testDispatcher.scheduler.advanceUntilIdle()

        val state = vm.uiState.value as UiState.Success
        val rails = state.data.recommendations
        assertNotNull(rails)
        assertEquals("Metropolis", rails!!.becauseYouWatchedTitle)
        assertTrue(rails.becauseYouWatchedMovies.isNotEmpty())
        assertTrue(
            "Hidden gems should exclude movies already in watchlist or favorites",
            rails.hiddenGems.none { it.id == "dune-part-two-2024" || it.id == "metropolis-1927" }
        )
    }

    @Test
    fun loadHomeFeed_derivesContinueWatchingFromPlaybackHistoryAndPositions() = runTest(testDispatcher) {
        val prefs = TestUserPreferencesRepository()
        val historyRepo = PlaybackHistoryRepositoryImpl(prefs)

        val metropolis = catalogRepo.getMovieById("metropolis-1927").first()!!
        val nosferatu = catalogRepo.getMovieById("nosferatu-1922").first()!!
        val theGeneral = catalogRepo.getMovieById("the-general-1926").first()!!

        // In-progress via playbackHistoryRepository (50%)
        historyRepo.recordPlayback(metropolis, metropolis.durationMinutes * 30_000L)
        // In-progress via persisted playbackPositions only (25%)
        prefs.savePlaybackPosition(nosferatu.id, nosferatu.durationMinutes * 15_000L)
        // Completed (>= 95%) should be excluded
        prefs.savePlaybackPosition(theGeneral.id, (theGeneral.durationMinutes * 60_000L * 0.98f).toLong())
        // Invalid zero position should be excluded
        prefs.savePlaybackPosition("his-girl-friday-1940", 0L)
        // Unknown movie ID must not be fabricated
        prefs.savePlaybackPosition("unknown-movie-id", 120_000L)

        val vm = HomeViewModel(
            catalogRepository = catalogRepo,
            libraryRepository = libraryRepo,
            userPreferencesRepository = prefs,
            playbackHistoryRepository = historyRepo
        )

        testDispatcher.scheduler.advanceUntilIdle()

        val state = vm.uiState.value as UiState.Success
        val continueWatching = state.data.continueWatching
        assertEquals(listOf("metropolis-1927", "nosferatu-1922"), continueWatching.map { it.id })
        assertEquals(0.5f, continueWatching[0].playbackProgressPercentage!!, 0.01f)
        assertEquals(0.25f, continueWatching[1].playbackProgressPercentage!!, 0.01f)
        assertEquals("Metropolis", state.data.recommendations?.becauseYouWatchedTitle)
    }

    @Test
    fun loadHomeFeed_hidesContinueWatchingWhenNoValidEntriesExist() = runTest(testDispatcher) {
        val prefs = TestUserPreferencesRepository()
        val theGeneral = catalogRepo.getMovieById("the-general-1926").first()!!
        prefs.savePlaybackPosition(theGeneral.id, theGeneral.durationMinutes * 60_000L)
        prefs.savePlaybackPosition("nosferatu-1922", 0L)

        val vm = HomeViewModel(
            catalogRepository = catalogRepo,
            libraryRepository = libraryRepo,
            userPreferencesRepository = prefs
        )

        testDispatcher.scheduler.advanceUntilIdle()

        val state = vm.uiState.value as UiState.Success
        assertTrue(state.data.continueWatching.isEmpty())
    }

    @Test
    fun loadHomeFeed_cancelsPreviousCollectionOnRepeatedCalls() = runTest(testDispatcher) {
        val heroFlow = MutableStateFlow(catalogRepo.getHeroMovie().first())
        var activeHeroCollectors = 0
        val countingCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getHeroMovie(): Flow<Movie?> {
                return heroFlow
                    .onStart { activeHeroCollectors++ }
                    .onCompletion { activeHeroCollectors-- }
            }
        }

        val vm = HomeViewModel(countingCatalog, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, activeHeroCollectors)

        vm.loadHomeFeed()
        vm.loadHomeFeed()
        vm.loadHomeFeed()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Repeated loadHomeFeed calls must not leave duplicate collectors", 1, activeHeroCollectors)
        assertTrue(vm.uiState.value is UiState.Success)
    }

    @Test
    fun loadHomeFeed_emitsEmptyStateWhenCatalogIsEmpty() = runTest(testDispatcher) {
        val emptyCatalog = object : MovieCatalogRepository {
            override fun getHeroMovie(): Flow<Movie?> = flowOf(null)
            override fun getTrendingMovies(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getPopularMovies(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getNowPlayingMovies(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getRecentlyReleasedMovies(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getUpcomingMovies(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getTopRatedMovies(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getPopularTvSeries(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getClassicCinema(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getContinueWatching(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getFeaturedCollections(): Flow<List<MovieCategory>> = flowOf(emptyList())
            override fun getRecentlyAdded(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getPopularClassics(): Flow<List<Movie>> = flowOf(emptyList())
            override fun getMoviesByGenre(genre: Genre): Flow<List<Movie>> = flowOf(emptyList())
            override fun searchMovies(query: String): Flow<List<Movie>> = flowOf(emptyList())
            override fun searchLiveCatalog(query: String): Flow<List<Movie>> = flowOf(emptyList())
            override fun searchWithFilters(
                query: String,
                year: Int?,
                genre: String?,
                mediaType: String?,
                language: String?,
                minRating: Double?
            ): Flow<List<Movie>> = flowOf(emptyList())
            override fun getMovieById(id: String): Flow<Movie?> = flowOf(null)
            override fun getMovieDetails(movieId: String): Flow<MovieDetails?> = flowOf(null)
            override fun getRelatedMovies(movieId: String): Flow<List<Movie>> = flowOf(emptyList())
            override fun getRecentSearches(): Flow<List<String>> = flowOf(emptyList())
            override suspend fun addRecentSearch(query: String) = Unit
            override suspend fun clearRecentSearches() = Unit
            override suspend fun resolveStreamUrl(movie: Movie): String = ""
        }

        val vm = HomeViewModel(emptyCatalog, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(UiState.Empty(), vm.uiState.value)
    }
}
