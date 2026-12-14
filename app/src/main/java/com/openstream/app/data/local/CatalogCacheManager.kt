package com.openstream.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.openstream.app.domain.model.Movie
import java.io.File

data class CachedCatalogEnvelope(
    val cachedAtMs: Long = System.currentTimeMillis(),
    val ttlMs: Long = CatalogCacheManager.DEFAULT_TTL_MS,
    val movies: List<Movie> = emptyList()
)

class CatalogCacheManager private constructor(
    private val cacheDirProvider: () -> File,
    private val defaultTtlMs: Long,
    private val clockMs: () -> Long
) {
    constructor(
        context: Context,
        defaultTtlMs: Long = DEFAULT_TTL_MS
    ) : this(
        cacheDirProvider = { context.cacheDir },
        defaultTtlMs = defaultTtlMs,
        clockMs = { System.currentTimeMillis() }
    )

    internal constructor(
        cacheDir: File,
        defaultTtlMs: Long = DEFAULT_TTL_MS,
        clockMs: () -> Long = { System.currentTimeMillis() }
    ) : this(
        cacheDirProvider = { cacheDir },
        defaultTtlMs = defaultTtlMs,
        clockMs = clockMs
    )

    private val gson = Gson()
    private val cacheFile: File by lazy {
        File(cacheDirProvider(), CACHE_FILE_NAME)
    }

    @Synchronized
    fun saveCatalog(movies: List<Movie>) {
        if (movies.isEmpty()) return
        try {
            val dir = cacheDirProvider()
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val bounded = movies
                .filter { it.id.isNotBlank() }
                .distinctBy { it.id }
                .take(MAX_PERSISTED_MOVIES)
            if (bounded.isEmpty()) return

            val envelope = CachedCatalogEnvelope(
                cachedAtMs = clockMs(),
                ttlMs = defaultTtlMs,
                movies = bounded
            )
            val payload = gson.toJson(envelope)
            val tempFile = File(dir, "$CACHE_FILE_NAME.tmp")
            tempFile.writeText(payload)
            if (!tempFile.renameTo(cacheFile)) {
                cacheFile.writeText(payload)
                tempFile.delete()
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Merges freshly fetched remote movies with any currently valid cached entries
     * without exceeding [MAX_PERSISTED_MOVIES].
     */
    @Synchronized
    fun mergeAndSaveCatalog(newMovies: List<Movie>) {
        if (newMovies.isEmpty()) return
        val merged = linkedMapOf<String, Movie>()
        newMovies.filter { it.id.isNotBlank() }.forEach { movie ->
            merged[movie.id] = movie
        }
        getCachedCatalog(allowExpired = false)?.forEach { existing ->
            if (existing.id.isNotBlank() && existing.id !in merged) {
                merged[existing.id] = existing
            }
        }
        saveCatalog(merged.values.toList())
    }

    @Synchronized
    fun getCachedCatalog(allowExpired: Boolean = false): List<Movie>? {
        val envelope = readEnvelope() ?: return null
        if (!allowExpired && !isEnvelopeValid(envelope)) {
            invalidateCache()
            return null
        }
        val clean = envelope.movies.filter { it.id.isNotBlank() }
        return clean.takeIf { it.isNotEmpty() }
    }

    @Synchronized
    fun isCacheValid(): Boolean {
        val envelope = readEnvelope() ?: return false
        return isEnvelopeValid(envelope)
    }

    @Synchronized
    fun invalidateCache() {
        try {
            if (cacheFile.exists()) {
                cacheFile.delete()
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun pruneOldCache(maxAgeMs: Long = DEFAULT_MAX_AGE_MS) {
        try {
            if (!cacheFile.exists()) return
            val envelope = readEnvelope()
            if (envelope == null) {
                cacheFile.delete()
                return
            }
            val now = clockMs()
            val age = now - envelope.cachedAtMs
            if (age > maxAgeMs || age < -CLOCK_SKEW_TOLERANCE_MS) {
                cacheFile.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun readEnvelope(): CachedCatalogEnvelope? {
        return try {
            if (!cacheFile.exists()) return null
            val json = cacheFile.readText()
            if (json.isBlank()) {
                cacheFile.delete()
                return null
            }
            val parsed = gson.fromJson(json, CachedCatalogEnvelope::class.java)
            @Suppress("SENSELESS_COMPARISON")
            if (parsed == null || parsed.movies == null) {
                cacheFile.delete()
                return null
            }
            parsed
        } catch (_: Exception) {
            try {
                cacheFile.delete()
            } catch (_: Exception) {
            }
            null
        }
    }

    private fun isEnvelopeValid(envelope: CachedCatalogEnvelope): Boolean {
        if (envelope.ttlMs <= 0L) return false
        val elapsed = clockMs() - envelope.cachedAtMs
        return elapsed in -CLOCK_SKEW_TOLERANCE_MS until envelope.ttlMs
    }

    companion object {
        const val DEFAULT_TTL_MS: Long = 24 * 60 * 60 * 1000L // 24 hours
        const val DEFAULT_MAX_AGE_MS: Long = 7 * 24 * 60 * 60 * 1000L // 7 days
        const val MAX_PERSISTED_MOVIES: Int = 300
        private const val CLOCK_SKEW_TOLERANCE_MS: Long = 60_000L
        private const val CACHE_FILE_NAME = "openstream_catalog_cache.json"
    }
}

/**
 * Thread-safe bounded in-memory LRU cache with zero Android runtime dependency
 * so it can be deterministically verified in pure JVM unit tests.
 */
class BoundedLruCache<K, V>(
    val maxEntries: Int
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    operator fun get(key: K): V? = map[key]

    @Synchronized
    operator fun set(key: K, value: V) {
        map[key] = value
    }

    @Synchronized
    fun containsKey(key: K): Boolean = map.containsKey(key)

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun clear() {
        map.clear()
    }
}
