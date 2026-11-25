package com.pottyfi.app.ui.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.data.MembershipIndex
import com.pottyfi.shared.data.PlaylistMembership
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SubsonicException
import com.pottyfi.shared.subsonic.fingerprint
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlaylistPickerState(
    val loading: Boolean = true,
    val playlists: List<Playlist> = emptyList(),
    val covers: Map<String, List<String>> = emptyMap(),
    /** Ids of the playlists that already hold the song being added. */
    val alreadyIn: Set<String> = emptySet(),
    /** True while the membership index is being brought up to date in the background. */
    val checkingMembership: Boolean = false,
    val error: String? = null,
)

class PlaylistPickerViewModel : ViewModel() {

    private val repository = ServiceLocator.musicRepository
    private val libraryCache = ServiceLocator.libraryCacheStore

    private val _state = MutableStateFlow(PlaylistPickerState())
    val state: StateFlow<PlaylistPickerState> = _state.asStateFlow()

    private var target: Song? = null

    init {
        // Reuse the mosaic art the library already fetched rather than re-requesting
        // every playlist just to draw a 44dp tile.
        val snapshot = libraryCache.loadLibrary()
        if (snapshot != null) {
            _state.update { it.copy(loading = false, playlists = snapshot.playlists) }
            // The cache holds cover-art IDs, not URLs: a URL carries the server host and a
            // one-time auth salt, so a stored one breaks as soon as the app reaches the
            // server by a different address. Build them for the current host instead.
            viewModelScope.launch {
                val covers = snapshot.playlistCoverIds.mapValues { (_, ids) ->
                    ids.take(4).mapNotNull { repository.coverArtUrl(it, 200) }
                }
                _state.update { it.copy(covers = covers) }
            }
        }
        load()
    }

    /**
     * Name the song this sheet is adding, so it can show where that song already lives.
     *
     * Answered from disk first and corrected underneath, because the real answer needs
     * every playlist's contents and that is the most expensive thing the app does.
     */
    fun track(song: Song?) {
        if (song?.id == target?.id) return
        target = song
        applyMembership(libraryCache.loadMembership())
        refreshMembership()
    }

    private fun applyMembership(index: MembershipIndex) {
        val song = target
        if (song == null) {
            _state.update { it.copy(alreadyIn = emptySet()) }
            return
        }
        val print = song.fingerprint()
        val ids = index.byPlaylist
            .filterValues { song.id in it.songIds || print in it.fingerprints }
            .keys
        _state.update { it.copy(alreadyIn = ids) }
    }

    /** Re-read only the playlists the server says have moved since the index was built. */
    private fun refreshMembership() {
        viewModelScope.launch {
            val playlists = repository.playlists().getOrNull() ?: return@launch
            val known = libraryCache.loadMembership().byPlaylist
            val live = playlists.map { it.id }.toSet()
            val stale = playlists.filter { known[it.id]?.changed != it.changed }

            if (stale.isEmpty()) {
                // Nothing to fetch, but drop any playlist that has since been deleted so
                // the index cannot grow forever.
                if (known.keys.any { it !in live }) {
                    val pruned = MembershipIndex(known.filterKeys { it in live })
                    libraryCache.saveMembership(pruned)
                    applyMembership(pruned)
                }
                return@launch
            }

            _state.update { it.copy(checkingMembership = true) }
            val updated = known.toMutableMap()
            // Small concurrent batches, repainting as each lands, so a cold index fills in
            // visibly instead of the sheet sitting silent through forty requests.
            for (batch in stale.chunked(MEMBERSHIP_CONCURRENCY)) {
                val fetched = batch.map { playlist ->
                    async {
                        val full = repository.playlist(playlist.id).getOrNull() ?: return@async null
                        playlist.id to PlaylistMembership(
                            changed = playlist.changed,
                            songIds = full.entries.map { it.id }.toSet(),
                            fingerprints = full.entries.map { it.fingerprint() }.toSet(),
                        )
                    }
                }.awaitAll().filterNotNull()
                if (fetched.isEmpty()) continue
                updated.putAll(fetched)
                applyMembership(MembershipIndex(updated.toMap()))
            }

            val index = MembershipIndex(updated.filterKeys { it in live })
            libraryCache.saveMembership(index)
            applyMembership(index)
            _state.update { it.copy(checkingMembership = false) }
        }
    }

    private fun load() {
        viewModelScope.launch {
            repository.playlists().fold(
                onSuccess = { playlists ->
                    _state.update { it.copy(loading = false, playlists = playlists, error = null) }
                },
                onFailure = { error ->
                    _state.update {
                        if (it.playlists.isNotEmpty()) {
                            it.copy(loading = false)
                        } else {
                            it.copy(
                                loading = false,
                                error = (error as? SubsonicException)?.failure?.message
                                    ?: error.message
                                    ?: "Couldn't load playlists",
                            )
                        }
                    }
                },
            )
        }
    }

    private companion object {
        /** Playlist track lists fetched at once. The Pi is small; six is plenty. */
        const val MEMBERSHIP_CONCURRENCY = 6
    }
}
