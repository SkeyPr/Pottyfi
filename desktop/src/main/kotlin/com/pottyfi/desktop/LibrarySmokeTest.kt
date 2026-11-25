package com.pottyfi.desktop

import com.pottyfi.desktop.art.stableKey
import com.pottyfi.desktop.settings.FileKeyValueStore
import com.pottyfi.shared.data.LibraryUiState
import com.pottyfi.shared.data.PlayedSong
import com.pottyfi.shared.data.RecentPlaysStore
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Artist
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.desktop.playback.Downloads
import com.pottyfi.shared.data.pi.DriveReset
import com.pottyfi.shared.data.pi.DriveStatus
import com.pottyfi.shared.data.lyrics.Lyrics
import com.pottyfi.shared.theme.AmbientPalette
import okhttp3.OkHttpClient
import java.security.MessageDigest
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Checks the desktop pieces that fail *silently* when they are wrong.
 *
 * The artwork key and the play-history file are both of that kind: a wrong cache key
 * does not error, it just refetches everything forever (which is exactly how the phone
 * app grew a 31,000-entry artwork cache), and a store that cannot write loses the play
 * history without complaining. The shared library rules are checked here too, because
 * this is the first thing to exercise them outside the phone.
 */
private var failures = 0

/** Hue in degrees of an ARGB value, for asserting what colour a palette came out. */
private fun hueOf(argb: Long): Float {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val hi = max(r, max(g, b)); val lo = min(r, min(g, b)); val d = hi - lo
    if (d == 0f) return 0f
    val h = when (hi) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }
    return (h + 360f) % 360f
}

private fun lightnessOf(argb: Long): Float {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return (max(r, max(g, b)) + min(r, min(g, b))) / 2f
}

private fun check(label: String, condition: Boolean, note: String = "") {
    val mark = if (condition) "ok " else "FAIL"
    if (!condition) failures++
    println("  %-52s %s %s".format(label, mark, note))
}

