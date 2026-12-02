package com.pottyfi.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import coil.request.ImageRequest
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.data.CollectionSnapshot
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SubsonicException
import com.pottyfi.app.ui.playlist.AddOutcome
import com.pottyfi.app.ui.playlist.PendingAdd
import com.pottyfi.app.ui.playlist.PlaylistActions
import com.pottyfi.app.ui.playlist.toPending
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the detail screen was opened for. */
sealed class CollectionTarget {
    abstract val id: String
    abstract val title: String
    abstract val key: String

    data class PlaylistTarget(
        override val id: String,
        override val title: String,
    ) : CollectionTarget() {
        override val key: String get() = "playlist-$id"
    }

    data class AlbumTarget(
        override val id: String,
        override val title: String,
        val artist: String?,
        val coverArt: String?,
    ) : CollectionTarget() {
        override val key: String get() = "album-$id"
    }

    /**
     * Everything by one artist, their albums flattened into a single track list.
     *
     * This is how the loose singles become reachable: a track that is not on a real
     * record still belongs to somebody, and browsing by artist finds it without
     * inventing an album to put it in.
     */
    data class ArtistTarget(
        override val id: String,
        override val title: String,
    ) : CollectionTarget() {
        override val key: String get() = "artist-$id"
    }
}

data class CollectionUiState(
    val loading: Boolean = true,
    val title: String = "",
    val subtitle: String = "",
    val artworkUrl: String? = null,
    /** Per-song cover art, keyed by song id. Only a playlist needs these. */
    val songArtwork: Map<String, String> = emptyMap(),
    val songs: List<Song> = emptyList(),
    val currentSongId: String? = null,
    val offline: Boolean = false,
    val refreshing: Boolean = false,
    val pinned: Boolean = false,
    val pinFraction: Float? = null,
    val error: String? = null,
    /** Transient confirmation shown in a snackbar. */
    val message: String? = null,
    /** Set when an add would duplicate something and is waiting on the user. */
    val pendingAdd: PendingAdd? = null,
    val deleted: Boolean = false,
)

class CollectionViewModel(private val target: CollectionTarget) : ViewModel() {

    private val repository = ServiceLocator.musicRepository
    private val player = ServiceLocator.playerConnection
    private val offline = ServiceLocator.offlineManager
    private val libraryCache = ServiceLocator.libraryCacheStore

    private val _state = MutableStateFlow(CollectionUiState(title = target.title))
    val state: StateFlow<CollectionUiState> = _state.asStateFlow()

    init {
        showCachedImmediately()
        viewModelScope.launch {
            player.state.collect { playerState ->
                val currentId = playerState.queue.getOrNull(playerState.queueIndex)?.mediaId
                _state.update { it.copy(currentSongId = currentId) }
            }
        }
        viewModelScope.launch {
            offline.pinnedCollections.collect { keys ->
                _state.update { it.copy(pinned = target.key in keys) }
            }
        }
        viewModelScope.launch {
            offline.pinProgress.collect { progress ->
                _state.update {
                    it.copy(pinFraction = progress?.takeIf { p -> p.collectionKey == target.key }?.fraction)
                }
            }
        }
    }

    /** Save the whole collection for offline, or give the space back. */
    fun togglePinned() {
        val songs = _state.value.songs
        if (songs.isEmpty()) return
        if (_state.value.pinned) {
            offline.unpin(target.key, songs)
        } else {
            offline.pin(target.key, songs)
        }
    }

    fun refresh() {
        _state.update { it.copy(refreshing = true) }
        load()
    }

    /**
     * Fetch from the server every time the screen is shown, not once per ViewModel.
     *
     * This ViewModel is keyed on the collection and owned by the activity (there is no
     * nav back stack to scope it to), so it outlives the screen. Loading only in init
     * meant a playlist opened once kept that version for the life of the app: songs added
     * on the server never showed up until the app was killed.
     */
    fun onShown() = load()

    /**
     * Paint the last known version of this collection before touching the network.
     *
     * Every successful load writes a snapshot, and the covers it names are already in
     * Coil's disk cache keyed by cover-art id, so a revisit can render complete and
     * instantly. The refresh lands underneath and corrects whatever changed. Note this
     * does not set `offline` - the server has not failed, the data is just last-known.
     */
    private fun showCachedImmediately() {
        val snapshot = libraryCache.loadCollection(target.key) ?: return
        _state.update {
            it.copy(
                loading = false,
                title = snapshot.title,
                subtitle = snapshot.subtitle,
                artworkUrl = snapshot.artworkUrl,
                songs = snapshot.songs,
            )
        }
        // Rebuilt rather than taken from the snapshot: a cover URL embeds the host that
        // answered last time, and the app may be on a different one now.
        if (isPlaylist) loadSongArtwork(snapshot.songs)
    }

