package com.openstream.app.data.repository

import com.openstream.app.domain.model.Movie
import com.openstream.app.fake.FakeArchiveApiService
import com.openstream.app.fake.TestUserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LibraryRepositoryTest {

    private lateinit var fallbackRepository: LibraryRepositoryImpl
    private lateinit var persistentRepository: LibraryRepositoryImpl
    private lateinit var testUserPrefs: TestUserPreferencesRepository
    private lateinit var catalogRepository: MovieCatalogRepositoryImpl

    private val sampleMovie = Movie(
        id = "metropolis-1927",
        title = "Metropolis",
        director = "Fritz Lang",
        year = 1927,
        durationMinutes = 153,
        genre = "Sci-Fi",
        synopsis = "In a futuristic city sharply divided between the working class and the city planners, the son of the city's mastermind falls in love with a working-class prophet."
    )

    @Before
    fun setup() {
        fallbackRepository = LibraryRepositoryImpl()
        testUserPrefs = TestUserPreferencesRepository()
        catalogRepository = MovieCatalogRepositoryImpl(testUserPrefs, FakeArchiveApiService())
        persistentRepository = LibraryRepositoryImpl(testUserPrefs, catalogRepository)
    }

    @Test
    fun toggleWatchlist_addsAndRemovesCorrectly_fallback() = runTest {
        val initialWatchlist = fallbackRepository.getWatchlist().first()
        assertTrue(initialWatchlist.isEmpty())

        // Add
        fallbackRepository.toggleWatchlist(sampleMovie)
        val addedWatchlist = fallbackRepository.getWatchlist().first()
        assertEquals(1, addedWatchlist.size)
        assertEquals("metropolis-1927", addedWatchlist.first().id)
        assertTrue(fallbackRepository.isInWatchlist("metropolis-1927").first())

        // Remove
        fallbackRepository.toggleWatchlist(sampleMovie)
        val removedWatchlist = fallbackRepository.getWatchlist().first()
        assertTrue(removedWatchlist.isEmpty())
        assertFalse(fallbackRepository.isInWatchlist("metropolis-1927").first())
    }

    @Test
    fun toggleFavorite_addsAndRemovesCorrectly_fallback() = runTest {
        val initialFavorites = fallbackRepository.getFavorites().first()
        assertTrue(initialFavorites.isEmpty())

        // Add
        fallbackRepository.toggleFavorite(sampleMovie)
        val addedFavorites = fallbackRepository.getFavorites().first()
        assertEquals(1, addedFavorites.size)
        assertEquals("metropolis-1927", addedFavorites.first().id)
        assertTrue(fallbackRepository.isFavorite("metropolis-1927").first())

        // Remove
        fallbackRepository.toggleFavorite(sampleMovie)
        val removedFavorites = fallbackRepository.getFavorites().first()
        assertTrue(removedFavorites.isEmpty())
        assertFalse(fallbackRepository.isFavorite("metropolis-1927").first())
    }

    @Test
    fun toggleWatchlist_persistsToUserPreferences() = runTest {
        val initialWatchlist = persistentRepository.getWatchlist().first()
        assertTrue(initialWatchlist.isEmpty())

        // Toggle on
        persistentRepository.toggleWatchlist(sampleMovie)
        val addedWatchlist = persistentRepository.getWatchlist().first()
        assertEquals(1, addedWatchlist.size)
        assertEquals("metropolis-1927", addedWatchlist.first().id)
        assertTrue(persistentRepository.isInWatchlist("metropolis-1927").first())
        assertTrue(testUserPrefs.watchlistMovieIds.first().contains("metropolis-1927"))

        // Toggle off
        persistentRepository.toggleWatchlist(sampleMovie)
        val emptyWatchlist = persistentRepository.getWatchlist().first()
        assertTrue(emptyWatchlist.isEmpty())
        assertFalse(persistentRepository.isInWatchlist("metropolis-1927").first())
    }

    @Test
    fun toggleFavorite_persistsToUserPreferences() = runTest {
        val initialFavorites = persistentRepository.getFavorites().first()
        assertTrue(initialFavorites.isEmpty())

        // Toggle on
        persistentRepository.toggleFavorite(sampleMovie)
        val addedFavorites = persistentRepository.getFavorites().first()
        assertEquals(1, addedFavorites.size)
        assertEquals("metropolis-1927", addedFavorites.first().id)
        assertTrue(persistentRepository.isFavorite("metropolis-1927").first())
        assertTrue(testUserPrefs.favoriteMovieIds.first().contains("metropolis-1927"))

        // Toggle off
        persistentRepository.toggleFavorite(sampleMovie)
        val emptyFavorites = persistentRepository.getFavorites().first()
        assertTrue(emptyFavorites.isEmpty())
        assertFalse(persistentRepository.isFavorite("metropolis-1927").first())
    }

    @Test
    fun remoteItems_tvMazeTmdbAndArchive_persistAcrossSimulatedRestart() = runTest {
        val tvMazeShow = Movie(
            id = "tvmaze_4242",
            title = "Archival Signal",
            director = "BBC",
            year = 2023,
            durationMinutes = 52,
            genre = "Sci-Fi & Thriller",
            posterUrl = "https://static.tvmaze.com/uploads/images/medium_portrait/4242.jpg",
            movieSource = com.openstream.app.domain.model.MovieSource.TVMAZE,
            mediaType = "tv",
            isPlayableDirectly = false
        )
        val tmdbMovie = Movie(
            id = "tmdb_movie_99901",
            title = "Orbital Horizon",
            director = "Denis Villeneuve",
            year = 2025,
            durationMinutes = 138,
            genre = "Sci-Fi",
            posterUrl = "https://image.tmdb.org/t/p/w500/orbital.jpg",
            movieSource = com.openstream.app.domain.model.MovieSource.TMDB,
            mediaType = "movie",
            isPlayableDirectly = false
        )
        val archiveItem = Movie(
            id = "archive_rare_film_1934",
            title = "Rare Archive Feature",
            director = "Unknown Director",
            year = 1934,
            durationMinutes = 78,
            genre = "Drama",
            streamUrl = "https://archive.org/download/rare/film.mp4",
            movieSource = com.openstream.app.domain.model.MovieSource.INTERNET_ARCHIVE,
            mediaType = "movie",
            isPlayableDirectly = true
        )

        persistentRepository.toggleWatchlist(sampleMovie) // local
        persistentRepository.toggleWatchlist(tvMazeShow)
        persistentRepository.toggleWatchlist(tmdbMovie)
        persistentRepository.toggleFavorite(archiveItem)

        // Simulate app restart: fresh catalog (empty in-memory cache) + fresh library repository over same persisted prefs
        val restartedCatalog = MovieCatalogRepositoryImpl(testUserPrefs, FakeArchiveApiService())
        val restartedLibrary = LibraryRepositoryImpl(testUserPrefs, restartedCatalog)

        val watchlist = restartedLibrary.getWatchlist().first()
        assertEquals(3, watchlist.size)
        assertEquals(listOf("metropolis-1927", "tvmaze_4242", "tmdb_movie_99901"), watchlist.map { it.id })
        assertTrue(watchlist.all { it.isInWatchlist })
        val restoredTv = watchlist.first { it.id == "tvmaze_4242" }
        assertEquals("Archival Signal", restoredTv.title)
        assertEquals("tv", restoredTv.mediaType)
        assertEquals(com.openstream.app.domain.model.MovieSource.TVMAZE, restoredTv.movieSource)

        val favorites = restartedLibrary.getFavorites().first()
        assertEquals(1, favorites.size)
        assertEquals("archive_rare_film_1934", favorites.first().id)
        assertEquals("Rare Archive Feature", favorites.first().title)
        assertTrue(favorites.first().isFavorite)
    }

    @Test
    fun watchlist_doesNotDuplicateItemsAndPrunesMetadataWhenRemovedEverywhere() = runTest {
        val remoteMovie = Movie(
            id = "tvmaze_888",
            title = "Midnight Station",
            year = 2024,
            genre = "Drama",
            movieSource = com.openstream.app.domain.model.MovieSource.TVMAZE,
            mediaType = "tv"
        )

        persistentRepository.toggleWatchlist(remoteMovie)
        persistentRepository.toggleFavorite(remoteMovie)

        // Still only 1 item in watchlist and 1 in favorites
        assertEquals(1, persistentRepository.getWatchlist().first().size)
        assertEquals(1, persistentRepository.getFavorites().first().size)
        assertTrue(testUserPrefs.savedMovies.first().containsKey("tvmaze_888"))

        // Removing from watchlist keeps metadata because favorites still references it
        persistentRepository.toggleWatchlist(remoteMovie)
        assertTrue(persistentRepository.getWatchlist().first().isEmpty())
        assertEquals(1, persistentRepository.getFavorites().first().size)
        assertTrue(testUserPrefs.savedMovies.first().containsKey("tvmaze_888"))

        // Removing from favorites as well prunes unused metadata
        persistentRepository.toggleFavorite(remoteMovie)
        assertTrue(persistentRepository.getFavorites().first().isEmpty())
        assertFalse(testUserPrefs.savedMovies.first().containsKey("tvmaze_888"))
    }

    @Test
    fun watchlist_resolvesLegacyRemoteIdViaCatalogAndSkipsUnavailableGracefully() = runTest {
        val tvMazeDto = com.openstream.app.data.remote.dto.TvMazeShowDto(
            id = 5150L,
            name = "Legacy Saved Series",
            genres = listOf("Drama")
        )
        val fakeTvMaze = object : com.openstream.app.data.remote.api.TvMazeApiService {
            override suspend fun getShows(page: Int) = emptyList<com.openstream.app.data.remote.dto.TvMazeShowDto>()
            override suspend fun searchShows(query: String) = emptyList<com.openstream.app.data.remote.dto.TvMazeSearchResultDto>()
            override suspend fun getShowDetails(showId: Long): com.openstream.app.data.remote.dto.TvMazeShowDto {
                if (showId == 5150L) return tvMazeDto
                throw java.io.IOException("404 Not Found")
            }
            override suspend fun getShowEpisodes(showId: Long) = emptyList<com.openstream.app.data.remote.dto.TvMazeEpisodeDto>()
        }
        val failingArchive = FakeArchiveApiService().apply { shouldThrowError = true }
        val remoteCatalog = MovieCatalogRepositoryImpl(
            userPreferencesRepository = testUserPrefs,
            apiService = failingArchive,
            tvMazeApiService = fakeTvMaze
        )
        val repo = LibraryRepositoryImpl(testUserPrefs, remoteCatalog)

        // Simulate legacy saved IDs without metadata snapshots: 1 local, 1 resolvable remote, 1 unavailable remote
        testUserPrefs.toggleWatchlistId("metropolis-1927")
        testUserPrefs.toggleWatchlistId("tvmaze_5150")
        testUserPrefs.toggleWatchlistId("tvmaze_999999")

        val resolved = repo.getWatchlist().first()
        assertEquals(listOf("metropolis-1927", "tvmaze_5150"), resolved.map { it.id })
        assertEquals("Legacy Saved Series", resolved.first { it.id == "tvmaze_5150" }.title)
    }

    @Test
    fun savedMoviesCodec_roundTripsAndRecoversFromCorruptJson() {
        val original = Movie(
            id = "tmdb_movie_77",
            title = "Memento Test",
            director = "Christopher Nolan",
            year = 2000,
            durationMinutes = 113,
            genre = "Thriller",
            posterUrl = "https://image.tmdb.org/t/p/w500/memento.jpg",
            isInWatchlist = true,
            isFavorite = true,
            playbackProgressPercentage = 0.45f,
            movieSource = com.openstream.app.domain.model.MovieSource.TMDB,
            mediaType = "movie"
        )
        val encoded = com.openstream.app.data.local.SavedMoviesCodec.encode(
            mapOf(original.id to com.openstream.app.data.local.SavedMoviesCodec.sanitize(original))
        )
        val decoded = com.openstream.app.data.local.SavedMoviesCodec.decode(encoded)

        assertEquals(1, decoded.size)
        val restored = decoded["tmdb_movie_77"]!!
        assertEquals("Memento Test", restored.title)
        assertFalse("Per-user flags must be sanitized in shared metadata", restored.isInWatchlist)
        assertFalse("Per-user flags must be sanitized in shared metadata", restored.isFavorite)
        assertEquals(null, restored.playbackProgressPercentage)

        // Corrupt JSON recovers safely to emptyMap without throwing
        assertTrue(com.openstream.app.data.local.SavedMoviesCodec.decode("{corrupt json").isEmpty())
        assertTrue(com.openstream.app.data.local.SavedMoviesCodec.decode("").isEmpty())
    }
}
