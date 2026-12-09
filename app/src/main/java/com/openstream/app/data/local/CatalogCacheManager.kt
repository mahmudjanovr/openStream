package com.openstream.app.data.local

import android.content.Context
import com.google.gson.Gson
import com.openstream.app.domain.model.Movie
import java.io.File

data class CachedCatalogEnvelope(
    val cachedAtMs: Long = System.currentTimeMillis(),
    val ttlMs: Long = 24 * 60 * 60 * 1000L, // 24 hours default TTL
    val movies: List<Movie> = emptyList()
)

class CatalogCacheManager(
    private val context: Context,
    private val defaultTtlMs: Long = 24 * 60 * 60 * 1000L
) {
    private val gson = Gson()
    private val cacheFile: File by lazy {
        File(context.cacheDir, "openstream_catalog_cache.json")
    }

    @Synchronized
    fun saveCatalog(movies: List<Movie>) {
        try {
            val envelope = CachedCatalogEnvelope(
                cachedAtMs = System.currentTimeMillis(),
                ttlMs = defaultTtlMs,
                movies = movies
            )
            cacheFile.writeText(gson.toJson(envelope))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun getCachedCatalog(): List<Movie>? {
        return try {
            if (!cacheFile.exists()) return null
            val json = cacheFile.readText()
            val envelope = gson.fromJson(json, CachedCatalogEnvelope::class.java) ?: return null
            envelope.movies.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun isCacheValid(): Boolean {
        return try {
            if (!cacheFile.exists()) return false
            val json = cacheFile.readText()
            val envelope = gson.fromJson(json, CachedCatalogEnvelope::class.java) ?: return false
            val elapsed = System.currentTimeMillis() - envelope.cachedAtMs
            elapsed < envelope.ttlMs
        } catch (_: Exception) {
            false
        }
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
    fun pruneOldCache(maxAgeMs: Long = 7 * 24 * 60 * 60 * 1000L) {
        try {
            if (cacheFile.exists()) {
                val age = System.currentTimeMillis() - cacheFile.lastModified()
                if (age > maxAgeMs) {
                    cacheFile.delete()
                }
            }
        } catch (_: Exception) {
        }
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
