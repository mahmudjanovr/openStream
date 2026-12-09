package com.openstream.app.feature.detail

import com.openstream.app.core.common.UiState
import com.openstream.app.data.remote.api.TvMazeApiService
import com.openstream.app.data.remote.dto.TvMazeEpisodeDto
import com.openstream.app.data.remote.dto.TvMazeNetworkDto
import com.openstream.app.data.remote.dto.TvMazeSearchResultDto
import com.openstream.app.data.remote.dto.TvMazeShowDto
import com.openstream.app.data.repository.LibraryRepositoryImpl
import com.openstream.app.data.repository.MovieCatalogRepositoryImpl
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.MovieDetails
import com.openstream.app.domain.repository.MovieCatalogRepository
import com.openstream.app.fake.FakeArchiveApiService
import com.openstream.app.fake.TestUserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MovieDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var userPrefs: TestUserPreferencesRepository
    private lateinit var catalogRepo: MovieCatalogRepositoryImpl
    private lateinit var libraryRepo: LibraryRepositoryImpl

    private class FakeSeriesTvMazeApiService : TvMazeApiService {
        override suspend fun getShows(page: Int): List<TvMazeShowDto> = emptyList()
        override suspend fun searchShows(query: String): List<TvMazeSearchResultDto> = emptyList()
        override suspend fun getShowDetails(showId: Long): TvMazeShowDto = TvMazeShowDto(
            id = showId,
            name = "Chronicle Zero",
            genres = listOf("Sci-Fi", "Thriller"),
            premiered = "2024-03-01",
            runtime = 50,
            network = TvMazeNetworkDto(id = 1, name = "Apple TV+")
        )
        override suspend fun getShowEpisodes(showId: Long): List<TvMazeEpisodeDto> = listOf(
            TvMazeEpisodeDto(id = 1, name = "Pilot", season = 1, number = 1, runtime = 52),
            TvMazeEpisodeDto(id = 2, name = "Aftermath", season = 1, number = 2, runtime = 48),
            TvMazeEpisodeDto(id = 3, name = "Return", season = 2, number = 1, runtime = 55)
        )
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        userPrefs = TestUserPreferencesRepository()
        catalogRepo = MovieCatalogRepositoryImpl(
            userPreferencesRepository = userPrefs,
            apiService = FakeArchiveApiService(),
            tvMazeApiService = FakeSeriesTvMazeApiService(),
            ioDispatcher = testDispatcher
        )
        libraryRepo = LibraryRepositoryImpl(userPrefs, catalogRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadMovieDetail_success_loadsMovieAndRelated() = runTest(testDispatcher) {
        val viewModel = MovieDetailViewModel("metropolis-1927", catalogRepo, libraryRepo, userPreferencesRepository = userPrefs)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("Expected UiState.Success but got $state", state is UiState.Success)
        val data = (state as UiState.Success).data
        assertEquals("Metropolis", data.movie.title)
        assertEquals(1927, data.movie.year)
        assertEquals("Fritz Lang", data.movie.director)
        assertFalse(data.isInWatchlist)
        assertFalse(data.isFavorite)
        assertNull(data.playbackProgress)
        assertNull(data.selectedSeasonNumber)
        assertTrue(data.relatedMovies.isNotEmpty())
        assertTrue(data.relatedMovies.none { it.id == "metropolis-1927" })
    }

    @Test
    fun loadMovieDetail_unknownMovie_setsEmptyState() = runTest(testDispatcher) {
        val viewModel = MovieDetailViewModel("invalid-movie-id-999", catalogRepo, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("Expected UiState.Empty but got $state", state is UiState.Empty)
    }

    @Test
    fun toggleWatchlist_updatesState() = runTest(testDispatcher) {
        val viewModel = MovieDetailViewModel("metropolis-1927", catalogRepo, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        val initialData = (viewModel.uiState.value as UiState.Success).data
        assertFalse(initialData.isInWatchlist)

        viewModel.toggleWatchlist(initialData.movie)
        testDispatcher.scheduler.advanceUntilIdle()

        val updatedData = (viewModel.uiState.value as UiState.Success).data
        assertTrue(updatedData.isInWatchlist)
        assertTrue(updatedData.movie.isInWatchlist)

        viewModel.toggleWatchlist(updatedData.movie)
        testDispatcher.scheduler.advanceUntilIdle()

        val toggledOffData = (viewModel.uiState.value as UiState.Success).data
        assertFalse(toggledOffData.isInWatchlist)
    }

    @Test
    fun toggleFavorite_updatesState() = runTest(testDispatcher) {
        val viewModel = MovieDetailViewModel("metropolis-1927", catalogRepo, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        val initialData = (viewModel.uiState.value as UiState.Success).data
        assertFalse(initialData.isFavorite)

        viewModel.toggleFavorite(initialData.movie)
        testDispatcher.scheduler.advanceUntilIdle()

        val updatedData = (viewModel.uiState.value as UiState.Success).data
        assertTrue(updatedData.isFavorite)
        assertTrue(updatedData.movie.isFavorite)

        viewModel.toggleFavorite(updatedData.movie)
        testDispatcher.scheduler.advanceUntilIdle()

        val toggledOffData = (viewModel.uiState.value as UiState.Success).data
        assertFalse(toggledOffData.isFavorite)
    }

    @Test
    fun loadMovieDetail_repeatedCallsCancelPreviousCollectorWithoutSwallowingCancellation() = runTest(testDispatcher) {
        val detailsFlow = MutableStateFlow(catalogRepo.getMovieDetails("metropolis-1927").first())
        var activeCollectors = 0
        val countingCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getMovieDetails(movieId: String): Flow<MovieDetails?> {
                return detailsFlow
                    .onStart { activeCollectors++ }
                    .onCompletion { activeCollectors-- }
            }
        }

        val vm = MovieDetailViewModel("metropolis-1927", countingCatalog, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, activeCollectors)

        vm.loadMovieDetail()
        vm.loadMovieDetail()
        vm.loadMovieDetail()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Repeated loadMovieDetail calls must not leave duplicate collectors", 1, activeCollectors)
        assertTrue("Cancellation must not emit UiState.Error", vm.uiState.value is UiState.Success)
    }

    @Test
    fun loadMovieDetail_errorAndRetryRecovers() = runTest(testDispatcher) {
        var shouldFail = true
        val flakyCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getMovieDetails(movieId: String): Flow<MovieDetails?> {
                return if (shouldFail) {
                    flow { throw IllegalStateException("Network failure") }
                } else {
                    catalogRepo.getMovieDetails(movieId)
                }
            }
        }

        val vm = MovieDetailViewModel("metropolis-1927", flakyCatalog, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value is UiState.Error)

        shouldFail = false
        vm.loadMovieDetail()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value is UiState.Success)
    }

    @Test
    fun playbackProgress_handlesValidInvalidCompletedAndUnknownDuration() = runTest(testDispatcher) {
        val metropolis = catalogRepo.getMovieById("metropolis-1927").first()!!
        val vm = MovieDetailViewModel(
            movieId = metropolis.id,
            catalogRepository = catalogRepo,
            libraryRepository = libraryRepo,
            userPreferencesRepository = userPrefs
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // Missing position -> null
        assertNull((vm.uiState.value as UiState.Success).data.playbackProgress)

        // Valid 50% progress
        userPrefs.savePlaybackPosition(metropolis.id, metropolis.durationMinutes * 30_000L)
        testDispatcher.scheduler.advanceUntilIdle()
        val halfProgress = (vm.uiState.value as UiState.Success).data.playbackProgress
        assertNotNull(halfProgress)
        assertEquals(0.5f, halfProgress!!, 0.01f)

        // Completed (>= 95%) -> null
        userPrefs.savePlaybackPosition(metropolis.id, (metropolis.durationMinutes * 60_000L * 0.96f).toLong())
        testDispatcher.scheduler.advanceUntilIdle()
        assertNull((vm.uiState.value as UiState.Success).data.playbackProgress)

        // Invalid zero / negative position -> null
        userPrefs.savePlaybackPosition(metropolis.id, 0L)
        testDispatcher.scheduler.advanceUntilIdle()
        assertNull((vm.uiState.value as UiState.Success).data.playbackProgress)

        userPrefs.savePlaybackPosition(metropolis.id, -5_000L)
        testDispatcher.scheduler.advanceUntilIdle()
        assertNull((vm.uiState.value as UiState.Success).data.playbackProgress)

        // Unknown duration (durationMinutes = 0) -> null
        val zeroDurationMovie = Movie(id = "zero-dur", title = "Unknown Length", durationMinutes = 0)
        val zeroDurationCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getMovieDetails(movieId: String): Flow<MovieDetails?> =
                flowOf(MovieDetails(movie = zeroDurationMovie))
            override fun getMovieById(id: String): Flow<Movie?> = flowOf(zeroDurationMovie)
        }
        userPrefs.savePlaybackPosition("zero-dur", 120_000L)
        val zeroDurVm = MovieDetailViewModel(
            movieId = "zero-dur",
            catalogRepository = zeroDurationCatalog,
            libraryRepository = libraryRepo,
            userPreferencesRepository = userPrefs
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertNull((zeroDurVm.uiState.value as UiState.Success).data.playbackProgress)
    }

    @Test
    fun seasonSelection_defaultsToFirstSeasonSwitchesAndStaysStable() = runTest(testDispatcher) {
        val vm = MovieDetailViewModel(
            movieId = "tvmaze_77",
            catalogRepository = catalogRepo,
            libraryRepository = libraryRepo,
            userPreferencesRepository = userPrefs
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val initial = (vm.uiState.value as UiState.Success).data
        assertEquals(1, initial.selectedSeasonNumber)
        assertEquals(1, vm.selectedSeasonNumber.value)
        assertEquals(2, initial.details?.seasons?.size)

        // Switch to existing season 2
        vm.selectSeason(2)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, (vm.uiState.value as UiState.Success).data.selectedSeasonNumber)

        // Switching to a non-existent season is ignored
        vm.selectSeason(99)
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, (vm.uiState.value as UiState.Success).data.selectedSeasonNumber)

        // Selection remains stable across watchlist updates
        vm.toggleWatchlist(initial.movie)
        testDispatcher.scheduler.advanceUntilIdle()
        val afterToggle = (vm.uiState.value as UiState.Success).data
        assertTrue(afterToggle.isInWatchlist)
        assertEquals(2, afterToggle.selectedSeasonNumber)
        assertEquals(listOf("Return"), afterToggle.selectedSeason?.episodes?.map { it.name })
    }

    @Test
    fun selectedSeason_exposesAllEpisodesWithoutTruncationAndWithoutExtraRepositoryCalls() = runTest(testDispatcher) {
        val season1Episodes = (1..8).map { ep ->
            com.openstream.app.domain.model.TvEpisode(
                id = "s1_e$ep",
                seasonNumber = 1,
                episodeNumber = ep,
                name = "Episode $ep",
                overview = "Overview $ep",
                airDate = "2024-01-0$ep",
                runtimeMinutes = 45
            )
        }
        val season2Episodes = listOf(
            com.openstream.app.domain.model.TvEpisode(
                id = "s2_e1",
                seasonNumber = 2,
                episodeNumber = 1,
                name = "Season 2 Premiere"
            )
        )
        val seriesMovie = Movie(id = "tvmaze_88", title = "Multi Season", mediaType = "tv")
        val seriesDetails = MovieDetails(
            movie = seriesMovie,
            seasons = listOf(
                com.openstream.app.domain.model.TvSeason(1, "Season 1", season1Episodes.size, episodes = season1Episodes),
                com.openstream.app.domain.model.TvSeason(2, "Season 2", season2Episodes.size, episodes = season2Episodes)
            )
        )
        var detailFetchCount = 0
        val countingCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getMovieDetails(movieId: String): Flow<MovieDetails?> {
                detailFetchCount++
                return flowOf(seriesDetails)
            }
            override fun getMovieById(id: String): Flow<Movie?> = flowOf(seriesMovie)
        }

        val vm = MovieDetailViewModel("tvmaze_88", countingCatalog, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()

        val s1Data = (vm.uiState.value as UiState.Success).data
        assertEquals(1, s1Data.selectedSeasonNumber)
        assertEquals(8, s1Data.selectedSeason?.episodes?.size)
        assertTrue(s1Data.selectedSeason!!.episodes.all { it.seasonNumber == 1 })
        assertEquals(1, detailFetchCount)

        vm.selectSeason(2)
        testDispatcher.scheduler.advanceUntilIdle()

        val s2Data = (vm.uiState.value as UiState.Success).data
        assertEquals(2, s2Data.selectedSeasonNumber)
        assertEquals(listOf("Season 2 Premiere"), s2Data.selectedSeason?.episodes?.map { it.name })
        assertEquals("Switching seasons must not re-fetch repository details", 1, detailFetchCount)
    }

    @Test
    fun emptySeason_and_localTvSeriesWithoutEpisodes_doNotFabricateEpisodes() = runTest(testDispatcher) {
        // 1. Empty season from remote details
        val emptySeasonMovie = Movie(id = "tvmaze_empty", title = "Upcoming Show", mediaType = "tv")
        val emptySeasonDetails = MovieDetails(
            movie = emptySeasonMovie,
            seasons = listOf(
                com.openstream.app.domain.model.TvSeason(1, "Season 1", 0, episodes = emptyList())
            )
        )
        val emptySeasonCatalog = object : MovieCatalogRepository by catalogRepo {
            override fun getMovieDetails(movieId: String): Flow<MovieDetails?> = flowOf(emptySeasonDetails)
            override fun getMovieById(id: String): Flow<Movie?> = flowOf(emptySeasonMovie)
        }
        val emptySeasonVm = MovieDetailViewModel("tvmaze_empty", emptySeasonCatalog, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()
        val emptySeasonData = (emptySeasonVm.uiState.value as UiState.Success).data
        assertEquals(1, emptySeasonData.selectedSeasonNumber)
        assertTrue(emptySeasonData.selectedSeason!!.episodes.isEmpty())

        // 2. Curated local TV series without episode data (e.g. tv_shogun-2024)
        val localTvVm = MovieDetailViewModel("tv_shogun-2024", catalogRepo, libraryRepo)
        testDispatcher.scheduler.advanceUntilIdle()
        val localTvData = (localTvVm.uiState.value as UiState.Success).data
        assertEquals("tv", localTvData.movie.mediaType)
        assertTrue("Local TV series without schedule must not fabricate seasons", localTvData.seasons.isEmpty())
        assertNull(localTvData.selectedSeason)
        assertNull(localTvData.selectedSeasonNumber)
    }

    @Test
    fun buildDetailMetadataLine_omitsMissingDirectorAndBlankParts() {
        assertEquals(
            "Director: Fritz Lang • Sci-Fi • Germany",
            buildDetailMetadataLine("Director: Fritz Lang", "Sci-Fi", "Germany")
        )
        assertEquals(
            "Sci-Fi • Germany",
            buildDetailMetadataLine(null, "Sci-Fi", "Germany")
        )
        assertEquals(
            "Drama",
            buildDetailMetadataLine("   ", "Drama", "")
        )
        assertEquals(
            "",
            buildDetailMetadataLine(null, "", "  ")
        )
    }

    @Test
    fun shouldShowPlaybackProgress_onlyTrueForPlayableInProgress() {
        assertTrue(shouldShowPlaybackProgress(isPlayableDirectly = true, playbackProgress = 0.42f))
        assertFalse(shouldShowPlaybackProgress(isPlayableDirectly = true, playbackProgress = null))
        assertFalse(shouldShowPlaybackProgress(isPlayableDirectly = true, playbackProgress = 0f))
        assertFalse(shouldShowPlaybackProgress(isPlayableDirectly = true, playbackProgress = 1f))
        assertFalse(shouldShowPlaybackProgress(isPlayableDirectly = false, playbackProgress = 0.42f))
    }

    @Test
    fun detailStringResources_haveParityAcrossEnRuUz() {
        val projectDir = java.io.File(System.getProperty("user.dir") ?: ".")
        val resRoot = listOf(
            java.io.File(projectDir, "src/main/res"),
            java.io.File(projectDir, "app/src/main/res")
        ).first { it.exists() }

        fun parseDetailKeys(folder: String): Map<String, String> {
            val file = java.io.File(resRoot, "$folder/strings.xml")
            assertTrue("Expected ${file.path} to exist", file.exists())
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(file)
            val nodes = doc.getElementsByTagName("string")
            val result = mutableMapOf<String, String>()
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
                if (name.startsWith("detail_")) {
                    result[name] = node.textContent.orEmpty().trim()
                }
            }
            return result
        }

        val en = parseDetailKeys("values")
        val ru = parseDetailKeys("values-ru")
        val uz = parseDetailKeys("values-uz")

        assertTrue("Expected detail_* keys in EN", en.isNotEmpty())
        assertEquals("RU detail_* keys must match EN", en.keys, ru.keys)
        assertEquals("UZ detail_* keys must match EN", en.keys, uz.keys)
        assertTrue("All EN detail_* values must be non-blank", en.values.all { it.isNotBlank() })
        assertTrue("All RU detail_* values must be non-blank", ru.values.all { it.isNotBlank() })
        assertTrue("All UZ detail_* values must be non-blank", uz.values.all { it.isNotBlank() })
    }

    @Test
    fun mergeCastMembers_deduplicatesCaseInsensitivelyAndDropsBlanks() {
        val merged = mergeCastMembers(
            leadCast = listOf("Brigitte Helm", "  ", "Alfred Abel", "gustav fröhlich"),
            detailCast = listOf("Alfred Abel", "Gustav Fröhlich", "")
        )
        assertEquals(listOf("Alfred Abel", "Gustav Fröhlich", "Brigitte Helm"), merged)
        assertTrue(mergeCastMembers(emptyList(), listOf(" ", "")).isEmpty())
    }

    @Test
    fun resolveDirectorName_prefersDetailDirectorAndHandlesMissing() {
        assertEquals("Denis Villeneuve", resolveDirectorName("Fallback", "Denis Villeneuve"))
        assertEquals("Fritz Lang", resolveDirectorName("Fritz Lang", "  "))
        assertNull(resolveDirectorName("  ", null))
    }

    @Test
    fun buildMetadataEntries_omitsMissingFieldsAndNeverDuplicates() {
        val full = buildMetadataEntries(
            genresLabel = "Genres",
            genres = mergeGenres("Sci-Fi & Drama", listOf("Sci-Fi", "Thriller")),
            releaseLabel = "Release",
            releaseDate = "2024-03-01",
            year = 2024,
            runtimeLabel = "Runtime",
            formattedRuntime = "166 min",
            ratingLabel = "Rating",
            voteAverage = 8.4,
            contentRating = "PG-13",
            countryLabel = "Country",
            country = "United States",
            productionLabel = "Production",
            productionCompanies = listOf("Legendary Pictures", "Legendary Pictures"),
            sourceLabel = "Source",
            sourceName = "TMDB"
        )
        assertEquals(
            listOf("Genres", "Release", "Runtime", "Rating", "Country", "Production", "Source"),
            full.map { it.label }
        )
        assertEquals("Sci-Fi, Thriller, Drama", full.first { it.label == "Genres" }.value)
        assertEquals("8.4 / 10 • PG-13", full.first { it.label == "Rating" }.value)
        assertEquals("Legendary Pictures", full.first { it.label == "Production" }.value)

        // Missing fields are cleanly omitted
        val sparse = buildMetadataEntries(
            genresLabel = "Genres",
            genres = emptyList(),
            releaseLabel = "Release",
            releaseDate = null,
            year = 0,
            runtimeLabel = "Runtime",
            formattedRuntime = null,
            ratingLabel = "Rating",
            voteAverage = null,
            contentRating = "NR",
            countryLabel = "Country",
            country = "  ",
            productionLabel = "Production",
            productionCompanies = emptyList(),
            sourceLabel = "Source",
            sourceName = ""
        )
        assertTrue(sparse.isEmpty())
    }

    @Test
    fun filterRelatedMovies_excludesCurrentDeduplicatesAndEncodesNavRoutes() {
        val m1 = Movie(id = "current-1", title = "Current")
        val m2 = Movie(id = "archive/item?v=2#hd", title = "Special ID")
        val m3 = Movie(id = "metropolis-1927", title = "Metropolis")

        val filtered = filterRelatedMovies("current-1", listOf(m1, m2, m2, m3))
        assertEquals(listOf("archive/item?v=2#hd", "metropolis-1927"), filtered.map { it.id })
        assertTrue(filterRelatedMovies("current-1", emptyList()).isEmpty())

        // Encoded route round-trip for related movie navigation
        val route = com.openstream.app.core.navigation.OpenStreamDestinations.movieDetailRoute(m2.id)
        val segment = route.removePrefix("movie_detail/")
        assertEquals(m2.id, com.openstream.app.core.navigation.OpenStreamDestinations.decodeMovieId(segment))
    }
}
