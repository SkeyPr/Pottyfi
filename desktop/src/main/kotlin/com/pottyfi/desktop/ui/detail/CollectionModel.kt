package com.pottyfi.desktop.ui.detail

import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.ui.CollectionRef
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CollectionUiState(
    val loading: Boolean = true,
    /** "Album", "Playlist" or "Artist" - the small label above the title. */
    val kind: String = "",
    val title: String = "",
    val songs: List<Song> = emptyList(),
    val artworkUrl: String? = null,
    /** Four cover URLs for a playlist's 2x2 hero; empty means use [artworkUrl]. */
    val mosaic: List<String> = emptyList(),
    /** Shown under the title: artist, year, track count, running time. */
    val facts: String = "",
    val error: String? = null,
) {
    /** Whether the track list should name the album per row. */
    val showAlbumColumn: Boolean get() = kind != "Album"
}

/**
 * One album, playlist or artist, loaded for the detail page.
 *
 * Deliberately one model for all three. The pages differ only in where the tracks come
 * from and what the facts line says; everything after that - the hero, the list, play
 * from a row - is identical, and three near-copies of it would drift.
 */
class CollectionModel(
    private val scope: CoroutineScope,
    private val ref: CollectionRef,
    /** Every album in the library, for resolving an artist's full catalogue. */
    private val allAlbums: () -> List<com.pottyfi.shared.subsonic.Album>,
) {

    private val repository = DesktopServices.repository
    private val player = DesktopServices.player
    private val recentPlays = DesktopServices.recentPlays

    private val _state = MutableStateFlow(CollectionUiState(title = initialTitle()))
    val state: StateFlow<CollectionUiState> = _state.asStateFlow()

    init {
        load()
    }

    private fun initialTitle(): String = when (ref) {
        is CollectionRef.OfAlbum -> ref.name
        is CollectionRef.OfPlaylist -> ref.name
        is CollectionRef.OfArtist -> ref.name
    }

    private fun load() {
        scope.launch {
            when (ref) {
                is CollectionRef.OfAlbum -> loadAlbum(ref)
                is CollectionRef.OfPlaylist -> loadPlaylist(ref)
                is CollectionRef.OfArtist -> loadArtist(ref)
            }
        }
    }

    private suspend fun loadAlbum(ref: CollectionRef.OfAlbum) {
        val album = repository.album(ref.id).getOrElse { return fail(it) }
        _state.value = CollectionUiState(
            loading = false,
            kind = "Album",
            title = album.name,
            songs = album.songs,
            artworkUrl = repository.coverArtUrl(album.coverArt ?: album.id, 600),
            facts = listOfNotNull(
                album.artist?.takeIf { it.isNotBlank() },
                album.year?.toString(),
                album.songs.size.plural("track"),
                album.songs.sumOf { it.duration ?: 0 }.takeIf { it > 0 }?.asRunningTime(),
            ).joinToString(" · "),
        )
    }

    private suspend fun loadPlaylist(ref: CollectionRef.OfPlaylist) {
        val playlist = repository.playlist(ref.id).getOrElse { return fail(it) }
        // A playlist has no art of its own, so it wears the covers of its first four
        // records, same as its grid tile - the page and the tile should look like the
        // same playlist. Distinct covers, so four tracks off one album don't make a
        // 2x2 of the same picture; fewer than four distinct falls back to one image.
        val coverIds = playlist.entries.mapNotNull { it.coverArt ?: it.albumId }.distinct()
        val mosaic = coverIds.take(4).mapNotNull { repository.coverArtUrl(it, 300) }
        _state.value = CollectionUiState(
            loading = false,
            kind = "Playlist",
            title = playlist.name,
            songs = playlist.entries,
            artworkUrl = repository.coverArtUrl(coverIds.firstOrNull(), 600),
            mosaic = if (mosaic.size == 4) mosaic else emptyList(),
            facts = listOfNotNull(
                playlist.owner?.takeIf { it.isNotBlank() },
                playlist.entries.size.plural("track"),
                playlist.entries.sumOf { it.duration ?: 0 }.takeIf { it > 0 }?.asRunningTime(),
            ).joinToString(" · "),
        )
    }

    /**
     * Everything the artist appears on, not only the records credited to them alone.
     *
     * getArtist would return just the albums Navidrome filed under one artist row,
     * which for this library means "Drake" gets four albums and the other twenty-odd
     * records he is on belong to "Drake, 21 Savage" and friends. Matching every album
     * whose credit mentions the name is what makes one Drake behave like one Drake.
     */
    private suspend fun loadArtist(ref: CollectionRef.OfArtist) {
        val needle = ref.name.trim().lowercase()
        val theirs = allAlbums().filter { album ->
            (album.artist ?: "").lowercase().contains(needle)
        }

        val songs = theirs
            .mapNotNull { repository.album(it.id).getOrNull() }
            .flatMap { it.songs }
            // A credit can mention the artist at album level while individual tracks
            // are by someone else entirely, so the tracks are filtered too.
            .filter { song ->
                (song.artist ?: "").lowercase().contains(needle) ||
                    (song.album ?: "").lowercase().contains(needle)
            }
            .distinctBy { it.id }

        if (songs.isEmpty()) {
            _state.update {
                it.copy(loading = false, kind = "Artist", error = "Nothing found for ${ref.name}")
            }
            return
        }

        _state.value = CollectionUiState(
            loading = false,
            kind = "Artist",
            title = ref.name,
            songs = songs,
            // The Deezer photo, same source the artist grid uses, so the page matches
            // the tile it was opened from.
            artworkUrl = DesktopServices.artistImages.resolve(ref.name),
            facts = listOfNotNull(
                theirs.size.plural("album"),
                songs.size.plural("track"),
                songs.sumOf { it.duration ?: 0 }.takeIf { it > 0 }?.asRunningTime(),
            ).joinToString(" · "),
        )
    }

    private fun fail(error: Throwable) {
        _state.update {
            it.copy(loading = false, error = error.message ?: "Couldn't load this")
        }
    }

    /** Play the whole thing, starting at [index]. */
    fun play(index: Int = 0) {
        val songs = _state.value.songs
        if (songs.isEmpty()) return
        player.play(songs, startIndex = index)
        (ref as? CollectionRef.OfPlaylist)?.let { recentPlays.recordPlaylist(it.id, it.name) }
    }

    fun shuffle() {
        val songs = _state.value.songs
        if (songs.isEmpty()) return
        player.play(songs.shuffled())
        (ref as? CollectionRef.OfPlaylist)?.let { recentPlays.recordPlaylist(it.id, it.name) }
    }

    /**
     * Drop a track from the playlist it is being viewed in.
     *
     * Subsonic removes by position, not by id, so the index has to be the one the
     * server has - which is exactly the order these were loaded in. The list is
     * reloaded afterwards rather than patched locally, so a concurrent change on the
     * server cannot leave the screen describing a playlist that no longer exists.
     */
    fun removeAt(index: Int) {
        val playlist = ref as? CollectionRef.OfPlaylist ?: return
        scope.launch {
            repository.removeFromPlaylist(playlist.id, listOf(index))
                .onSuccess { loadPlaylist(playlist) }
                .onFailure { error -> _state.update { it.copy(error = error.message) } }
        }
    }

    /** Rename this playlist. Only meaningful for one; albums are what the tags say. */
    fun rename(name: String, onDone: () -> Unit) {
        val playlist = ref as? CollectionRef.OfPlaylist ?: return
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        scope.launch {
            repository.renamePlaylist(playlist.id, trimmed)
                .onSuccess {
                    _state.update { it.copy(title = trimmed) }
                    onDone()
                }
                .onFailure { error -> _state.update { it.copy(error = error.message) } }
        }
    }

    fun delete(onDone: () -> Unit) {
        val playlist = ref as? CollectionRef.OfPlaylist ?: return
        scope.launch {
            repository.deletePlaylist(playlist.id)
                .onSuccess { onDone() }
                .onFailure { error -> _state.update { it.copy(error = error.message) } }
        }
    }

    fun playNext(song: Song) = player.playNext(listOf(song))

    fun enqueue(song: Song) = player.queue(listOf(song))
}

/** "1 track" but "12 tracks" - a hero reading "1 tracks" looks broken. */
internal fun Int.plural(word: String): String = "$this $word" + if (this == 1) "" else "s"

/** "1 hr 12 min", or "47 min" when it is under an hour. */
internal fun Int.asRunningTime(): String {
    val hours = this / 3600
    val minutes = (this % 3600) / 60
    return if (hours > 0) "$hours hr $minutes min" else "$minutes min"
}

/** "3:07" - a single track's length. */
internal fun Int?.asTrackLength(): String {
    val total = this ?: return "--:--"
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}
