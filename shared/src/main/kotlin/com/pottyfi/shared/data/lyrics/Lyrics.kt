package com.pottyfi.shared.data.lyrics

/**
 * A song's words, in the one shape the player has to handle.
 *
 * Sealed so a screen cannot forget a case: synced lines that follow the playhead,
 * plain text with no timing, a track that is known to be instrumental, or nothing.
 * Parsing happens once, here, where the text comes in; nothing downstream ever
 * sees an LRC string.
 */
sealed interface Lyrics {

    /** One timed line. Empty text is a deliberate pause in the song, not a gap in the data. */
    data class Line(val timeMs: Long, val text: String)

    /** Lines in time order, with a fast answer to "which line is playing now?". */
    data class Synced(val lines: List<Line>) : Lyrics {
        private val times = LongArray(lines.size) { lines[it].timeMs }

        /**
         * Index of the line playing at [positionMs], or -1 before the first one.
         *
         * Asked about ten times a second while the player is open, so it is a binary
         * search over a primitive array rather than a scan of the list.
         */
        fun indexAt(positionMs: Long): Int {
            var lo = 0
            var hi = times.size - 1
            var found = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (times[mid] <= positionMs) {
                    found = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return found
        }
    }

    data class Plain(val lines: List<String>) : Lyrics

    data object Instrumental : Lyrics

    data object None : Lyrics

    companion object {
        /**
         * Masking as community uploads do it:
         *  - a letter run into two or more stars or hashes ("n****s", "f**k")
         *  - a word replaced outright by three or more of them
         *  - a word replaced by an en or em dash standing alone ("three young – down")
         * A lone star (arithmetic, a footnote) and a hyphen inside a word ("Jay-Z",
         * "chk-chk") are not it.
         */
        private val MASK = Regex("""[A-Za-z][*#]{2,}|(^|\s)[*#]{3,}|\s[–—]\s""")

        /**
         * How many masks the text carries.
         *
         * A count, not a yes/no, because a spaced dash is also ordinary punctuation:
         * two uploads of the same song share their real punctuation, so whichever has
         * fewer marks is the one with fewer words removed.
         */
        fun censorScore(text: String?): Int = text?.let { MASK.findAll(it).count() } ?: 0

        /** True when the text carries any masking at all. */
        fun looksCensored(text: String?): Boolean = censorScore(text) > 0

        // [mm:ss], [mm:ss.x], [mm:ss.xx] or [mm:ss.xxx] - LRC files use all four.
        private val STAMP = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

        /**
         * Builds the best form available: synced if the text carries timestamps,
         * plain otherwise. A "synced" field with no stamps in it is treated as plain,
         * because that is what it actually is.
         */
        fun parse(synced: String?, plain: String?, instrumental: Boolean = false): Lyrics {
            val timed = synced?.let(::parseLrc).orEmpty()
            if (timed.isNotEmpty()) return Synced(timed)

            val text = (synced?.takeIf { it.isNotBlank() && !STAMP.containsMatchIn(it) } ?: plain)
                ?.lines()?.map { it.trim() }
                ?.dropWhile { it.isEmpty() }?.dropLastWhile { it.isEmpty() }
                .orEmpty()
            if (text.isNotEmpty()) return Plain(text)
            return if (instrumental) Instrumental else None
        }

        /** Every timed line, sorted. Metadata tags like [ti:...] carry no time and drop out. */
        private fun parseLrc(text: String): List<Line> =
            text.lineSequence()
                .flatMap { raw ->
                    val stamps = STAMP.findAll(raw).toList()
                    // Only stamps at the start of the line count; a bracket mid-lyric is lyric.
                    val leading = stamps.takeWhileContiguousFrom(raw)
                    if (leading.isEmpty()) return@flatMap emptySequence()
                    val words = raw.substring(leading.last().range.last + 1).trim()
                    leading.asSequence().map { Line(toMillis(it), words) }
                }
                .sortedBy { it.timeMs }
                .toList()

        private fun List<MatchResult>.takeWhileContiguousFrom(raw: String): List<MatchResult> {
            val out = mutableListOf<MatchResult>()
            var at = raw.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            for (m in this) {
                if (m.range.first != at) break
                out += m
                at = m.range.last + 1
            }
            return out
        }

        private fun toMillis(m: MatchResult): Long {
            val (min, sec, frac) = m.destructured
            // ".5" is half a second, ".05" is fifty milliseconds: pad on the right.
            val ms = frac.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            return min.toLong() * 60_000 + sec.toLong() * 1_000 + ms
        }
    }
}
