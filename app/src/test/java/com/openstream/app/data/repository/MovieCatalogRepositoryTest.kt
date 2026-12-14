package com.openstream.app.data.repository

import com.openstream.app.data.remote.api.TvMazeApiService
import com.openstream.app.data.remote.dto.TvMazeCountryDto
import com.openstream.app.data.remote.dto.TvMazeEpisodeDto
import com.openstream.app.data.remote.dto.TvMazeImageDto
import com.openstream.app.data.remote.dto.TvMazeNetworkDto
import com.openstream.app.data.remote.dto.TvMazeRatingDto
import com.openstream.app.data.remote.dto.TvMazeSearchResultDto
import com.openstream.app.data.remote.dto.TvMazeShowDto
import com.openstream.app.domain.model.Genre
import com.openstream.app.fake.FakeArchiveApiService
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MovieCatalogRepositoryTest {

    private lateinit var repository: MovieCatalogRepositoryImpl

    private class FakeTvMazeApiService(
        private val searchResults: List<TvMazeSearchResultDto> = emptyList(),
        private val showDetailsById: Map<Long, TvMazeShowDto> = emptyMap(),
        private val episodesByShowId: Map<Long, List<TvMazeEpisodeDto>> = emptyMap(),
        private val throwOnDetails: Boolean = false,
        private val throwOnEpisodes: Boolean = false
    ) : TvMazeApiService {
        var detailsCalls = 0
        var episodesCalls = 0

        override suspend fun getShows(page: Int): List<TvMazeShowDto> = emptyList()
        override suspend fun searchShows(query: String): List<TvMazeSearchResultDto> = searchResults
        override suspend fun getShowDetails(showId: Long): TvMazeShowDto {
            detailsCalls++
            if (throwOnDetails) throw RuntimeException("TVmaze details error")
            return showDetailsById[showId] ?: throw NoSuchElementException("Show $showId not found")
        }
        override suspend fun getShowEpisodes(showId: Long): List<TvMazeEpisodeDto> {
            episodesCalls++
            if (throwOnEpisodes) throw RuntimeException("TVmaze episodes error")
            return episodesByShowId[showId] ?: emptyList()
        }
    }

    @Before
    fun setup() {
        repository = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = FakeTvMazeApiService()
        )
    }

    @Test
    fun getHeroMovie_returnsFeaturedHero() = runTest {
        val hero = repository.getHeroMovie().first()
        assertNotNull(hero)
        assertEquals("Dune: Part Two", hero?.title)
        assertEquals(2024, hero?.year)
        assertEquals("dune-part-two-2024", hero?.id)
    }

    @Test
    fun getFeaturedCollections_returnsNonEmptyList() = runTest {
        val collections = repository.getFeaturedCollections().first()
        assertTrue(collections.isNotEmpty())
        assertTrue(collections.any { it.title.contains("Silent") })
    }

    @Test
    fun getMoviesByGenre_filtersProperly() = runTest {
        val comedyMovies = repository.getMoviesByGenre(Genre.COMEDY).first()
        assertTrue(comedyMovies.isNotEmpty())
        assertTrue(comedyMovies.all { it.genre == "Comedy" })

        val allMovies = repository.getMoviesByGenre(Genre.ALL).first()
        assertTrue(allMovies.size >= comedyMovies.size)
    }

    @Test
    fun getMoviesByGenre_coversActionAnimationThrillerAndNoir() = runTest {
        assertTrue(repository.getMoviesByGenre(Genre.ACTION).first().isNotEmpty())
        assertTrue(repository.getMoviesByGenre(Genre.ANIMATION).first().isNotEmpty())
        assertTrue(repository.getMoviesByGenre(Genre.THRILLER).first().isNotEmpty())
        assertTrue(repository.getMoviesByGenre(Genre.NOIR).first().isNotEmpty())
    }

    @Test
    fun catalogMetadata_clearedDuplicatePostersUseEmptyPlaceholder() = runTest {
        val ids = listOf("mickey-17-2025", "superman-2025", "tv_severance-2022")
        for (id in ids) {
            val movie = repository.getMovieById(id).first()
            assertNotNull("Expected catalog item $id", movie)
            assertTrue("Expected blank posterUrl for $id", movie!!.posterUrl.isEmpty())
            assertTrue("Expected blank backdropUrl for $id", movie.backdropUrl.isEmpty())
        }
    }

    @Test
    fun searchMovies_findsByTitleAndDirector() = runTest {
        val titleResults = repository.searchMovies("Nosferatu").first()
        assertEquals(1, titleResults.size)
        assertEquals("Nosferatu", titleResults.first().title)

        val directorResults = repository.searchMovies("Keaton").first()
        assertTrue(directorResults.isNotEmpty())
        assertTrue(directorResults.any { it.title == "The General" })

        val emptyResults = repository.searchMovies("NonExistentMovie12345").first()
        assertTrue(emptyResults.isEmpty())
    }

    @Test
    fun searchWithFilters_mergesLocalTvMazeAndArchiveResultsWithoutDuplicates() = runTest {
        val tvShow = TvMazeShowDto(
            id = 9001L,
            name = "Chaplin Chronicles",
            language = "English",
            genres = listOf("Comedy"),
            premiered = "2024-01-15"
        )
        val mergedRepo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = FakeTvMazeApiService(
                searchResults = listOf(
                    TvMazeSearchResultDto(score = 1.0, show = tvShow),
                    TvMazeSearchResultDto(score = 0.9, show = tvShow)
                )
            )
        )

        val emissions = mergedRepo.searchWithFilters("Chaplin").toList()
        assertTrue("Expected at least 3 emissions (local, TVmaze, Archive)", emissions.size >= 3)

        val finalResults = emissions.last()
        val ids = finalResults.map { it.id }
        assertEquals("Merged results must be deduplicated by ID", ids.distinct().size, ids.size)
        assertTrue("Expected local Chaplin movie in merged results", ids.any { it.contains("kid") || it.contains("gold-rush") || it.contains("chaplin") })
        assertTrue("Expected TVmaze result to be preserved after Archive emission", ids.contains("tvmaze_9001"))
        assertTrue("Expected Archive result in merged results", ids.contains("charlie_chaplin_film_fest"))
    }

    @Test
    fun searchWithFilters_repeatedArchiveSearchDoesNotDisappearAfterCaching() = runTest {
        val firstRun = repository.searchWithFilters("Chaplin").toList().last()
        assertTrue(
            "Expected Archive film on first search",
            firstRun.any { it.id == "charlie_chaplin_film_fest" }
        )

        val secondRun = repository.searchWithFilters("Chaplin").toList().last()
        assertTrue(
            "Expected Archive film to still appear on second search after caching",
            secondRun.any { it.id == "charlie_chaplin_film_fest" }
        )
    }

    @Test
    fun searchWithFilters_appliesLanguageFilterAcrossLocalAndRemote() = runTest {
        val englishShow = TvMazeShowDto(
            id = 501L,
            name = "Chaplin Documentary",
            language = "English",
            genres = listOf("Drama")
        )
        val japaneseShow = TvMazeShowDto(
            id = 502L,
            name = "Chaplin in Tokyo",
            language = "Japanese",
            genres = listOf("Drama")
        )
        val langRepo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = FakeTvMazeApiService(
                searchResults = listOf(
                    TvMazeSearchResultDto(score = 1.0, show = englishShow),
                    TvMazeSearchResultDto(score = 0.9, show = japaneseShow)
                )
            )
        )

        val japaneseResults = langRepo.searchWithFilters("Chaplin", language = "ja").toList().last()
        assertEquals(listOf("tvmaze_502"), japaneseResults.map { it.id })

        val englishResults = langRepo.searchWithFilters("Chaplin", language = "en").toList().last()
        assertTrue(englishResults.any { it.id == "tvmaze_501" })
        assertTrue(englishResults.any { it.id == "charlie_chaplin_film_fest" })
        assertTrue(englishResults.none { it.id == "tvmaze_502" })
    }

    @Test
    fun recentSearches_addAndClear() = runTest {
        repository.addRecentSearch("Chaplin")
        val recentAfterAdd = repository.getRecentSearches().first()
        assertEquals("Chaplin", recentAfterAdd.first())

        repository.clearRecentSearches()
        val recentAfterClear = repository.getRecentSearches().first()
        assertTrue(recentAfterClear.isEmpty())
    }

    @Test
    fun getMovieById_returnsExpectedMovie() = runTest {
        val movie = repository.getMovieById("metropolis-1927").first()
        assertNotNull(movie)
        assertEquals("Metropolis", movie?.title)
        assertEquals("Fritz Lang", movie?.director)
    }

    @Test
    fun getMovieById_withInvalidId_returnsNull() = runTest {
        val movie = repository.getMovieById("non-existent-id").first()
        org.junit.Assert.assertNull(movie)
    }

    @Test
    fun getRelatedMovies_returnsMoviesExcludingSelf() = runTest {
        val related = repository.getRelatedMovies("metropolis-1927").first()
        assertTrue(related.isNotEmpty())
        assertTrue(related.none { it.id == "metropolis-1927" })
    }

    @Test
    fun getMovieDetails_returnsDetailedDataWithStreams() = runTest {
        val details = repository.getMovieDetails("metropolis-1927").first()
        assertNotNull(details)
        assertEquals("Metropolis", details?.movie?.title)
        assertTrue(details?.availableStreams?.isNotEmpty() == true)
        assertTrue(details?.availableStreams?.first()?.url?.endsWith(".mp4") == true)
        assertTrue(details?.isVerifiedPublicDomain == true)
    }

    @Test
    fun resolveStreamUrl_returnsPlayableMp4() = runTest {
        val movie = repository.getMovieById("his-girl-friday-1940").first()
        assertNotNull(movie)
        val streamUrl = repository.resolveStreamUrl(movie!!)
        assertTrue(streamUrl.isNotBlank())
        assertTrue(streamUrl.endsWith(".mp4"))
    }

    @Test
    fun getMovieById_carnivalOfSouls_verifiedPublicDomain() = runTest {
        val movie = repository.getMovieById("carnival-of-souls-1962").first()
        assertNotNull(movie)
        assertEquals("Carnival of Souls", movie?.title)
        assertEquals("Herk Harvey", movie?.director)
        assertTrue(movie?.isPublicDomain == true)
        assertTrue(movie?.metadata?.isRightsVerified == true)
    }

    @Test
    fun getMovieById_houseOnHauntedHill_verifiedPublicDomain() = runTest {
        val movie = repository.getMovieById("house-on-haunted-hill-1959").first()
        assertNotNull(movie)
        assertEquals("House on Haunted Hill", movie?.title)
        assertEquals("William Castle", movie?.director)
        assertTrue(movie?.leadCast?.contains("Vincent Price") == true)
        assertTrue(movie?.isPublicDomain == true)
    }

    @Test
    fun getMovieById_phantomOfTheOpera_verifiedPublicDomain() = runTest {
        val movie = repository.getMovieById("phantom-opera-1925").first()
        assertNotNull(movie)
        assertEquals("The Phantom of the Opera", movie?.title)
        assertEquals(1925, movie?.year)
        assertTrue(movie?.isPublicDomain == true)
    }

    @Test
    fun getTrendingMovies_returnsModernCinema() = runTest {
        val trending = repository.getTrendingMovies().first()
        assertTrue(trending.isNotEmpty())
        assertTrue(trending.any { it.year in 2023..2026 })
        assertTrue(trending.any { it.title.contains("Dune") || it.title.contains("Oppenheimer") })
    }

    @Test
    fun getNowPlaying_and_Upcoming_returnExpectedLists() = runTest {
        val nowPlaying = repository.getNowPlayingMovies().first()
        assertTrue(nowPlaying.isNotEmpty())

        val upcoming = repository.getUpcomingMovies().first()
        assertTrue(upcoming.isNotEmpty())
        assertTrue(upcoming.any { it.year in 2025..2026 })
    }

    @Test
    fun getPopularTvSeries_returnsTvShows() = runTest {
        val tvSeries = repository.getPopularTvSeries().first()
        assertTrue(tvSeries.isNotEmpty())
        assertTrue(tvSeries.all { it.mediaType == "tv" })
        assertTrue(tvSeries.any { it.title == "Shōgun" || it.title == "Severance" })
    }

    @Test
    fun getMovieById_modernMovie_hasTrailersAndWatchProviders() = runTest {
        val dune = repository.getMovieById("dune-part-two-2024").first()
        assertNotNull(dune)
        assertEquals("Dune: Part Two", dune?.title)
        assertEquals("Denis Villeneuve", dune?.director)
        assertEquals(2024, dune?.year)
        assertNotNull(dune?.trailerYoutubeKey)
        assertTrue(dune?.watchProviders?.isNotEmpty() == true)
    }

    @Test
    fun searchWithFilters_filtersByMediaTypeAndYear() = runTest {
        val tvOnly = repository.searchWithFilters("Shōgun", mediaType = "tv").first()
        assertTrue(tvOnly.isNotEmpty())
        assertEquals("Shōgun", tvOnly.first().title)
        assertEquals("tv", tvOnly.first().mediaType)

        val year2024 = repository.searchWithFilters("Dune", year = 2024).first()
        assertTrue(year2024.isNotEmpty())
        assertEquals(2024, year2024.first().year)
    }

    @Test
    fun getMovieDetails_uncachedTvMazeShow_fetchesShowMapsEpisodesAndPreservesMetadata() = runTest {
        val showDto = TvMazeShowDto(
            id = 4040L,
            name = "Dark Horizon",
            genres = listOf("Sci-Fi", "Drama"),
            premiered = "2024-05-10",
            runtime = 55,
            rating = TvMazeRatingDto(average = 8.6),
            network = TvMazeNetworkDto(
                id = 10L,
                name = "HBO",
                country = TvMazeCountryDto(name = "United States", code = "US")
            ),
            image = TvMazeImageDto(
                medium = "https://example.com/medium.jpg",
                original = "https://example.com/original.jpg"
            ),
            summary = "<p>A gripping mystery across dimensions.</p>"
        )
        val episodes = listOf(
            TvMazeEpisodeDto(id = 1L, name = "Arrival", season = 1, number = 1, runtime = 54, airdate = "2024-05-10"),
            TvMazeEpisodeDto(id = 2L, name = "Signal", season = 1, number = 2, runtime = 56, airdate = "2024-05-17"),
            TvMazeEpisodeDto(id = 3L, name = "Threshold", season = 2, number = 1, runtime = 60, airdate = "2025-05-01")
        )
        val fakeTvMaze = FakeTvMazeApiService(
            showDetailsById = mapOf(4040L to showDto),
            episodesByShowId = mapOf(4040L to episodes)
        )
        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = fakeTvMaze
        )

        val details = repo.getMovieDetails("tvmaze_4040").first()
        assertNotNull(details)
        assertEquals("Dark Horizon", details!!.movie.title)
        assertEquals("HBO", details.director)
        assertEquals(listOf("Sci-Fi", "Drama"), details.genres)
        assertEquals("https://example.com/original.jpg", details.movie.posterUrl)
        assertNotNull(details.metadata)
        assertEquals(2, details.seasons.size)
        assertEquals(2, details.seasons[0].episodes.size)
        assertEquals("Arrival", details.seasons[0].episodes[0].name)
        assertEquals(1, details.seasons[1].episodes.size)
        assertEquals(1, fakeTvMaze.detailsCalls)
        assertEquals(1, fakeTvMaze.episodesCalls)

        // Second call uses cache without duplicate network requests
        val cachedDetails = repo.getMovieDetails("tvmaze_4040").first()
        assertEquals(details, cachedDetails)
        assertEquals(1, fakeTvMaze.detailsCalls)
        assertEquals(1, fakeTvMaze.episodesCalls)
    }

    @Test
    fun getMovieDetails_tvMazeEpisodesFailure_returnsShowWithoutFabricatingEpisodes() = runTest {
        val showDto = TvMazeShowDto(
            id = 5050L,
            name = "Silent Signal",
            genres = listOf("Thriller"),
            network = TvMazeNetworkDto(id = 2L, name = "BBC")
        )
        val fakeTvMaze = FakeTvMazeApiService(
            showDetailsById = mapOf(5050L to showDto),
            throwOnEpisodes = true
        )
        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = fakeTvMaze
        )

        val details = repo.getMovieDetails("tvmaze_5050").first()
        assertNotNull(details)
        assertEquals("Silent Signal", details!!.movie.title)
        assertEquals("BBC", details.director)
        assertTrue("Must not fabricate episodes on API failure", details.seasons.isEmpty())
    }

    @Test
    fun getMovieDetails_tvMazeMissingShowOrInvalidId_returnsNullWithoutArchiveFallback() = runTest {
        val fakeTvMaze = FakeTvMazeApiService(throwOnDetails = true)
        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = fakeTvMaze
        )

        assertNull(repo.getMovieDetails("tvmaze_99999").first())
        assertNull(repo.getMovieDetails("tvmaze_not_a_number").first())
    }

    @Test
    fun resolveStreamUrl_onMissingStreamOrApiFailure_returnsEmptyWithoutWrongMovieFallback() = runTest {
        val failingArchive = FakeArchiveApiService().apply { shouldThrowError = true }
        val repo = MovieCatalogRepositoryImpl(
            apiService = failingArchive,
            tvMazeApiService = FakeTvMazeApiService()
        )
        val movieWithoutDirectStream = com.openstream.app.domain.model.Movie(
            id = "missing-stream-movie",
            title = "Missing Stream Film",
            streamUrl = ""
        )

        val resolvedOnFailure = repo.resolveStreamUrl(movieWithoutDirectStream)
        assertEquals("", resolvedOnFailure)
        assertTrue("Must never fall back to another movie", !resolvedOnFailure.contains("his_girl_friday"))

        // Non-existent Archive ID also returns empty string
        val normalRepo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = FakeTvMazeApiService()
        )
        val resolvedMissing = normalRepo.resolveStreamUrl(
            movieWithoutDirectStream.copy(id = "non-existent-id")
        )
        assertEquals("", resolvedMissing)
    }

    @Test
    fun boundedLruCache_evictsLeastRecentlyUsedEntriesWhenCapacityExceeded() {
        val cache = com.openstream.app.data.local.BoundedLruCache<String, Int>(maxEntries = 3)
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3
        // Touch "a" so "b" becomes least recently used
        assertEquals(1, cache["a"])
        cache["d"] = 4

        assertEquals(3, cache.size())
        assertTrue(cache.containsKey("a"))
        org.junit.Assert.assertFalse(cache.containsKey("b"))
        assertTrue(cache.containsKey("c"))
        assertTrue(cache.containsKey("d"))
    }

    @Test
    fun feedCache_returnsCachedResultsWithinTtlAndRefreshesAfterTtlExpiry() = runTest {
        var nowMs = 1_000L
        var networkCalls = 0
        val countingTvMaze = object : com.openstream.app.data.remote.api.TvMazeApiService {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                networkCalls++
                return listOf(
                    TvMazeShowDto(id = 700L + networkCalls, name = "Show $networkCalls")
                )
            }
            override suspend fun searchShows(query: String) = emptyList<com.openstream.app.data.remote.dto.TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }

        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = countingTvMaze,
            feedCacheTtlMs = 5 * 60 * 1000L,
            clockMs = { nowMs }
        )

        // First call hits network
        val first = repo.getPopularTvSeries().toList().last()
        assertEquals(1, networkCalls)
        assertEquals("Show 1", first.first().title)

        // Within TTL (2 minutes later): served from cache without network hit
        nowMs += 2 * 60 * 1000L
        val second = repo.getPopularTvSeries().toList().last()
        assertEquals(1, networkCalls)
        assertEquals("Show 1", second.first().title)

        // After TTL expiry (6 minutes later): refreshes from network
        nowMs += 6 * 60 * 1000L
        val third = repo.getPopularTvSeries().toList().last()
        assertEquals(2, networkCalls)
        assertEquals("Show 2", third.first().title)
    }

    @Test
    fun feedCache_concurrentRequestsDeduplicateSingleNetworkCall() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var networkCalls = 0
        val delayedTvMaze = object : com.openstream.app.data.remote.api.TvMazeApiService {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                networkCalls++
                gate.await()
                return listOf(TvMazeShowDto(id = 801L, name = "Concurrent Show"))
            }
            override suspend fun searchShows(query: String) = emptyList<com.openstream.app.data.remote.dto.TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }

        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = delayedTvMaze,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        val (r1, r2) = kotlinx.coroutines.coroutineScope {
            val d1 = async(kotlinx.coroutines.Dispatchers.Unconfined) {
                repo.getPopularTvSeries().toList().last()
            }
            val d2 = async(kotlinx.coroutines.Dispatchers.Unconfined) {
                repo.getPopularTvSeries().toList().last()
            }
            gate.complete(Unit)
            d1.await() to d2.await()
        }
        assertEquals(1, networkCalls)
        assertEquals("Concurrent Show", r1.first().title)
        assertEquals("Concurrent Show", r2.first().title)
    }

    @Test
    fun feedCache_isolatesCacheKeysBySourceAndMediaType() = runTest {
        val prevKey = com.openstream.app.data.remote.api.NetworkClient.customTmdbApiKey
        com.openstream.app.data.remote.api.NetworkClient.customTmdbApiKey = "test-key"
        try {
            val emptyPage = com.openstream.app.data.remote.dto.TmdbPagedResponse<com.openstream.app.data.remote.dto.TmdbMovieDto>(
                page = 1,
                results = emptyList()
            )
            val fakeTmdb = object : com.openstream.app.data.remote.api.TmdbApiService {
                override suspend fun getTrendingMovies(apiKey: String, page: Int) =
                    com.openstream.app.data.remote.dto.TmdbPagedResponse(
                        page = 1,
                        results = listOf(com.openstream.app.data.remote.dto.TmdbMovieDto(id = 101, title = "TMDB Trending"))
                    )
                override suspend fun getTrendingAll(apiKey: String, page: Int) = emptyPage
                override suspend fun getPopularMovies(apiKey: String, page: Int) =
                    com.openstream.app.data.remote.dto.TmdbPagedResponse(
                        page = 1,
                        results = listOf(com.openstream.app.data.remote.dto.TmdbMovieDto(id = 102, title = "TMDB Popular"))
                    )
                override suspend fun getNowPlayingMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getUpcomingMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getTopRatedMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getPopularTvSeries(apiKey: String, page: Int) = emptyPage
                override suspend fun discoverMovies(
                    apiKey: String,
                    primaryReleaseYear: Int?,
                    withGenres: String?,
                    originalLanguage: String?,
                    sortBy: String,
                    minVoteAverage: Double?,
                    page: Int
                ) = emptyPage
                override suspend fun searchMovies(apiKey: String, query: String, primaryReleaseYear: Int?, page: Int) = emptyPage
                override suspend fun searchMulti(apiKey: String, query: String, page: Int) = emptyPage
                override suspend fun getMovieDetails(movieId: Long, apiKey: String, appendToResponse: String) =
                    com.openstream.app.data.remote.dto.TmdbMovieDto(id = movieId, title = "Detail")
                override suspend fun getMovieVideos(movieId: Long, apiKey: String) =
                    com.openstream.app.data.remote.dto.TmdbVideosResponse(id = movieId, results = emptyList())
                override suspend fun getMovieWatchProviders(movieId: Long, apiKey: String) =
                    com.openstream.app.data.remote.dto.TmdbWatchProvidersResponse(id = movieId, results = emptyMap())
            }
            val fakeTvMaze = object : com.openstream.app.data.remote.api.TvMazeApiService {
                override suspend fun getShows(page: Int) = listOf(TvMazeShowDto(id = 201L, name = "TVmaze Show"))
                override suspend fun searchShows(query: String) = emptyList<com.openstream.app.data.remote.dto.TvMazeSearchResultDto>()
                override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
                override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
            }
            val repo = MovieCatalogRepositoryImpl(
                apiService = FakeArchiveApiService(),
                tmdbApiService = fakeTmdb,
                tvMazeApiService = fakeTvMaze
            )

            val trending = repo.getTrendingMovies().toList().last()
            val popular = repo.getPopularMovies().toList().last()
            val tv = repo.getPopularTvSeries().toList().last()

            assertEquals("TMDB Trending", trending.first().title)
            assertEquals("TMDB Popular", popular.first().title)
            assertEquals("TVmaze Show", tv.first().title)
            assertTrue(repo.isMovieCached("tmdb_movie_101"))
            assertTrue(repo.isMovieCached("tmdb_movie_102"))
            assertTrue(repo.isMovieCached("tvmaze_201"))
            assertEquals(0, repo.activeFeedMutexCount())
        } finally {
            com.openstream.app.data.remote.api.NetworkClient.customTmdbApiKey = prevKey
        }
    }

    @Test
    fun feedCache_whenFirstCallerCancels_secondCallerSucceedsAndCleansUpMutex() = runTest {
        val firstStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
        val firstGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var attempts = 0
        val service = object : TvMazeApiService {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                val attempt = ++attempts
                if (attempt == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                }
                return listOf(TvMazeShowDto(id = 910L, name = "Recovered Show $attempt"))
            }
            override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }

        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = service,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        val caller1 = async(kotlinx.coroutines.Dispatchers.Unconfined) {
            repo.getPopularTvSeries().toList().last()
        }
        firstStarted.await()

        val caller2 = async(kotlinx.coroutines.Dispatchers.Unconfined) {
            repo.getPopularTvSeries().toList().last()
        }

        // Cancel caller 1 while caller 2 is waiting on the per-key Mutex
        caller1.cancel()
        val result2 = caller2.await()

        assertEquals(2, attempts)
        assertEquals("Recovered Show 2", result2.first().title)
        assertEquals(0, repo.activeFeedMutexCount())
    }

    @Test
    fun feedCache_afterFirstCallerCancels_subsequentCallerRetriesCacheMiss() = runTest {
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val neverComplete = kotlinx.coroutines.CompletableDeferred<Unit>()
        var attempts = 0
        val service = object : TvMazeApiService {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                val attempt = ++attempts
                if (attempt == 1) {
                    started.complete(Unit)
                    neverComplete.await()
                }
                return listOf(TvMazeShowDto(id = 920L, name = "Fresh After Cancel"))
            }
            override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }

        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = service,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        val cancelledJob = async(kotlinx.coroutines.Dispatchers.Unconfined) {
            repo.getPopularTvSeries().toList()
        }
        started.await()
        cancelledJob.cancel()
        runCatching { cancelledJob.await() }
        assertEquals(0, repo.activeFeedMutexCount())

        // Subsequent caller must see cache miss and fetch fresh data
        val fresh = repo.getPopularTvSeries().toList().last()
        assertEquals(2, attempts)
        assertEquals("Fresh After Cancel", fresh.first().title)
        assertEquals(0, repo.activeFeedMutexCount())
    }

    @Test
    fun getPopularTvSeries_rethrowsCancellationExceptionInsteadOfSwallowing() = runTest {
        val service = object : TvMazeApiService {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                throw kotlinx.coroutines.CancellationException("Simulated cancellation")
            }
            override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }

        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = service,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        var caughtCancellation = false
        try {
            repo.getPopularTvSeries().toList()
        } catch (_: kotlinx.coroutines.CancellationException) {
            caughtCancellation = true
        }
        assertTrue("CancellationException must propagate rather than be swallowed", caughtCancellation)
        assertEquals(0, repo.activeFeedMutexCount())
    }

    @Test
    fun getPopularTvSeries_onNetworkException_keepsCuratedFallbackAndCleansUpMutex() = runTest {
        val failingService = object : TvMazeApiService {
            override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                throw java.io.IOException("Network unreachable")
            }
            override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }

        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = failingService,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        val emissions = repo.getPopularTvSeries().toList()
        assertEquals(1, emissions.size)
        assertTrue(emissions.first().isNotEmpty())
        assertEquals(0, repo.activeFeedMutexCount())
    }

    @Test
    fun feedCache_differentCacheKeysDoNotBlockEachOther() = runTest {
        val prevKey = com.openstream.app.data.remote.api.NetworkClient.customTmdbApiKey
        com.openstream.app.data.remote.api.NetworkClient.customTmdbApiKey = "test-key"
        try {
            val tvMazeStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
            val tvMazeGate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val blockingTvMaze = object : TvMazeApiService {
                override suspend fun getShows(page: Int): List<TvMazeShowDto> {
                    tvMazeStarted.complete(Unit)
                    tvMazeGate.await()
                    return listOf(TvMazeShowDto(id = 950L, name = "Slow TVmaze"))
                }
                override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
                override suspend fun getShowDetails(showId: Long) = TvMazeShowDto(id = showId, name = "Detail")
                override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
            }
            val emptyPage = com.openstream.app.data.remote.dto.TmdbPagedResponse<com.openstream.app.data.remote.dto.TmdbMovieDto>(
                page = 1,
                results = emptyList()
            )
            val fastTmdb = object : com.openstream.app.data.remote.api.TmdbApiService {
                override suspend fun getTrendingMovies(apiKey: String, page: Int) =
                    com.openstream.app.data.remote.dto.TmdbPagedResponse(
                        page = 1,
                        results = listOf(com.openstream.app.data.remote.dto.TmdbMovieDto(id = 951, title = "Fast TMDB"))
                    )
                override suspend fun getTrendingAll(apiKey: String, page: Int) = emptyPage
                override suspend fun getPopularMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getNowPlayingMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getUpcomingMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getTopRatedMovies(apiKey: String, page: Int) = emptyPage
                override suspend fun getPopularTvSeries(apiKey: String, page: Int) = emptyPage
                override suspend fun discoverMovies(
                    apiKey: String,
                    primaryReleaseYear: Int?,
                    withGenres: String?,
                    originalLanguage: String?,
                    sortBy: String,
                    minVoteAverage: Double?,
                    page: Int
                ) = emptyPage
                override suspend fun searchMovies(apiKey: String, query: String, primaryReleaseYear: Int?, page: Int) = emptyPage
                override suspend fun searchMulti(apiKey: String, query: String, page: Int) = emptyPage
                override suspend fun getMovieDetails(movieId: Long, apiKey: String, appendToResponse: String) =
                    com.openstream.app.data.remote.dto.TmdbMovieDto(id = movieId, title = "Detail")
                override suspend fun getMovieVideos(movieId: Long, apiKey: String) =
                    com.openstream.app.data.remote.dto.TmdbVideosResponse(id = movieId, results = emptyList())
                override suspend fun getMovieWatchProviders(movieId: Long, apiKey: String) =
                    com.openstream.app.data.remote.dto.TmdbWatchProvidersResponse(id = movieId, results = emptyMap())
            }

            val repo = MovieCatalogRepositoryImpl(
                apiService = FakeArchiveApiService(),
                tmdbApiService = fastTmdb,
                tvMazeApiService = blockingTvMaze,
                ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
            )

            val slowTvJob = async(kotlinx.coroutines.Dispatchers.Unconfined) {
                repo.getPopularTvSeries().toList().last()
            }
            tvMazeStarted.await()

            // Must complete immediately even while tvmaze:popular:tv holds its Mutex
            val fastTrending = repo.getTrendingMovies().toList().last()
            assertEquals("Fast TMDB", fastTrending.first().title)

            tvMazeGate.complete(Unit)
            val slowTv = slowTvJob.await()
            assertEquals("Slow TVmaze", slowTv.first().title)
            assertEquals(0, repo.activeFeedMutexCount())
        } finally {
            com.openstream.app.data.remote.api.NetworkClient.customTmdbApiKey = prevKey
        }
    }

    @Test
    fun persistentDiskCache_hydratesRemoteMovieAfterRestartWithoutOverwritingBundledCatalog() = runTest {
        val tempDir = java.nio.file.Files.createTempDirectory("openstream_cache_test").toFile()
        try {
            var nowMs = 50_000L
            val diskCache = com.openstream.app.data.local.CatalogCacheManager(
                cacheDir = tempDir,
                defaultTtlMs = 60 * 60 * 1000L,
                clockMs = { nowMs }
            )

            // Seed disk cache with a stale copy of a bundled movie ("metropolis-1927")
            diskCache.saveCatalog(
                listOf(
                    com.openstream.app.domain.model.Movie(
                        id = "metropolis-1927",
                        title = "STALE CORRUPTED TITLE",
                        year = 1900
                    )
                )
            )

            // Fetch remote TVmaze show in Repo 1 -> persisted into disk cache
            val tvMaze = object : TvMazeApiService {
                override suspend fun getShows(page: Int) =
                    listOf(TvMazeShowDto(id = 7777L, name = "Persisted Remote Series"))
                override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
                override suspend fun getShowDetails(showId: Long): TvMazeShowDto {
                    throw java.io.IOException("Offline after restart")
                }
                override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
            }
            val repo1 = MovieCatalogRepositoryImpl(
                apiService = FakeArchiveApiService(),
                tvMazeApiService = tvMaze,
                cacheManager = diskCache,
                ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
            )
            repo1.getPopularTvSeries().toList()

            // Simulate app restart with offline remote service -> Repo 2 hydrates remote movie from disk
            val repo2 = MovieCatalogRepositoryImpl(
                apiService = FakeArchiveApiService().apply { shouldThrowError = true },
                tvMazeApiService = tvMaze,
                cacheManager = diskCache,
                ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
            )
            val restoredRemote = repo2.getMovieById("tvmaze_7777").first()
            assertNotNull(restoredRemote)
            assertEquals("Persisted Remote Series", restoredRemote!!.title)

            // Bundled curated catalog item must NOT be overwritten by stale disk entry
            val bundled = repo2.getMovieById("metropolis-1927").first()
            assertNotNull(bundled)
            assertEquals("Metropolis", bundled!!.title)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun getMovieDetails_rethrowsCancellationExceptionInsteadOfEmittingNull() = runTest {
        val cancellingTvMaze = object : TvMazeApiService {
            override suspend fun getShows(page: Int) = emptyList<TvMazeShowDto>()
            override suspend fun searchShows(query: String) = emptyList<TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long): TvMazeShowDto {
                throw kotlinx.coroutines.CancellationException("Cancelled detail request")
            }
            override suspend fun getShowEpisodes(showId: Long) = emptyList<TvMazeEpisodeDto>()
        }
        val repo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            tvMazeApiService = cancellingTvMaze,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        var caughtCancellation = false
        try {
            repo.getMovieDetails("tvmaze_4444").first()
        } catch (_: kotlinx.coroutines.CancellationException) {
            caughtCancellation = true
        }
        assertTrue("getMovieDetails must propagate CancellationException", caughtCancellation)
    }
}
