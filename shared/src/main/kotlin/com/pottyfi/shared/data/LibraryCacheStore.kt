package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SharedLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class LibrarySnapshot(
    val playlists: List<Playlist> = emptyList(),
    val newestAlbums: List<Album> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    /**
     * playlist id -> cover-art IDs of the songs inside it, for the mosaic tile.
     *
     * IDs, never URLs. A cover URL embeds the server host and a single-use auth salt, so
     * a cached URL breaks the moment the app reaches the server by a different address
     * (LAN at home vs Tailscale away) — which is exactly how playlist art ended up
     * pointing at an unreachable 192.168.x address forever.
     */
    val playlistCoverIds: Map<String, List<String>> = emptyMap(),
    /**
     * playlist id -> the song count those cover IDs were read from.
     *
     * This is what makes the cache self-correcting. The Discover playlists are rebuilt
     * from scratch every night and their old songs are deleted, so cover IDs cached
     * yesterday point at files that no longer exist and render as blank tiles forever.
     * A changed count means refetch.
     */
    val playlistCoverCounts: Map<String, Int> = emptyMap(),
    /**
     * playlist id -> the server's `changed` stamp when those cover IDs were read.
     *
     * The count alone cannot see a rebuild that lands on the same size, which is
     * exactly what the nightly Discover lists do - they refill to a fixed target, so
     * 35 songs become a different 35 songs and the cached IDs point at deleted files.
     */
    val playlistCoverStamps: Map<String, String> = emptyMap(),
    val savedAt: Long = 0L,
)

@Serializable
data class CollectionSnapshot(
    val title: String = "",
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val songs: List<Song> = emptyList(),
)

/**
 * What one playlist contains, and what it looked like when we read it.
 *
 * Both ids and fingerprints are kept: ids are exact, while a fingerprint (title+artist)
 * catches the same song held as two separate files, which this library does have. The
 * `changed` stamp is what makes a refresh cheap - a playlist the server has not touched
 * does not need re-reading.
 */
@Serializable
data class PlaylistMembership(
    val changed: String? = null,
    val songIds: Set<String> = emptySet(),
    val fingerprints: Set<String> = emptySet(),
)

@Serializable
data class MembershipIndex(
    val byPlaylist: Map<String, PlaylistMembership> = emptyMap(),
)

/**
 * The last thing the server told us, kept on disk.
 *
 * Without this, losing the network means losing the whole library UI — you could hear
 * pinned music but not find it. Every successful load writes a snapshot; every failed
 * one falls back to it.
 */
class LibraryCacheStore(cacheRoot: File) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val root = File(cacheRoot, "library-cache").apply { mkdirs() }
    private val collectionsDir = File(root, "collections").apply { mkdirs() }

    fun saveLibrary(snapshot: LibrarySnapshot) = write(
        File(root, "library.json"),
        json.encodeToString(LibrarySnapshot.serializer(), snapshot.copy(savedAt = System.currentTimeMillis())),
    )

    fun loadLibrary(): LibrarySnapshot? = read(File(root, "library.json"))
        ?.let { text -> runCatching { json.decodeFromString(LibrarySnapshot.serializer(), text) }.getOrNull() }

    fun saveCollection(key: String, snapshot: CollectionSnapshot) = write(
        collectionFile(key),
        json.encodeToString(CollectionSnapshot.serializer(), snapshot),
    )

    fun loadCollection(key: String): CollectionSnapshot? = read(collectionFile(key))
        ?.let { text -> runCatching { json.decodeFromString(CollectionSnapshot.serializer(), text) }.getOrNull() }
        ?.takeIf { it.songs.isNotEmpty() }

    fun saveMembership(index: MembershipIndex) = write(
        File(root, "membership.json"),
        json.encodeToString(MembershipIndex.serializer(), index),
    )

    fun loadMembership(): MembershipIndex = read(File(root, "membership.json"))
        ?.let { text -> runCatching { json.decodeFromString(MembershipIndex.serializer(), text) }.getOrNull() }
        ?: MembershipIndex()

    private fun collectionFile(key: String) = File(collectionsDir, "${key.replace(Regex("[^A-Za-z0-9-]"), "_")}.json")

    private fun write(file: File, text: String) {
        runCatching { file.writeText(text) }
            .onFailure { SharedLog.w(TAG, "Couldn't cache ${file.name}: ${it.message}") }
    }

    private fun read(file: File): String? =
        if (file.exists()) runCatching { file.readText() }.getOrNull() else null

    private companion object {
        const val TAG = "LibraryCacheStore"
    }
}
