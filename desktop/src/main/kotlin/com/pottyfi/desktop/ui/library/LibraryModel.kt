package com.pottyfi.desktop.ui.library

import com.pottyfi.desktop.DesktopServices
import com.pottyfi.shared.data.LibrarySnapshot
import com.pottyfi.shared.data.LibraryUiState
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SubsonicException
import com.pottyfi.shared.subsonic.SharedLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which section of the library is on screen. */
enum class LibraryTab(val label: String) {
    Playlists("Playlists"),
    Albums("Albums"),
    Artists("Artists"),
}

/**
 * Loads the library and holds what the screen shows.
 *
 * All the deriving - one Drake instead of five, singles kept out of Albums, recency
 * beating the alphabet - lives in [LibraryUiState] in :shared, shared with the phone.
 * What is here is only the fetching and caching around it.
 */
class LibraryModel(private val scope: CoroutineScope) {

    private val repository = DesktopServices.repository
    private val player = DesktopServices.player
    private val libraryCache = DesktopServices.libraryCache
    private val recentPlays = DesktopServices.recentPlays
    private val artistImages = DesktopServices.artistImages

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private val _tab = MutableStateFlow(LibraryTab.Playlists)
    val tab: StateFlow<LibraryTab> = _tab.asStateFlow()

    /** Artist name (lowercased) to photo URL, filled in as the grid scrolls. */
    private val _artistPhotos = MutableStateFlow<Map<String, String>>(emptyMap())
    val artistPhotos: StateFlow<Map<String, String>> = _artistPhotos.asStateFlow()

    private var lastSuccessfulLoad = 0L

