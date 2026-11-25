package com.pottyfi.app.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.app.data.settings.PinnedStore
import com.pottyfi.app.data.settings.SettingsStore
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** Progress of an in-flight pin, for the button that started it. */
data class PinProgress(
    val collectionKey: String,
    val done: Int,
    val total: Int,
) {
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
}

/**
 * Downloads songs into the pinned cache so they play with no server at all, and warms
 * the LRU cache with tracks that are about to play.
 */
class OfflineManager(
    private val context: Context,
    private val repository: MusicRepository,
    private val settingsStore: SettingsStore,
    private val pinnedStore: PinnedStore,
    private val okHttpClient: OkHttpClient,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val pinnedSongIds: StateFlow<Set<String>> get() = pinnedStore.songIds
    val pinnedCollections: StateFlow<Set<String>> get() = pinnedStore.collections

    private val _pinProgress = MutableStateFlow<PinProgress?>(null)
    val pinProgress: StateFlow<PinProgress?> = _pinProgress.asStateFlow()

    private var pinJob: Job? = null
    private var preloadJob: Job? = null

    // Built once: newBuilder() shares the connection pool, but there is no reason to
    // make a client per download. Guarded for the same reason as playback — a pinned
    // song is the worst place to cache an error body, since the pinned cache never
    // evicts and nothing would ever replace it.
    private val guardedClient by lazy { MediaHttp.guarded(okHttpClient) }

    private val httpFactory get() = OkHttpDataSource.Factory(guardedClient)

    fun isPinned(collectionKey: String) = collectionKey in pinnedStore.collections.value

    /**
     * Downloads every song in a collection into permanent offline storage.
     * Songs already held are skipped, so re-pinning after adding tracks is cheap.
     */
    fun pin(collectionKey: String, songs: List<Song>) {
        if (songs.isEmpty()) return
        pinJob?.cancel()
        pinJob = scope.launch {
            _pinProgress.value = PinProgress(collectionKey, 0, songs.size)
            var done = 0
            var failures = 0
            for (song in songs) {
                val ok = download(song, MediaCache.pinned(context))
                if (ok) pinnedStore.addSong(song.id) else failures++
                done++
                _pinProgress.value = PinProgress(collectionKey, done, songs.size)
            }
            // Only claim the collection is offline if everything actually landed.
            if (failures == 0) pinnedStore.addCollection(collectionKey)
            _pinProgress.value = null
            Log.i(TAG, "Pinned $collectionKey: ${songs.size - failures}/${songs.size}")
        }
    }

    fun unpin(collectionKey: String, songs: List<Song>) {
        pinJob?.cancel()
        pinJob = scope.launch {
            val cache = MediaCache.pinned(context)
            songs.forEach { song ->
                runCatching {
                    cache.getCachedSpans(song.id).forEach { span -> cache.removeSpan(span) }
                }
                pinnedStore.removeSong(song.id)
            }
            pinnedStore.removeCollection(collectionKey)
            _pinProgress.value = null
        }
    }

    /**
     * Warms the LRU cache with the next few tracks so a skip is instant and a brief
     * network drop doesn't cause a stall.
     */
    fun preload(upcoming: List<Song>) {
        preloadJob?.cancel()
        if (upcoming.isEmpty()) return
        preloadJob = scope.launch {
            val cache = MediaCache.recent(context, settingsStore.settings.value.maxCacheBytes)
            upcoming.take(PRELOAD_COUNT).forEach { song -> download(song, cache) }
        }
    }

    fun cancelPin() {
        pinJob?.cancel()
        _pinProgress.value = null
    }

    private suspend fun download(
        song: Song,
        cache: androidx.media3.datasource.cache.Cache,
    ): Boolean = withContext(Dispatchers.IO) {
        // Already complete? Nothing to do.
        if (cache.getCachedBytes(song.id, 0, Long.MAX_VALUE) > 0 &&
            cache.isCached(song.id, 0, cache.getContentMetadata(song.id).get("exo_len", Long.MIN_VALUE))
        ) {
            return@withContext true
        }

        val url = repository.streamUrl(song.id).getOrNull() ?: return@withContext false
        val dataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setCacheKeyFactory(MediaCache.KEY_FACTORY)
            .createDataSource()

        val spec = DataSpec.Builder()
            .setUri(Uri.parse(url))
            .setKey(song.id)
            .build()

        runCatching {
            CacheWriter(dataSource, spec, null, null).cache()
        }.onFailure { error ->
            Log.w(TAG, "Couldn't cache ${song.title}: ${error.message}")
        }.isSuccess
    }

    private companion object {
        const val TAG = "OfflineManager"
        /**
         * How many upcoming tracks to pull into the cache ahead of the playhead. They are
         * fetched one at a time, so this buys resilience against a network drop or a busy
         * Pi without flooding either.
         */
        const val PRELOAD_COUNT = 5
    }
}
