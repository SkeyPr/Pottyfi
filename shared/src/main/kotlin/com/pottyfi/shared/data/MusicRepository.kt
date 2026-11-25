package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.SearchResult3
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SubsonicClient
import com.pottyfi.shared.subsonic.SubsonicException
import com.pottyfi.shared.subsonic.SubsonicFailure

/**
 * Words that identify nothing but still have to match something, because search3 ANDs
 * every token. "the" is deliberately absent: it is load bearing in "Praise The Lord"
 * and "The Weeknd".
 */
private val SEARCH_FILLER = setOf(
    "by", "ft", "feat", "featuring", "with", "play", "playing", "listen",
    "song", "songs", "track", "please", "pls", "from", "off", "album",
    "version", "official", "audio", "lyrics", "put", "some", "me",
)

private val NON_WORD = Regex("[^a-z0-9]+")

/** Fold to comparable words. '$' becomes 's' so A$AP Rocky matches ASAP Rocky. */
fun normaliseForSearch(text: String): String =
    NON_WORD.replace(text.lowercase().replace('$', 's'), " ").trim()

/** The words that actually identify a track: no filler, no single characters. */
fun searchTerms(query: String): List<String> =
    normaliseForSearch(query).split(' ')
        .filter { it.length > 1 && it !in SEARCH_FILLER }

private fun SearchResult3.isNotEmpty(): Boolean =
    song.isNotEmpty() || album.isNotEmpty() || artist.isNotEmpty()

private const val WIDE_LIMIT = 60

/**
 * Everything the app asks of the server, in app terms rather than Subsonic terms.
 */
