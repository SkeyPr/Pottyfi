package com.pottyfi.app.playback

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Two caches, deliberately separate:
 *
 *  - [recent] is the LRU scratch cache. Anything you play lands here and is evicted
 *    automatically once the size limit is hit.
 *  - [pinned] holds what you explicitly saved for offline. It has *no* evictor, so the
 *    LRU can never throw away a playlist you pinned for a flight.
 *
 * Reads chain pinned -> recent -> network, so a pinned song never touches the network.
 */
object MediaCache {

    /**
     * Stream URLs carry a fresh random salt on every request, so the URL is useless as a
     * cache key — the same song would look like a new resource every time. The Subsonic
     * song id is the stable identity.
     */
    val KEY_FACTORY = CacheKeyFactory { dataSpec ->
        dataSpec.key
            ?: dataSpec.uri.getQueryParameter("id")
            ?: dataSpec.uri.toString()
    }

    private var recentCache: SimpleCache? = null
    private var pinnedCache: SimpleCache? = null

    @Synchronized
    fun recent(context: Context, maxBytes: Long): SimpleCache =
        recentCache ?: SimpleCache(
            File(context.cacheDir, "media"),
            // 0 means unlimited — swap in an evictor that never evicts.
            if (maxBytes > 0) LeastRecentlyUsedCacheEvictor(maxBytes) else NoOpCacheEvictor(),
            StandaloneDatabaseProvider(context),
        ).also { recentCache = it }

    @Synchronized
    fun pinned(context: Context): SimpleCache =
        pinnedCache ?: SimpleCache(
            // filesDir, not cacheDir: the system may wipe cacheDir under storage pressure,
            // and pinned music is supposed to survive that.
            File(context.filesDir, "offline"),
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(context),
        ).also { pinnedCache = it }

    fun recentBytes(): Long = recentCache?.cacheSpace ?: 0L
    fun pinnedBytes(): Long = pinnedCache?.cacheSpace ?: 0L

    /** Drops everything in the LRU cache. Pinned music is untouched. */
    @Synchronized
    fun clearRecent() {
        val cache = recentCache ?: return
        cache.keys.toList().forEach { key ->
            cache.getCachedSpans(key).forEach { span -> runCatching { cache.removeSpan(span) } }
        }
    }
}
