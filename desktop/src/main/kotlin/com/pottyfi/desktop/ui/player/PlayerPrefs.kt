package com.pottyfi.desktop.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pottyfi.desktop.DesktopServices

enum class VisualizerStyle(val label: String) {
    Wave("Wave"),
    Spectrum("Spectrum"),
    Bars("Mirror bars"),
    Mountains("Mountains"),
    Ring("Ring"),
    Off("Off"),
}


/**
 * The full player's look, as Compose state so the screen follows a change in Settings
 * live, and persisted to its own small file so it survives a restart.
 */
object PlayerPrefs {
    private val store get() = DesktopServices.playerPrefsStore

    var visualizer by mutableStateOf(
        runCatching { VisualizerStyle.valueOf(store.getString("visualizer") ?: "") }.getOrDefault(VisualizerStyle.Wave)
    )
        private set

    /** Share of the free space the full player's cover takes, 0.3..1. */
    var coverScale by mutableStateOf(
        (store.getString("cover_scale")?.toFloatOrNull() ?: 0.7f).coerceIn(MIN_COVER, MAX_COVER)
    )
        private set

    var bassPulse by mutableStateOf(store.getString("bass_pulse")?.toBooleanStrictOrNull() ?: true)
        private set

    fun chooseVisualizer(style: VisualizerStyle) {
        visualizer = style
        store.putString("visualizer", style.name)
    }

    fun chooseCoverScale(value: Float) {
        coverScale = value.coerceIn(MIN_COVER, MAX_COVER)
        store.putString("cover_scale", coverScale.toString())
    }

    const val MIN_COVER = 0.3f
    const val MAX_COVER = 1f

    /** How long the visualizer waits for the sound, ms. More = later. */
    var syncMs by mutableStateOf((store.getString("sync_ms")?.toIntOrNull() ?: 0).coerceIn(0, MAX_SYNC))
        private set

    /** The cover bounce and aurora relative to the visualizer, ms. More = later. */
    var auroraSyncMs by mutableStateOf(
        (store.getString("aurora_sync_ms")?.toIntOrNull() ?: 0).coerceIn(MIN_AURORA_SYNC, MAX_AURORA_SYNC)
    )
        private set

    /*
     * JavaFX hands the spectrum over as it plays, so nothing is held back upstream:
     * both delays are applied by the reactor, and neither can go below zero. Making
     * the aurora run ahead of the bars means delaying the bars instead.
     */
    val barsDelayMs: Int get() = syncMs + maxOf(0, -auroraSyncMs) - maxOf(0, -auroraSyncMs).coerceAtMost(syncMs)
    val bassDelayMs: Int get() = (syncMs + auroraSyncMs).coerceAtLeast(0)

    fun chooseSync(value: Int) {
        syncMs = value.coerceIn(0, MAX_SYNC)
        store.putString("sync_ms", syncMs.toString())
    }

    fun chooseAuroraSync(value: Int) {
        auroraSyncMs = value.coerceIn(MIN_AURORA_SYNC, MAX_AURORA_SYNC)
        store.putString("aurora_sync_ms", auroraSyncMs.toString())
    }

    /** Bluetooth headphones add a few hundred ms on top of the system's own buffer. */
    const val MAX_SYNC = 2000
    const val MIN_AURORA_SYNC = -300
    const val MAX_AURORA_SYNC = 400

    /** Whether the cover itself hops on kicks. Off: the aurora reacts, the art holds still. */
    var coverBounce by mutableStateOf(store.getString("cover_bounce")?.toBooleanStrictOrNull() ?: false)
        private set

    fun chooseCoverBounce(on: Boolean) {
        coverBounce = on
        store.putString("cover_bounce", on.toString())
    }

    var feel by mutableStateOf(
        runCatching { com.pottyfi.shared.audio.AudioReactor.Feel.valueOf(store.getString("feel") ?: "") }
            .getOrDefault(com.pottyfi.shared.audio.AudioReactor.Feel.Balanced)
    )
        private set

    /** 0.5..2, multiplies the bars after levelling. */
    var sensitivity by mutableStateOf((store.getString("sensitivity")?.toFloatOrNull() ?: 1f).coerceIn(0.5f, 2f))
        private set

    /** Height of the bottom visualizer, as a multiple of its default. */
    var vizHeight by mutableStateOf((store.getString("viz_height")?.toFloatOrNull() ?: 1f).coerceIn(0.5f, 1.8f))
        private set

    fun chooseFeel(value: com.pottyfi.shared.audio.AudioReactor.Feel) {
        feel = value
        store.putString("feel", value.name)
    }

    fun chooseSensitivity(value: Float) {
        sensitivity = value.coerceIn(0.5f, 2f)
        store.putString("sensitivity", sensitivity.toString())
    }

    fun chooseVizHeight(value: Float) {
        vizHeight = value.coerceIn(0.5f, 1.8f)
        store.putString("viz_height", vizHeight.toString())
    }

    /** Auto sync from the player's own timing (default); off uses the manual [syncMs]. */
    var autoSync by mutableStateOf(store.getString("auto_sync")?.toBooleanStrictOrNull() ?: true)
        private set

    /** Auto mode's fine tune on top of the measured timing, ms. */
    var fineSyncMs by mutableStateOf((store.getString("fine_sync_ms")?.toIntOrNull() ?: 0).coerceIn(-MAX_FINE, MAX_FINE))
        private set

    fun chooseAutoSync(on: Boolean) {
        autoSync = on
        store.putString("auto_sync", on.toString())
    }

    fun chooseFineSync(value: Int) {
        fineSyncMs = value.coerceIn(-MAX_FINE, MAX_FINE)
        store.putString("fine_sync_ms", fineSyncMs.toString())
    }

    const val MAX_FINE = 300

    fun chooseBassPulse(on: Boolean) {
        bassPulse = on
        store.putString("bass_pulse", on.toString())
    }
}
