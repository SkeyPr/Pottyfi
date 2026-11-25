package com.pottyfi.desktop.ui.search

import com.pottyfi.desktop.DesktopServices
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.CoroutineScope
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
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

/**
 * Search, over the shared repository.
 *
 * The clever part is not here: `MusicRepository.search` runs the three passes that make
 * "3005 by Childish Gambino" find anything, because search3 ANDs every token and "by"
 * appears in no track. This just debounces and holds the results.
 */
class SearchModel(private val scope: CoroutineScope) {

    private val repository = DesktopServices.repository
    private val player = DesktopServices.player

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()

        if (query.isBlank()) {
            _state.update {
                it.copy(searching = false, songs = emptyList(), albums = emptyList(), artists = emptyList())
            }
            return
        }

        searchJob = scope.launch {
            // The Pi does not need a request per keystroke.
            delay(320)
            _state.update { it.copy(searching = true) }
            repository.search(query, limit = 40).onSuccess { result ->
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
                val artwork = (result.song.map { s -> s.id to (s.coverArt ?: s.albumId) } +
                    result.album.map { a -> a.id to (a.coverArt ?: a.id) })
                    .mapNotNull { (id, art) ->
                        repository.coverArtUrl(art, 200)?.let { url -> id to url }
                    }
                    .toMap()
                _state.update { it.copy(artworkUrls = it.artworkUrls + artwork) }
            }.onFailure {
                _state.update { current -> current.copy(searching = false) }
            }
        }
    }

    /**
     * Plays just the tapped song.
     *
     * It used to queue every other result behind it on the phone, which meant searching
     * "that's my bitch" and picking the Jay-Z track lined up three unrelated songs that
     * merely shared the word "that's". The other results stay one click away through
     * the row's own menu.
     */
    fun play(song: Song) = player.play(listOf(song))

    fun playNext(song: Song) = player.playNext(listOf(song))

    fun enqueue(song: Song) = player.queue(listOf(song))
}
