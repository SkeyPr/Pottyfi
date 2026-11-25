package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song

/**
 * Real names that contain a credit separator. Splitting "Tyler, The Creator" on the
 * comma invented an artist called "The Creator"; a generic "don't split before The"
 * rule would instead glue "Drake, The Weeknd" together, so it's a named list.
 */
private val WHOLE_ARTIST_NAMES = listOf(
    "Tyler, The Creator",
    "Earth, Wind & Fire",
    "Crosby, Stills, Nash & Young",
    "Crosby, Stills & Nash",
    "Peter, Paul and Mary",
    "Simon & Garfunkel",
    "Hall & Oates",
    "Mumford & Sons",
    "Chloe x Halle",
    "Lil Nas X",
)

private val KEPT_TOKEN = Regex("\u0000(\\d+)\u0000")

/** Splits a credit string ("Drake, 21 Savage & Future") into the people in it. */
fun splitArtistCredit(credit: String): List<String> {
    var text = credit
    val kept = mutableListOf<String>()
    for (whole in WHOLE_ARTIST_NAMES) {
        while (true) {
            val at = text.indexOf(whole, ignoreCase = true)
            if (at < 0) break
            kept += text.substring(at, at + whole.length)
            text = text.replaceRange(at, at + whole.length, "\u0000${kept.lastIndex}\u0000")
        }
    }
    return text.split(",", "&", " x ", " X ")
        .map { piece -> KEPT_TOKEN.replace(piece) { kept[it.groupValues[1].toInt()] }.trim() }
        .filter { it.isNotEmpty() }
}

/**
 * What the library screen shows, and every rule for deriving it.
 *
 * Pure: no platform, no network, no Compose. It lives here because the hard parts are
 * not drawing - they are the rules worked out against this specific library. One Drake
 * instead of five. Singles kept out of Albums without losing them. Download-made
 * playlists told apart from hand-made ones by name. Recency beating the alphabet. The
 * phone and the desktop would otherwise each get their own slightly-wrong copy.
 */
