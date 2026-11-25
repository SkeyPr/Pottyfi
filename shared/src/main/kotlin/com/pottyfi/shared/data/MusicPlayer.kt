package com.pottyfi.shared.data

import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.flow.StateFlow

/**
 * What the playing music looks like from outside the player.
 *
 * Only the fields the agent actually reports on. The two apps' own player states carry
 * far more - buffering, position, repeat mode, media ids - but none of that belongs in
 * an interface whose entire job is letting one set of tools drive two players.
 */
data class NowPlaying(
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val queueSize: Int = 0,
    /** Zero-based; -1 when nothing is loaded. */
    val queueIndex: Int = -1,
)

/**
 * The player, as the agent's tools need it.
 *
 * MusicTools was written against the phone's media3-backed PlayerConnection, which is
 * the one thing in it that could not move into :shared. Everything the tools actually
 * did with the player is these ten operations, so that is the contract: the phone
 * implements it over a MediaController, the desktop over JavaFX, and the tools stop
 * caring which.
 */
interface MusicPlayer {

    val nowPlaying: StateFlow<NowPlaying>

    fun play(songs: List<Song>, startIndex: Int = 0)

    /** Insert directly after the current track. */
    fun playNext(songs: List<Song>)

    /** Append to the end. */
    fun queue(songs: List<Song>)

    fun pause()
    fun resume()
    fun next()
    fun previous()
    fun stop()
    fun toggleShuffle()
}
