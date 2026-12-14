package com.openstream.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.openstream.app.core.localization.AppLanguage
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.model.UserProfile
import com.openstream.app.domain.repository.UserProfileRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "openstream_user_prefs")

internal object SavedMoviesCodec {
    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, Movie>>() {}.type

    fun sanitize(movie: Movie): Movie = movie.copy(
        isInWatchlist = false,
        isFavorite = false,
        playbackProgressPercentage = null
    )

    fun encode(movies: Map<String, Movie>): String {
        if (movies.isEmpty()) return ""
        return gson.toJson(movies)
    }

    fun decode(json: String?): Map<String, Movie> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val parsed: Map<String, Movie?>? = gson.fromJson(json, mapType)
            if (parsed.isNullOrEmpty()) {
                emptyMap()
            } else {
                val clean = linkedMapOf<String, Movie>()
                parsed.forEach { (key, value) ->
                    if (key.isNotBlank() && value != null && value.id.isNotBlank()) {
                        clean[key] = sanitize(value)
                    }
                }
                clean
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }
}

interface UserPreferencesRepository {
    val activeProfileId: Flow<String>
    val isOnboardingCompleted: Flow<Boolean>
    val selectedLanguage: Flow<AppLanguage>
    val themePreference: Flow<String>
    val watchlistMovieIds: Flow<Set<String>>
    val favoriteMovieIds: Flow<Set<String>>
    val savedMovies: Flow<Map<String, Movie>>
    val recentSearches: Flow<List<String>>
    val playbackPositions: Flow<Map<String, Long>>

    fun getWatchlistForProfile(profileId: String): Flow<Set<String>>
    fun getFavoritesForProfile(profileId: String): Flow<Set<String>>
    fun getPlaybackPositionsForProfile(profileId: String): Flow<Map<String, Long>>

    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setSelectedLanguage(language: AppLanguage)
    suspend fun setThemePreference(theme: String)
    suspend fun toggleWatchlistId(movieId: String, profileId: String? = null)
    suspend fun toggleFavoriteId(movieId: String, profileId: String? = null)
    suspend fun saveMovieMetadata(movie: Movie)
    suspend fun removeMovieMetadataIfUnused(movieId: String)
    suspend fun addRecentSearch(query: String, profileId: String? = null)
    suspend fun clearRecentSearches(profileId: String? = null)
    suspend fun savePlaybackPosition(movieId: String, positionMs: Long, profileId: String? = null)
    suspend fun clearPlaybackPositions(profileId: String? = null)
    suspend fun clearProfileData(profileId: String)
}

