package com.openstream.app.feature.discover

import com.openstream.app.core.common.UiState
import com.openstream.app.data.repository.MovieCatalogRepositoryImpl
import com.openstream.app.domain.model.Genre
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.repository.MovieCatalogRepository
import com.openstream.app.fake.FakeArchiveApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var catalogRepo: MovieCatalogRepositoryImpl
    private lateinit var viewModel: DiscoverViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        catalogRepo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            ioDispatcher = testDispatcher
        )
        viewModel = DiscoverViewModel(catalogRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialGenre_isAll_andLoadsMovies() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(Genre.ALL, state.selectedGenre)
        assertFalse(state.hasActiveFilters)
        assertTrue(state.moviesState is UiState.Success)
        val movies = (state.moviesState as UiState.Success).data
        assertTrue(movies.isNotEmpty())
    }

    @Test
    fun selectGenre_everySupportedGenreReturnsMatchingMovies() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        for (genre in Genre.values()) {
            viewModel.selectGenre(genre)
            testDispatcher.scheduler.advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(genre, state.selectedGenre)
            assertTrue("Expected UiState.Success for genre $genre", state.moviesState is UiState.Success)
            val movies = (state.moviesState as UiState.Success).data
            assertTrue("Expected non-empty movies for genre $genre", movies.isNotEmpty())
        }
    }

    @Test
    fun selectEra_filtersMoviesByYear() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.selectEra(EraFilter.SILENT)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(EraFilter.SILENT, state.selectedEra)
        assertTrue(state.hasActiveFilters)
        assertTrue(state.moviesState is UiState.Success)
        val movies = (state.moviesState as UiState.Success).data
        assertTrue(movies.isNotEmpty())
        assertTrue(movies.all { it.year <= 1929 })
    }

    @Test
    fun selectRuntime_filtersMoviesByDuration() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.selectRuntime(RuntimeFilter.EPIC)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(RuntimeFilter.EPIC, state.selectedRuntime)
        assertTrue(state.hasActiveFilters)
        assertTrue(state.moviesState is UiState.Success)
        val movies = (state.moviesState as UiState.Success).data
        assertTrue(movies.isNotEmpty())
        assertTrue(movies.all { it.durationMinutes > 120 })
    }

    @Test
    fun selectSortOrder_sortsByTitleYearAndRuntime() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.selectSortOrder(SortOrder.TITLE_ASC)
        testDispatcher.scheduler.advanceUntilIdle()
        val byTitle = (viewModel.uiState.value.moviesState as UiState.Success).data
        val titles = byTitle.map { it.title.lowercase() }
        assertEquals(titles.sorted(), titles)

        viewModel.selectSortOrder(SortOrder.YEAR_ASC)
        testDispatcher.scheduler.advanceUntilIdle()
        val byYearAsc = (viewModel.uiState.value.moviesState as UiState.Success).data
        val years = byYearAsc.map { it.year }
        assertEquals(years.sorted(), years)

        viewModel.selectSortOrder(SortOrder.RUNTIME_DESC)
        testDispatcher.scheduler.advanceUntilIdle()
        val byRuntimeDesc = (viewModel.uiState.value.moviesState as UiState.Success).data
        val durations = byRuntimeDesc.map { it.durationMinutes }
        assertEquals(durations.sortedDescending(), durations)
    }

    @Test
    fun combinedFilters_preserveOtherSelections() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.selectGenre(Genre.SCIFI_HORROR)
        viewModel.selectEra(EraFilter.SILENT)
        viewModel.selectSortOrder(SortOrder.TITLE_ASC)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(Genre.SCIFI_HORROR, state.selectedGenre)
        assertEquals(EraFilter.SILENT, state.selectedEra)
        assertEquals(SortOrder.TITLE_ASC, state.sortOrder)
        assertTrue(state.moviesState is UiState.Success)
        val movies = (state.moviesState as UiState.Success).data
        assertTrue(movies.isNotEmpty())
        assertTrue(movies.all { it.year <= 1929 && (it.genre.contains("Sci-Fi", ignoreCase = true) || it.genre.contains("Horror", ignoreCase = true)) })
    }

    @Test
    fun emptyStateAndResetFilters_restoresFullCatalog() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        // Action movies in the catalog are modern, so combining with SILENT yields Empty
        viewModel.selectGenre(Genre.ACTION)
        viewModel.selectEra(EraFilter.SILENT)
        testDispatcher.scheduler.advanceUntilIdle()

        val emptyState = viewModel.uiState.value
        assertTrue(emptyState.hasActiveFilters)
        assertTrue("Expected UiState.Empty for Action + Silent era", emptyState.moviesState is UiState.Empty)

        viewModel.resetFilters()
        testDispatcher.scheduler.advanceUntilIdle()

        val resetState = viewModel.uiState.value
        assertEquals(Genre.ALL, resetState.selectedGenre)
        assertEquals(EraFilter.ALL, resetState.selectedEra)
        assertEquals(RuntimeFilter.ALL, resetState.selectedRuntime)
        assertEquals(SortOrder.YEAR_DESC, resetState.sortOrder)
        assertFalse(resetState.hasActiveFilters)
        assertTrue(resetState.moviesState is UiState.Success)
        assertTrue((resetState.moviesState as UiState.Success).data.isNotEmpty())
    }

    @Test
    fun retryLoad_recoversAfterInitialError() = runTest(testDispatcher) {
        var shouldFail = true
        val flakyCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getMoviesByGenre(genre: Genre): Flow<List<Movie>> {
                return if (shouldFail) {
                    flow { throw IllegalStateException("Catalog load error") }
                } else {
                    catalogRepo.getMoviesByGenre(genre)
                }
            }
        }

        val vm = DiscoverViewModel(flakyCatalog)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.moviesState is UiState.Error)

        shouldFail = false
        vm.retryLoad()
        testDispatcher.scheduler.advanceUntilIdle()

        val recovered = vm.uiState.value.moviesState
        assertTrue("Expected UiState.Success after retryLoad", recovered is UiState.Success)
        assertTrue((recovered as UiState.Success).data.isNotEmpty())
    }
}
