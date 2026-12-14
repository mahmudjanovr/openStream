package com.openstream.app.data.repository

import com.openstream.app.data.local.UserPreferencesRepository
import com.openstream.app.domain.model.Genre
import com.openstream.app.domain.model.Movie
import com.openstream.app.domain.repository.LibraryRepository
import com.openstream.app.domain.repository.MovieCatalogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

class LibraryRepositoryImpl(
    private val userPreferencesRepository: UserPreferencesRepository? = null,
    private val catalogRepository: MovieCatalogRepository? = null
) : LibraryRepository {

    // Fallback in-memory state for testing without DataStore
    private val fallbackWatchlist = MutableStateFlow<List<Movie>>(emptyList())
    private val fallbackFavorites = MutableStateFlow<List<Movie>>(emptyList())

    override fun getWatchlist(): Flow<List<Movie>> {
        if (userPreferencesRepository != null && catalogRepository != null) {
            return combine(
                userPreferencesRepository.watchlistMovieIds,
                userPreferencesRepository.savedMovies,
                catalogRepository.getMoviesByGenre(Genre.ALL)
            ) { ids, savedMovies, localCatalog ->
                resolveMoviesForIds(
                    ids = ids,
                    savedMovies = savedMovies,
                    localCatalog = localCatalog,
                    transform = { it.copy(isInWatchlist = true) }
                )
            }
        }
        return fallbackWatchlist.asStateFlow()
    }

    override fun getFavorites(): Flow<List<Movie>> {
        if (userPreferencesRepository != null && catalogRepository != null) {
            return combine(
                userPreferencesRepository.favoriteMovieIds,
                userPreferencesRepository.savedMovies,
                catalogRepository.getMoviesByGenre(Genre.ALL)
            ) { ids, savedMovies, localCatalog ->
                resolveMoviesForIds(
                    ids = ids,
                    savedMovies = savedMovies,
                    localCatalog = localCatalog,
                    transform = { it.copy(isFavorite = true) }
                )
            }
        }
        return fallbackFavorites.asStateFlow()
    }

    private suspend fun resolveMoviesForIds(
        ids: Set<String>,
        savedMovies: Map<String, Movie>,
        localCatalog: List<Movie>,
        transform: (Movie) -> Movie
    ): List<Movie> {
        if (ids.isEmpty()) return emptyList()

        val resolvedById = linkedMapOf<String, Movie>()

        // 1. Preserve existing curated catalog ordering & freshest metadata for local items
        for (movie in localCatalog) {
            if (movie.id in ids && movie.id !in resolvedById) {
                resolvedById[movie.id] = transform(movie)
            }
        }

        // 2. Resolve remote/non-local items (TVmaze, TMDB, Internet Archive) from persisted metadata
        //    first (instant offline availability after restart), then catalogRepository.getMovieById()
        for (id in ids) {
            if (id.isBlank() || id in resolvedById) continue

            val snapshot = savedMovies[id]
            if (snapshot != null) {
                resolvedById[id] = transform(snapshot)
                continue
            }

            val remoteResolved = try {
                catalogRepository?.getMovieById(id)?.firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }

            if (remoteResolved != null) {
                resolvedById[id] = transform(remoteResolved)
            }
        }

        return resolvedById.values.toList()
    }

    override suspend fun toggleWatchlist(movie: Movie) {
        if (movie.id.isBlank()) return
        if (userPreferencesRepository != null) {
            val wasInWatchlist = userPreferencesRepository.watchlistMovieIds.first().contains(movie.id)
            if (!wasInWatchlist) {
                userPreferencesRepository.saveMovieMetadata(movie)
                userPreferencesRepository.toggleWatchlistId(movie.id)
            } else {
                userPreferencesRepository.toggleWatchlistId(movie.id)
                userPreferencesRepository.removeMovieMetadataIfUnused(movie.id)
            }
        } else {
            val current = fallbackWatchlist.value.toMutableList()
            val existingIndex = current.indexOfFirst { it.id == movie.id }
            if (existingIndex >= 0) {
                current.removeAt(existingIndex)
            } else {
                current.add(movie.copy(isInWatchlist = true))
            }
            fallbackWatchlist.value = current
        }
    }

    override suspend fun toggleFavorite(movie: Movie) {
        if (movie.id.isBlank()) return
        if (userPreferencesRepository != null) {
            val wasFavorite = userPreferencesRepository.favoriteMovieIds.first().contains(movie.id)
            if (!wasFavorite) {
                userPreferencesRepository.saveMovieMetadata(movie)
                userPreferencesRepository.toggleFavoriteId(movie.id)
            } else {
                userPreferencesRepository.toggleFavoriteId(movie.id)
                userPreferencesRepository.removeMovieMetadataIfUnused(movie.id)
            }
        } else {
            val current = fallbackFavorites.value.toMutableList()
            val existingIndex = current.indexOfFirst { it.id == movie.id }
            if (existingIndex >= 0) {
                current.removeAt(existingIndex)
            } else {
                current.add(movie.copy(isFavorite = true))
            }
            fallbackFavorites.value = current
        }
    }

    override fun isInWatchlist(movieId: String): Flow<Boolean> {
        if (userPreferencesRepository != null) {
            return userPreferencesRepository.watchlistMovieIds.map { it.contains(movieId) }
        }
        return fallbackWatchlist.map { list -> list.any { it.id == movieId } }
    }

    override fun isFavorite(movieId: String): Flow<Boolean> {
        if (userPreferencesRepository != null) {
            return userPreferencesRepository.favoriteMovieIds.map { it.contains(movieId) }
        }
        return fallbackFavorites.map { list -> list.any { it.id == movieId } }
    }
}
