package com.pottyfi.app.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import coil.request.ImageRequest
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.data.LibrarySnapshot
import com.pottyfi.shared.data.LibraryUiState
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SubsonicException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LibraryViewModel : ViewModel() {

    private val repository = ServiceLocator.musicRepository
    private val player = ServiceLocator.playerConnection
    private val libraryCache = ServiceLocator.libraryCacheStore
    private val recentPlays = ServiceLocator.recentPlaysStore

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var lastSuccessfulLoad = 0L

    init {
        showCachedImmediately()
        rebuildArtworkUrls()
        refresh()

        // Reconnect automatically when the network comes back (e.g. Tailscale connecting)
        // instead of leaving a stale "offline" screen until the app is restarted.
        viewModelScope.launch {
            ServiceLocator.networkMonitor.networkChanges
                .drop(1)
                .collect { refresh() }
        }

        // The history is local, so this row is filled in before the Pi has answered and
        // keeps working when it never does.
        viewModelScope.launch {
            recentPlays.recent.collect { played ->
                val songs = played.map { it.song }
                _state.update { it.copy(recentSongs = songs) }
                rebuildArtworkUrls()
            }
        }
        viewModelScope.launch {
            recentPlays.recentPlaylists.collect { played ->
                _state.update {
                    it.copy(
                        recentPlaylistIds = played.map { row -> row.id },
                        playlistPlayCounts = played.associate { row -> row.id to row.playCount },
                    )
                }
            }
        }
    }

    /**
     * Called when the app returns to the foreground. Only actually refetches if we are
     * offline or the data has gone stale, so tab-switching stays instant.
     */
    fun refreshIfStale() {
        val state = _state.value
        val stale = System.currentTimeMillis() - lastSuccessfulLoad > STALE_AFTER_MS
        if (state.offline || !state.hasContent || stale) refresh()
    }

    /**
     * Paint the last known library before touching the network. The Pi takes seconds to
     * answer, and there is no reason to stare at a blank screen for that when we already
     * know what was there last time — the refresh lands underneath.
     */
    private fun showCachedImmediately() {
        val snapshot = libraryCache.loadLibrary() ?: return
        _state.update {
            it.copy(
                loading = false,
                playlists = snapshot.playlists,
                newestAlbums = snapshot.newestAlbums,
                recentAlbums = snapshot.recentAlbums,
                playlistCoverIds = snapshot.playlistCoverIds,
                playlistCoverCounts = snapshot.playlistCoverCounts,
                playlistCoverStamps = snapshot.playlistCoverStamps,
            )
        }
    }

    fun onPlaylistQueryChange(query: String) =
        _state.update { it.copy(playlistQuery = query) }

    /** Tapping a history entry picks the queue up from that song onward. */
    fun playRecent(song: Song) {
        val songs = _state.value.recentSongs
        val index = songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
        player.play(songs, startIndex = index)
    }

    fun refresh(pullToRefresh: Boolean = false) {
        _state.update {
            // Only show the blocking spinner when there is genuinely nothing to look at.
            it.copy(
                loading = !it.hasContent && !pullToRefresh,
                refreshing = pullToRefresh,
                error = null,
            )
        }

        viewModelScope.launch {
            val playlistsDeferred = async { repository.playlists() }
            // "Recently added" asks the Pi, not Subsonic. getAlbumList2(type=newest)
            // orders albums by their own created_at, which never moves after the album
            // first appears - so fifteen OCTANE tracks added in November stayed hidden
            // behind an album stamped June. The Pi orders by newest track instead.
            val justAddedDeferred = async { ServiceLocator.pottyFiApiClient.recentAlbums(24) }
            val newestDeferred = async { repository.albums(type = "newest", size = 24) }
            val recentDeferred = async { repository.albums(type = "recent", size = 24) }
            // Every album name, to tell download-made playlists from hand-made ones.
            // Paged, because Subsonic caps getAlbumList2 at 500 per request and the
            // library has more than that: a single call returned the alphabetically
            // first 500 only, which silently excluded OCTANE, The eminem show and
            // WE DON'T TRUST YOU - the exact three this is meant to catch.
            val allAlbumsDeferred = async { allAlbums() }
            val artistsDeferred = async { repository.artists() }

            val playlists = playlistsDeferred.await()
            val justAdded = justAddedDeferred.await()
            val allAlbums = allAlbumsDeferred.await()
            val freshArtists = artistsDeferred.await()
            val newest = newestDeferred.await()
            val recent = recentDeferred.await()

            if (playlists.isFailure) {
                // Server unreachable. Whatever showCachedImmediately() painted stays put;
                // just flag it so the banner appears.
                val error = playlists.exceptionOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        offline = true,
                        error = if (it.hasContent) {
                            null
                        } else {
                            (error as? SubsonicException)?.failure?.message
                                ?: error?.message
                                ?: "Couldn't reach the server"
                        },
                    )
                }
                return@launch
            }

            val freshPlaylists = playlists.getOrDefault(emptyList())
            _state.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    offline = false,
                    playlists = freshPlaylists,
                    // Fall back to the Subsonic list if the Pi could not answer, so an
                    // unreachable service degrades to the old ordering rather than an
                    // empty row.
                    newestAlbums = justAdded.getOrNull()?.takeIf { albums -> albums.isNotEmpty() }
                        ?: newest.getOrDefault(emptyList()),
                    recentAlbums = recent.getOrDefault(emptyList()),
                    // Keep the previous set if the paged fetch came back empty, so a
                    // failed call does not collapse Albums back into Playlists.
                    // Keep the previous lists if the paged fetch came back empty, so a
                    // failed call does not blank the Albums tab.
                    allAlbums = allAlbums.ifEmpty { it.allAlbums },
                    albumNames = allAlbums
                        .mapTo(mutableSetOf()) { a -> a.name.trim().lowercase() }
                        .ifEmpty { it.albumNames },
                    // Keep the old list on failure, same reasoning as albumNames:
                    // a dropped call should not empty the Artists tab.
                    artists = freshArtists.getOrNull()?.takeIf { a -> a.isNotEmpty() }
                        ?: it.artists,
                    error = null,
                )
            }
            lastSuccessfulLoad = System.currentTimeMillis()
            rebuildArtworkUrls()
            save()
            loadPlaylistCovers(freshPlaylists)
        }
    }

    /**
     * Every album name in the library, lowercased, fetched a page at a time.
     *
     * Subsonic caps getAlbumList2 at 500 results, so with 881 albums one call returns
     * the alphabetically first 500 and quietly drops the rest. Paging stops as soon as
     * a page comes back short, and the ceiling exists only so a server that ignores
     * the offset cannot spin this forever.
     */
    private suspend fun allAlbums(): List<Album> {
        val out = mutableListOf<Album>()
        var offset = 0
        repeat(ALBUM_PAGES) {
            val page = repository
                .albums(type = "alphabeticalByName", size = ALBUM_PAGE_SIZE, offset = offset)
                .getOrNull()
                .orEmpty()
            out += page
            if (page.size < ALBUM_PAGE_SIZE) return out
            offset += ALBUM_PAGE_SIZE
        }
        return out
    }

    /**
     * Mosaic art needs each playlist's track list, which is one request per playlist — the
     * single most expensive thing this screen does. Only fetch for playlists we have no
     * covers for yet, and for ones the server says have changed since; everything else
     * is already in the snapshot from a previous run.
     */
    private fun loadPlaylistCovers(playlists: List<Playlist>) {
        val known = _state.value.playlistCoverIds
        val knownCounts = _state.value.playlistCoverCounts
        val knownStamps = _state.value.playlistCoverStamps
        val stale = playlists.filter { playlist ->
            if (playlist.songCount == 0) return@filter false
            val covers = known[playlist.id]
            // Cached cover IDs go stale when a playlist is rewritten: the songs they
            // name are deleted and the tiles render blank forever. `changed` is the
            // signal that catches it, because it moves on every rewrite - including a
            // nightly Discover rebuild that lands on the same number of tracks, which
            // a count test cannot see. The count stays behind it for a server that
            // does not send `changed`.
            covers.isNullOrEmpty() ||
                knownCounts[playlist.id] != playlist.songCount ||
                knownStamps[playlist.id] != playlist.changed
        }
        if (stale.isEmpty()) return

        viewModelScope.launch {
            // One request per playlist is the most expensive thing this screen does, so
            // run them in small concurrent batches and paint each batch as it lands
            // rather than making the whole screen wait for all 42.
            for (batch in stale.chunked(COVER_FETCH_CONCURRENCY)) {
                val fetched = batch.map { playlist ->
                    async {
                        val full = repository.playlist(playlist.id).getOrNull()
                            ?: return@async null
                        // Every song carries its own coverArt id, so an album's tracks
                        // give four distinct ids that all render the same picture - a
                        // mosaic of one cover repeated four times. When the whole
                        // playlist is one record, show that record's art once.
                        val albumIds = full.entries.mapNotNull { it.albumId }.distinct()
                        val coverIds = if (albumIds.size == 1 && full.entries.isNotEmpty()) {
                            listOf(albumIds.first())
                        } else {
                            full.entries
                                .mapNotNull { it.coverArt ?: it.albumId }
                                .distinct()
                                // Exactly what the mosaic draws: the first four, in
                                // playlist order. Caching a wider pool only guaranteed
                                // cache misses.
                                .take(4)
                        }
                        if (coverIds.isEmpty()) null
                        else CoverFetch(playlist.id, coverIds, playlist.songCount, playlist.changed)
                    }
                }.awaitAll().filterNotNull()

                if (fetched.isEmpty()) continue
                _state.update { current ->
                    current.copy(
                        playlistCoverIds = current.playlistCoverIds +
                            fetched.associate { it.id to it.coverIds },
                        playlistCoverCounts = current.playlistCoverCounts +
                            fetched.associate { it.id to it.songCount },
                        playlistCoverStamps = current.playlistCoverStamps +
                            fetched.mapNotNull { f -> f.changed?.let { f.id to it } },
                    )
                }
                rebuildArtworkUrls()
            }
            save()
        }
    }

    /**
     * Turns cached cover-art IDs into URLs for whichever host is currently answering.
     *
     * Cheap: no network, just URL construction. Doing it on every load is what keeps art
     * working when the app switches between the LAN and Tailscale addresses.
     */
    private fun rebuildArtworkUrls() {
        viewModelScope.launch {
            val current = _state.value

            val albumUrls = (current.newestAlbums + current.recentAlbums + current.allAlbums)
                .distinctBy { it.id }
                .mapNotNull { album ->
                    repository.coverArtUrl(album.coverArt ?: album.id, 400)?.let { album.id to it }
                }
                .toMap()

            // Artists share the same map; ids never collide across types. Navidrome
            // serves artist art as "ar-<id>_0" through getCoverArt, so these resolve
            // the same way album covers do.
            val artistUrls = current.artists
                .distinctBy { it.id }
                .mapNotNull { artist ->
                    val art = artist.coverArt ?: artist.id
                    repository.coverArtUrl(art, 300)?.let { artist.id to it }
                }
                .toMap()

            // Songs are keyed by song id in the same map; ids never collide across types.
            val songUrls = current.recentSongs
                .distinctBy { it.id }
                .mapNotNull { song ->
                    val art = song.coverArt ?: song.albumId ?: return@mapNotNull null
                    repository.coverArtUrl(art, 400)?.let { song.id to it }
                }
                .toMap()

            // take(4) matches what PlaylistMosaic draws. Snapshots written before the
            // mosaic was pinned still hold 16 ids each; trimming here means those work
            // correctly now rather than once their playlist next changes.
            val playlistUrls = current.playlistCoverIds.mapValues { (_, ids) ->
                ids.take(4).mapNotNull { repository.coverArtUrl(it, 200) }
            }

            _state.update {
                it.copy(
                    artworkUrls = albumUrls + songUrls + artistUrls,
                    playlistCovers = playlistUrls,
                )
            }
            // Artist art is deliberately NOT warmed: 544 of them would be 544 requests
            // on every load, and the grid only ever shows a dozen at a time. Coil
            // fetches those as they scroll in.
            warmArtworkCache(playlistUrls.values.flatten() + albumUrls.values + songUrls.values)
        }
    }

    /**
     * Pull artwork into Coil's disk cache before anything asks to draw it.
     *
     * Coil only fetches when a composable requests an image, so every tile used to hit
     * the network the first time it scrolled into view. These are keyed by cover-art id
     * (see CoverArtKeyer), so a warmed image is reused across hosts and survives going
     * offline; enqueue() is fire-and-forget and never blocks the UI.
     */
    private fun warmArtworkCache(urls: Collection<String>) {
        val context = ServiceLocator.appContext
        val loader = context.imageLoader
        urls.distinct().take(MAX_WARMED).forEach { url ->
            loader.enqueue(ImageRequest.Builder(context).data(url).build())
        }
    }

    /** Playlist covers arrive after the main save, so persist the merged picture. */
    private fun save() {
        val current = _state.value
        libraryCache.saveLibrary(
            LibrarySnapshot(
                playlists = current.playlists,
                newestAlbums = current.newestAlbums,
                recentAlbums = current.recentAlbums,
                playlistCoverIds = current.playlistCoverIds,
                playlistCoverCounts = current.playlistCoverCounts,
                playlistCoverStamps = current.playlistCoverStamps,
            )
        )
    }

    private companion object {
        const val STALE_AFTER_MS = 60_000L
        /** Playlist track lists fetched at once. The Pi is small; six is plenty. */
        const val COVER_FETCH_CONCURRENCY = 6
        /**
         * Ceiling on pre-warming, so opening the library never floods the network.
         *
         * Four covers per playlist puts the whole library inside this, which is the
         * point - a warm set smaller than what the screen draws caches nothing useful.
         * After the first run these are disk hits, so the cost is paid once.
         */
        const val MAX_WARMED = 240
        /** Subsonic's own ceiling for getAlbumList2; asking for more is ignored. */
        const val ALBUM_PAGE_SIZE = 500
        /** 5 pages = 2500 albums. A stop so a server ignoring offset cannot loop. */
        const val ALBUM_PAGES = 5
    }

    fun playAlbum(album: Album) {
        viewModelScope.launch {
            val full = repository.album(album.id).getOrElse { error ->
                _state.update { it.copy(error = error.message) }
                return@launch
            }
            player.play(full.songs)
        }
    }

    fun playPlaylist(playlist: Playlist) {
        viewModelScope.launch {
            val full = repository.playlist(playlist.id).getOrElse { error ->
                _state.update { it.copy(error = error.message) }
                return@launch
            }
            player.play(full.entries)
        }
    }
}

/** One playlist's mosaic art, plus what it was read at so staleness can be judged. */
private data class CoverFetch(
    val id: String,
    val coverIds: List<String>,
    val songCount: Int,
    val changed: String?,
)
