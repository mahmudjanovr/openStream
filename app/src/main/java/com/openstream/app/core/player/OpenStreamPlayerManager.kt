package com.openstream.app.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.openstream.app.domain.model.MovieStream
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SubtitleTrack(
    val id: String,
    val name: String,
    val language: String,
    val isSelected: Boolean = false
)

data class AudioTrack(
    val id: String,
    val name: String,
    val language: String,
    val channelCount: Int = 2,
    val isSelected: Boolean = false
)

data class QualityOption(
    val label: String,
    val url: String,
    val isSelected: Boolean = false
)

data class PlaybackProgress(
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L
)

data class PlayerState(
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val availableSubtitles: List<SubtitleTrack> = emptyList(),
    val selectedSubtitle: SubtitleTrack? = null,
    val availableAudioTracks: List<AudioTrack> = emptyList(),
    val selectedAudioTrack: AudioTrack? = null,
    val availableQualities: List<QualityOption> = emptyList(),
    val selectedQuality: QualityOption? = null,
    val isPictureInPicture: Boolean = false,
    val errorMessage: String? = null
)

interface PlayerController {
    val playerState: StateFlow<PlayerState>
    val playbackProgress: StateFlow<PlaybackProgress>
    fun getCurrentPlayer(): ExoPlayer?
    fun getOrCreatePlayer(): ExoPlayer
    fun prepareAndPlay(url: String, startPositionMs: Long = 0L)
    fun play()
    fun pause()
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun seekBack(deltaMs: Long = 10_000L)
    fun seekForward(deltaMs: Long = 10_000L)
    fun setPlaybackSpeed(speed: Float)
    fun selectSubtitleTrack(languageCode: String?)
    fun selectAudioTrack(languageCode: String)
    fun setupAvailableQualities(streams: List<MovieStream>, currentUrl: String)
    fun switchStreamQuality(option: QualityOption)
    fun setPictureInPictureMode(isInPip: Boolean)
    fun retry()
    fun release()
}

