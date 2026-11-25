package com.pottyfi.shared.subsonic

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Subsonic wraps every response: {"subsonic-response": {"status": "ok"|"failed", ...}}.
 * Callers must always check [SubsonicResponse.status] before reading payload fields.
 */
@Serializable
data class SubsonicEnvelope(
    @SerialName("subsonic-response") val response: SubsonicResponse,
)

@Serializable
data class SubsonicResponse(
    val status: String = "failed",
    val version: String? = null,
    val type: String? = null,
    val serverVersion: String? = null,
    val error: SubsonicError? = null,

    val searchResult3: SearchResult3? = null,
    val playlists: PlaylistsContainer? = null,
    val playlist: Playlist? = null,
    val albumList2: AlbumList2? = null,
    val album: Album? = null,
    val artists: ArtistIndexes? = null,
    val artist: Artist? = null,
    val scanStatus: ScanStatus? = null,
) {
    val isOk: Boolean get() = status == "ok"
}

@Serializable
data class SubsonicError(
    val code: Int = 0,
    val message: String = "Unknown error",
)

/**
 * Gotcha #5: search3 returns songs / albums / artists as *separate* keys. A missing
 * key means zero results for that type, not an error — hence the empty-list defaults.
 */
@Serializable
data class SearchResult3(
    val song: List<Song> = emptyList(),
    val album: List<Album> = emptyList(),
    val artist: List<Artist> = emptyList(),
)

@Serializable
data class Song(
    val id: String,
    val title: String = "",
    val album: String? = null,
    val artist: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val duration: Int? = null,
    val track: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val size: Long? = null,
    val suffix: String? = null,
    val bitRate: Int? = null,
    val path: String? = null,
)

@Serializable
data class Album(
    val id: String,
    val name: String = "",
    val artist: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val songCount: Int = 0,
    val duration: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val created: String? = null,
    @SerialName("song") val songs: List<Song> = emptyList(),
)

@Serializable
data class AlbumList2(
    val album: List<Album> = emptyList(),
)

@Serializable
data class Artist(
    val id: String,
    val name: String = "",
    val coverArt: String? = null,
    val albumCount: Int = 0,
    @SerialName("album") val albums: List<Album> = emptyList(),
)

@Serializable
data class ArtistIndexes(
    val index: List<ArtistIndex> = emptyList(),
) {
    val all: List<Artist> get() = index.flatMap { it.artist }
}

@Serializable
data class ArtistIndex(
    val name: String = "",
    val artist: List<Artist> = emptyList(),
)

@Serializable
data class PlaylistsContainer(
    val playlist: List<Playlist> = emptyList(),
)

@Serializable
data class Playlist(
    val id: String,
    val name: String = "",
    val songCount: Int = 0,
    val duration: Int? = null,
    val owner: String? = null,
    val public: Boolean? = null,
    val created: String? = null,
    val changed: String? = null,
    val coverArt: String? = null,
    @SerialName("entry") val entries: List<Song> = emptyList(),
)

@Serializable
data class ScanStatus(
    val scanning: Boolean = false,
    val count: Long? = null,
)

/**
 * Title + artist, punctuation and case removed — what "the same song" means to a person.
 *
 * The library holds a handful of songs as two separate files, so comparing ids alone
 * reports "not a duplicate" for something the user would plainly call one.
 */
fun Song.fingerprint(): String =
    (title + "|" + (artist ?: "")).lowercase().filter { it.isLetterOrDigit() || it == '|' }
