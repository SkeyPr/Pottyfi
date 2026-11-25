package com.pottyfi.app.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.app.data.settings.PrefsKeyValueStore
import com.pottyfi.app.playback.AudioSpectrum
import com.pottyfi.shared.audio.AudioReactor

enum class VisualizerStyle(val label: String) {
    Wave("Wave"),
    Spectrum("Spectrum"),
    Bars("Mirror bars"),
    Mountains("Mountains"),
    Ring("Ring"),
    Scope("Scope"),
    Off("Off"),
}

/**
 * The full player's look - visualizer style, cover size, bass pulse - as Compose state
 * so the player follows a change in Settings live, persisted in its own prefs file.
 * Same three settings as the desktop app.
 */
object PlayerLook {
    private val store by lazy { PrefsKeyValueStore(ServiceLocator.appContext, "pottyfi_player") }

    var visualizer by mutableStateOf(
        runCatching { VisualizerStyle.valueOf(store.getString("visualizer") ?: "") }.getOrDefault(VisualizerStyle.Wave)
    )
        private set

    /** Share of the free width/height the cover takes. */
    var coverScale by mutableStateOf(
        (store.getString("cover_scale")?.toFloatOrNull() ?: 0.82f).coerceIn(MIN_COVER, MAX_COVER)
    )
        private set

    var bassPulse by mutableStateOf(store.getString("bass_pulse")?.toBooleanStrictOrNull() ?: true)
        private set

    var feel by mutableStateOf(
        runCatching { AudioReactor.Feel.valueOf(store.getString("feel") ?: "") }.getOrDefault(AudioReactor.Feel.Balanced)
    )
        private set

    /** 0.5..2, multiplies the bars after levelling. */
    var sensitivity by mutableStateOf((store.getString("sensitivity")?.toFloatOrNull() ?: 1f).coerceIn(0.5f, 2f))
        private set

    /** How long the visuals wait for the sound, ms. More = later. */
    var syncMs by mutableStateOf((store.getString("sync_ms")?.toIntOrNull() ?: 0).coerceIn(MIN_SYNC, MAX_SYNC))
        private set

    /** Height of the bottom visualizer, as a multiple of its default. */
    var vizHeight by mutableStateOf((store.getString("viz_height")?.toFloatOrNull() ?: 1f).coerceIn(0.5f, 1.8f))
        private set

    /**
     * Aurora sync: how much later (positive) or earlier (negative) the cover's bounce
     * and the aurora react than the visualizer bars, ms.
     */
    var auroraSyncMs by mutableStateOf(
        (store.getString("aurora_sync_ms")?.toIntOrNull() ?: 0).coerceIn(MIN_AURORA_SYNC, MAX_AURORA_SYNC)
    )
        private set

    /*
     * Both streams come out of the audio tap together, held back by one latency. To let
     * the bass run *earlier* than the bars, the tap releases at the earlier of the two
     * and the reactor holds the other back by the difference.
     */
    // The aurora no longer reacts to the music, so it needs no sync of its own: all
    // timing happens in the audio tap now, and the reactor reads frames as they're due.
    private val baseLatencyMs: Int get() = syncMs
    val barsDelayMs: Int get() = 0
    val bassDelayMs: Int get() = 0

    /** Auto sync (measured from the player) on by default; off falls back to [syncMs]. */
    var autoSync by mutableStateOf(store.getString("auto_sync")?.toBooleanStrictOrNull() ?: true)
        private set

    /** Auto mode's fine tune on top of the measured delay, ms. */
    var fineSyncMs by mutableStateOf((store.getString("fine_sync_ms")?.toIntOrNull() ?: 0).coerceIn(-MAX_FINE, MAX_FINE))
        private set

    fun chooseAutoSync(on: Boolean) {
        autoSync = on
        AudioSpectrum.autoSync = on
        store.putString("auto_sync", on.toString())
    }

    fun chooseFineSync(value: Int) {
        fineSyncMs = value.coerceIn(-MAX_FINE, MAX_FINE)
        AudioSpectrum.fineMs = fineSyncMs
        store.putString("fine_sync_ms", fineSyncMs.toString())
    }

    const val MAX_FINE = 300

    init {
        AudioSpectrum.latencyMs = baseLatencyMs
        AudioSpectrum.autoSync = autoSync
        AudioSpectrum.fineMs = fineSyncMs
    }

    fun chooseAuroraSync(value: Int) {
        auroraSyncMs = value.coerceIn(MIN_AURORA_SYNC, MAX_AURORA_SYNC)
        AudioSpectrum.latencyMs = baseLatencyMs
        store.putString("aurora_sync_ms", auroraSyncMs.toString())
    }

    const val MIN_AURORA_SYNC = -300
    const val MAX_AURORA_SYNC = 400

    fun chooseFeel(value: AudioReactor.Feel) {
        feel = value
        store.putString("feel", value.name)
    }

    fun chooseSensitivity(value: Float) {
        sensitivity = value.coerceIn(0.5f, 2f)
        store.putString("sensitivity", sensitivity.toString())
    }

    fun chooseSync(value: Int) {
        syncMs = value.coerceIn(MIN_SYNC, MAX_SYNC)
        AudioSpectrum.latencyMs = baseLatencyMs
        store.putString("sync_ms", syncMs.toString())
    }

    fun chooseVizHeight(value: Float) {
        vizHeight = value.coerceIn(0.5f, 1.8f)
        store.putString("viz_height", vizHeight.toString())
    }

    const val MIN_SYNC = -200
    /** Bluetooth adds a few hundred ms on top of the phone's own buffer, so this goes far. */
    const val MAX_SYNC = 2000

    fun chooseVisualizer(style: VisualizerStyle) {
        visualizer = style
        store.putString("visualizer", style.name)
    }

    fun chooseCoverScale(value: Float) {
        coverScale = value.coerceIn(MIN_COVER, MAX_COVER)
        store.putString("cover_scale", coverScale.toString())
    }

    /** Whether the cover itself hops on kicks. Off: the aurora reacts, the art holds still. */
    var coverBounce by mutableStateOf(store.getString("cover_bounce")?.toBooleanStrictOrNull() ?: false)
        private set

    /**
     * 60fps animation in the full player instead of 30. Off by default: it roughly
     * halves the drawing work, which is what the phone was running warm on.
     */
    var smoothMotion by mutableStateOf(store.getString("smooth_motion")?.toBooleanStrictOrNull() ?: false)
        private set

    fun chooseCoverBounce(on: Boolean) {
        coverBounce = on
        store.putString("cover_bounce", on.toString())
    }

    fun chooseSmoothMotion(on: Boolean) {
        smoothMotion = on
        store.putString("smooth_motion", on.toString())
    }

    fun chooseBassPulse(on: Boolean) {
        bassPulse = on
        store.putString("bass_pulse", on.toString())
    }

    const val MIN_COVER = 0.4f
    const val MAX_COVER = 1f
}