data class LibraryUiState(
    val loading: Boolean = true,
    val playlists: List<Playlist> = emptyList(),
    val newestAlbums: List<Album> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    /** From the app's own play history, not the server's. */
    val recentSongs: List<Song> = emptyList(),
    /** Playlist ids, newest first, also from the app's own history. */
    val recentPlaylistIds: List<String> = emptyList(),
    /** Plays per playlist, from the app's own history. Drives the ordering below. */
    val playlistPlayCounts: Map<String, Int> = emptyMap(),
    /**
     * Every album name in the library, lowercased.
     *
     * Downloading a record files its tracks into a playlist named after it, so OCTANE
     * and WE DON'T TRUST YOU end up sitting among hand-made playlists. Matching on the
     * name is what separates those back out.
     */
    val albumNames: Set<String> = emptySet(),
    /** Every album in the library, for the Albums tab. */
    val allAlbums: List<Album> = emptyList(),
    /**
     * Every artist in the library.
     *
     * This is how the loose singles stay reachable. 314 tracks are on no real record,
     * and grouping only helps the 47 artists who have more than one - browsing by
     * artist finds all of them without inventing an album to hold them.
     */
    val artists: List<Artist> = emptyList(),
    /** Built at runtime from the currently resolved host — never persisted. */
    val artworkUrls: Map<String, String> = emptyMap(),
    val playlistCovers: Map<String, List<String>> = emptyMap(),
    /** Cover-art IDs, which are stable across hosts and safe to cache. */
    val playlistCoverIds: Map<String, List<String>> = emptyMap(),
    /** Song count each playlist's cover IDs were read at — see LibrarySnapshot. */
    val playlistCoverCounts: Map<String, Int> = emptyMap(),
    /** The `changed` stamp each playlist's cover IDs were read at - see LibrarySnapshot. */
    val playlistCoverStamps: Map<String, String> = emptyMap(),
    val refreshing: Boolean = false,
    val offline: Boolean = false,
    /** Filter text for the playlist grid at the bottom of the screen. */
    val playlistQuery: String = "",
    val error: String? = null,
) {
    val hasContent: Boolean get() = playlists.isNotEmpty() || newestAlbums.isNotEmpty()

    /**
     * Playlists matching [playlistQuery]. Punctuation and spaces are dropped from both
     * sides, so "ex appeal" still finds "$ex Appeal (feat. Too $hort) Radio" — names here
     * are full of $ and brackets that nobody is going to type.
     */
    /**
     * The history holds only ids, so the live playlist rows are what gets shown — a
     * playlist the nightly rebuild has since resized or deleted can never appear stale
     * or as a dead tile.
     */
    val recentPlaylists: List<Playlist> by cached {
        recentPlaylistIds.mapNotNull { id -> playlists.firstOrNull { it.id == id } }
    }

    /**
     * Playlists matching the filter, most played first.
     *
     * Alphabetical order put "$ex Appeal" and "Bing chilling" above the three lists
     * actually in daily use. Anything never played keeps its place in name order at the
     * bottom, so an unplayed playlist is still easy to find by eye.
     */
    val visiblePlaylists: List<Playlist> by cached {
            val needle = playlistQuery.squash()
            val matching =
                if (needle.isEmpty()) playlists
                else playlists.filter { it.name.squash().contains(needle) }
            matching.sortedWith(
                compareByDescending<Playlist> { playlistPlayCounts[it.id] ?: 0 }
                    .thenBy { it.name.lowercase() }
            )
        }

    private fun Playlist.looksLikeAlbum(): Boolean =
        name.trim().lowercase() in albumNames

    /** Download-made playlists that mirror a record, listed apart as Albums. */
    val albumPlaylists: List<Playlist> by cached {
        visiblePlaylists.filter { it.looksLikeAlbum() }
    }

    /** Everything the owner actually made. */
    val ownPlaylists: List<Playlist> by cached {
        visiblePlaylists.filterNot { it.looksLikeAlbum() }
    }

    /**
     * Rank of each album and artist in the play history, lowest = most recent.
     *
     * [recentSongs] is the app's own history, newest first, so a thing's position is
     * where it was last heard. Anything never played gets a rank past the end and
     * falls to the bottom in name order.
     */
    private val albumRank: Map<String, Int> by cached {
        buildMap {
            recentSongs.forEachIndexed { i, song ->
                song.albumId?.let { putIfAbsent(it, i) }
            }
        }
    }

    private val artistRank: Map<String, Int> by cached {
        buildMap {
            recentSongs.forEachIndexed { i, song ->
                val lead = splitArtistCredit(song.artist ?: "").firstOrNull()?.lowercase()
                if (!lead.isNullOrBlank()) putIfAbsent(lead, i)
            }
        }
    }

    /**
     * One entry per actual person, not per credit string.
     *
     * Navidrome indexes the artist tag verbatim, so a library with "Drake",
     * "Drake, 21 Savage", "Drake, Future", "Drake & Don Toliver" and "Yeat, Drake"
     * lists Drake five times and none of them holds all his songs. Splitting the
     * credits and merging by name gives one Drake.
     *
     * The id of the row whose name matches exactly is kept when there is one, purely
     * so artwork can use it; opening an artist goes by name, since no single row
     * covers every track they appear on.
     */
    val mergedArtists: List<Artist> by cached {
            val byName = linkedMapOf<String, Artist>()
            for (row in artists) {
                for (piece in splitArtistCredit(row.name)) {
                    val name = piece.trim()
                    if (name.length < 2) continue
                    val key = name.lowercase()
                    val existing = byName[key]
                    if (existing == null) {
                        byName[key] = row.copy(name = name, albumCount = row.albumCount)
                    } else if (row.name.trim().equals(name, ignoreCase = true)) {
                        // The standalone row is the better identity for artwork.
                        byName[key] = row.copy(
                            name = name,
                            albumCount = maxOf(existing.albumCount, row.albumCount),
                        )
                    }
                }
            }
            byName.values.toList()
        }

    /** Artists matching the filter, most recently played first. */
    val visibleArtists: List<Artist> by cached {
            val needle = playlistQuery.squash()
            val matching =
                if (needle.isEmpty()) mergedArtists
                else mergedArtists.filter { it.name.squash().contains(needle) }
            val rank = artistRank
            matching.sortedWith(
                compareBy<Artist> { rank[it.name.trim().lowercase()] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
        }

    /**
     * Real albums, filtered and alphabetical.
     *
     * The Albums tab shows these rather than the handful of download-made playlists
     * named after a record. Those playlists are still kept out of the Playlists tab,
     * but they were never what "Albums" should mean - there are 827 real ones.
     */
    val visibleAlbums: List<Album> by cached {
            val needle = playlistQuery.squash()
            // A one-track "album" is a single that was never on a record. There are
            // hundreds, and they bury the real albums. They stay reachable through
            // Artists and through search; this tab is for records.
            val records = allAlbums.filter { it.songCount > 1 }
            val matching =
                if (needle.isEmpty()) records
                else records.filter {
                    it.name.squash().contains(needle) ||
                        (it.artist ?: "").squash().contains(needle)
                }
            val rank = albumRank
            matching.sortedWith(
                compareBy<Album> { rank[it.id] ?: Int.MAX_VALUE }
                    .thenBy { it.name.lowercase() }
            )
        }

    private fun String.squash(): String = lowercase().filter { it.isLetterOrDigit() }

    /**
     * Worked out on first read, then handed back as-is.
     *
     * These were plain getters, so every read refiltered, resplit and resorted - and
     * screens read them several times per recomposition, including every frame of the
     * ambient colour fade and every time a Deezer photo arrived. Caching per instance
     * is safe because this class is immutable: any change is a copy(), and a copy gets
     * fresh caches. PUBLICATION rather than NONE because the state is read from both
     * the UI thread and the loaders; at worst two threads compute the same answer.
     */
    private fun <T> cached(compute: () -> T) = lazy(LazyThreadSafetyMode.PUBLICATION, compute)
}