class OpenStreamPlayerManager(
    context: Context,
    externalScope: CoroutineScope? = null
) : PlayerController {

    private val appContext: Context = context.applicationContext ?: context
    private val ownsScope: Boolean = externalScope == null
    private var ownedScopeJob: CompletableJob? = if (ownsScope) SupervisorJob() else null
    private var scope: CoroutineScope = externalScope
        ?: CoroutineScope(ownedScopeJob!! + Dispatchers.Main.immediate)

    private var exoPlayer: ExoPlayer? = null
    private var playerListener: Player.Listener? = null
    private var progressJob: Job? = null
    private var currentMediaUrl: String? = null
    @Volatile
    private var isReleased: Boolean = false

    private val _playerState = MutableStateFlow(PlayerState())
    override val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private val _playbackProgress = MutableStateFlow(PlaybackProgress())
    override val playbackProgress: StateFlow<PlaybackProgress> = _playbackProgress.asStateFlow()

    override fun getCurrentPlayer(): ExoPlayer? = exoPlayer

    @OptIn(UnstableApi::class)
    override fun getOrCreatePlayer(): ExoPlayer {
        if (isReleased) {
            isReleased = false
            if (ownsScope) {
                val newJob = SupervisorJob()
                ownedScopeJob = newJob
                scope = CoroutineScope(newJob + Dispatchers.Main.immediate)
            }
        }
        if (exoPlayer == null) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()

            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    MIN_BUFFER_MS,
                    MAX_BUFFER_MS,
                    BUFFER_FOR_PLAYBACK_MS,
                    BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
                )
                .build()

            val player = ExoPlayer.Builder(appContext)
                .setLoadControl(loadControl)
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
                .build()

            val listener = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            _playerState.value = _playerState.value.copy(
                                isBuffering = true,
                                errorMessage = null
                            )
                        }
                        Player.STATE_READY -> {
                            val duration = if (player.duration > 0) player.duration else 0L
                            _playbackProgress.value = PlaybackProgress(
                                currentPositionMs = player.currentPosition,
                                durationMs = duration,
                                bufferedPositionMs = player.bufferedPosition
                            )
                            _playerState.value = _playerState.value.copy(
                                isBuffering = false,
                                isEnded = false,
                                errorMessage = null
                            )
                        }
                        Player.STATE_ENDED -> {
                            _playerState.value = _playerState.value.copy(
                                isPlaying = false,
                                isEnded = true,
                                isBuffering = false
                            )
                            stopProgressPolling()
                        }
                        Player.STATE_IDLE -> {
                            _playerState.value = _playerState.value.copy(isBuffering = false)
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playerState.value = _playerState.value.copy(
                        isPlaying = isPlaying,
                        isEnded = false
                    )
                    if (isPlaying) {
                        startProgressPolling()
                    } else {
                        stopProgressPolling()
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    inspectTracks(tracks)
                }

                override fun onPlayerError(error: PlaybackException) {
                    _playerState.value = _playerState.value.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = error.localizedMessage ?: "Playback error occurred. Tap to retry."
                    )
                    stopProgressPolling()
                }
            }
            player.addListener(listener)
            playerListener = listener
            exoPlayer = player
        }
        return exoPlayer!!
    }

    override fun prepareAndPlay(url: String, startPositionMs: Long) {
        val player = getOrCreatePlayer()
        currentMediaUrl = url
        _playerState.value = _playerState.value.copy(
            isBuffering = true,
            errorMessage = null,
            isEnded = false
        )

        val mediaItem = MediaItem.fromUri(url)
        player.setMediaItem(mediaItem)
        if (startPositionMs > 0) {
            player.seekTo(startPositionMs)
        }
        player.prepare()
        player.playWhenReady = true
    }

    override fun play() {
        exoPlayer?.play()
    }

    override fun pause() {
        exoPlayer?.pause()
        updateProgressState()
    }

    override fun togglePlayPause() {
        if (exoPlayer?.isPlaying == true) {
            pause()
        } else {
            play()
        }
    }

    override fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val clamped = positionMs.coerceIn(0L, player.duration.coerceAtLeast(0L))
        player.seekTo(clamped)
        _playbackProgress.value = _playbackProgress.value.copy(currentPositionMs = clamped)
    }

    override fun seekBack(deltaMs: Long) {
        val current = exoPlayer?.currentPosition ?: 0L
        seekTo((current - deltaMs).coerceAtLeast(0L))
    }

    override fun seekForward(deltaMs: Long) {
        val player = exoPlayer ?: return
        val current = player.currentPosition
        val duration = player.duration.coerceAtLeast(0L)
        seekTo((current + deltaMs).coerceAtMost(duration))
    }

    override fun setPlaybackSpeed(speed: Float) {
        exoPlayer?.setPlaybackSpeed(speed)
        _playerState.value = _playerState.value.copy(playbackSpeed = speed)
    }

    override fun selectSubtitleTrack(languageCode: String?) {
        val player = exoPlayer ?: return
        if (languageCode == null) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        } else {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage(languageCode)
                .build()
        }
        val (updatedTracks, selectedTrack) = PlayerTrackPolicy.applySubtitleSelection(
            tracks = _playerState.value.availableSubtitles,
            languageCode = languageCode
        )
        _playerState.value = _playerState.value.copy(
            selectedSubtitle = selectedTrack,
            availableSubtitles = updatedTracks
        )
    }

    override fun selectAudioTrack(languageCode: String) {
        val player = exoPlayer ?: return
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setPreferredAudioLanguage(languageCode)
            .build()
        val (updatedTracks, selectedTrack) = PlayerTrackPolicy.applyAudioSelection(
            tracks = _playerState.value.availableAudioTracks,
            languageCode = languageCode
        )
        _playerState.value = _playerState.value.copy(
            selectedAudioTrack = selectedTrack,
            availableAudioTracks = updatedTracks
        )
    }

    override fun setupAvailableQualities(streams: List<MovieStream>, currentUrl: String) {
        if (streams.isEmpty()) return
        val options = streams.map { stream ->
            QualityOption(
                label = stream.quality,
                url = stream.url,
                isSelected = stream.url == currentUrl
            )
        }
        val currentSelected = options.firstOrNull { it.isSelected } ?: options.firstOrNull()
        _playerState.value = _playerState.value.copy(
            availableQualities = options,
            selectedQuality = currentSelected
        )
    }

    override fun switchStreamQuality(option: QualityOption) {
        val player = exoPlayer ?: return
        if (option.url == currentMediaUrl) return

        val currentPos = player.currentPosition
        val isPlaying = player.isPlaying
        currentMediaUrl = option.url

        val mediaItem = MediaItem.fromUri(option.url)
        player.setMediaItem(mediaItem, currentPos)
        player.prepare()
        if (isPlaying) player.play()

        _playerState.value = _playerState.value.copy(
            selectedQuality = option,
            availableQualities = _playerState.value.availableQualities.map {
                it.copy(isSelected = it.url == option.url)
            }
        )
    }

    override fun setPictureInPictureMode(isInPip: Boolean) {
        _playerState.value = _playerState.value.copy(isPictureInPicture = isInPip)
    }

    override fun retry() {
        val currentState = _playerState.value
        if (currentState.isBuffering && currentState.errorMessage == null) return
        currentMediaUrl?.let { url ->
            val resumePos = _playbackProgress.value.currentPositionMs
            prepareAndPlay(url, resumePos)
        }
    }

    override fun release() {
        if (isReleased && exoPlayer == null && progressJob == null) {
            return
        }
        isReleased = true
        stopProgressPolling()
        exoPlayer?.let { player ->
            playerListener?.let { player.removeListener(it) }
            player.stop()
            player.release()
        }
        playerListener = null
        exoPlayer = null
        if (ownsScope) {
            ownedScopeJob?.cancel()
            scope.cancel()
        }
        _playerState.value = PlayerState()
        _playbackProgress.value = PlaybackProgress()
    }

    private fun inspectTracks(tracks: Tracks) {
        val textList = mutableListOf<SubtitleTrack>()
        val audioList = mutableListOf<AudioTrack>()

        for (group in tracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val lang = format.language ?: "und"
                        val name = format.label ?: format.language?.uppercase() ?: "Subtitle Track ${i + 1}"
                        val isSelected = group.isTrackSelected(i)
                        textList.add(
                            SubtitleTrack(
                                id = "$lang-$i",
                                name = name,
                                language = lang,
                                isSelected = isSelected
                            )
                        )
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val lang = format.language ?: "und"
                        val channels = format.channelCount
                        val name = format.label ?: "${lang.uppercase()} (${if (channels == 1) "Mono" else "Stereo"})"
                        val isSelected = group.isTrackSelected(i)
                        audioList.add(
                            AudioTrack(
                                id = "$lang-$i",
                                name = name,
                                language = lang,
                                channelCount = channels,
                                isSelected = isSelected
                            )
                        )
                    }
                }
            }
        }

        _playerState.value = _playerState.value.copy(
            availableSubtitles = textList,
            selectedSubtitle = textList.firstOrNull { it.isSelected },
            availableAudioTracks = audioList,
            selectedAudioTrack = audioList.firstOrNull { it.isSelected }
        )
    }

    private fun startProgressPolling() {
        stopProgressPolling()
        progressJob = scope.launch {
            while (isActive) {
                updateProgressState()
                delay(PROGRESS_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun updateProgressState() {
        val player = exoPlayer ?: return
        val duration = if (player.duration > 0) player.duration else _playbackProgress.value.durationMs
        _playbackProgress.value = PlaybackProgress(
            currentPositionMs = player.currentPosition,
            durationMs = duration,
            bufferedPositionMs = player.bufferedPosition
        )
    }

    companion object {
        // 500ms matches 1-second UI display cadence cleanly while cutting wakeups by 40% vs 300ms
        const val PROGRESS_POLL_INTERVAL_MS: Long = 500L

        // Balanced for 3-4 GB RAM devices (e.g. Galaxy A14) on variable-throughput MP4 streams
        // Default ExoPlayer values are 50_000 / 50_000 / 2_500 / 5_000 ms
        const val MIN_BUFFER_MS: Int = 15_000
        const val MAX_BUFFER_MS: Int = 30_000
        const val BUFFER_FOR_PLAYBACK_MS: Int = 2_000
        const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS: Int = 4_000
    }
}