class MusicRepository(
    private val client: SubsonicClient,
    /**
     * Transcode ceiling in kbps, or 0 for "send it as it is".
     *
     * Used to be read from ConnectivityManager here, which is what tied this class to
     * Android. The decision is the host's anyway: the phone has a metered connection to
     * worry about and separate Wi-Fi/mobile caps, the desktop is on a wire.
     */
    private val maxBitRate: () -> Int = { 0 },
) {

    /**
     * Gotcha #6: search3 ANDs every token in the query against Navidrome's index, so one
     * word that appears in no track returns nothing at all — not a weaker match, nothing.
     * That makes the natural ways to name a song the broken ones:
     *
     *     "3005"                      -> Childish Gambino - 3005
     *     "3005 by Childish Gambino"  -> empty      ("by" is in no track)
     *     "Childish Gambino - 3005"   -> empty      (the bare "-" is a token)
     *     "play 3005"                 -> empty
     *
     * The second and third are how anyone types it and how the files are named. So three
     * passes, cheapest first — a well-formed query still costs exactly one request:
     *
     *   1. the query as given
     *   2. the same words with punctuation and filler stripped
     *   3. search the most distinctive word alone and rank the results here, where "by"
     *      and "-" cost nothing
     *
     * The same fix exists server-side in pottyfi-api for the agent's own lookups. It has
     * to be in both places because the search screen talks to Navidrome directly and
     * never goes through that service.
     */
    suspend fun search(query: String, limit: Int = 30): Result<SearchResult3> {
        val direct = rawSearch(query, limit)
        if (direct.getOrNull()?.isNotEmpty() == true || direct.isFailure) return direct

        val terms = searchTerms(query)
        if (terms.isEmpty()) return direct

        val cleaned = terms.joinToString(" ")
        if (!cleaned.equals(query.trim(), ignoreCase = true)) {
            val second = rawSearch(cleaned, limit)
            if (second.getOrNull()?.isNotEmpty() == true) return second
        }

        // Pass 3: the longest words are the distinctive ones. Pool what each returns and
        // keep the songs that account for most of what was actually asked for.
        val pool = LinkedHashMap<String, Song>()
        var albums: List<Album> = emptyList()
        var artists: List<Artist> = emptyList()
        for (term in terms.sortedByDescending { it.length }.take(2)) {
            val wide = rawSearch(term, WIDE_LIMIT).getOrNull() ?: continue
            wide.song.forEach { pool.putIfAbsent(it.id, it) }
            if (albums.isEmpty()) albums = wide.album
            if (artists.isEmpty()) artists = wide.artist
        }
        if (pool.isEmpty()) return direct

        val needed = maxOf(1, (terms.size * 3 + 4) / 5)   // ~three fifths of the words
        val ranked = pool.values
            .map { song ->
                val text = normaliseForSearch("${song.artist.orEmpty()} ${song.title} ${song.album.orEmpty()}")
                song to terms.count { text.contains(it) }
            }
            .filter { it.second >= needed }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(limit)

        if (ranked.isEmpty()) return direct
        return Result.success(SearchResult3(song = ranked, album = albums, artist = artists))
    }

    private suspend fun rawSearch(query: String, limit: Int): Result<SearchResult3> =
        client.call(
            "search3",
            listOf(
                "query" to query,
                "songCount" to limit.toString(),
                "albumCount" to limit.toString(),
                "artistCount" to limit.toString(),
            ),
        ).map { it.searchResult3 ?: SearchResult3() }

    suspend fun playlists(): Result<List<Playlist>> =
        client.call("getPlaylists").map { it.playlists?.playlist.orEmpty() }

    suspend fun playlist(id: String): Result<Playlist> =
        client.call("getPlaylist", listOf("id" to id)).mapCatching {
            it.playlist ?: throw SubsonicException(SubsonicFailure.Unexpected("Playlist $id not found"))
        }

    /**
     * Gotcha #1: playlist names contain spaces and are recreated nightly by a cron job,
     * so they can never be hardcoded or guessed. Exact match wins; a single substring
     * hit is accepted; anything ambiguous fails loudly with the candidates listed.
     */
    /**
     * @param loose also accepts a playlist whose name is contained *in* [name], so
     *   "Gnx Radio" finds the playlist called "Gnx". Only for playing: a loose match that
     *   picks the wrong list is obvious and instantly undone, whereas the same mistake
     *   while deleting or editing is not, so those callers stay strict.
     */
    suspend fun findPlaylistByName(name: String, loose: Boolean = false): Result<Playlist> {
        val all = playlists().getOrElse { return Result.failure(it) }
        val needle = name.trim().lowercase()

        all.firstOrNull { it.name.trim().lowercase() == needle }?.let { return Result.success(it) }

        val partial = all.filter { it.name.lowercase().contains(needle) }
        if (partial.size == 1) return Result.success(partial.single())

        if (loose && partial.isEmpty()) {
            val reverse = all.filter {
                val candidate = it.name.trim().lowercase()
                candidate.length >= 3 && needle.contains(candidate)
            }
            // Longest wins: "Daily Mix 1" beats a bare "Mix" for "daily mix 1 radio".
            reverse.maxByOrNull { it.name.length }?.let { return Result.success(it) }
        }

        return when (partial.size) {
            0 -> Result.failure(
                SubsonicException(
                    SubsonicFailure.Unexpected(
                        "No playlist matching \"$name\". Existing: ${all.joinToString { it.name }}"
                    )
                )
            )
            else -> Result.failure(
                SubsonicException(
                    SubsonicFailure.Unexpected(
                        "\"$name\" is ambiguous — matches: ${partial.joinToString { it.name }}"
                    )
                )
            )
        }
    }

    suspend fun createPlaylist(name: String, songIds: List<String> = emptyList()): Result<Unit> =
        client.call(
            "createPlaylist",
            buildList {
                add("name" to name)
                songIds.forEach { add("songId" to it) }
            },
        ).map { }

    suspend fun addToPlaylist(playlistId: String, songIds: List<String>): Result<Unit> =
        client.call(
            "updatePlaylist",
            buildList {
                add("playlistId" to playlistId)
                songIds.forEach { add("songIdToAdd" to it) }
            },
        ).map { }

    suspend fun removeFromPlaylist(playlistId: String, indexes: List<Int>): Result<Unit> =
        client.call(
            "updatePlaylist",
            buildList {
                add("playlistId" to playlistId)
                // Descending, so earlier removals do not shift the indexes still to come.
                indexes.sortedDescending().forEach { add("songIndexToRemove" to it.toString()) }
            },
        ).map { }

    /** Rename in place, keeping the playlist's id and therefore its play history. */
    suspend fun renamePlaylist(playlistId: String, name: String): Result<Unit> =
        client.call(
            "updatePlaylist",
            listOf("playlistId" to playlistId, "name" to name),
        ).map { }

    suspend fun deletePlaylist(id: String): Result<Unit> =
        client.call("deletePlaylist", listOf("id" to id)).map { }

    suspend fun albums(type: String = "newest", size: Int = 50, offset: Int = 0): Result<List<Album>> =
        client.call(
            "getAlbumList2",
            listOf("type" to type, "size" to size.toString(), "offset" to offset.toString()),
        ).map { it.albumList2?.album.orEmpty() }

    suspend fun album(id: String): Result<Album> =
        client.call("getAlbum", listOf("id" to id)).mapCatching {
            it.album ?: throw SubsonicException(SubsonicFailure.Unexpected("Album $id not found"))
        }

    suspend fun artists(): Result<List<Artist>> =
        client.call("getArtists").map { it.artists?.all.orEmpty() }

    suspend fun artist(id: String): Result<Artist> =
        client.call("getArtist", listOf("id" to id)).mapCatching {
            it.artist ?: throw SubsonicException(SubsonicFailure.Unexpected("Artist $id not found"))
        }

    suspend fun startScan(): Result<Unit> = client.call("startScan").map { }

    suspend fun scanStatus(): Result<Boolean> =
        client.call("getScanStatus").map { it.scanStatus?.scanning ?: false }

    suspend fun scrobble(songId: String, submission: Boolean = true): Result<Unit> =
        client.call("scrobble", listOf("id" to songId, "submission" to submission.toString())).map { }

    suspend fun coverArtUrl(coverArtId: String?, size: Int = 512): String? {
        if (coverArtId.isNullOrBlank()) return null
        return client.mediaUrl(
            "getCoverArt",
            listOf("id" to coverArtId, "size" to size.toString()),
        ).getOrNull()
    }

    suspend fun streamUrl(songId: String): Result<String> {
        val bitRate = maxBitRate()
        val params = buildList {
            add("id" to songId)
            if (bitRate > 0) add("maxBitRate" to bitRate.toString())
        }
        return client.mediaUrl("stream", params)
    }

}
