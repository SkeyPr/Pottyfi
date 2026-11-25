package com.pottyfi.app.ui.playlist

import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.fingerprint
import com.pottyfi.shared.subsonic.SubsonicException

/** What [PlaylistActions.addSongs] decided to do. */
sealed interface AddOutcome {
    /** Written to the server. */
    data class Added(val message: String) : AddOutcome

    /**
     * Nothing was written: some of these are already in that playlist, so the caller
     * confirms first. [fresh] is what would be new, [duplicates] what is already there.
     */
    data class NeedsConfirm(
        val playlistName: String,
        val duplicates: List<Song>,
        val fresh: List<Song>,
    ) : AddOutcome {
        val allDuplicates: Boolean get() = fresh.isEmpty()

        /** One line fit for a dialog, naming the song when there is only one. */
        val message: String
            get() = when {
                duplicates.size == 1 ->
                    "\"${duplicates.first().title}\" is already in $playlistName."
                allDuplicates ->
                    "All ${duplicates.size} songs are already in $playlistName."
                else ->
                    "${duplicates.size} of ${duplicates.size + fresh.size} songs are already " +
                        "in $playlistName."
            }
    }
}

/**
 * Add/remove used from several screens. Creates the playlist when the name is new, so the
 * picker's "New playlist…" path and the existing-playlist path are the same call.
 */
object PlaylistActions {

    private val repository get() = ServiceLocator.musicRepository

    suspend fun addSong(
        playlistName: String,
        song: Song,
        allowDuplicates: Boolean = false,
    ): Result<AddOutcome> = addSongs(playlistName, listOf(song), allowDuplicates)

    /**
     * @param allowDuplicates pass true only after the user has said yes to
     *   [AddOutcome.NeedsConfirm] — Subsonic happily stores the same song twice and
     *   gives no hint that it did, which is how playlists quietly grew doubles.
     */
    suspend fun addSongs(
        playlistName: String,
        songs: List<Song>,
        allowDuplicates: Boolean = false,
    ): Result<AddOutcome> {
        val name = playlistName.trim()
        if (name.isEmpty()) return Result.failure(IllegalStateException("Playlist name is empty"))
        if (songs.isEmpty()) return Result.failure(IllegalStateException("No songs to add"))

        val all = repository.playlists().getOrElse { return it.asFailure() }
        // Exact match only. The picker always passes a name straight from this list, so a
        // substring match here could silently add to the wrong playlist, or treat a real
        // new name as an existing one.
        val existing = all.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }

        if (existing == null) {
            return repository.createPlaylist(name, songs.map { it.id }).fold(
                { Result.success(AddOutcome.Added("Created \"$name\" with ${songs.label()}")) },
                { it.asFailure() },
            )
        }

        var toAdd = songs
        if (!allowDuplicates) {
            val entries = repository.playlist(existing.id).getOrElse { return it.asFailure() }.entries
            val ids = entries.mapTo(mutableSetOf()) { it.id }
            // Also match on title+artist: the library genuinely holds the same song as two
            // files, so a different id can still be a duplicate to anyone looking at it.
            val fingerprints = entries.mapTo(mutableSetOf()) { it.fingerprint() }
            val (duplicates, fresh) = songs.partition {
                it.id in ids || it.fingerprint() in fingerprints
            }
            if (duplicates.isNotEmpty()) {
                return Result.success(
                    AddOutcome.NeedsConfirm(
                        playlistName = existing.name,
                        duplicates = duplicates,
                        fresh = fresh,
                    )
                )
            }
            toAdd = fresh
        }

        if (toAdd.isEmpty()) {
            return Result.success(AddOutcome.Added("Nothing new to add to ${existing.name}"))
        }
        return repository.addToPlaylist(existing.id, toAdd.map { it.id }).fold(
            { Result.success(AddOutcome.Added("Added ${toAdd.label()} to ${existing.name}")) },
            { it.asFailure() },
        )
    }

    suspend fun removeSongAt(playlistId: String, index: Int, title: String): Result<String> =
        repository.removeFromPlaylist(playlistId, listOf(index))
            .fold({ Result.success("Removed \"$title\"") }, { it.asFailure() })

    suspend fun deletePlaylist(playlistId: String, name: String): Result<String> =
        repository.deletePlaylist(playlistId)
            .fold({ Result.success("Deleted \"$name\"") }, { it.asFailure() })

    private fun List<Song>.label(): String =
        if (size == 1) "\"${first().title}\"" else "$size songs"

    private fun <T> Throwable.asFailure(): Result<T> {
        val message = (this as? SubsonicException)?.failure?.message
            ?: message
            ?: "Something went wrong"
        return Result.failure(IllegalStateException(message))
    }
}