fun main() {
    println()
    println("  Artwork cache key")
    println("  " + "-".repeat(66))

    // The two URLs below are the same picture reached two ways: different host, and a
    // fresh auth salt. They must produce one key, or every load is a cache miss.
    val lan = "http://192.168.1.35:4533/rest/getCoverArt?id=al-abc123&size=400&u=x&s=aaaa&t=1111&v=1.16.1&f=json"
    val tail = "http://100.125.230.122:4533/rest/getCoverArt?id=al-abc123&size=400&u=x&s=bbbb&t=2222&v=1.16.1&f=json"
    check("same cover over LAN and Tailscale -> one key", stableKey(lan) == stableKey(tail), stableKey(lan).orEmpty())
    check("key ignores the auth salt", stableKey(lan)?.contains("aaaa") == false)
    check("different size -> different key", stableKey(lan) != stableKey(lan.replace("size=400", "size=200")))
    check("different cover -> different key", stableKey(lan) != stableKey(lan.replace("al-abc123", "al-xyz789")))
    check("a stream URL is not artwork", stableKey(lan.replace("getCoverArt", "stream")) == null)
    check("null in, null out", stableKey(null) == null)

    println()
    println("  Play history on disk")
    println("  " + "-".repeat(66))

    val dir = File(System.getProperty("java.io.tmpdir"), "pottyfi-smoke-${System.nanoTime()}")
    dir.mkdirs()
    val file = File(dir, "recent.properties")
    try {
        val song = Song(id = "song-1", title = "3005", artist = "Childish Gambino", album = "Because The Internet")
        RecentPlaysStore(FileKeyValueStore(file)).record(song)
        check("the file was written", file.exists())

        // A second store reading the same file is what a restart looks like.
        val reloaded = RecentPlaysStore(FileKeyValueStore(file)).recent.value
        check("one play survives a restart", reloaded.size == 1)
        check("it is the right song", reloaded.firstOrNull()?.song?.title == "3005")

        // Playing the same thing again must move it up, not add a row.
        val store = RecentPlaysStore(FileKeyValueStore(file))
        store.record(song)
        check("a repeat bumps the count, not the row count", store.recent.value.size == 1)
        check("the count went to 2", store.recent.value.first().playCount == 2)

        store.record(song.copy(id = "song-2", title = "Sweatpants"))
        check("a different song is a new row", store.recent.value.size == 2)
        check("newest is first", store.recent.value.first().song.title == "Sweatpants")
    } finally {
        dir.deleteRecursively()
    }

    println()
    println("  Shared library rules")
    println("  " + "-".repeat(66))

    // The Drake case, which is why mergedArtists exists: five rows, one person.
    val state = LibraryUiState(
        artists = listOf(
            Artist(id = "1", name = "Drake", albumCount = 4),
            Artist(id = "2", name = "Drake, 21 Savage", albumCount = 1),
            Artist(id = "3", name = "Drake & Don Toliver", albumCount = 1),
            Artist(id = "4", name = "Yeat, Drake", albumCount = 1),
            Artist(id = "5", name = "Travis Scott", albumCount = 3),
        ),
        allAlbums = listOf(
            Album(id = "a1", name = "OCTANE", artist = "Don Toliver", songCount = 15),
            Album(id = "a2", name = "Loose single", artist = "Nobody", songCount = 1),
            Album(id = "a3", name = "Watch The Throne", artist = "Jay-Z, Kanye West", songCount = 16),
        ),
        albumNames = setOf("octane", "watch the throne", "loose single"),
        playlists = listOf(
            Playlist(id = "p1", name = "Ride", songCount = 30),
            Playlist(id = "p2", name = "OCTANE", songCount = 15),
        ),
        recentSongs = listOf(
            Song(id = "s1", title = "E85", artist = "Don Toliver", albumId = "a3"),
        ),
        playlistPlayCounts = mapOf("p1" to 7),
    )

    val names = state.mergedArtists.map { it.name }
    check("five Drake rows become one Drake", names.count { it.equals("Drake", true) } == 1)
    check("the collaborators survive", names.any { it == "21 Savage" } && names.any { it == "Yeat" })
    check("Travis Scott is untouched", names.any { it == "Travis Scott" })
    check("the standalone row wins for Drake", state.mergedArtists.first { it.name == "Drake" }.id == "1")

    val split = { credit: String -> com.pottyfi.shared.data.splitArtistCredit(credit) }
    check("Tyler, The Creator stays one person", split("Tyler, The Creator") == listOf("Tyler, The Creator"))
    check("Tyler still splits from collaborators",
        split("Tyler, The Creator, Kali Uchis & Lil Nas X") == listOf("Tyler, The Creator", "Kali Uchis", "Lil Nas X"))
    check("Drake, The Weeknd still splits", split("Drake, The Weeknd") == listOf("Drake", "The Weeknd"))

    // Both visualizers run on this: a tone must light the bar whose pitch range holds it.
    fun loudestBar(hz: Double): Int {
        val fft = com.pottyfi.shared.audio.SpectrumAnalyzer(fftSize = 4096)
        repeat(8192) { fft.push(kotlin.math.sin(2 * Math.PI * hz * it / 44_100).toFloat() * 0.8f) }
        val frame = com.pottyfi.shared.audio.LogBands().analyse(fft.computeDb()!!, 44_100f / 4096)
        return frame.bars.indices.maxByOrNull { frame.bars[it] }!!
    }
    fun expectedBar(hz: Double): Int =
        (48 * kotlin.math.ln(hz / 35.0) / kotlin.math.ln(16_000.0 / 35.0)).toInt()
    check("60Hz and 90Hz light different bars", loudestBar(60.0) != loudestBar(90.0))
    check("100Hz lights its own bar", kotlin.math.abs(loudestBar(100.0) - expectedBar(100.0)) <= 1)
    check("5kHz lights its own bar", kotlin.math.abs(loudestBar(5_000.0) - expectedBar(5_000.0)) <= 1)

    check("single-track albums stay out of Albums", state.visibleAlbums.none { it.songCount == 1 })
    check("real records are in", state.visibleAlbums.size == 2)
    check(
        "recently played sorts first",
        state.visibleAlbums.first().id == "a3",
        "Watch The Throne was just played",
    )

    check("a download-made playlist is filed as an album", state.albumPlaylists.map { it.id } == listOf("p2"))
    check("hand-made playlists stay in Playlists", state.ownPlaylists.map { it.id } == listOf("p1"))

    // The drive reset reported "Drive is back: drive already healthy, nothing to do" when
    // it had done nothing at all, so a reset that found no fault looked like a broken button.
    val noop = DriveStatus(health = "ok", reset = DriveReset(ok = true,
        detail = "2026-11-25 14:58:45 drive already healthy, nothing to do"))
    check("a reset that found nothing wrong says so",
        noop.resetSummary.startsWith("The drive was already fine") &&
            !noop.resetSummary.contains("Drive is back"))
    val fixed = DriveStatus(health = "ok", reset = DriveReset(ok = true,
        detail = "2026-11-25 15:00:02 recovered at step 2 (usbreset)"))
    check("a reset that fixed it says the drive is back",
        fixed.resetSummary == "Drive is back: recovered at step 2 (usbreset)", fixed.resetSummary)
    val broken = DriveStatus(health = "gone", reset = DriveReset(ok = false, detail = ""))
    check("a failed reset says it failed", broken.resetSummary == "Recovery failed")

    // Screens read these several times per recomposition, so each one must be worked
    // out once per state and handed back as the same list after that.
    check("derived lists are computed once per state",
        state.visibleAlbums === state.visibleAlbums &&
            state.mergedArtists === state.mergedArtists &&
            state.visibleArtists === state.visibleArtists &&
            state.visiblePlaylists === state.visiblePlaylists &&
            state.ownPlaylists === state.ownPlaylists)
    // ...and a new state must never inherit the old one's answer.
    val filtered = state.copy(playlistQuery = "throne")
    check("a changed filter is not served a stale cache",
        filtered.visibleAlbums.map { it.id } == listOf("a3") && state.visibleAlbums.size == 2)

    println()
    println("  Ambient palette (shared with the phone)")
    println("  " + "-".repeat(66))

    // A flat red cover must give a red palette. The hue is what the other eleven
    // roles are generated from, so if this drifts the whole scheme drifts.
    val red = AmbientPalette.fromPixels(IntArray(400) { 0xFFCC2020.toInt() })
    check("a red cover yields a palette", red != null)
    // Red straddles 0 degrees, so the range has to wrap rather than read as 340..30.
    check("its accent is red", red?.let { val h = hueOf(it.light); h <= 30f || h >= 340f } == true,
        red?.let { "hue=" + hueOf(it.light).toInt() }.orEmpty())
    check("surfaces are dark, not mid-grey", red?.let { lightnessOf(it.ink) < 0.15f } == true)
    check("text colour is near-white", red?.let { lightnessOf(it.bone) > 0.9f } == true)

    val blue = AmbientPalette.fromPixels(IntArray(400) { 0xFF2040CC.toInt() })
    check("a blue cover yields a different palette", blue != null && blue.light != red?.light)
    check("its accent is blue", blue?.let { hueOf(it.light) in 190f..260f } == true,
        blue?.let { "hue=" + hueOf(it.light).toInt() }.orEmpty())

    // Covers that are entirely black, white or grey have no hue to take. Returning
    // null is what keeps the previous palette in place instead of eleven greys.
    check("a greyscale cover is refused", AmbientPalette.fromPixels(IntArray(400) { 0xFF808080.toInt() }) == null)
    check("an all-black cover is refused", AmbientPalette.fromPixels(IntArray(400) { 0xFF000000.toInt() }) == null)
    check("no pixels at all is refused", AmbientPalette.fromPixels(IntArray(0)) == null)

    // A small patch of strong colour should beat a large dull background - that is
    // the whole reason for weighting the vote rather than counting pixels.
    val mostlyBlack = IntArray(1000) { if (it < 60) 0xFF11CC55.toInt() else 0xFF0A0A0A.toInt() }
    val fromPatch = AmbientPalette.fromPixels(mostlyBlack)
    check("6% green on black still reads as green", fromPatch?.let { hueOf(it.light) in 90f..160f } == true,
        fromPatch?.let { "hue=" + hueOf(it.light).toInt() }.orEmpty())

    println()
    println("  Lyrics")
    println("  " + "-".repeat(66))

    val lrc = """
        [ti:Money Trees]
        [00:12.34] Me and my niggas tryna get it
        [00:15.00]
        [01:02.5][02:30.00] Dreams of living life like rappers do
        [00:20.00]  Bump that new E-40
    """.trimIndent()
    val synced = Lyrics.parse(synced = lrc, plain = null)
    check("synced lyrics parse into timed lines", synced is Lyrics.Synced)
    val lines = (synced as? Lyrics.Synced)?.lines.orEmpty()
    check("lines come out in time order", lines.map { it.timeMs } == listOf(12_340L, 15_000L, 20_000L, 62_500L, 150_000L),
        lines.map { it.timeMs }.toString())
    check("a line with two stamps appears at both", lines.count { it.text == "Dreams of living life like rappers do" } == 2)
    check("metadata tags are not lyrics", lines.none { it.text.contains("Money Trees") })
    check("text is trimmed, blank lines kept as pauses", lines[2].text == "Bump that new E-40" && lines[1].text == "")
    val s = synced as Lyrics.Synced
    check("before the first line, nothing is current", s.indexAt(5_000) == -1)
    check("exactly on a stamp, that line is current", s.indexAt(15_000) == 1)
    check("between stamps, the earlier line holds", s.indexAt(61_000) == 2)
    check("after the last line, it stays current", s.indexAt(999_000) == 4)
    check("plain lyrics fall back when there are no stamps",
        Lyrics.parse(synced = null, plain = "line one\nline two") == Lyrics.Plain(listOf("line one", "line two")))
    check("a synced field with no stamps is treated as plain",
        Lyrics.parse(synced = "just words", plain = null) == Lyrics.Plain(listOf("just words")))
    check("nothing at all is None", Lyrics.parse(null, "   ") == Lyrics.None)

    // LRCLIB is community-submitted and some uploads are masked. When there is a choice,
    // the unmasked one wins - so masking has to be recognised, without mistaking
    // ordinary punctuation for it.
    check("a masked slur reads as censored", Lyrics.looksCensored("[00:12.34] Me and my n****s tryna get it"))
    check("a masked curse reads as censored", Lyrics.looksCensored("what the f**k"))
    check("a word dropped for stars reads as censored", Lyrics.looksCensored("bad ***, I said"))
    check("the uncensored line does not", !Lyrics.looksCensored("[00:12.34] Me and my niggas tryna get it"))
    check("arithmetic and footnotes do not", !Lyrics.looksCensored("5 * 3 = 15 (*)"))
    check("no text is not censored", !Lyrics.looksCensored(null))

    // The other masking style on LRCLIB: the word replaced by a dash standing alone.
    // Real lyrics use spaced dashes as punctuation too, so versions are compared by
    // how many masks they carry rather than judged yes/no.
    val dashed = "[00:23.76] I got three young – down to bust out the heat\n[00:30.00] not one of y'all – gon' be – with me"
    val clean = "[00:23.70] I got three young niggas down to bust out the heat\n[00:30.00] not one of y'all hoes gon' be fuckin' with me"
    check("dash-for-a-word reads as censored", Lyrics.looksCensored(dashed))
    check("the dashed version scores worse than the clean one",
        Lyrics.censorScore(dashed) > Lyrics.censorScore(clean),
        "${Lyrics.censorScore(dashed)} vs ${Lyrics.censorScore(clean)}")
    check("a hyphenated word is not a mask", Lyrics.censorScore("chk-chk, grra, Jay-Z") == 0)

    println()
    println("  Downloads surviving a restart")
    println("  " + "-".repeat(66))

    // Constructed against a temp directory, so this touches neither the network nor
    // the audio engine - reaching the real one would start JavaFX and hang a headless
    // run. What is under test is only the restore path.
    val dlRoot = File(System.getProperty("java.io.tmpdir"), "pottyfi-dl-${System.nanoTime()}")
    try {
        val held = File(dlRoot, "downloads").apply { mkdirs() }
        val songId = "1656ef81b9632890d6b16eb2ffaf8ec0"
        val hash = MessageDigest.getInstance("SHA-1").digest(songId.toByteArray())
            .joinToString("") { "%02x".format(it) }
        File(held, hash).writeBytes(ByteArray(2048))
        File(held, "index.tsv").writeText("$hash	$songId")

        val restored = Downloads(OkHttpClient(), dlRoot)
        check("a pinned song is still pinned next launch", restored.isPinned(songId))
        check("its file is found", restored.fileFor(songId) != null)
        check("disk usage is reported", restored.bytesOnDisk() > 2000)

        // A file deleted outside the app must not linger as a phantom pin, or the UI
        // offers to play something that is not there.
        File(held, hash).delete()
        check("a deleted file stops counting as pinned", !Downloads(OkHttpClient(), dlRoot).isPinned(songId))

        // And an index that never got written leaves the pins lost but harmless.
        File(held, "index.tsv").delete()
        check("a missing index is survivable", Downloads(OkHttpClient(), dlRoot).pinned.value.isEmpty())
    } finally {
        dlRoot.deleteRecursively()
    }

    println()
    if (failures == 0) {
        println("  PASS - artwork keys collapse, history persists, library rules hold")
    } else {
        println("  $failures CHECK(S) FAILED")
    }
    println()
    if (failures > 0) kotlin.system.exitProcess(1)
}