    private fun load() {
        viewModelScope.launch {
            when (target) {
                is CollectionTarget.PlaylistTarget -> {
                    repository.playlist(target.id).fold(
                        onSuccess = { playlist ->
                            val artwork = repository.coverArtUrl(
                                playlist.coverArt ?: playlist.entries.firstOrNull()?.coverArt
                            )
                            _state.update {
                                it.copy(
                                    loading = false,
                                    title = playlist.name,
                                    subtitle = "${playlist.songCount} songs · ${((playlist.duration ?: 0) / 60)} min",
                                    artworkUrl = artwork,
                                    songs = playlist.entries,
                                    offline = false,
                                    refreshing = false,
                                )
                            }
                            cache(
                                playlist.name,
                                "${playlist.songCount} songs \u00b7 ${((playlist.duration ?: 0) / 60)} min",
                                artwork,
                                playlist.entries,
                            )
                            loadSongArtwork(playlist.entries)
                        },
                        onFailure = ::fail,
                    )
                }

                is CollectionTarget.AlbumTarget -> {
                    repository.album(target.id).fold(
                        onSuccess = { album ->
                            val artwork = repository.coverArtUrl(album.coverArt ?: album.id)
                            _state.update {
                                it.copy(
                                    loading = false,
                                    title = album.name,
                                    subtitle = listOfNotNull(
                                        album.artist,
                                        album.year?.toString(),
                                        "${album.songCount} songs",
                                    ).joinToString(" · "),
                                    artworkUrl = artwork,
                                    songs = album.songs,
                                    offline = false,
                                    refreshing = false,
                                )
                            }
                            cache(
                                album.name,
                                listOfNotNull(album.artist, album.year?.toString(), "${album.songCount} songs")
                                    .joinToString(" \u00b7 "),
                                artwork,
                                album.songs,
                            )
                        },
                        onFailure = ::fail,
                    )
                }

                is CollectionTarget.ArtistTarget -> {
                    // Searched by NAME, not by artist id. Navidrome indexes the artist
                    // tag verbatim, so Drake owns one row while "Drake, 21 Savage",
                    // "Drake, Future" and "Yeat, Drake" are three other artists
                    // entirely - fetching his row would return only the solo tracks.
                    // Matching on the credit string finds everything he is on.
                    val name = target.title
                    val results = repository.search(name, limit = 200).getOrNull()
                    if (results == null) {
                        fail(IllegalStateException("Couldn't reach the server"))
                        return@launch
                    }
                    val songs = results.song
                        .filter { song -> song.artist?.contains(name, ignoreCase = true) == true }
                        .sortedWith(
                            compareBy({ it.album ?: "" }, { it.track ?: 0 }, { it.title })
                        )
                    val albums = songs.mapNotNull { it.album }.distinct()
                    val artwork = repository.coverArtUrl(
                        songs.firstOrNull()?.coverArt ?: songs.firstOrNull()?.albumId
                    )
                    _state.update {
                        it.copy(
                            loading = false,
                            title = name,
                            subtitle = "${songs.size} songs · ${albums.size} albums",
                            artworkUrl = artwork,
                            songs = songs,
                            offline = false,
                            refreshing = false,
                        )
                    }
                    cache(name, "${songs.size} songs · ${albums.size} albums", artwork, songs)
                    // Tracks span many albums here, so each needs its own cover the
                    // way a playlist's do.
                    loadSongArtwork(songs)
                }
            }
        }
    }

    private fun fail(error: Throwable) {
        val snapshot = libraryCache.loadCollection(target.key)
        // Build the URLs anyway: Coil may still have the images, so an offline playlist
        // keeps its covers instead of turning into a column of placeholder notes.
        if (snapshot != null && isPlaylist) loadSongArtwork(snapshot.songs)
        _state.update {
            if (snapshot != null) {
                it.copy(
                    loading = false,
                    offline = true,
                    title = snapshot.title,
                    subtitle = snapshot.subtitle,
                    artworkUrl = snapshot.artworkUrl,
                    songs = snapshot.songs,
                    refreshing = false,
                    error = null,
                )
            } else {
                it.copy(
                    loading = false,
                    offline = true,
                    refreshing = false,
                    error = (error as? SubsonicException)?.failure?.message ?: error.message ?: "Something went wrong",
                )
            }
        }
    }

    private fun cache(title: String, subtitle: String, artworkUrl: String?, songs: List<Song>) {
        libraryCache.saveCollection(target.key, CollectionSnapshot(title, subtitle, artworkUrl, songs))
    }

    /**
     * Built after the list is already on screen: a URL carries the resolved host and a
     * one-time auth salt, so these cannot be cached and must not hold up the songs.
     */
    private fun loadSongArtwork(songs: List<Song>) {
        viewModelScope.launch {
            // Resolve each distinct cover once — a playlist is usually a handful of albums
            // spread over many tracks, so this is far fewer calls than one per song.
            val byCoverId = songs
                .mapNotNull { it.coverArt ?: it.albumId }
                .distinct()
                .mapNotNull { coverId -> repository.coverArtUrl(coverId, 200)?.let { coverId to it } }
                .toMap()

            val bySongId = songs.mapNotNull { song ->
                val coverId = song.coverArt ?: song.albumId ?: return@mapNotNull null
                byCoverId[coverId]?.let { song.id to it }
            }.toMap()

            _state.update { it.copy(songArtwork = bySongId) }
            warmArtworkCache(byCoverId.values)
        }
    }

