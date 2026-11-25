package com.pottyfi.app.playback

import com.pottyfi.shared.data.radio.RadioBuilder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.pottyfi.app.core.ServiceLocator

/**
 * Keeps the music going when the queue runs out.
 *
 * Play a single song and the queue holds exactly that song; when it ends, playback
 * stops. This watches for the queue running down and appends songs from the library
 * that sit near whatever is playing, so one track turns into a station without anyone
 * asking for one.
 *
 * Everything it queues is already owned - [RadioBuilder] matches Last.fm's suggestions
 * against the library and discards the rest. Nothing is downloaded.
 *
 * Self-limiting by construction: appending pushes the remaining count back above the
 * threshold, so it cannot fire again until the new tracks have nearly played out.
 */
object AutoRadio {
    /** Extend once this many tracks remain after the current one. */
    const val REMAINING_THRESHOLD = 1

    /** How many to add each time. Enough to be a station, short enough to stay relevant. */
    const val BATCH = 10

    /**
     * The seed of the last attempt, successful or not.
     *
     * Without this, a seed the library cannot build a station around - an artist with
     * one owned song and no neighbours - would be retried on every state emission, which
     * means a Last.fm round trip several times a second for as long as it plays.
     */
    private var lastSeed: String? = null

    internal fun shouldExtend(state: PlayerState, enabled: Boolean): Boolean {
        if (!enabled || state.queueIndex < 0 || state.queue.isEmpty()) return false
        val remaining = state.queue.size - 1 - state.queueIndex
        return remaining <= REMAINING_THRESHOLD
    }

    internal fun seedKey(state: PlayerState): String? {
        val entry = state.queue.getOrNull(state.queueIndex) ?: return null
        return "${entry.artist.orEmpty()}|${entry.title}"
    }

    internal fun reset() {
        lastSeed = null
    }

    internal fun claim(seed: String): Boolean {
        if (lastSeed == seed) return false
        lastSeed = seed
        return true
    }
}

/**
 * Drives [AutoRadio]. Place once, high in the tree, where the player state is available.
 */
@Composable
fun AutoRadioEffect(state: PlayerState) {
    val settings = ServiceLocator.settingsStore.settings.value
    val enabled = settings.autoRadio

    LaunchedEffect(state.currentMediaId, state.queue.size, enabled) {
        if (!AutoRadio.shouldExtend(state, enabled)) return@LaunchedEffect
        val seed = AutoRadio.seedKey(state) ?: return@LaunchedEffect
        // One attempt per seed, however many times the state re-emits.
        if (!AutoRadio.claim(seed)) return@LaunchedEffect

        val entry = state.queue.getOrNull(state.queueIndex) ?: return@LaunchedEffect
        // The first credited name is the one Last.fm indexes under; a full
        // "A, B, C" credit matches nothing.
        val artist = entry.artist
            ?.split(",", "/", "&", "feat.")
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return@LaunchedEffect

        val builder = RadioBuilder(ServiceLocator.musicRepository, ServiceLocator.lastFmClient)
        val station = builder.build(
            artist = artist,
            title = entry.title,
            target = AutoRadio.BATCH,
            // Never re-queue something already lined up, or a short library would loop
            // the same handful of songs.
            exclude = state.queue.mapTo(mutableSetOf()) { it.mediaId },
        )
        if (station.songs.isNotEmpty()) {
            ServiceLocator.playerConnection.queue(station.songs)
        }
    }
}
