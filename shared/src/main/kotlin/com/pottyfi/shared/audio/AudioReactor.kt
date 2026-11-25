package com.pottyfi.shared.audio

import kotlin.math.pow

/**
 * Everything the full player's motion is made of, as plain per-frame maths: the
 * visualizer's bar levels, the bass "kick", the springy cover scale, and the fade that
 * follows play/pause. Both apps call [step] once a frame and draw from the fields, so
 * the phone and the desktop move identically.
 */
class AudioReactor(val bars: Int = BARS) {
    /**
     * How the bars move. [attack]/[release] are per-frame easing towards a rise or a
     * fall, [expansion] the contrast curve (higher = quiet parts sit lower), [blend]
     * how much each bar is averaged with its neighbours.
     */
    enum class Feel(val label: String, val attack: Float, val release: Float, val expansion: Float, val blend: Float) {
        // Attack is near-instant in every feel but Smooth: an eased rise lands the
        // peak a frame or two after the beat, which reads as out of sync. Feel is
        // mostly in the fall.
        Smooth("Smooth", 0.45f, 0.06f, 1.3f, 0.6f),
        Balanced("Balanced", 0.85f, 0.14f, 1.6f, 0.4f),
        Punchy("Punchy", 1f, 0.24f, 2.2f, 0.2f),
        Raw("Raw", 1f, 1f, 1f, 0f),
    }

    var feel = Feel.Balanced
    /** Multiplies levels after levelling; 1 = as measured. */
    var sensitivity = 1f

    /** Eased, levelled bar heights, 0..1. */
    val levels = FloatArray(bars)
    /** Falling peak caps above each bar, for the Spectrum style. */
    val peaks = FloatArray(bars)
    private val peakFall = FloatArray(bars)
    /**
     * Recent frames with the time they arrived, so the bars and the bass can each be
     * read from their own point in the past - the visualizer and the aurora have
     * separate sync sliders, and one delay can't suit both.
     */
    private val history = ArrayDeque<Pair<Long, LogBands.Frame>>()
    private var lastFrame: LogBands.Frame? = null

    private fun frameAt(nowMs: Long, delayMs: Int): LogBands.Frame? {
        if (delayMs <= 0) return lastFrame
        val wanted = nowMs - delayMs
        var pick: LogBands.Frame? = history.firstOrNull()?.second
        for ((at, f) in history) {
            if (at <= wanted) pick = f else break
        }
        return pick
    }

    /** The latest raw waveform, when the platform provides one (phone only). */
    var wave: FloatArray? = null
        private set
    private val goal = FloatArray(bars)
    private val weighted = FloatArray(bars)
    /** Each bar's own rolling peak, so quiet bars still move within their range. */
    private val barCeiling = FloatArray(bars) { 0.3f }

    /** 0.25 for the lowest bar rising to 1 for the highest. */
    private fun highWeight(i: Int): Float = 0.55f + 0.45f * (i.toFloat() / (bars - 1)).pow(0.8f)

    /** 0..1 over half a second as playback starts or stops, matching the audio fade. */
    var gain = 0f
        private set

    /**
     * Rolling loudest bar, decaying over ~7 seconds. Slow on purpose: it adapts to a
     * quiet track versus a loud one, but within a track loud moments stand tall and
     * quiet ones sit low. The old per-moment levelling pinned busy music near the top.
     */
    private var ceiling = 0.6f

    private var bassAverage = 0f
    /** Rolling size of the biggest recent bass jumps, so kicks are judged per track. */
    private var bassJumpPeak = 0.05f

    /**
     * The aurora's drive, 0..1: low-end energy, levelled per track and eased with a
     * fast rise, so it follows the bass as it plays - a long 808 holds it up, a kick
     * punches it. Unlike [pulse] it has no spring in the way, so it lands on time.
     */
    var low = 0f
        private set
    private var lowCeiling = 0.3f

    /**
     * The aurora's actual drive: [low] smoothed a second time, slowly - about half a
     * second to swell, well over a second to fade. A tide that follows the bass, not a
     * flicker that answers every hit. Nothing from the cover's spring feeds into it.
     */
    var glow = 0f
        private set
    private var glowVelocity = 0f

    /** Smoothed bass-hit strength, 0..1. */
    var pulse = 0f
        private set

    /** The cover's scale, driven by an under-damped spring chasing [pulse]. */
    var scale = 1f
        private set
    var velocity = 0f
        private set

    /** ~0 at rest, ~1 at the top of a big kick. */
    val bounce: Float get() = (scale - 1f) / PULSE_DEPTH