    val isPlaylist: Boolean get() = target is CollectionTarget.PlaylistTarget

    fun addSongToPlaylist(song: Song, playlistName: String) =
        addSongsToPlaylist(listOf(song), playlistName)

    private fun addSongsToPlaylist(
        songs: List<Song>,
        playlistName: String,
        allowDuplicates: Boolean = false,
    ) {
        viewModelScope.launch {
            val result = PlaylistActions.addSongs(playlistName, songs, allowDuplicates)
            val outcome = result.getOrElse { error ->
                _state.update { it.copy(message = error.message ?: "Failed") }
                return@launch
            }
            when (outcome) {
                is AddOutcome.NeedsConfirm ->
                    _state.update { it.copy(pendingAdd = outcome.toPending(songs)) }
                is AddOutcome.Added -> {
                    _state.update { it.copy(message = outcome.message, pendingAdd = null) }
                    // If we just added into the playlist being viewed, reflect it immediately.
                    if (target is CollectionTarget.PlaylistTarget) load()
                }
            }
        }
    }

    /** Second copies, after the user said yes to the duplicate warning. */
    fun confirmPendingAdd() {
        val pending = _state.value.pendingAdd ?: return
        _state.update { it.copy(pendingAdd = null) }
        addSongsToPlaylist(pending.songs, pending.playlistName, allowDuplicates = true)
    }

    fun addOnlyNewFromPending() {
        val pending = _state.value.pendingAdd ?: return
        _state.update { it.copy(pendingAdd = null) }
        if (pending.fresh.isEmpty()) return
        addSongsToPlaylist(pending.fresh, pending.playlistName, allowDuplicates = true)
    }

    fun dismissPendingAdd() = _state.update { it.copy(pendingAdd = null) }

    fun playNext(song: Song) {
        player.playNext(listOf(song))
        _state.update { it.copy(message = "\"${song.title}\" plays next") }
    }

    fun addToQueue(song: Song) {
        player.queue(listOf(song))
        _state.update { it.copy(message = "\"${song.title}\" added to the queue") }
    }

    /**
     * Removal is by position, not id: a playlist can legitimately contain the same song
     * twice, and Subsonic's updatePlaylist only understands indexes.
     */
    fun removeSongAt(index: Int) {
        val playlist = target as? CollectionTarget.PlaylistTarget ?: return
        val song = _state.value.songs.getOrNull(index) ?: return
        viewModelScope.launch {
            val result = PlaylistActions.removeSongAt(playlist.id, index, song.title)
            _state.update { current ->
                current.copy(
                    message = result.getOrElse { e -> e.message ?: "Failed" },
                    // Drop it locally so the list updates without another round trip.
                    songs = if (result.isSuccess) {
                        current.songs.filterIndexed { i, _ -> i != index }
                    } else {
                        current.songs
                    },
                )
            }
        }
    }

    fun deleteThisPlaylist() {
        val playlist = target as? CollectionTarget.PlaylistTarget ?: return
        viewModelScope.launch {
            val result = PlaylistActions.deletePlaylist(playlist.id, _state.value.title)
            _state.update {
                it.copy(
                    message = result.getOrElse { e -> e.message ?: "Failed" },
                    deleted = result.isSuccess,
                )
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun playFrom(index: Int) {
        player.play(_state.value.songs, startIndex = index)
        notePlaylistPlayed()
    }

    fun playAll() {
        player.play(_state.value.songs)
        notePlaylistPlayed()
    }

    fun shuffleAll() {
        val songs = _state.value.songs
        if (songs.isEmpty()) return
        player.play(songs.shuffled())
        notePlaylistPlayed()
    }

    /** Feeds the library's "Recently played playlists" row. Albums are not playlists. */
    private fun notePlaylistPlayed() {
        val playlist = target as? CollectionTarget.PlaylistTarget ?: return
        ServiceLocator.recentPlaysStore.recordPlaylist(playlist.id, _state.value.title.ifBlank { playlist.title })
    }

    /**
     * Pull this collection's covers into Coil's disk cache before anything draws them.
     *
     * Coil fetches only when a composable asks for an image, so a long playlist used to
     * hit the network once per row as it scrolled into view. These are keyed by
     * cover-art id (see CoverArtKeyer), so a warmed image is reused across hosts and
     * survives going offline. enqueue() is fire-and-forget and never blocks the UI.
     */
    private fun warmArtworkCache(urls: Collection<String>) {
        val context = ServiceLocator.appContext
        val loader = context.imageLoader
        urls.distinct().take(MAX_WARMED).forEach { url ->
            loader.enqueue(ImageRequest.Builder(context).data(url).build())
        }
    }

    private companion object {
        /** Matches LibraryViewModel: enough for a long playlist, bounded for a huge one. */
        const val MAX_WARMED = 120
    }
}
