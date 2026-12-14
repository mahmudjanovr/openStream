package com.openstream.app.data.repository

import com.openstream.app.data.local.UserPreferencesRepository
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.UserProfile
import com.openstream.app.domain.repository.PlaybackHistoryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackHistoryRepositoryImpl(
    private val userPreferencesRepository: UserPreferencesRepository? = null
) : PlaybackHistoryRepository {

    private val profileHistories = MutableStateFlow<Map<String, List<Movie>>>(emptyMap())

    override fun getPlaybackHistory(): Flow<List<Movie>> {
        if (userPreferencesRepository == null) {
            return profileHistories.map { it[UserProfile.DEFAULT_PROFILE_ID].orEmpty() }
        }
        return userPreferencesRepository.activeProfileId.flatMapLatest { profileId ->
            combine(
                profileHistories.map { it[profileId].orEmpty() },
                userPreferencesRepository.getPlaybackPositionsForProfile(profileId),
                userPreferencesRepository.savedMovies
            ) { memoryHistory, positions, savedMovies ->
                val merged = linkedMapOf<String, Movie>()

                memoryHistory.forEach { movie ->
                    val posMs = positions[movie.id]
                    merged[movie.id] = if (posMs != null) {
                        movie.copy(playbackProgressPercentage = computeProgress(movie, posMs))
                    } else {
                        movie
                    }
                }

                positions.forEach { (movieId, posMs) ->
                    if (posMs > 0L && movieId !in merged) {
                        val snapshot = savedMovies[movieId]
                        if (snapshot != null) {
                            merged[movieId] = snapshot.copy(
                                playbackProgressPercentage = computeProgress(snapshot, posMs)
                            )
                        }
                    }
                }

                merged.values.toList().take(MAX_HISTORY_ENTRIES)
            }
        }
    }

    override suspend fun recordPlayback(movie: Movie, positionMs: Long) {
        if (movie.id.isBlank()) return
        val profileId = userPreferencesRepository?.activeProfileId?.firstOrNull()
            ?: UserProfile.DEFAULT_PROFILE_ID

        val updatedMovie = movie.copy(
            playbackProgressPercentage = computeProgress(movie, positionMs)
        )
        val allProfiles = profileHistories.value.toMutableMap()
        val current = allProfiles[profileId].orEmpty().toMutableList()
        current.removeAll { it.id == movie.id }
        current.add(0, updatedMovie)
        allProfiles[profileId] = current.take(MAX_HISTORY_ENTRIES)
        profileHistories.value = allProfiles

        userPreferencesRepository?.saveMovieMetadata(movie)
        userPreferencesRepository?.savePlaybackPosition(movie.id, positionMs, profileId = profileId)
    }

    override suspend fun clearHistory() {
        val profileId = userPreferencesRepository?.activeProfileId?.firstOrNull()
            ?: UserProfile.DEFAULT_PROFILE_ID
        clearProfileHistory(profileId, clearPersistedPositions = true)
    }

    internal suspend fun clearProfileHistory(
        profileId: String,
        clearPersistedPositions: Boolean = false
    ) {
        val clearedIds = linkedSetOf<String>()
        profileHistories.value[profileId]?.forEach { clearedIds.add(it.id) }
        if (clearPersistedPositions) {
            userPreferencesRepository?.getPlaybackPositionsForProfile(profileId)
                ?.firstOrNull()
                ?.keys
                ?.let { clearedIds.addAll(it) }
        }

        val allProfiles = profileHistories.value.toMutableMap()
        allProfiles.remove(profileId)
        profileHistories.value = allProfiles

        if (clearPersistedPositions) {
            userPreferencesRepository?.clearPlaybackPositions(profileId = profileId)
            clearedIds.forEach { movieId ->
                userPreferencesRepository?.removeMovieMetadataIfUnused(movieId)
            }
        }
    }

    private fun computeProgress(movie: Movie, positionMs: Long): Float? {
        if (movie.durationMinutes <= 0 || positionMs <= 0L) return null
        val totalMs = movie.durationMinutes * 60 * 1000L
        return (positionMs.toFloat() / totalMs).coerceIn(0f, 1f)
    }

    companion object {
        private const val MAX_HISTORY_ENTRIES = 20
    }
}