    /**
     * Advance one frame. [frame] is the latest analysed spectrum (null before any
     * audio), [dt] the frame length in 60Hz frames - 1 at 60fps, ~0.42 at 144fps.
     */
    fun step(
        latest: LogBands.Frame?,
        playing: Boolean,
        dt: Float,
        nowMs: Long = 0L,
        barsDelayMs: Int = 0,
        bassDelayMs: Int = 0,
    ) {
        if (latest !== lastFrame) {
            lastFrame = latest
            if (latest != null) history.addLast(nowMs to latest)
        }
        while (history.isNotEmpty() && nowMs - history.first().first > HISTORY_MS) history.removeFirst()
        val frame = frameAt(nowMs, barsDelayMs)
        val bassFrame = frameAt(nowMs, bassDelayMs)

        gain = (gain + (if (playing) 1f else -1f) * dt / FADE_FRAMES).coerceIn(0f, 1f)
        val g = gain * gain * (3f - 2f * gain)

        val input = frame?.bars
        if (input != null && input.size == bars) {
            // The bars are for the upper range - the low end is the aurora's job - so
            // each bar is weighted by pitch: the higher the note, the more it counts.
            var framePeak = 0f
            for (i in 0 until bars) {
                weighted[i] = input[i] * highWeight(i)
                if (weighted[i] > framePeak) framePeak = weighted[i]
            }
            if (playing) ceiling = maxOf(ceiling * (1f - 0.0015f * dt), framePeak, 0.25f)
            for (i in 0 until bars) {
                // Expansion: squaring-ish pushes quiet bars down so peaks read as peaks.
                // Half levelled against the whole spectrum (so highs lead and loud
                // moments stand tall), half against the bar's own recent peak - so the
                // bass end never sits dead just because the highs are louder.
                if (playing) barCeiling[i] = maxOf(barCeiling[i] * (1f - 0.002f * dt), input[i], 0.12f)
                val own = (input[i] / barCeiling[i]).coerceIn(0f, 1f) * highWeight(i)
                val shared = (weighted[i] / ceiling).coerceIn(0f, 1f)
                goal[i] = ((0.5f * own + 0.5f * shared).pow(feel.expansion) * sensitivity)
                    .coerceIn(0f, 1f) * g
            }
        } else {
            for (i in 0 until bars) goal[i] = 0f
        }

        for (i in 0 until bars) {
            // Blend with neighbours so the shape flows instead of jittering bar to bar.
            val left = goal[(i - 1).coerceAtLeast(0)]
            val right = goal[(i + 1).coerceAtMost(bars - 1)]
            val target = (1f - feel.blend) * goal[i] + feel.blend * 0.5f * (left + right)
            // Higher bars also move faster - snappier the higher the note.
            val snap = 0.9f + 0.2f * i / (bars - 1)
            val rate = (if (target > levels[i]) feel.attack else feel.release) * snap
            levels[i] += (target - levels[i]) * (rate * dt).coerceAtMost(1f)

            // Caps jump to a new high and then fall under gravity, like a hi-fi meter.
            if (levels[i] >= peaks[i]) {
                peaks[i] = levels[i]
                peakFall[i] = 0f
            } else {
                peakFall[i] += 0.0009f * dt
                peaks[i] = (peaks[i] - peakFall[i] * dt).coerceAtLeast(levels[i])
            }
        }
        wave = frame?.wave

        // Aurora: the weighted lows, levelled per track, quick up and slower down.
        val lows = (bassFrame?.lows ?: 0f) * g
        if (playing) lowCeiling = maxOf(lowCeiling * (1f - 0.002f * dt), lows, 0.15f)
        val lowGoal = (lows / lowCeiling).coerceIn(0f, 1f).pow(1.5f)
        // Mushy on purpose: swells over ~10 frames and melts back over ~25, so the glow
        // breathes with the bass rather than flickering on every hit.
        low += (lowGoal - low) * ((if (lowGoal > low) 0.3f else 0.07f) * dt).coerceAtMost(1f)
        // Critically damped follow: no overshoot, no kinks, just a slow glide to [low].
        glowVelocity += ((low - glow) * 0.004f - glowVelocity * 0.12f) * dt
        glow = (glow + glowVelocity * dt).coerceIn(0f, 1f)

        // Cover bounce: kicks, as jumps in the weighted lows above their running level,
        // measured against the track's biggest recent jumps.
        val bass = lows
        bassAverage += (bass - bassAverage) * 0.03f * dt
        val jump = bass - bassAverage
        if (playing) bassJumpPeak = maxOf(bassJumpPeak * (1f - 0.003f * dt), jump, 0.02f)
        val kick = (jump / bassJumpPeak).coerceIn(0f, 1f).pow(1.5f)
        pulse =
            if (kick > pulse) pulse + (kick - pulse) * 0.55f * dt
            else pulse * (1f - 0.09f * dt).coerceAtLeast(0f)

        // The cover follows a spring, not the bass: it overshoots and wobbles back.
        val target = 1f + PULSE_DEPTH * pulse
        velocity += ((target - scale) * SPRING_STIFFNESS - velocity * SPRING_DAMPING) * dt
        scale += velocity * dt
    }

    companion object {
        const val BARS = 48
        private const val HISTORY_MS = 1_500L
        const val PULSE_DEPTH = 0.12f
        // Stiffer than before: the old spring took ~8 frames to peak and read as late.
        private const val SPRING_STIFFNESS = 0.2f
        private const val SPRING_DAMPING = 0.24f
        /** 0.5s at 60Hz - the same length as the audio fade on play/pause. */
        private const val FADE_FRAMES = 30f
    }
}
