package com.openstream.app.feature.search

import com.openstream.app.core.common.UiState
import com.openstream.app.data.repository.MovieCatalogRepositoryImpl
import com.openstream.app.fake.FakeArchiveApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var catalogRepo: MovieCatalogRepositoryImpl
    private lateinit var viewModel: SearchViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        catalogRepo = MovieCatalogRepositoryImpl(apiService = FakeArchiveApiService(), ioDispatcher = testDispatcher)
        viewModel = SearchViewModel(catalogRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialQuery_isEmpty() {
        assertEquals("", viewModel.query.value)
        assertTrue(viewModel.searchState.value is UiState.Empty)
    }

    @Test
    fun queryDebounce_executesSearch() = runTest(testDispatcher) {
        viewModel.onQueryChanged("Nosferatu")
        advanceTimeBy(350)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.searchState.value
        assertTrue("Expected UiState.Success but got $state", state is UiState.Success)
        val results = (state as UiState.Success).data
        assertEquals(1, results.size)
        assertEquals("Nosferatu", results.first().title)
    }

    @Test
    fun clearQuery_resetsStateAndHidesSuggestions() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.onQueryChanged("Metro")
        advanceTimeBy(350)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.searchSuggestions.value.isNotEmpty())

        viewModel.clearQuery()
        assertEquals("", viewModel.query.value)
        assertTrue(viewModel.searchSuggestions.value.isEmpty())
        assertTrue(viewModel.searchState.value is UiState.Empty)
    }

    @Test
    fun suggestions_matchesTitlesPrefix() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.onQueryChanged("Metro")
        advanceTimeBy(350)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.searchSuggestions.value.any { it.contains("Metropolis", ignoreCase = true) })
    }

    @Test
    fun onSuggestionSelected_updatesQueryClearsSuggestionsAndSearches() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.onQueryChanged("Metro")
        advanceTimeBy(350)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.searchSuggestions.value.contains("Metropolis"))

        viewModel.onSuggestionSelected("Metropolis")
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Metropolis", viewModel.query.value)
        assertTrue(viewModel.searchSuggestions.value.isEmpty())
        val state = viewModel.searchState.value
        assertTrue("Expected UiState.Success after suggestion tap", state is UiState.Success)
        assertTrue((state as UiState.Success).data.any { it.title == "Metropolis" })
        assertTrue(catalogRepo.getRecentSearches().first().contains("Metropolis"))
    }

    @Test
    fun setEraFilter_filtersSearchResultsByEra() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()
        viewModel.onQueryChanged("Sci-Fi")
        advanceTimeBy(350)
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.setEraFilter("2024-2026")
        testDispatcher.scheduler.advanceUntilIdle()
        val recentState = viewModel.searchState.value as UiState.Success
        assertTrue(recentState.data.isNotEmpty())
        assertTrue(recentState.data.all { it.year in 2024..2026 })

        viewModel.setEraFilter("classic")
        testDispatcher.scheduler.advanceUntilIdle()
        val classicState = viewModel.searchState.value as UiState.Success
        assertTrue(classicState.data.isNotEmpty())
        assertTrue(classicState.data.all { it.year < 1980 })
    }

    @Test
    fun recentSearches_recordSelectAndClear() = runTest(testDispatcher) {
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.submitSearch("Nosferatu")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("Nosferatu", catalogRepo.getRecentSearches().first().first())

        viewModel.clearQuery()
        viewModel.onRecentSearchSelected("Nosferatu")
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("Nosferatu", viewModel.query.value)
        assertTrue(viewModel.searchState.value is UiState.Success)

        viewModel.clearRecentSearches()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(catalogRepo.getRecentSearches().first().isEmpty())
    }

    @Test
    fun emptyQuery_returnsEmptyState() = runTest(testDispatcher) {
        viewModel.onQueryChanged("   ")
        advanceTimeBy(350)
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue(viewModel.searchState.value is UiState.Empty)
    }

    @Test
    fun onSuggestionSelected_suppressesDuplicateDebouncedSearchAndAllowsNewQuery() = runTest(testDispatcher) {
        var searchCallCount = 0
        val countingRepo = object : com.openstream.app.domain.repository.MovieCatalogRepository by catalogRepo {
            override fun searchWithFilters(
                query: String,
                year: Int?,
                genre: String?,
                mediaType: String?,
                language: String?,
                minRating: Double?
            ): kotlinx.coroutines.flow.Flow<List<com.openstream.app.domain.model.Movie>> {
                searchCallCount++
                return catalogRepo.searchWithFilters(query, year, genre, mediaType, language, minRating)
            }
        }
        val vm = SearchViewModel(countingRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        // Selecting a suggestion executes search immediately; debounce 300ms later must NOT re-execute
        vm.onSuggestionSelected("Metropolis")
        testDispatcher.scheduler.advanceUntilIdle()
        advanceTimeBy(400)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, searchCallCount)

        // Same query with different casing/whitespace is also deduplicated
        vm.onQueryChanged("  metropolis  ")
        advanceTimeBy(400)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, searchCallCount)

        // Different query executes normally
        vm.onQueryChanged("Nosferatu")
        advanceTimeBy(400)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, searchCallCount)
    }
}
