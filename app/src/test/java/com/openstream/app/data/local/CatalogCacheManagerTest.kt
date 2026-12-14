package com.openstream.app.data.local

import com.openstream.app.domain.model.Movie
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CatalogCacheManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val sampleMovies = listOf(
        Movie(
            id = "tvmaze_101",
            title = "Test Metropolis Series",
            director = "Fritz Lang",
            year = 1927,
            durationMinutes = 153,
            genre = "Sci-Fi",
            synopsis = "Futuristic city.",
            posterUrl = "",
            backdropUrl = "",
            heroImageUrl = "",
            isPublicDomain = true,
            rating = "NR",
            country = "Germany"
        )
    )

    @Test
    fun cachedEnvelope_validWithinTtl() {
        val envelope = CachedCatalogEnvelope(
            cachedAtMs = System.currentTimeMillis() - 1000L,
            ttlMs = 60_000L, // 1 minute
            movies = sampleMovies
        )
        val elapsed = System.currentTimeMillis() - envelope.cachedAtMs
        assertTrue(elapsed < envelope.ttlMs)
        assertEquals(1, envelope.movies.size)
        assertEquals("Test Metropolis Series", envelope.movies.first().title)
    }

    @Test
    fun cachedEnvelope_expiredWhenTtlExceeded() {
        val expiredEnvelope = CachedCatalogEnvelope(
            cachedAtMs = System.currentTimeMillis() - 120_000L, // 2 minutes ago
            ttlMs = 60_000L, // 1 minute TTL
            movies = sampleMovies
        )
        val elapsed = System.currentTimeMillis() - expiredEnvelope.cachedAtMs
        assertTrue("Cache should be expired", elapsed >= expiredEnvelope.ttlMs)
    }

    @Test
    fun saveAndGetCachedCatalog_persistsToDiskAndExpiresAfterTtl() {
        var nowMs = 10_000L
        val manager = CatalogCacheManager(
            cacheDir = tempFolder.root,
            defaultTtlMs = 60_000L,
            clockMs = { nowMs }
        )

        assertFalse(manager.isCacheValid())
        assertNull(manager.getCachedCatalog())

        manager.saveCatalog(sampleMovies)
        assertTrue(manager.isCacheValid())

        val loaded = manager.getCachedCatalog()
        assertNotNull(loaded)
        assertEquals(listOf("tvmaze_101"), loaded!!.map { it.id })

        // Advance clock past TTL -> must expire and return null
        nowMs += 61_000L
        assertFalse(manager.isCacheValid())
        assertNull(manager.getCachedCatalog())
    }

    @Test
    fun invalidateCache_andCorruptJson_recoverCleanly() {
        val manager = CatalogCacheManager(
            cacheDir = tempFolder.root,
            defaultTtlMs = 60_000L,
            clockMs = { 50_000L }
        )

        manager.saveCatalog(sampleMovies)
        assertTrue(manager.isCacheValid())

        manager.invalidateCache()
        assertFalse(manager.isCacheValid())
        assertNull(manager.getCachedCatalog())

        // Write corrupt JSON directly to cache file
        val cacheFile = File(tempFolder.root, "openstream_catalog_cache.json")
        cacheFile.writeText("{corrupt_json_payload")

        assertFalse(manager.isCacheValid())
        assertNull(manager.getCachedCatalog())
        assertFalse("Corrupt cache file should be cleaned up", cacheFile.exists())
    }

    @Test
    fun mergeAndSaveCatalog_deduplicatesAndPreservesExistingValidEntries() {
        var nowMs = 100_000L
        val manager = CatalogCacheManager(
            cacheDir = tempFolder.root,
            defaultTtlMs = 60_000L,
            clockMs = { nowMs }
        )

        manager.mergeAndSaveCatalog(sampleMovies)
        nowMs += 5_000L
        val second = Movie(id = "tmdb_movie_202", title = "Second Film", year = 2025)
        manager.mergeAndSaveCatalog(listOf(second))

        val merged = manager.getCachedCatalog()
        assertNotNull(merged)
        assertEquals(setOf("tvmaze_101", "tmdb_movie_202"), merged!!.map { it.id }.toSet())
    }

    @Test
    fun pruneOldCache_deletesCacheOlderThanMaxAge() {
        var nowMs = 1_000_000L
        val manager = CatalogCacheManager(
            cacheDir = tempFolder.root,
            defaultTtlMs = 10 * 24 * 60 * 60 * 1000L,
            clockMs = { nowMs }
        )

        manager.saveCatalog(sampleMovies)
        val cacheFile = File(tempFolder.root, "openstream_catalog_cache.json")
        assertTrue(cacheFile.exists())

        nowMs += 8 * 24 * 60 * 60 * 1000L // 8 days later
        manager.pruneOldCache(maxAgeMs = 7 * 24 * 60 * 60 * 1000L)
        assertFalse(cacheFile.exists())
    }
}
