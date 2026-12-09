package com.openstream.app.feature.player

import androidx.lifecycle.ViewModelStore
import androidx.media3.exoplayer.ExoPlayer
import com.openstream.app.core.common.UiState
import com.openstream.app.core.player.PlaybackProgress
import com.openstream.app.core.player.PlayerController
import com.openstream.app.core.player.PlayerState
import com.openstream.app.core.player.QualityOption
import com.openstream.app.data.repository.MovieCatalogRepositoryImpl
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.MovieStream
import com.openstream.app.domain.repository.PlaybackHistoryRepository
import com.openstream.app.fake.FakeArchiveApiService
import com.openstream.app.fake.TestUserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var catalogRepo: MovieCatalogRepositoryImpl
    private lateinit var prefsRepo: TestUserPreferencesRepository
    private lateinit var historyRepo: RecordingPlaybackHistoryRepository
    private lateinit var fakePlayer: FakePlayerController
    private lateinit var persistenceScope: CoroutineScope

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        catalogRepo = MovieCatalogRepositoryImpl(
            apiService = FakeArchiveApiService(),
            ioDispatcher = testDispatcher
        )
        prefsRepo = TestUserPreferencesRepository()
        historyRepo = RecordingPlaybackHistoryRepository(prefsRepo)
        fakePlayer = FakePlayerController()
        persistenceScope = CoroutineScope(SupervisorJob() + testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun saveCurrentProgress_deduplicatesUnchangedPositionAndUsesSingleOwner() = runTest(testDispatcher) {
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        fakePlayer.emitState(PlayerState(isPlaying = false, currentPositionMs = 12_000L))
        viewModel.saveCurrentProgress()
        viewModel.saveCurrentProgress()
        viewModel.saveCurrentProgress()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("metropolis-1927" to 12_000L), historyRepo.recordedCalls)
    }

    @Test
    fun periodicCheckpoint_savesOncePerIntervalDuringPlayback() = runTest(testDispatcher) {
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(viewModel.uiState.value is UiState.Success)

        // Below threshold: no checkpoint yet
        fakePlayer.emitState(PlayerState(isPlaying = true, currentPositionMs = 5_000L))
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(historyRepo.recordedCalls.isEmpty())

        // Crosses first 15s checkpoint
        fakePlayer.emitState(PlayerState(isPlaying = true, currentPositionMs = 15_000L))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("metropolis-1927" to 15_000L), historyRepo.recordedCalls)

        // Small advance (< 15s): no duplicate checkpoint
        fakePlayer.emitState(PlayerState(isPlaying = true, currentPositionMs = 20_000L))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, historyRepo.recordedCalls.size)

        // Crosses second 15s checkpoint
        fakePlayer.emitState(PlayerState(isPlaying = true, currentPositionMs = 31_000L))
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(
            listOf("metropolis-1927" to 15_000L, "metropolis-1927" to 31_000L),
            historyRepo.recordedCalls
        )
    }

    @Test
    fun playbackProgress_updatesIndependentlyFromPlayerStateAndTriggersCheckpoint() = runTest(testDispatcher) {
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val playingState = PlayerState(isPlaying = true)
        fakePlayer.emitState(playingState)
        testDispatcher.scheduler.advanceUntilIdle()

        // Progress ticks update playbackProgress without touching playerState
        fakePlayer.emitProgress(PlaybackProgress(currentPositionMs = 16_000L, durationMs = 120_000L, bufferedPositionMs = 45_000L))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(playingState, viewModel.playerState.value)
        assertEquals(16_000L, viewModel.playbackProgress.value.currentPositionMs)
        assertEquals(listOf("metropolis-1927" to 16_000L), historyRepo.recordedCalls)
    }

    @Test
    fun onCleared_persistsFinalPositionAfterViewModelScopeCancellation() = runTest(testDispatcher) {
        val store = ViewModelStore()
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // Register in ViewModelStore so clearing triggers real onCleared() + viewModelScope cancellation
        val provider = androidx.lifecycle.ViewModelProvider(
            store,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = viewModel as T
            }
        )
        provider[PlayerViewModel::class.java]

        fakePlayer.emitState(PlayerState(isPlaying = false, currentPositionMs = 42_500L))
        store.clear()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("metropolis-1927" to 42_500L), historyRepo.recordedCalls)
        assertEquals(1, fakePlayer.releaseCount)
    }

    @Test
    fun saveCurrentProgress_handlesRepositoryFailureSafelyAndAllowsRetry() = runTest(testDispatcher) {
        historyRepo.shouldThrow = true
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        fakePlayer.emitState(PlayerState(isPlaying = false, currentPositionMs = 25_000L))
        viewModel.saveCurrentProgress()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(historyRepo.recordedCalls.isEmpty())

        // Once repository recovers, saving the same position succeeds
        historyRepo.shouldThrow = false
        viewModel.saveCurrentProgress()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("metropolis-1927" to 25_000L), historyRepo.recordedCalls)
    }

    @Test
    fun loadMovie_missingMovieEmitsUiStateError() = runTest(testDispatcher) {
        val viewModel = PlayerViewModel(
            movieId = "non-existent-id",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("Expected UiState.Error but got $state", state is UiState.Error)
        assertTrue((state as UiState.Error).message.isNotBlank())
    }

    @Test
    fun playerController_releaseIsIdempotent() {
        fakePlayer.emitState(PlayerState(isPlaying = true, currentPositionMs = 10_000L))
        fakePlayer.release()
        fakePlayer.release()

        assertEquals(2, fakePlayer.releaseCount)
        assertEquals(PlayerState(), fakePlayer.playerState.value)
    }

    @Test
    fun loadMovieAndStartPlayback_ignoresDuplicateCallsWhileInFlight() = runTest(testDispatcher) {
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        // Call again before the initial load coroutine finishes
        viewModel.loadMovieAndStartPlayback()
        viewModel.loadMovieAndStartPlayback()
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, fakePlayer.prepareCount)
    }

    @Test
    fun retryPlayback_skipsDuplicateRetryWhileAlreadyBuffering() = runTest(testDispatcher) {
        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = catalogRepo,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        // While buffering with no error, retry should be ignored
        fakePlayer.emitState(PlayerState(isBuffering = true, errorMessage = null))
        viewModel.retryPlayback()
        assertEquals(0, fakePlayer.retryCount)

        // When an actual error is present, retry executes once
        fakePlayer.emitState(PlayerState(isBuffering = false, errorMessage = "Network lost"))
        viewModel.retryPlayback()
        assertEquals(1, fakePlayer.retryCount)
    }

    @Test
    fun loadMovieAndStartPlayback_missingStream_emitsErrorWithoutPlayingAndRecoversOnRetry() = runTest(testDispatcher) {
        var resolvedUrl = ""
        val flakyStreamCatalog = object : com.openstream.app.domain.repository.MovieCatalogRepository by catalogRepo {
            override suspend fun resolveStreamUrl(movie: Movie): String = resolvedUrl
        }

        val viewModel = PlayerViewModel(
            movieId = "metropolis-1927",
            catalogRepository = flakyStreamCatalog,
            playbackHistoryRepository = historyRepo,
            userPreferencesRepository = prefsRepo,
            playerManager = fakePlayer,
            persistenceScope = persistenceScope
        )
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue("Expected UiState.Error when stream cannot be resolved", viewModel.uiState.value is UiState.Error)
        assertEquals("Must not call prepareAndPlay when stream is blank", 0, fakePlayer.prepareCount)

        // Retry once stream becomes available
        resolvedUrl = "https://archive.org/download/metropolis/metropolis.mp4"
        viewModel.loadMovieAndStartPlayback()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue("Expected UiState.Success after retry succeeds", viewModel.uiState.value is UiState.Success)
        assertEquals(1, fakePlayer.prepareCount)
        assertEquals(resolvedUrl, fakePlayer.preparedUrl)
    }
}

