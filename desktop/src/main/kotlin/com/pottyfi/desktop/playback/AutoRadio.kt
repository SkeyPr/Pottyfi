package com.pottyfi.desktop.playback

import com.pottyfi.desktop.DesktopServices
import com.pottyfi.shared.data.radio.RadioBuilder
import com.pottyfi.shared.subsonic.SharedLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Turns a single song into a station.
 *
 * When the queue is nearly spent, append more of what the library already holds near
 * whatever is playing. Nothing is downloaded - [RadioBuilder] matches Last.fm's
 * suggestions against tracks already on the server.
 *
 * Started once at launch and never stopped, because it has to keep working while you
 * are looking at some other page.
 */
class AutoRadio(private val scope: CoroutineScope) {

    private val player = DesktopServices.player

    /**
     * Seeds already extended, so the same tail cannot fire twice.
     *
     * The queue state re-emits on every position tick, and without this a single
     * nearly-empty queue would start a dozen overlapping builds.
     */
    private val claimed = mutableSetOf<String>()

    fun start() {
        scope.launch {
            player.queue
                // Only the facts that decide whether to extend; position changes are
                // noise here and would re-trigger constantly.
                .map { state -> Triple(state.current?.id, state.index, state.queue.size) }
                .distinctUntilChanged()
                .collect { (currentId, index, size) ->
                    if (!DesktopServices.settings.settings.value.autoRadio) return@collect
                    if (currentId == null || size == 0) return@collect
                    // Fire while one track is still playing, so the next is ready
                    // before the current one ends rather than after a gap.
                    if (size - index > REMAINING_TRIGGER) return@collect
                    extend(currentId)
                }
        }
    }

    private suspend fun extend(seedId: String) {
        val state = player.queue.value
        val seed = state.current ?: return
        val key = "$seedId@${state.queue.size}"
        if (!claimed.add(key)) return

        // The first credited name is the one Last.fm indexes under; a full
        // "A, B, C" credit matches nothing.
        val artist = seed.artist
            ?.split(",", "/", "&", "feat.")
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return

        val station = RadioBuilder(DesktopServices.repository, DesktopServices.lastFm).build(
            artist = artist,
            title = seed.title,
            target = BATCH,
            // Never re-queue something already lined up, or a short library loops the
            // same handful of songs.
            exclude = state.queue.mapTo(mutableSetOf()) { it.id },
        )

        if (station.songs.isEmpty()) {
            SharedLog.d(TAG, "no station for $artist - ${seed.title}")
            return
        }
        player.queue(station.songs)
        SharedLog.i(TAG, "auto radio added ${station.songs.size} after ${seed.title}")
    }

    private companion object {
        const val TAG = "AutoRadio"
        /** Extend once one track or less is left after the current one. */
        const val REMAINING_TRIGGER = 2
        const val BATCH = 10
    }
}
