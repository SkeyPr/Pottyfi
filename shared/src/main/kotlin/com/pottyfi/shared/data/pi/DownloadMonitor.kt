package com.pottyfi.shared.data.pi

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One row of the download card: what is being fetched and how far along it is. */
data class ActiveDownload(
    val id: String,
    val title: String,
    val status: String,
    /** 0f..1f. Null only before the server has reported anything at all. */
    val fraction: Float?,
    /** Human label for the current phase, e.g. "preparing the download". */
    val stage: String?,
    val playlist: String?,
) {
    val isQueued: Boolean get() = status == "queued"
}

/**
 * Polls the Pi while anything is downloading, so the app can show a real progress bar.
 *
 * Downloads happen on the server and the app only ever learned about them at the end, by
 * asking. Nothing pushes, so this polls — but only while there is something to watch: it
 * starts when a download is kicked off and stops as soon as the server says nothing is
 * running, which keeps it off the battery the rest of the time.
 */
class DownloadMonitor(private val api: PottyFiApiClient) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _active = MutableStateFlow<List<ActiveDownload>>(emptyList())
    val active: StateFlow<List<ActiveDownload>> = _active.asStateFlow()

    private var poller: Job? = null

    /** Last percentage seen per job, so a gap in reporting never rewinds the bar. */
    private val lastFraction = mutableMapOf<String, Float>()

    /** Call right after starting a download; harmless if a poll is already running. */
    fun kick() {
        if (poller?.isActive == true) return
        poller = scope.launch {
            var quietRounds = 0
            while (quietRounds < QUIET_ROUNDS_BEFORE_STOP) {
                val jobs = api.jobs(JOB_WINDOW).getOrNull()?.jobs.orEmpty()
                val running = jobs.filter { it.status == "running" || it.status == "queued" }

                _active.value = running.map { job ->
                    val fresh = job.progress?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) }
                    // Keep the last number we saw. A poll that lands between stages comes
                    // back without one, and swapping to the indeterminate bar for a beat
                    // is what made it look like it was never measuring anything.
                    val fraction = fresh ?: lastFraction[job.id]
                    if (fresh != null) lastFraction[job.id] = fresh

                    ActiveDownload(
                        id = job.id,
                        title = job.title
                            .removePrefix("download: ")
                            .removePrefix("radio: ")
                            .removePrefix("artist mix: ")
                            .trim(),
                        status = job.status,
                        fraction = fraction,
                        stage = job.stage,
                        playlist = job.playlist,
                    )
                }
                lastFraction.keys.retainAll(running.mapTo(mutableSetOf()) { it.id })

                // Keep polling for a few beats after the last job clears: a batch queues
                // its next song a moment after the previous one finishes, and stopping on
                // the first empty answer would make the card flicker away between tracks.
                quietRounds = if (running.isEmpty()) quietRounds + 1 else 0
                delay(POLL_MS)
            }
            _active.value = emptyList()
        }
    }

    private companion object {
        const val POLL_MS = 1_500L
        /** A batch leaves a gap between songs; do not give up on the first empty poll. */
        const val QUIET_ROUNDS_BEFORE_STOP = 4
        /** A radio can queue dozens of songs, so look at more than the default handful. */
        const val JOB_WINDOW = 40
    }
}
