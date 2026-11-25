package com.pottyfi.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.app.ui.playlist.AddOutcome
import com.pottyfi.app.ui.playlist.PendingAdd
import com.pottyfi.app.ui.playlist.PlaylistActions
import com.pottyfi.app.ui.playlist.toPending
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val searching: Boolean = false,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val artworkUrls: Map<String, String> = emptyMap(),
    val message: String? = null,
    val pendingAdd: PendingAdd? = null,
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

class SearchViewModel : ViewModel() {

    private val repository = ServiceLocator.musicRepository
    private val player = ServiceLocator.playerConnection

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()

        if (query.isBlank()) {
            _state.update { it.copy(searching = false, songs = emptyList(), albums = emptyList(), artists = emptyList()) }
            return
        }

        searchJob = viewModelScope.launch {
            // Debounce: the Pi does not need a request per keystroke.
            delay(320)
            _state.update { it.copy(searching = true) }
            repository.search(query, limit = 30).fold(
                onSuccess = { result ->
                    _state.update {
                        it.copy(
                            searching = false,
                            songs = result.song,
                            albums = result.album,
                            artists = result.artist,
                        )
                    }
                    // Cover URLs need the resolved host, so they are fetched after the
                    // results are already on screen rather than blocking them.
                    val artwork = (result.song.map { it.id to (it.coverArt ?: it.albumId) } +
                        result.album.map { it.id to (it.coverArt ?: it.id) })
                        .mapNotNull { (id, coverArt) ->
                            repository.coverArtUrl(coverArt, 200)?.let { url -> id to url }
                        }
                        .toMap()
                    _state.update { it.copy(artworkUrls = it.artworkUrls + artwork) }
                },
                onFailure = {
                    _state.update { current -> current.copy(searching = false) }
                },
            )
        }
    }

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
                is AddOutcome.Added ->
                    _state.update { it.copy(message = outcome.message, pendingAdd = null) }
            }
        }
    }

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

    fun consumeMessage() = _state.update { it.copy(message = null) }

    /**
     * Plays just the tapped song.
     *
     * It used to queue every other result behind it, which meant searching "that's my
     * bitch" and tapping the Jay-Z track lined up three unrelated songs that merely
     * shared the word "that's". It also held auto radio off, since that only fires when
     * the queue is nearly spent - so a search result took four songs to become a
     * station instead of one.
     *
     * The other results are still one tap away through "Play next" and "Add to queue".
     */
    fun playSong(song: Song) {
        player.play(listOf(song))
    }

    fun playArtist(artist: Artist) {
        viewModelScope.launch {
            val full = repository.artist(artist.id).getOrNull() ?: return@launch
            val songs = full.albums.mapNotNull { album ->
                repository.album(album.id).getOrNull()
            }.flatMap { it.songs }
            player.play(songs)
        }
    }
}
