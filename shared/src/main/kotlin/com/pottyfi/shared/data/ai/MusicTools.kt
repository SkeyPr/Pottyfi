package com.pottyfi.shared.data.ai

import com.pottyfi.shared.data.MusicRepository
import com.pottyfi.shared.data.groq.FunctionSpec
import com.pottyfi.shared.data.groq.ToolDefinition
import com.pottyfi.shared.data.lastfm.LastFmClient
import com.pottyfi.shared.data.pi.DownloadMonitor
import com.pottyfi.shared.data.pi.JobSummary
import com.pottyfi.shared.data.pi.PottyFiApiClient
import com.pottyfi.shared.data.RecentPlaysStore
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.shared.subsonic.SubsonicException
import com.pottyfi.shared.subsonic.fingerprint
import com.pottyfi.shared.data.MusicPlayer
import com.pottyfi.shared.data.radio.RadioBuilder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The tools the model is allowed to call, and the code that runs them.
 *
 * Everything here goes through the same repository and player the UI uses, so the agent
 * and the buttons can never disagree about what is playing.
 */
class MusicTools(
    private val repository: MusicRepository,
    private val player: MusicPlayer,
    private val api: PottyFiApiClient,
    private val lastFm: LastFmClient,
    private val recentPlays: RecentPlaysStore,
    private val downloads: DownloadMonitor,
) {

    /** Song rows the model has seen this session, so it can play by id without re-searching. */
    private val knownSongs = mutableMapOf<String, Song>()

    val definitions: List<ToolDefinition> = listOf(
        tool(
            name = "search_library",
            description = "Search the Navidrome library by plain text. Matches song titles, artists and album names only — there is no mood or genre metadata.",
        ) {
            putJsonObject("query") {
                put("type", "string")
                put("description", "Text to search for, e.g. an artist name or exact song title")
            }
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "Maximum results, default 10")
            }
        },
        tool(
            name = "list_playlists",
            description = "List every playlist on the server with its exact name, id and song count. Always call this before touching a playlist — names change.",
        ) {},
        tool(
            name = "get_playlist",
            description = "Get the songs in a playlist by name, with their positions.",
        ) {
            putJsonObject("name") {
                put("type", "string")
                put("description", "Playlist name; matched case-insensitively")
            }
        },
        tool(
            name = "create_playlist",
            description = "Create a new playlist, optionally with songs.",
        ) {
            putJsonObject("name") { put("type", "string") }
            putJsonObject("song_ids") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
                put("description", "Song ids from search results. Never invent these.")
            }
        },
        tool(
            name = "add_to_playlist",
            description = "Add songs to an existing playlist. Refuses and reports back if any of " +
                "them are already in it, so the user can be warned instead of ending up with " +
                "the same song twice.",
        ) {
            putJsonObject("playlist") { put("type", "string") }
            putJsonObject("song_ids") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
            }
            putJsonObject("allow_duplicates") {
                put("type", "boolean")
                put(
                    "description",
                    "Only set true after the user has been told about the duplicates and said " +
                        "to add them anyway. Never set it on the first attempt.",
                )
            }
        },
        tool(
            name = "delete_playlist",
            description = "Delete a playlist. Only for playlists the user has explicitly asked to " +
                "delete, by name. Never delete one to tidy up on your own initiative.",
        ) {
            putJsonObject("name") { put("type", "string") }
        },
        tool(
            name = "remove_from_playlist",
            description = "Remove songs from a playlist by their zero-based positions, as returned by get_playlist.",
        ) {
            putJsonObject("playlist") { put("type", "string") }
            putJsonObject("indexes") {
                put("type", "array")
                putJsonObject("items") { put("type", "integer") }
            }
        },
        tool(
            name = "play_songs",
            description = "Replace the queue with these songs and start playing immediately.",
        ) {
            putJsonObject("song_ids") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
            }
        },
        tool(
            name = "queue_songs",
            description = "Add songs to the END of the current queue without interrupting playback. " +
                "Use for \"add this to the queue\" / \"queue this up\".",
        ) {
            putJsonObject("song_ids") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
            }
        },
        tool(
            name = "play_next",
            description = "Insert songs immediately AFTER the track playing now, so they are what " +
                "comes up next. Use for \"play this next\" / \"put this after this song\" — not " +
                "queue_songs, which drops them at the bottom of the queue.",
        ) {
            putJsonObject("song_ids") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
            }
        },
        tool(
            name = "play_playlist",
            description = "Play, shuffle or queue a whole playlist by name. This is how you play " +
                "ANY saved list, including every station the user has built — those are stored as " +
                "playlists with names like \"Victory Lap Radio\" or \"Sprinter Radio\". For \"play " +
                "the X radio\", try this FIRST with \"X Radio\" before reaching for play_radio.",
        ) {
            putJsonObject("name") {
                put("type", "string")
                put("description", "Playlist name; matched case-insensitively, partial names allowed")
            }
            putJsonObject("shuffle") {
                put("type", "boolean")
                put("description", "Start in a random order. Default false.")
            }
            putJsonObject("mode") {
                put("type", "string")
                put(
                    "description",
                    "\"play\" (default, replaces the queue), \"next\" (after the current track), " +
                        "or \"queue\" (append to the end).",
                )
            }
        },
        tool(
            name = "player_control",
            description = "Control playback.",
        ) {
            putJsonObject("action") {
                put("type", "string")
                put("description", "One of: pause, resume, next, previous, stop, shuffle")
            }
        },
        tool(
            name = "now_playing",
            description = "What is playing right now, and what is queued.",
        ) {},
        tool(
            name = "recently_played",
            description = "The user's own listening history from this app, newest first. Use it for " +
                "\"what have I been listening to\", \"what did I play earlier\", \"play that song " +
                "from before\". This is the app's own record — Navidrome only sees plays that " +
                "were scrobbled, so do not use search or the server for this.",
        ) {
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "How many entries, default 15, max 60")
            }
        },
        tool(
            name = "trigger_scan",
            description = "Ask Navidrome to rescan the music folder. Use after downloading something new.",
        ) {},
        tool(
            name = "download_music",
            required = listOf("query"),
            description = "Download music that is NOT already in the library. Accepts a song (artist and title, or a Spotify/YouTube track link) OR a whole album or playlist link from Spotify or YouTube - the server expands a collection link by itself, skips every track already owned, and files the rest into a playlist named after the album. Runs in the background and takes a few minutes per track. After it finishes, call trigger_scan, then search_library again before trying to play it.",
        ) {
            putJsonObject("query") {
                put("type", "string")
                put(
                    "description",
                    "Artist and title, a track URL, or an album/playlist URL from Spotify or " +
                        "YouTube. Paste a collection link straight through - do NOT split it " +
                        "into separate songs yourself. For a song, write it as \"Artist - Title\" " +
                        "with the real recording artist first, never the YouTube channel that " +
                        "uploaded it: \"Drake - Cheerios\", not \"JTK23 - Drake - Cheerios\". " +
                        "Leave out upload noise like (Official Audio), (Lyrics) or (Prod. X). " +
                        "The server tidies the credits it is given, and a clean query is what " +
                        "lets it file the track under the right artist.",
                )
            }
            putJsonObject("subfolder") {
                put("type", "string")
                put("description", "Optional folder under the music directory; defaults to Downloads")
            }
            putJsonObject("playlist") {
                put("type", "string")
                put(
                    "description",
                    "OPTIONAL, and normally LEFT OUT. Only set it when the user named a playlist " +
                        "to file the song into, and then use the exact name of one that already " +
                        "exists. Never invent a name: any name given here that does not exist is " +
                        "CREATED on the server, which is how the library filled up with one-song " +
                        "playlists. With no playlist the song simply joins the library.",
                )
            }
        },
        tool(
            name = "get_jobs",
            description = "Status of recent server-side download jobs, newest first. Each job " +
                "comes with a ready-made \"line\" to relay. Ask for a small number: the user " +
                "wants to know what is happening now, not a history.",
        ) {
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "Default 5, maximum 8.")
            }
        },
        tool(
            name = "similar_songs",
            description = "Names songs similar to a seed track using Last.fm. It PLAYS NOTHING and " +
                "DOWNLOADS NOTHING — it is the lookup step before download_songs. If the user " +
                "wants to hear something now (\"play songs like X\"), this is the wrong tool and " +
                "leaves them in silence; use play_radio. Returns each suggestion plus whether the " +
                "library already has it.",
        ) {
            putJsonObject("seed_artist") { put("type", "string") }
            putJsonObject("seed_title") { put("type", "string") }
            putJsonObject("limit") {
                put("type", "integer")
                put("description", "How many suggestions to return, default 12")
            }
        },
        tool(
            name = "download_songs",
            description = "Download several songs at once on the server, optionally filing them into a playlist as each one lands. The playlist is created if it does not exist. Downloads run one at a time and take a few minutes each.",
        ) {
            putJsonObject("queries") {
                put("type", "array")
                putJsonObject("items") { put("type", "string") }
                put("description", "One query per song, e.g. \"Artist Title\"")
            }
            putJsonObject("playlist") {
                put("type", "string")
                put("description", "Playlist to add each song to once downloaded. Created if missing.")
            }
            putJsonObject("subfolder") { put("type", "string") }
        },
        tool(
            name = "download_artist",
            description = "DOWNLOAD an artist's own most popular songs into a playlist. Use this for \"download some songs by X\" or \"get me some X\". If they asked for songs they do NOT already have, set new_only, otherwise an artist they own a lot of just returns what they already own. Do NOT use similar_songs for that — similar_songs needs a specific seed track and finds OTHER artists, which is not what was asked.",
        ) {
            putJsonObject("artist") {
                put("type", "string")
                put("description", "Artist name, spelled exactly as the user wrote it.")
            }
            putJsonObject("count") {
                put("type", "integer")
                put("description", "How many songs, default 20")
            }
            putJsonObject("playlist") {
                put("type", "string")
                put("description", "Playlist name. Defaults to \"<Artist> Mix\".")
            }
            putJsonObject("new_only") {
                put("type", "boolean")
                put("description", "True when they asked for songs they do NOT already have, or for new music only. Leave false for a plain \"make me an X mix\", where familiar tracks are the point.")
            }
        },
        tool(
            name = "download_radio",
            description = "DOWNLOAD a radio station for a seed song into its own playlist. Use this whenever the user asks to *download* or *make* or *build* a radio (e.g. \"download Victory Lap fred again radio\"). The server finds similar tracks, keeps the ones already owned so the playlist plays immediately, downloads the rest, and files everything into a playlist. Prefer this over chaining similar_songs and download_songs.",
        ) {
            putJsonObject("seed_artist") {
                put("type", "string")
                put("description", "Artist of the seed song, spelled exactly as the user wrote it. Keep punctuation such as the trailing dots in \"Fred again..\" and the \$ in \"A\$AP Rocky\" — Last.fm will not match without them.")
            }
            putJsonObject("seed_title") { put("type", "string") }
            putJsonObject("count") {
                put("type", "integer")
                put("description", "How many tracks, default 20")
            }
            putJsonObject("playlist") {
                put("type", "string")
                put("description", "Playlist name. Defaults to \"<Title> Radio\".")
            }
        },
        tool(
            name = "play_radio",
            description = "PLAY a station right now out of songs ALREADY in the library, and start " +
                "it immediately. Downloads nothing. Use this for \"play a radio for X\", \"play " +
                "songs like X\", \"put on an X radio\" when no saved playlist matches — check " +
                "play_playlist first. If the user asked to DOWNLOAD or BUILD a radio, use " +
                "download_radio instead.",
        ) {
            putJsonObject("seed_artist") { put("type", "string") }
            putJsonObject("seed_title") {
                put("type", "string")
                put(
                    "description",
                    "Seed song title. OPTIONAL — leave it out for \"play a Drake radio\" and the " +
                        "station is built from that artist instead. Do not guess a title, and do " +
                        "not guess which artist a title belongs to: pass only what the user said, " +
                        "and the library decides the rest.",
                )
            }
            putJsonObject("playlist") {
                put("type", "string")
                put("description", "Optional existing playlist to also add the matches to")
            }
            putJsonObject("download_missing") {
                put("type", "boolean")
                put("description", "Download up to 5 similar songs not in the library. Default false; only set true if the user asked for new music.")
            }
        },
        tool(
            name = "list_scripts",
            description = "List the maintenance scripts that can be run on the server, and whether each is currently running.",
        ) {},
        tool(
            name = "run_script",
            description = "Run one of the server's maintenance scripts by name (see list_scripts). These rebuild playlist folders from Spotify, take a long time, and rescan the library when finished.",
        ) {
            putJsonObject("name") {
                put("type", "string")
                put("description", "Script key from list_scripts, e.g. dailymix or daylist")
            }
        },
        tool(
            name = "get_script_log",
            description = "Read the tail of a script's log, to see what it did or why it failed.",
        ) {
            putJsonObject("name") { put("type", "string") }
            putJsonObject("lines") {
                put("type", "integer")
                put("description", "How many trailing lines, default 30")
            }
        },
        tool(
            name = "server_status",
            description = "Health of the Raspberry Pi: Navidrome state, disk space, load, song count, running jobs.",
        ) {},
    )

    /**
     * @return a JSON string handed straight back to the model as the tool result.
     */
    suspend fun execute(name: String, args: JsonObject): String = try {
        when (name) {
            "search_library" -> searchLibrary(args)
            "list_playlists" -> listPlaylists()
            "get_playlist" -> getPlaylist(args)
            "create_playlist" -> createPlaylist(args)
            "add_to_playlist" -> addToPlaylist(args)
            "delete_playlist" -> deletePlaylist(args)
            "remove_from_playlist" -> removeFromPlaylist(args)
            "play_songs" -> playSongs(args, QueueMode.Play)
            "queue_songs" -> playSongs(args, QueueMode.Queue)
            "play_next" -> playSongs(args, QueueMode.Next)
            "play_playlist" -> playPlaylist(args)
            "player_control" -> playerControl(args)
            "now_playing" -> nowPlaying()
            "recently_played" -> recentlyPlayed(args)
            "trigger_scan" -> triggerScan()
            "download_music" -> downloadMusic(args)
            "get_jobs" -> getJobs(args)
            "server_status" -> serverStatus()
            "list_scripts" -> listScripts()
            "run_script" -> runScript(args)
            "get_script_log" -> getScriptLog(args)
            "play_radio" -> playRadio(args)
            "similar_songs" -> similarSongs(args)
            "download_songs" -> downloadSongs(args)
            "download_radio" -> downloadRadio(args)
            "download_artist" -> downloadArtist(args)
            else -> error("Unknown tool: $name")
        }
    } catch (e: Exception) {
        // Errors go back to the model as data, so it can recover rather than the chat dying.
        failure(e.userMessage())
    }

    private suspend fun searchLibrary(args: JsonObject): String {
        val query = args.string("query") ?: return failure("query is required")
        val limit = args.int("limit") ?: 10
        val result = repository.search(query, limit).getOrElse { return failure(it.userMessage()) }
        result.song.forEach { knownSongs[it.id] = it }

        return buildJsonObject {
            put("query", query)
            put("count", result.song.size)
            put("songs", buildJsonArray {
                result.song.take(limit).forEach { song ->
                    add(buildJsonObject {
                        put("id", song.id)
                        put("title", song.title)
                        put("artist", song.artist ?: "")
                        put("album", song.album ?: "")
                    })
                }
            })
        }.toString()
    }

    private suspend fun listPlaylists(): String {
        val playlists = repository.playlists().getOrElse { return failure(it.userMessage()) }
        return buildJsonObject {
            put("playlists", buildJsonArray {
                playlists.forEach { playlist ->
                    add(buildJsonObject {
                        put("id", playlist.id)
                        put("name", playlist.name)
                        put("songCount", playlist.songCount)
                    })
                }
            })
        }.toString()
    }

    private suspend fun getPlaylist(args: JsonObject): String {
        val name = args.string("name") ?: return failure("name is required")
        val match = repository.findPlaylistByName(name).getOrElse { return failure(it.userMessage()) }
        val full = repository.playlist(match.id).getOrElse { return failure(it.userMessage()) }
        full.entries.forEach { knownSongs[it.id] = it }

        return buildJsonObject {
            put("playlist", full.name)
            put("id", full.id)
            put("songs", buildJsonArray {
                full.entries.forEachIndexed { index, song ->
                    add(buildJsonObject {
                        put("index", index)
                        put("id", song.id)
                        put("title", song.title)
                        put("artist", song.artist ?: "")
                    })
                }
            })
        }.toString()
    }

    private suspend fun createPlaylist(args: JsonObject): String {
        val name = args.string("name") ?: return failure("name is required")
        val songIds = args.stringList("song_ids")
        repository.createPlaylist(name, songIds).getOrElse { return failure(it.userMessage()) }
        return success("Created playlist \"$name\" with ${songIds.size} songs")
    }

    /**
     * Subsonic will store the same song twice without complaint, so the duplicate check
     * lives here rather than on the server: the model gets told what is already in the
     * list and has to come back with allow_duplicates before anything is written.
     */
    private suspend fun addToPlaylist(args: JsonObject): String {
        val name = args.string("playlist") ?: return failure("playlist is required")
        val songIds = args.stringList("song_ids")
        if (songIds.isEmpty()) return failure("song_ids is empty")
        val match = repository.findPlaylistByName(name).getOrElse { return failure(it.userMessage()) }

        if (args.bool("allow_duplicates") != true) {
            val entries = repository.playlist(match.id).getOrElse { return failure(it.userMessage()) }.entries
            val existingIds = entries.mapTo(mutableSetOf()) { it.id }
            // Also fingerprint on title+artist: the library holds some songs as two files,
            // so a fresh id can still be the same song to anyone reading the playlist.
            val existingPrints = entries.mapTo(mutableSetOf()) { it.fingerprint() }
            val duplicates = songIds.filter { id ->
                id in existingIds || knownSongs[id]?.fingerprint()?.let { it in existingPrints } == true
            }
            if (duplicates.isNotEmpty()) {
                val fresh = songIds - duplicates.toSet()
                val names = duplicates.map { knownSongs[it]?.title ?: it }
                return buildJsonObject {
                    put("ok", false)
                    put("duplicates", buildJsonArray { names.forEach { add(JsonPrimitive(it)) } })
                    put("alreadyInPlaylist", duplicates.size)
                    put("wouldBeNew", fresh.size)
                    put(
                        "error",
                        "Nothing was added. Already in \"${match.name}\": ${names.joinToString()}. " +
                            "TELL THE USER these are already in the playlist and ask whether to add " +
                            "them again" +
                            if (fresh.isNotEmpty()) {
                                ", or to add only the ${fresh.size} new one(s). To add only the new " +
                                    "ones, call add_to_playlist again with just those ids."
                            } else {
                                ". Only retry with allow_duplicates=true if they say yes."
                            },
                    )
                }.toString()
            }
        }

        repository.addToPlaylist(match.id, songIds).getOrElse { return failure(it.userMessage()) }
        return success("Added ${songIds.size} song(s) to \"${match.name}\"")
    }

    private suspend fun deletePlaylist(args: JsonObject): String {
        val name = args.string("name") ?: return failure("name is required")
        val match = repository.findPlaylistByName(name).getOrElse { return failure(it.userMessage()) }
        repository.deletePlaylist(match.id).getOrElse { return failure(it.userMessage()) }
        return success("Deleted playlist \"${match.name}\" (${match.songCount} songs)")
    }

    private suspend fun removeFromPlaylist(args: JsonObject): String {
        val name = args.string("playlist") ?: return failure("playlist is required")
        val indexes = args.intList("indexes")
        if (indexes.isEmpty()) return failure("indexes is empty")
        val match = repository.findPlaylistByName(name).getOrElse { return failure(it.userMessage()) }
        repository.removeFromPlaylist(match.id, indexes).getOrElse { return failure(it.userMessage()) }
        return success("Removed ${indexes.size} song(s) from \"${match.name}\"")
    }

    private enum class QueueMode(val verb: String) {
        Play("Playing"), Next("Playing next"), Queue("Queued")
    }

    private fun handOff(songs: List<Song>, mode: QueueMode) = when (mode) {
        QueueMode.Play -> player.play(songs)
        QueueMode.Next -> player.playNext(songs)
        QueueMode.Queue -> player.queue(songs)
    }

    private fun playSongs(args: JsonObject, mode: QueueMode): String {
        val songIds = args.stringList("song_ids")
        if (songIds.isEmpty()) return failure("song_ids is empty")

        val songs = songIds.mapNotNull { knownSongs[it] }
        if (songs.isEmpty()) {
            return failure("None of those song ids came from a search this session. Call search_library first and use the ids it returns.")
        }

        handOff(songs, mode)
        return success("${mode.verb} ${songs.size} song(s), starting with \"${songs.first().title}\"")
    }

    /**
     * The one call that plays a saved list. Every station the user has ever built is a
     * playlist, so without this the model had to fetch the whole playlist and replay
     * every id through play_songs — which it mostly did not do, and instead searched for
     * the station's name as if it were a song.
     */
    private suspend fun playPlaylist(args: JsonObject): String {
        val name = args.string("name") ?: return failure("name is required")
        val mode = when (args.string("mode")?.lowercase()) {
            "next" -> QueueMode.Next
            "queue", "append" -> QueueMode.Queue
            else -> QueueMode.Play
        }
        val match = repository.findPlaylistByName(name, loose = true)
            .getOrElse { return failure(it.userMessage()) }
        val full = repository.playlist(match.id).getOrElse { return failure(it.userMessage()) }
        if (full.entries.isEmpty()) return failure("Playlist \"${full.name}\" is empty")
        full.entries.forEach { knownSongs[it.id] = it }

        val songs = if (args.bool("shuffle") == true) full.entries.shuffled() else full.entries
        handOff(songs, mode)
        if (mode == QueueMode.Play) recentPlays.recordPlaylist(full.id, full.name)

        return buildJsonObject {
            put("ok", true)
            put("playlist", full.name)
            put("songs", songs.size)
            put(
                "result",
                "${mode.verb} \"${full.name}\" — ${songs.size} songs" +
                    (if (args.bool("shuffle") == true) ", shuffled" else "") +
                    ", starting with \"${songs.first().title}\".",
            )
        }.toString()
    }

    private fun playerControl(args: JsonObject): String {
        return when (args.string("action")?.lowercase()) {
            "pause" -> { player.pause(); success("Paused") }
            "resume", "play" -> { player.resume(); success("Resumed") }
            "next", "skip" -> { player.next(); success("Skipped to next") }
            "previous", "prev", "back" -> { player.previous(); success("Went back") }
            "stop" -> { player.stop(); success("Stopped") }
            "shuffle" -> { player.toggleShuffle(); success("Toggled shuffle") }
            else -> failure("action must be one of: pause, resume, next, previous, stop, shuffle")
        }
    }

    /** The app's own history — Navidrome only knows about plays a client scrobbled. */
    private fun recentlyPlayed(args: JsonObject): String {
        val limit = (args.int("limit") ?: 15).coerceIn(1, 60)
        val entries = recentPlays.recent.value
        if (entries.isEmpty()) {
            return failure(
                "No listening history yet. It fills up as songs are played in this app; a track " +
                    "counts once it has actually been listened to, not on every skip."
            )
        }
        val now = System.currentTimeMillis()
        entries.forEach { knownSongs[it.song.id] = it.song }
        return buildJsonObject {
            put("ok", true)
            put("count", entries.size)
            put("songs", buildJsonArray {
                entries.take(limit).forEach { played ->
                    add(buildJsonObject {
                        put("id", played.song.id)
                        put("title", played.song.title)
                        put("artist", played.song.artist ?: "")
                        put("album", played.song.album ?: "")
                        put("ago", ago(now - played.playedAt))
                        put("timesPlayed", played.playCount)
                    })
                }
            })
        }.toString()
    }

    private fun ago(millis: Long): String {
        val minutes = millis / 60_000
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 60 * 24 -> "${minutes / 60}h ago"
            else -> "${minutes / (60 * 24)}d ago"
        }
    }

    private fun nowPlaying(): String {
        val state = player.nowPlaying.value
        return buildJsonObject {
            put("isPlaying", state.isPlaying)
            put("title", state.title ?: "")
            put("artist", state.artist ?: "")
            put("album", state.album ?: "")
            put("queueLength", state.queueSize)
            put("queuePosition", state.queueIndex + 1)
        }.toString()
    }

    private suspend fun triggerScan(): String {
        repository.startScan().getOrElse { return failure(it.userMessage()) }
        return success("Rescan started. New files take a few seconds to appear in search.")
    }

    /**
     * Seed song -> Last.fm similar tracks -> whatever of those the library already has,
     * played immediately. Missing tracks are only downloaded when explicitly asked for,
     * since each one writes a real file to the server.
     */
    private suspend fun playRadio(args: JsonObject): String {
        val askedArtist = args.string("seed_artist") ?: return failure("seed_artist is required")
        val askedTitle = args.string("seed_title")

        // Trust the library over the model's memory of who sings what. Asked for a "Victory
        // Lap" radio, the model guessed Nipsey Hussle; the copy actually owned here is Fred
        // again..'s, and seeding Last.fm with the wrong artist builds the wrong station.
        val seedSong = askedTitle?.let { wanted ->
            // An empty result set is a successful call, so takeIf — not ?: — is what makes
            // the title-only retry happen. Without it a bad artist guess ends the search.
            val results = repository.search("$askedArtist $wanted".trim(), limit = 5)
                .getOrNull()?.song?.takeIf { it.isNotEmpty() }
                ?: repository.search(wanted, limit = 5).getOrNull()?.song.orEmpty()
            results.firstOrNull { it.title.equals(wanted, ignoreCase = true) }
                ?: results.firstOrNull { it.title.contains(wanted, ignoreCase = true) }
        }
        val artist = seedSong?.artist?.split(",", "/", "&", "feat.")?.firstOrNull()?.trim()
            ?.takeIf { it.isNotBlank() } ?: askedArtist
        val title = seedSong?.title ?: askedTitle

        val found = mutableListOf<Song>()
        val missing = mutableListOf<String>()
        // The seed itself opens the station when it is owned — that is the song they named.
        seedSong?.let { knownSongs[it.id] = it; found += it }

        val seedDescription = if (title != null) "\"$title\" — $artist" else "$artist radio"

        // The same builder the player uses to extend a queue on its own, so a station
        // the agent puts together and one that grows by itself are assembled the same
        // way instead of being two copies that drift.
        val built = RadioBuilder(repository, lastFm).build(
            artist = artist,
            title = title,
            // The seed already counts toward the station when it is owned.
            target = (RadioBuilder.RADIO_TARGET - found.size).coerceAtLeast(1),
            exclude = found.mapTo(mutableSetOf()) { it.id },
        )
        built.songs.forEach { knownSongs[it.id] = it }
        found += built.songs
        missing += built.misses

        if (found.isEmpty()) {
            // Last resort: the seed is often an album or a saved station rather than an
            // artist — "play me a GNX radio" arrives as seed_artist="gnx", and there is a
            // 29-song "Gnx" playlist sitting right there. Play it instead of giving up.
            for (candidate in listOfNotNull("$askedArtist Radio", askedArtist, askedTitle)) {
                val playlist = repository.findPlaylistByName(candidate, loose = true).getOrNull()
                    ?: continue
                val entries = repository.playlist(playlist.id).getOrNull()?.entries.orEmpty()
                if (entries.isEmpty()) continue
                entries.forEach { knownSongs[it.id] = it }
                player.play(entries.shuffled())
                return success(
                    "No station could be built from the library for $seedDescription, but the " +
                        "playlist \"${playlist.name}\" matched — now playing it shuffled, " +
                        "${entries.size} songs."
                )
            }
            return failure(
                "Nothing in the library matches a station around $seedDescription, and no " +
                    "playlist matches either. Closest misses: ${missing.take(5).joinToString()}. " +
                    "Either the name is spelled differently here, or there is not enough of " +
                    "this kind of music owned yet — download_radio would fetch it."
            )
        }

        // Keep the seed first; shuffle the rest so the same request twice is not identical.
        val station = if (seedSong != null) {
            listOf(seedSong) + found.drop(1).shuffled()
        } else {
            found.shuffled()
        }
        found.clear()
        found += station

        player.play(found)

        // Optionally file the station away as a playlist.
        var addedTo: String? = null
        args.string("playlist")?.let { name ->
            repository.findPlaylistByName(name).getOrNull()?.let { playlist ->
                repository.addToPlaylist(playlist.id, found.map { it.id }).getOrNull()
                addedTo = playlist.name
            }
        }

        val queuedDownloads = mutableListOf<String>()
        if (args.bool("download_missing") == true) {
            for (query in missing.take(RADIO_DOWNLOAD_LIMIT)) {
                api.download(query, "Downloads").getOrNull()?.let { queuedDownloads += query }
            }
        }

        return buildJsonObject {
            put("ok", true)
            put("seed", seedDescription)
            put("playing", found.size)
            put("firstTrack", found.first().title)
            put("notInLibrary", missing.size)
            addedTo?.let { put("addedToPlaylist", it) }
            if (queuedDownloads.isNotEmpty()) put("downloadsStarted", queuedDownloads.size)
            put(
                "result",
                "Now playing a station around $seedDescription — ${found.size} songs from the " +
                    "library, starting with \"${found.first().title}\" by " +
                    "${found.first().artist ?: "unknown"}. It is already playing." +
                    (addedTo?.let { " Also added them to $it." } ?: "") +
                    if (queuedDownloads.isNotEmpty()) {
                        " Started ${queuedDownloads.size} download(s) for missing tracks."
                    } else "",
            )
        }.toString()
    }

    /** Suggestions only — nothing plays, nothing downloads. */
    private suspend fun similarSongs(args: JsonObject): String {
        val artist = args.string("seed_artist") ?: return failure("seed_artist is required")
        val title = args.string("seed_title") ?: return failure("seed_title is required")
        val limit = (args.int("limit") ?: 12).coerceIn(1, 25)

        val similar = lastFm.similarTracks(artist, title)
            .getOrElse { return failure("Last.fm lookup failed: ${it.userMessage()}") }
        if (similar.isEmpty()) return failure("Last.fm knows no similar tracks for \"$title\" by $artist")

        val rows = buildJsonArray {
            for (candidate in similar.take(limit)) {
                val query = "${candidate.artist.name} ${candidate.name}".trim()
                val hit = repository.search(query, limit = 3).getOrNull()?.song?.firstOrNull { song ->
                    song.title.equals(candidate.name, ignoreCase = true) ||
                        song.title.contains(candidate.name, ignoreCase = true)
                }
                hit?.let { knownSongs[it.id] = it }
                add(buildJsonObject {
                    put("query", query)
                    put("artist", candidate.artist.name)
                    put("title", candidate.name)
                    put("inLibrary", hit != null)
                    hit?.let { put("id", it.id) }
                })
            }
        }
        return buildJsonObject {
            put("ok", true)
            put("seed", "$title — $artist")
            put("suggestions", rows)
        }.toString()
    }

    private suspend fun downloadSongs(args: JsonObject): String {
        val queries = args.stringList("queries")
        if (queries.isEmpty()) return failure("queries is empty")
        val playlist = args.string("playlist")

        val started = api.downloadBatch(queries, args.string("subfolder"), playlist)
            .getOrElse { return failure(it.userMessage()) }
        downloads.kick()

        return buildJsonObject {
            put("ok", true)
            put("queued", started.queued)
            playlist?.let { put("playlist", it) }
            put(
                "result",
                "queued=${started.queued}, one at a time, a few " +
                    "minutes each" +
                    (playlist?.let { ", landing in \"$it\"" } ?: "") +
                    ". STILL RUNNING - never claim the songs are ready. These are facts, " +
                    "not a sentence: put them in your own voice.",
            )
        }.toString()
    }

    private suspend fun downloadArtist(args: JsonObject): String {
        val artist = args.string("artist") ?: return failure("artist is required")
        val count = args.int("count")
        val playlist = args.string("playlist")
        val newOnly = args.bool("new_only") ?: false

        // Same endpoint as download_radio: an empty seed title means "this artist's own
        // top tracks" rather than "songs similar to one track".
        val started = api.radio(artist, "", count, playlist, newOnly)
            .getOrElse { return failure(it.userMessage()) }
        started.error?.let { return failure(it) }
        downloads.kick()

        return buildJsonObject {
            put("ok", true)
            put("job_id", started.jobId)
            put("playlist", started.playlist)
            put(
                "result",
                "downloading=$artist top songs into \"${started.playlist}\", " +
                    "one at a time over several minutes. STILL RUNNING - never claim " +
                    "it is finished. Facts, not a sentence: put them in your own voice.",
            )
        }.toString()
    }

    private suspend fun downloadRadio(args: JsonObject): String {
        val artist = args.string("seed_artist") ?: return failure("seed_artist is required")
        val title = args.string("seed_title") ?: return failure("seed_title is required")
        val count = args.int("count")
        val playlist = args.string("playlist")

        val started = api.radio(artist, title, count, playlist)
            .getOrElse { return failure(it.userMessage()) }
        started.error?.let { return failure(it) }
        downloads.kick()

        return buildJsonObject {
            put("ok", true)
            put("job_id", started.jobId)
            put("playlist", started.playlist)
            put(
                "result",
                "Building \"${started.playlist}\" around $artist - $title. Songs already in " +
                    "the library are in it now; the rest download one at a time and appear " +
                    "over the next several minutes. Tell the user it is filling in; do NOT " +
                    "claim it is finished.",
            )
        }.toString()
    }

    private suspend fun listScripts(): String {
        val scripts = api.scripts().getOrElse { return failure(it.userMessage()) }
        return buildJsonObject {
            put("ok", true)
            put("scripts", buildJsonArray {
                scripts.scripts.forEach { script ->
                    add(buildJsonObject {
                        put("name", script.name)
                        put("description", script.description)
                        put("eta", script.eta)
                        put("running", script.running)
                    })
                }
            })
        }.toString()
    }

    private suspend fun runScript(args: JsonObject): String {
        val name = args.string("name") ?: return failure("name is required")
        val started = api.runScript(name).getOrElse { return failure(it.userMessage()) }
        return buildJsonObject {
            put("ok", true)
            put("job_id", started.jobId)
            put("script", started.script)
            put("eta", started.eta)
            put(
                "result",
                if (started.deduplicated) {
                    "already-running=\"$name\" (job ${started.jobId}), no second copy. Your own words."
                } else {
                    "started=\"$name\" (job ${started.jobId}), eta ${started.eta}, rescans when " +
                        "done. STILL RUNNING - never claim it has finished. Your own words."
                },
            )
        }.toString()
    }

    private suspend fun getScriptLog(args: JsonObject): String {
        val name = args.string("name") ?: return failure("name is required")
        val logs = api.logs(name, args.int("lines") ?: 30).getOrElse { return failure(it.userMessage()) }
        return buildJsonObject {
            put("ok", true)
            put("script", logs.script)
            put("log", logs.lines.joinToString(separator = "\n").takeLast(2000))
        }.toString()
    }

    private suspend fun downloadMusic(args: JsonObject): String {
        // Models reach for artist/title or seed_* here even though the schema says query,
        // and a hard "query is required" wastes a whole round trip re-asking for wording.
        val query = args.string("query")
            ?: listOfNotNull(
                args.string("artist") ?: args.string("seed_artist"),
                args.string("title") ?: args.string("seed_title") ?: args.string("song"),
            ).joinToString(" ").takeIf { it.isNotBlank() }
            ?: return failure("query is required: pass \"<artist> <title>\" or a link")
        val started = api.download(query, args.string("subfolder"), args.string("playlist"))
            .getOrElse { return failure(it.userMessage()) }
        downloads.kick()

        return buildJsonObject {
            put("ok", true)
            put("job_id", started.jobId)
            put("status", started.status)
            put(
                "result",
                "Download started for \"$query\" (job ${started.jobId}). It runs in the " +
                    "background for a few minutes. Tell the user it is downloading; do NOT " +
                    "claim it is ready or try to play it yet.",
            )
        }.toString()
    }

    private suspend fun getJobs(args: JsonObject): String {
        // Capped hard. Asked "what's the job status" the model requested 20 and relayed
        // every one, which filled the whole screen with finished downloads from days ago.
        val limit = (args.int("limit") ?: 5).coerceIn(1, 8)
        val jobs = api.jobs(limit).getOrElse { return failure(it.userMessage()) }
        return buildJsonObject {
            put("ok", true)
            put("jobs", buildJsonArray {
                jobs.jobs.forEach { job ->
                    add(buildJsonObject {
                        put("id", job.id)
                        put("title", job.title)
                        put("status", job.status)
                        put("summary", job.summary)
                        put("started", job.started)
                        job.progress?.let { put("percent", it) }
                        // Pre-formatted for a phone. The model kept answering "what's the
                        // job status" with a markdown table, which on a 40-character
                        // screen is unreadable; handing it a finished line to relay takes
                        // the formatting decision away entirely.
                        put("line", job.asLine())
                    })
                }
            })
            put(
                "howToReply",
                "Lead with anything still running or queued, one per line, relaying each " +
                    "\"line\" as-is. Finished ones are only worth a single closing sentence " +
                    "like \"the last 4 all finished\" unless the user asked about a specific " +
                    "song. Never build a table, and never list every job you were given.",
            )
        }.toString()
    }

    /** "Victory Lap Radio — downloading, 40%" — short enough for a phone bubble. */
    private fun JobSummary.asLine(): String {
        val name = title.removePrefix("download: ").removePrefix("radio: ").trim()
        val state = when (status) {
            "done" -> summary.ifBlank { "done" }
            "running" -> progress?.let { "downloading, ${it.toInt()}%" } ?: "running"
            "queued" -> "waiting to start"
            "failed" -> "failed — ${summary.ifBlank { "no reason given" }}"
            "interrupted" -> "interrupted by a restart"
            else -> status
        }
        return "$name — $state"
    }

    private suspend fun serverStatus(): String {
        val status = api.status().getOrElse { return failure(it.userMessage()) }
        return buildJsonObject {
            put("ok", true)
            put("navidrome", status.navidrome)
            put("diskFreeGb", status.diskFreeGb)
            put("diskUsedPercent", status.diskUsedPct)
            put("systemDiskFreeGb", status.systemFreeGb)
            put("systemDiskUsedPercent", status.systemUsedPct)
            put("load1Min", status.load1Min ?: 0.0)
            put("songFiles", status.songFiles)
            put("runningJobs", status.runningJobs.size)
        }.toString()
    }

    // ---- helpers

    /**
     * One tool, with a schema the model cannot trip over.
     *
     * Anything not named in [required] is declared as accepting null as well as its
     * own type. That is not pedantry: a parameter described as "OPTIONAL, and normally
     * LEFT OUT" gets emitted as an explicit null by the model about as often as it gets
     * omitted, and a plain "type": "string" makes Groq reject the entire call -
     *
     *     Tool call validation failed: parameters for tool download_music did not
     *     match schema: errors: [`/playlist`: expected string, but got null
     *
     * which is what stopped "download the whole album" from ever reaching the server.
     * Every handler already null-checks its arguments and answers with a readable
     * failure, so permitting null turns a hard 400 into something the model can see
     * and correct.
     */
    private fun tool(
        name: String,
        description: String,
        required: List<String> = emptyList(),
        properties: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ) = ToolDefinition(
        function = FunctionSpec(
            name = name,
            description = description,
            parameters = buildJsonObject {
                put("type", "object")
                val declared = buildJsonObject(properties)
                putJsonObject("properties") {
                    declared.forEach { (key, value) ->
                        put(key, if (key in required) value else value.acceptingNull())
                    }
                }
                putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
            },
        )
    )

    /** Widens a property's declared type so an explicit null also satisfies it. */
    private fun kotlinx.serialization.json.JsonElement.acceptingNull():
        kotlinx.serialization.json.JsonElement {
        val obj = this as? JsonObject ?: return this
        val type = obj["type"] as? JsonPrimitive ?: return this
        if (type.content == "null") return this
        return JsonObject(
            obj.toMutableMap().apply {
                put("type", buildJsonArray { add(JsonPrimitive(type.content)); add(JsonPrimitive("null")) })
            }
        )
    }

    private fun success(message: String) = buildJsonObject {
        put("ok", true)
        put("result", message)
    }.toString()

    private fun failure(message: String) = buildJsonObject {
        put("ok", false)
        put("error", message)
    }.toString()

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.lowercase()?.let { it == "true" }

    private fun JsonObject.stringList(key: String): List<String> =
        (this[key] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()

    private fun JsonObject.intList(key: String): List<Int> =
        (this[key] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.int }.getOrNull() } ?: emptyList()

    private fun Throwable.userMessage(): String =
        (this as? SubsonicException)?.failure?.message ?: message ?: toString()

    private companion object {
        /** Hard cap: each download writes a real file to the server. */
        const val RADIO_DOWNLOAD_LIMIT = 5
        // The station-shaping numbers (how many suggestions to check, how long a
        // station runs, how many artists to walk, the per-artist cap) moved to
        // RadioBuilder when the logic did.
    }
}