    init {
        showCachedImmediately()
        rebuildArtworkUrls()
        refresh()

        // The history is local, so these rows are filled in before the Pi has answered
        // and keep working when it never does.
        scope.launch {
            recentPlays.recent.collect { played ->
                _state.update { it.copy(recentSongs = played.map { row -> row.song }) }
                rebuildArtworkUrls()
            }
        }
        scope.launch {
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

    fun selectTab(tab: LibraryTab) {
        _tab.value = tab
    }

    fun onQueryChange(query: String) = _state.update { it.copy(playlistQuery = query) }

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

    fun refresh() {
        _state.update {
            it.copy(loading = !it.hasContent, refreshing = it.hasContent, error = null)
        }

        scope.launch {
            val playlistsDeferred = async { repository.playlists() }
            // "Recently added" asks the Pi, not Subsonic. getAlbumList2(type=newest)
            // orders by the album's own created_at, which never moves after it first
            // appears - so fifteen OCTANE tracks added in November stayed hidden
            // behind an album stamped June. The Pi orders by newest track instead.
            val justAddedDeferred = async { DesktopServices.pottyFiApi.recentAlbums(24) }
            val newestDeferred = async { repository.albums(type = "newest", size = 24) }
            val recentDeferred = async { repository.albums(type = "recent", size = 24) }
            val allAlbumsDeferred = async { allAlbums() }
            val artistsDeferred = async { repository.artists() }

            val playlists = playlistsDeferred.await()
            val justAdded = justAddedDeferred.await()
            val allAlbums = allAlbumsDeferred.await()
            val freshArtists = artistsDeferred.await()
            val newest = newestDeferred.await()
            val recent = recentDeferred.await()

            if (playlists.isFailure) {
                val error = playlists.exceptionOrNull()
                _state.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        offline = true,
                        error = if (it.hasContent) null else {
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
                    // Fall back to the Subsonic list when the Pi cannot answer, so an
                    // unreachable service degrades to the old ordering rather than an
                    // empty row.
                    newestAlbums = justAdded.getOrNull()?.takeIf { albums -> albums.isNotEmpty() }
                        ?: newest.getOrDefault(emptyList()),
                    recentAlbums = recent.getOrDefault(emptyList()),
                    // Keep the previous lists if a fetch came back empty, so a dropped
                    // call does not collapse Albums or Artists into nothing.
                    allAlbums = allAlbums.ifEmpty { it.allAlbums },
                    albumNames = allAlbums
                        .mapTo(mutableSetOf()) { a -> a.name.trim().lowercase() }
                        .ifEmpty { it.albumNames },
                    artists = freshArtists.getOrNull()?.takeIf { a -> a.isNotEmpty() } ?: it.artists,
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
     * Every album, fetched a page at a time.
     *
     * Subsonic caps getAlbumList2 at 500 results, so with 881 albums one call returns
     * the alphabetically first 500 and quietly drops the rest - which silently excluded
     * OCTANE, The eminem show and WE DON'T TRUST YOU, the exact records the album-name
     * set exists to recognise.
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
     * Mosaic art needs each playlist's track list, one request each - the most expensive
     * thing this screen does. Only fetch for playlists with no covers yet and for ones
     * the server says have changed since.
     */
    private fun loadPlaylistCovers(playlists: List<Playlist>) {
        val known = _state.value.playlistCoverIds
        val knownCounts = _state.value.playlistCoverCounts
        val knownStamps = _state.value.playlistCoverStamps
        val stale = playlists.filter { playlist ->
            if (playlist.songCount == 0) return@filter false
            // Cached cover IDs go stale when a playlist is rewritten: the songs they
            // name are deleted and the tiles render blank forever. `changed` catches a
            // nightly rebuild that lands on the same number of tracks, which a count
            // test cannot see; the count stays behind it for a server that omits it.
            known[playlist.id].isNullOrEmpty() ||
                knownCounts[playlist.id] != playlist.songCount ||
                knownStamps[playlist.id] != playlist.changed
        }
        if (stale.isEmpty()) return

        scope.launch {
            for (batch in stale.chunked(COVER_FETCH_CONCURRENCY)) {
                val fetched = batch.map { playlist ->
                    async {
                        val full = repository.playlist(playlist.id).getOrNull() ?: return@async null
                        // Every song carries its own coverArt id, so an album's tracks
                        // give four ids that all render the same picture - a mosaic of
                        // one cover repeated. When the whole playlist is one record,
                        // show that record's art once.
                        val albumIds = full.entries.mapNotNull { it.albumId }.distinct()
                        val coverIds = if (albumIds.size == 1 && full.entries.isNotEmpty()) {
                            listOf(albumIds.first())
                        } else {
                            full.entries.mapNotNull { it.coverArt ?: it.albumId }.distinct().take(4)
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
     * Turns cover-art IDs into URLs for whichever host is currently answering.
     *
     * Cheap: no network, just URL construction. Doing it on every load is what keeps art
     * working when the client switches between the LAN and Tailscale addresses.
     */
    private fun rebuildArtworkUrls() {
        scope.launch {
            val current = _state.value

            val albumUrls = (current.newestAlbums + current.recentAlbums + current.allAlbums)
                .distinctBy { it.id }
                .mapNotNull { album ->
                    repository.coverArtUrl(album.coverArt ?: album.id, 400)?.let { album.id to it }
                }
                .toMap()

            val songUrls = current.recentSongs
                .distinctBy { it.id }
                .mapNotNull { song ->
                    val art = song.coverArt ?: song.albumId ?: return@mapNotNull null
                    repository.coverArtUrl(art, 400)?.let { song.id to it }
                }
                .toMap()

            // take(4) is exactly what the mosaic draws. Snapshots written before the
            // mosaic was pinned still hold 16 ids each, so trimming here makes those
            // work now rather than once their playlist next changes.
            val playlistUrls = current.playlistCoverIds.mapValues { (_, ids) ->
                ids.take(4).mapNotNull { repository.coverArtUrl(it, 200) }
            }

            _state.update {
                it.copy(artworkUrls = albumUrls + songUrls, playlistCovers = playlistUrls)
            }
        }
    }

    /**
     * Fetch one artist's photograph, if it has not been looked up already.
     *
     * Called by the grid as cells appear rather than for the whole list: there are 544
     * artists and the grid shows a dozen. Navidrome's own artist art is a 546-byte
     * Last.fm placeholder star for nearly all of them, so these come from Deezer.
     */
    fun requestArtistPhoto(artist: Artist) {
        val key = artist.name.trim().lowercase()
        if (key.isEmpty() || _artistPhotos.value.containsKey(key)) return
        if (artistImages.isResolved(key)) {
            artistImages.cached(artist.name)?.let { url ->
                _artistPhotos.update { it + (key to url) }
            }
            return
        }
        scope.launch {
            SharedLog.d("ArtistPhotos", "looking up ${artist.name}")
            val url = artistImages.resolve(artist.name)
            SharedLog.d("ArtistPhotos", "${artist.name} -> ${url ?: "none"}")
            url ?: return@launch
            _artistPhotos.update { it + (key to url) }
        }
    }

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

    fun playAlbum(album: Album) {
        scope.launch {
            val full = repository.album(album.id).getOrElse { error ->
                _state.update { it.copy(error = error.message) }
                return@launch
            }
            player.play(full.songs)
        }
    }

    fun playPlaylist(playlist: Playlist) {
        scope.launch {
            val full = repository.playlist(playlist.id).getOrElse { error ->
                _state.update { it.copy(error = error.message) }
                return@launch
            }
            player.play(full.entries)
            recentPlays.recordPlaylist(playlist.id, playlist.name)
        }
    }

    /**
     * Everything this artist appears on, not just the records credited to them alone.
     *
     * Navidrome indexes the artist tag verbatim, so no single artist row holds every
     * track Drake is on - "Drake", "Drake, 21 Savage" and "Yeat, Drake" are four
     * different rows. Matching every album whose credit mentions the name is what makes
     * one Drake behave like one Drake.
     */
    fun playArtist(artist: Artist) {
        scope.launch {
            val needle = artist.name.trim().lowercase()
            val mine = _state.value.allAlbums.filter { album ->
                (album.artist ?: "").lowercase().contains(needle)
            }
            val songs = mine.mapNotNull { repository.album(it.id).getOrNull() }.flatMap { it.songs }
            if (songs.isEmpty()) {
                _state.update { it.copy(error = "Nothing found for ${artist.name}") }
                return@launch
            }
            player.play(songs)
        }
    }

    /** Tapping a history entry picks the queue up from that song onward. */
    fun playRecent(song: Song) {
        val songs = _state.value.recentSongs
        player.play(songs, startIndex = songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0))
    }

    fun consumeError() = _state.update { it.copy(error = null) }

    private companion object {
        /** Playlist track lists fetched at once. The Pi is small; six is plenty. */
        const val COVER_FETCH_CONCURRENCY = 6
        /** Subsonic's own ceiling for getAlbumList2; asking for more is ignored. */
        const val ALBUM_PAGE_SIZE = 500
        /** 5 pages = 2500 albums. A stop so a server ignoring offset cannot loop. */
        const val ALBUM_PAGES = 5
    }
}

/** One playlist's mosaic art, plus what it was read at so staleness can be judged. */
private data class CoverFetch(
    val id: String,
    val coverIds: List<String>,
    val songCount: Int,
    val changed: String?,
)
