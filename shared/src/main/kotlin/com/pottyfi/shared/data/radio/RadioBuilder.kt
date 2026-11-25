package com.pottyfi.shared.data.radio

import com.pottyfi.shared.subsonic.SharedLog
import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.data.lastfm.LastFmClient
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.fingerprint
import kotlinx.coroutines.delay

/**
 * Builds a station out of songs the library already holds. Downloads nothing.
 *
 * Sources, in order of how well they match:
 *
 *  1. Last.fm's similar tracks for the seed, each looked up in the library.
 *  2. The seed artist's neighbourhood: that artist plus Last.fm's similar artists.
 *  3. The library alone, when Last.fm gives nothing useful.
 *
 * Step 3 exists because Last.fm is not reliable enough to be the only source. Asked for
 * a station around "2000 EXCURSION" it returned nothing for the track and answered
 * artist.getsimilar with a 503, which collapsed the whole station to a couple of songs.
 * A music player going quiet because someone else's API had a bad minute is not
 * acceptable, so the library can carry the station on its own.
 */
class RadioBuilder(
    private val repository: MusicRepository,
    private val lastFm: LastFmClient,
) {

    /** @param misses candidate "artist title" strings the library did not have. */
    data class Station(val songs: List<Song>, val misses: List<String>)

    /**
     * @param exclude song ids already spoken for - what is in the queue, typically.
     *   Fingerprints are checked too, because the same song downloaded twice has two
     *   ids and would otherwise appear twice in one station.
     */
    suspend fun build(
        artist: String,
        title: String?,
        target: Int = RADIO_TARGET,
        exclude: Set<String> = emptySet(),
    ): Station {
        val found = mutableListOf<Song>()
        val misses = mutableListOf<String>()
        val takenPrints = mutableSetOf<String>()

        fun accept(song: Song): Boolean {
            if (song.id in exclude) return false
            val print = song.fingerprint()
            if (print in takenPrints) return false
            if (found.any { it.id == song.id }) return false
            takenPrints += print
            found += song
            return true
        }

        suspend fun consider(candidateArtist: String, candidateTitle: String) {
            if (found.size >= target) return
            val query = "$candidateArtist $candidateTitle".trim()
            val hit = repository.search(query, limit = 5).getOrNull()
                ?.song
                ?.firstOrNull { song -> titleMatches(candidateTitle, song.title) }
            if (hit == null) misses += query else accept(hit)
        }

        if (!title.isNullOrBlank()) {
            val similar = retry { lastFm.similarTracks(artist, title) }.orEmpty()
            SharedLog.i(TAG, "similarTracks($artist, $title) -> ${similar.size}")
            for (candidate in similar.take(RADIO_CANDIDATES)) {
                consider(candidate.artist.name, candidate.name)
                if (found.size >= target) break
            }
        }

        // The artist's neighbourhood. Also the fallback when Last.fm knows nothing
        // about the seed track itself.
        val neighbours = buildList {
            add(artist)
            addAll(retry { lastFm.similarArtists(artist) }.orEmpty())
        }
        SharedLog.i(TAG, "neighbours for $artist -> ${neighbours.size}")

        // With a healthy neighbour list the cap keeps one artist from owning the
        // station. With a short one - Last.fm down, or an artist it does not know -
        // the cap is what makes the station two songs long, so it lifts.
        val perArtist = if (neighbours.size <= 2) target else MAX_PER_ARTIST

        for (neighbour in neighbours.take(RADIO_ARTISTS)) {
            if (found.size >= target) break
            addFrom(neighbour, perArtist, target, found, ::accept)
        }

        // Last resort, no Last.fm involved: the seed artist's own catalogue, then
        // anything sharing the seed's album. Better a station of one artist than
        // silence.
        if (found.size < target) {
            SharedLog.i(TAG, "only ${found.size} of $target after Last.fm; falling back to the library")
            addFrom(artist, target, target, found, ::accept)
        }

        SharedLog.i(TAG, "station for $artist / $title -> ${found.size} songs, ${misses.size} misses")
        return Station(songs = found, misses = misses)
    }

    private suspend fun addFrom(
        artistName: String,
        perArtist: Int,
        target: Int,
        found: List<Song>,
        accept: (Song) -> Boolean,
    ) {
        val songs = repository.search(artistName, limit = 25).getOrNull()?.song.orEmpty()
            .filter { song -> song.artist?.contains(artistName, ignoreCase = true) == true }
        for (song in songs.shuffled()) {
            if (found.size >= target) return
            if (accept(song)) {
                if (found.count { it.artist?.contains(artistName, true) == true } >= perArtist) return
            }
        }
    }

    /**
     * One retry on failure. Last.fm answers 503 often enough that a single attempt makes
     * the difference between a station and two songs.
     */
    private suspend fun <T> retry(block: suspend () -> Result<T>): T? {
        block().getOrNull()?.let { return it }
        delay(RETRY_DELAY_MS)
        return block().getOrNull()
    }

    companion object {
        private const val TAG = "RadioBuilder"
        const val RADIO_CANDIDATES = 25
        const val RADIO_TARGET = 15
        const val RADIO_ARTISTS = 12
        const val MAX_PER_ARTIST = 2
        private const val RETRY_DELAY_MS = 400L

        /**
         * Does a library song's title correspond to the suggested one?
         *
         * Substring matching alone is how "Macacoa 2000 (from GTAVI: The Album)" ended
         * up in a Travis Scott station: a candidate called "2000" is a substring of it.
         * So a loose match has to clear two bars - the candidate must be substantial,
         * and it must line up at a word boundary rather than anywhere in the string.
         */
        internal fun titleMatches(candidate: String, songTitle: String): Boolean {
            val wanted = normalise(candidate)
            val actual = normalise(songTitle)
            if (wanted.isEmpty() || actual.isEmpty()) return false
            if (wanted == actual) return true
            // "Antidote" should still match "Antidote (feat. ...)", so a prefix counts.
            if (actual.startsWith("$wanted ")) return true
            // Anything else has to be a long, whole-word match. Four characters of
            // digits is not enough to claim two songs are the same song.
            if (wanted.length < MIN_LOOSE_MATCH) return false
            return actual.contains(" $wanted ") || actual.endsWith(" $wanted")
        }

        private const val MIN_LOOSE_MATCH = 8

        private fun normalise(text: String): String =
            text.lowercase().replace("[^a-z0-9]+".toRegex(), " ").trim()
    }
}