@OptIn(ExperimentalCoroutinesApi::class)
class UserPreferencesRepositoryImpl(
    private val context: Context,
    private val profileRepository: UserProfileRepository? = null
) : UserPreferencesRepository {

    private object LegacyKeys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val SELECTED_LANGUAGE = stringPreferencesKey("selected_language")
        val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
        val WATCHLIST_IDS = stringSetPreferencesKey("watchlist_movie_ids")
        val FAVORITE_IDS = stringSetPreferencesKey("favorite_movie_ids")
        val SAVED_MOVIES_JSON = stringPreferencesKey("saved_movies_metadata_json")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_csv")
        val PLAYBACK_POSITIONS = stringPreferencesKey("playback_positions_csv")
    }

    private fun watchlistKey(profileId: String) =
        stringSetPreferencesKey("watchlist_movie_ids_${profileId}")

    private fun favoriteKey(profileId: String) =
        stringSetPreferencesKey("favorite_movie_ids_${profileId}")

    private fun recentSearchesKey(profileId: String) =
        stringPreferencesKey("recent_searches_csv_${profileId}")

    private fun playbackPositionsKey(profileId: String) =
        stringPreferencesKey("playback_positions_csv_${profileId}")

    override val activeProfileId: Flow<String> = profileRepository?.activeProfileId
        ?: flowOf(UserProfile.DEFAULT_PROFILE_ID)

    override val isOnboardingCompleted: Flow<Boolean> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[LegacyKeys.ONBOARDING_COMPLETED] ?: false
        }

    override val selectedLanguage: Flow<AppLanguage> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val code = preferences[LegacyKeys.SELECTED_LANGUAGE] ?: AppLanguage.ENGLISH.code
            AppLanguage.fromCode(code)
        }

    override val themePreference: Flow<String> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            preferences[LegacyKeys.THEME_PREFERENCE] ?: "dark"
        }

    override fun getWatchlistForProfile(profileId: String): Flow<Set<String>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val profileSet = preferences[watchlistKey(profileId)]
            if (profileSet != null) {
                profileSet
            } else if (profileId == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.WATCHLIST_IDS] ?: emptySet()
            } else {
                emptySet()
            }
        }

    override val watchlistMovieIds: Flow<Set<String>> = activeProfileId.flatMapLatest { profileId ->
        getWatchlistForProfile(profileId)
    }

    override fun getFavoritesForProfile(profileId: String): Flow<Set<String>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val profileSet = preferences[favoriteKey(profileId)]
            if (profileSet != null) {
                profileSet
            } else if (profileId == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.FAVORITE_IDS] ?: emptySet()
            } else {
                emptySet()
            }
        }

    override val favoriteMovieIds: Flow<Set<String>> = activeProfileId.flatMapLatest { profileId ->
        getFavoritesForProfile(profileId)
    }

    override val savedMovies: Flow<Map<String, Movie>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            SavedMoviesCodec.decode(preferences[LegacyKeys.SAVED_MOVIES_JSON])
        }

    override val recentSearches: Flow<List<String>> = activeProfileId.flatMapLatest { profileId ->
        context.dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { preferences ->
                val csv = preferences[recentSearchesKey(profileId)]
                    ?: if (profileId == UserProfile.DEFAULT_PROFILE_ID) preferences[LegacyKeys.RECENT_SEARCHES] else null

                if (csv.isNullOrBlank()) {
                    listOf("Metropolis", "Buster Keaton", "Silent Era", "Film Noir")
                } else {
                    csv.split("|||").filter { it.isNotBlank() }
                }
            }
    }

    override fun getPlaybackPositionsForProfile(profileId: String): Flow<Map<String, Long>> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val raw = preferences[playbackPositionsKey(profileId)]
                ?: if (profileId == UserProfile.DEFAULT_PROFILE_ID) preferences[LegacyKeys.PLAYBACK_POSITIONS] else null

            if (raw.isNullOrBlank()) {
                emptyMap()
            } else {
                raw.split(";;;").mapNotNull { entry ->
                    val parts = entry.split(":::")
                    if (parts.size == 2) {
                        parts[0] to (parts[1].toLongOrNull() ?: 0L)
                    } else null
                }.toMap()
            }
        }

    override val playbackPositions: Flow<Map<String, Long>> = activeProfileId.flatMapLatest { profileId ->
        getPlaybackPositionsForProfile(profileId)
    }

    private suspend fun resolveTargetProfile(explicitProfileId: String?): String {
        return explicitProfileId ?: activeProfileId.firstOrNull() ?: UserProfile.DEFAULT_PROFILE_ID
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[LegacyKeys.ONBOARDING_COMPLETED] = completed
        }
    }

    override suspend fun setSelectedLanguage(language: AppLanguage) {
        context.dataStore.edit { preferences ->
            preferences[LegacyKeys.SELECTED_LANGUAGE] = language.code
        }
    }

    override suspend fun setThemePreference(theme: String) {
        context.dataStore.edit { preferences ->
            preferences[LegacyKeys.THEME_PREFERENCE] = theme
        }
    }

    override suspend fun toggleWatchlistId(movieId: String, profileId: String?) {
        val target = resolveTargetProfile(profileId)
        context.dataStore.edit { preferences ->
            val current = (preferences[watchlistKey(target)]
                ?: if (target == UserProfile.DEFAULT_PROFILE_ID) preferences[LegacyKeys.WATCHLIST_IDS] else null)
                ?.toMutableSet() ?: mutableSetOf()

            if (current.contains(movieId)) {
                current.remove(movieId)
            } else {
                current.add(movieId)
            }
            preferences[watchlistKey(target)] = current
            if (target == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.WATCHLIST_IDS] = current
            }
        }
    }

    override suspend fun toggleFavoriteId(movieId: String, profileId: String?) {
        val target = resolveTargetProfile(profileId)
        context.dataStore.edit { preferences ->
            val current = (preferences[favoriteKey(target)]
                ?: if (target == UserProfile.DEFAULT_PROFILE_ID) preferences[LegacyKeys.FAVORITE_IDS] else null)
                ?.toMutableSet() ?: mutableSetOf()

            if (current.contains(movieId)) {
                current.remove(movieId)
            } else {
                current.add(movieId)
            }
            preferences[favoriteKey(target)] = current
            if (target == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.FAVORITE_IDS] = current
            }
        }
    }

    override suspend fun saveMovieMetadata(movie: Movie) {
        if (movie.id.isBlank()) return
        val sanitized = SavedMoviesCodec.sanitize(movie)
        context.dataStore.edit { preferences ->
            val current = SavedMoviesCodec.decode(preferences[LegacyKeys.SAVED_MOVIES_JSON]).toMutableMap()
            current[sanitized.id] = sanitized
            preferences[LegacyKeys.SAVED_MOVIES_JSON] = SavedMoviesCodec.encode(current)
        }
    }

    override suspend fun removeMovieMetadataIfUnused(movieId: String) {
        if (movieId.isBlank()) return
        context.dataStore.edit { preferences ->
            if (!isMovieReferencedInPreferences(preferences, movieId)) {
                val current = SavedMoviesCodec.decode(preferences[LegacyKeys.SAVED_MOVIES_JSON]).toMutableMap()
                if (current.remove(movieId) != null) {
                    preferences[LegacyKeys.SAVED_MOVIES_JSON] = SavedMoviesCodec.encode(current)
                }
            }
        }
    }

    override suspend fun addRecentSearch(query: String, profileId: String?) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val target = resolveTargetProfile(profileId)
        context.dataStore.edit { preferences ->
            val currentRaw = preferences[recentSearchesKey(target)]
                ?: if (target == UserProfile.DEFAULT_PROFILE_ID) preferences[LegacyKeys.RECENT_SEARCHES] else null

            val currentList = (currentRaw?.split("|||") ?: emptyList())
                .filter { it.isNotBlank() && !it.equals(trimmed, ignoreCase = true) }
                .toMutableList()
            currentList.add(0, trimmed)
            val updated = currentList.take(10).joinToString("|||")
            preferences[recentSearchesKey(target)] = updated
            if (target == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.RECENT_SEARCHES] = updated
            }
        }
    }

    override suspend fun clearRecentSearches(profileId: String?) {
        val target = resolveTargetProfile(profileId)
        context.dataStore.edit { preferences ->
            preferences[recentSearchesKey(target)] = ""
            if (target == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.RECENT_SEARCHES] = ""
            }
        }
    }

    override suspend fun savePlaybackPosition(movieId: String, positionMs: Long, profileId: String?) {
        if (movieId.isBlank()) return
        val target = resolveTargetProfile(profileId)
        context.dataStore.edit { preferences ->
            val raw = preferences[playbackPositionsKey(target)]
                ?: if (target == UserProfile.DEFAULT_PROFILE_ID) preferences[LegacyKeys.PLAYBACK_POSITIONS] else null

            val map = if (raw.isNullOrBlank()) {
                mutableMapOf<String, Long>()
            } else {
                raw.split(";;;").mapNotNull { entry ->
                    val parts = entry.split(":::")
                    if (parts.size == 2) parts[0] to (parts[1].toLongOrNull() ?: 0L) else null
                }.toMap().toMutableMap()
            }
            map[movieId] = positionMs
            val encoded = map.entries.joinToString(";;;") { "${it.key}:::${it.value}" }
            preferences[playbackPositionsKey(target)] = encoded
            if (target == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.PLAYBACK_POSITIONS] = encoded
            }
        }
    }

    override suspend fun clearPlaybackPositions(profileId: String?) {
        val target = resolveTargetProfile(profileId)
        context.dataStore.edit { preferences ->
            preferences[playbackPositionsKey(target)] = ""
            if (target == UserProfile.DEFAULT_PROFILE_ID) {
                preferences[LegacyKeys.PLAYBACK_POSITIONS] = ""
            }
        }
    }

    override suspend fun clearProfileData(profileId: String) {
        if (profileId.isBlank()) return
        context.dataStore.edit { preferences ->
            preferences.remove(watchlistKey(profileId))
            preferences.remove(favoriteKey(profileId))
            preferences.remove(recentSearchesKey(profileId))
            preferences.remove(playbackPositionsKey(profileId))
            if (profileId == UserProfile.DEFAULT_PROFILE_ID) {
                preferences.remove(LegacyKeys.WATCHLIST_IDS)
                preferences.remove(LegacyKeys.FAVORITE_IDS)
                preferences.remove(LegacyKeys.RECENT_SEARCHES)
                preferences.remove(LegacyKeys.PLAYBACK_POSITIONS)
            }

            // Prune only saved movie snapshots that are no longer referenced by ANY remaining profile
            val currentSnapshots = SavedMoviesCodec.decode(preferences[LegacyKeys.SAVED_MOVIES_JSON])
            if (currentSnapshots.isNotEmpty()) {
                val retained = currentSnapshots.filterKeys { movieId ->
                    isMovieReferencedInPreferences(preferences, movieId)
                }
                if (retained.size != currentSnapshots.size) {
                    preferences[LegacyKeys.SAVED_MOVIES_JSON] = SavedMoviesCodec.encode(retained)
                }
            }
        }
    }

    private fun isMovieReferencedInPreferences(preferences: Preferences, movieId: String): Boolean {
        return preferences.asMap().any { (key, value) ->
            val name = key.name
            when {
                name == LegacyKeys.WATCHLIST_IDS.name ||
                    name == LegacyKeys.FAVORITE_IDS.name ||
                    name.startsWith("watchlist_movie_ids_") ||
                    name.startsWith("favorite_movie_ids_") -> {
                    (value as? Set<*>)?.contains(movieId) == true
                }
                name == LegacyKeys.PLAYBACK_POSITIONS.name ||
                    name.startsWith("playback_positions_csv_") -> {
                    val raw = (value as? String).orEmpty()
                    raw.isNotBlank() && raw.split(";;;").any { entry ->
                        entry.substringBefore(":::") == movieId
                    }
                }
                else -> false
            }
        }
    }
}