private class RecordingPlaybackHistoryRepository(
    private val prefs: TestUserPreferencesRepository
) : PlaybackHistoryRepository {
    val recordedCalls = mutableListOf<Pair<String, Long>>()
    var shouldThrow: Boolean = false
    private val history = MutableStateFlow<List<Movie>>(emptyList())

    override fun getPlaybackHistory(): Flow<List<Movie>> = history.asStateFlow()

    override suspend fun recordPlayback(movie: Movie, positionMs: Long) {
        if (shouldThrow) throw IllegalStateException("Simulated DataStore failure")
        recordedCalls.add(movie.id to positionMs)
        prefs.savePlaybackPosition(movie.id, positionMs)
    }

    override suspend fun clearHistory() {
        history.value = emptyList()
        prefs.clearPlaybackPositions()
    }
}

private class FakePlayerController : PlayerController {
    private val _state = MutableStateFlow(PlayerState())
    override val playerState: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    override val playbackProgress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    var preparedUrl: String? = null
    var preparedStartMs: Long = 0L
    var prepareCount: Int = 0
    var retryCount: Int = 0
    var releaseCount: Int = 0
    var pauseCount: Int = 0

    fun emitState(state: PlayerState) {
        _state.value = state
        if (state.currentPositionMs != _progress.value.currentPositionMs ||
            state.durationMs != _progress.value.durationMs ||
            state.bufferedPositionMs != _progress.value.bufferedPositionMs
        ) {
            _progress.value = PlaybackProgress(
                currentPositionMs = state.currentPositionMs,
                durationMs = state.durationMs,
                bufferedPositionMs = state.bufferedPositionMs
            )
        }
    }

    fun emitProgress(progress: PlaybackProgress) {
        _progress.value = progress
    }

    override fun getCurrentPlayer(): ExoPlayer? = null
    override fun getOrCreatePlayer(): ExoPlayer {
        throw UnsupportedOperationException("ExoPlayer not available in pure JVM unit tests")
    }

    override fun prepareAndPlay(url: String, startPositionMs: Long) {
        prepareCount++
        preparedUrl = url
        preparedStartMs = startPositionMs
    }

    override fun play() {
        _state.value = _state.value.copy(isPlaying = true)
    }

    override fun pause() {
        pauseCount++
        _state.value = _state.value.copy(isPlaying = false)
    }

    override fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    override fun seekTo(positionMs: Long) {
        _progress.value = _progress.value.copy(currentPositionMs = positionMs)
    }

    override fun seekBack(deltaMs: Long) = seekTo((_progress.value.currentPositionMs - deltaMs).coerceAtLeast(0L))
    override fun seekForward(deltaMs: Long) = seekTo(_progress.value.currentPositionMs + deltaMs)
    override fun setPlaybackSpeed(speed: Float) {
        _state.value = _state.value.copy(playbackSpeed = speed)
    }
    override fun selectSubtitleTrack(languageCode: String?) {}
    override fun selectAudioTrack(languageCode: String) {}
    override fun setupAvailableQualities(streams: List<MovieStream>, currentUrl: String) {}
    override fun switchStreamQuality(option: QualityOption) {}
    override fun setPictureInPictureMode(isInPip: Boolean) {
        _state.value = _state.value.copy(isPictureInPicture = isInPip)
    }
    override fun retry() {
        retryCount++
    }
    override fun release() {
        releaseCount++
        _state.value = PlayerState()
        _progress.value = PlaybackProgress()
    }
}
