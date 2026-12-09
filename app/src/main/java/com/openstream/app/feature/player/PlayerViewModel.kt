package com.openstream.app.feature.player

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.openstream.app.core.common.UiState
import com.openstream.app.core.player.OpenStreamPlayerManager
import com.openstream.app.core.player.PlaybackProgress
import com.openstream.app.core.player.PlayerController
import com.openstream.app.core.player.PlayerState
import com.openstream.app.core.player.QualityOption
import com.openstream.app.data.local.UserPreferencesRepository
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.repository.MovieCatalogRepository
import com.openstream.app.domain.repository.PlaybackHistoryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlin.math.abs

class PlayerViewModel(
    val movieId: String,
    private val catalogRepository: MovieCatalogRepository,
    private val playbackHistoryRepository: PlaybackHistoryRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    val playerManager: PlayerController,
    private val persistenceScope: CoroutineScope? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<Movie>>(UiState.Loading)
    val uiState: StateFlow<UiState<Movie>> = _uiState.asStateFlow()

    val playerState: StateFlow<PlayerState> = playerManager.playerState
    val playbackProgress: StateFlow<PlaybackProgress> = playerManager.playbackProgress

    private var currentMovie: Movie? = null
    private var lastSavedPositionMs: Long = -1L
    private var loadJob: Job? = null

    init {
        loadMovieAndStartPlayback()
        observePeriodicCheckpoints()
    }

    private fun observePeriodicCheckpoints() {
        viewModelScope.launch {
            playbackProgress.collect { progress ->
                if (playerState.value.isPlaying && progress.currentPositionMs > 0L) {
                    val delta = if (lastSavedPositionMs < 0L) {
                        progress.currentPositionMs
                    } else {
                        abs(progress.currentPositionMs - lastSavedPositionMs)
                    }
                    if (delta >= CHECKPOINT_INTERVAL_MS) {
                        saveCurrentProgress()
                    }
                }
            }
        }
    }

    fun loadMovieAndStartPlayback() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _uiState.value = UiState.Loading
            val movie = try {
                catalogRepository.getMovieById(movieId).firstOrNull()
            } catch (t: Throwable) {
                _uiState.value = UiState.Error(t.message ?: "Failed to load movie.", t)
                return@launch
            }

            if (movie != null) {
                currentMovie = movie

                // Resolve stream URL (supports local offline playback seamlessly)
                val streamUrl = try {
                    catalogRepository.resolveStreamUrl(movie)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    _uiState.value = UiState.Error(t.message ?: "Failed to resolve video stream.", t)
                    return@launch
                }

                if (streamUrl.isBlank()) {
                    _uiState.value = UiState.Error("Stream unavailable for this title. Please try again.")
                    return@launch
                }

                _uiState.value = UiState.Success(movie)

                // Setup available qualities if stream variants exist
                playerManager.setupAvailableQualities(movie.streams, streamUrl)

                // Retrieve saved position if available
                val savedPositions = try {
                    userPreferencesRepository.playbackPositions.firstOrNull() ?: emptyMap()
                } catch (_: Throwable) {
                    emptyMap()
                }
                val resumePositionMs = savedPositions[movieId] ?: 0L
                if (resumePositionMs > 0L) {
                    lastSavedPositionMs = resumePositionMs
                }

                playerManager.prepareAndPlay(
                    url = streamUrl,
                    startPositionMs = resumePositionMs
                )
            } else {
                _uiState.value = UiState.Error("Movie not found or unavailable in the public archive.")
            }
        }
    }

    fun onPausePlayback() {
        playerManager.pause()
        saveCurrentProgress()
    }

    fun saveCurrentProgress() {
        val movie = currentMovie ?: return
        val currentPos = playerManager.playbackProgress.value.currentPositionMs
        if (currentPos <= 0L || currentPos == lastSavedPositionMs) return

        val previousSaved = lastSavedPositionMs
        lastSavedPositionMs = currentPos

        val targetScope = persistenceScope ?: viewModelScope
        targetScope.launch {
            try {
                // PlaybackHistoryRepository is the single owner for persisting playback position
                playbackHistoryRepository.recordPlayback(movie, currentPos)
            } catch (_: Throwable) {
                // Never crash playback on persistence error; allow subsequent retries
                if (lastSavedPositionMs == currentPos) {
                    lastSavedPositionMs = previousSaved
                }
            }
        }
    }

    fun retryPlayback() {
        val state = playerState.value
        if (state.isBuffering && state.errorMessage == null) return
        playerManager.retry()
    }

    fun setPlaybackSpeed(speed: Float) {
        playerManager.setPlaybackSpeed(speed)
    }

    fun selectSubtitle(languageCode: String?) {
        playerManager.selectSubtitleTrack(languageCode)
    }

    fun selectAudioTrack(languageCode: String) {
        playerManager.selectAudioTrack(languageCode)
    }

    fun switchQuality(option: QualityOption) {
        playerManager.switchStreamQuality(option)
    }

    fun setPictureInPictureMode(isInPip: Boolean) {
        playerManager.setPictureInPictureMode(isInPip)
    }

    override fun onCleared() {
        saveCurrentProgress()
        playerManager.release()
        super.onCleared()
    }

    companion object {
        const val CHECKPOINT_INTERVAL_MS: Long = 15_000L

        fun provideFactory(
            movieId: String,
            catalogRepository: MovieCatalogRepository,
            playbackHistoryRepository: PlaybackHistoryRepository,
            userPreferencesRepository: UserPreferencesRepository,
            appContext: Context,
            persistenceScope: CoroutineScope
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val playerManager = OpenStreamPlayerManager(appContext.applicationContext)
                    return PlayerViewModel(
                        movieId = movieId,
                        catalogRepository = catalogRepository,
                        playbackHistoryRepository = playbackHistoryRepository,
                        userPreferencesRepository = userPreferencesRepository,
                        playerManager = playerManager,
                        persistenceScope = persistenceScope
                    ) as T
                }
            }
    }
}
