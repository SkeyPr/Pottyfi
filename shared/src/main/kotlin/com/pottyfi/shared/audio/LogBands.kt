package com.pottyfi.shared.audio

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Turns a linear-frequency spectrum (dB per FFT bin) into what a visualizer should
 * show: [bars] bands spaced logarithmically from [fMin] to [fMax], the way pitch is
 * heard, plus a separate kick-drum level.
 *
 * Why this exists: the old path re-bucketed 128 coarse linear bands (172Hz each) onto
 * a log scale, so the whole bass end - a dozen bars - was drawing the same one or two
 * bands. Mirrored round the centre, that became a flat plateau in the middle of the
 * wave that didn't move on its own. Working from fine bins (~11Hz on the phone,
 * ~21Hz on the desktop) gives every bar its own frequencies; bars narrower than a bin
 * interpolate between neighbours instead of copying one.
 *
 * Music falls off about 3dB per octave, so treble is lifted by that much around 1kHz -
 * otherwise the high end of every track sits dead flat.
 */
class LogBands(
    val bars: Int = 48,
    private val fMin: Float = 35f,
    private val fMax: Float = 16_000f,
) {
    /**
     * One analysed moment: [bars] levels 0..1, [bass] (40-140Hz) 0..1, and optionally
     * a short [wave] of raw samples (-1..1) for oscilloscope-style drawing.
     */
    class Frame(val bars: FloatArray, val bass: Float, val wave: FloatArray? = null, val lows: Float = bass)

    private val lo = FloatArray(bars)
    private val hi = FloatArray(bars)
    private val tilt = FloatArray(bars)

    init {
        val ratio = fMax / fMin
        for (i in 0 until bars) {
            lo[i] = fMin * ratio.pow(i.toFloat() / bars)
            hi[i] = fMin * ratio.pow((i + 1).toFloat() / bars)
            val centre = sqrt(lo[i] * hi[i])
            tilt[i] = TILT_DB_PER_OCTAVE * (ln(centre / 1000f) / ln(2f))
        }
    }

    /** [db] is dB per bin (0dB = full scale), [binHz] the width of one bin. */
    fun analyse(db: FloatArray, binHz: Float, wave: FloatArray? = null): Frame {
        val last = db.size - 1
        val out = FloatArray(bars)
        for (i in 0 until bars) {
            val k0 = (lo[i] / binHz).toInt()
            val k1 = (hi[i] / binHz).toInt()
            val level = if (k1 <= k0) {
                // Narrower than a bin: read the spectrum at the band's centre.
                val x = (sqrt(lo[i] * hi[i]) / binHz).coerceIn(0f, last - 1f)
                val k = x.toInt()
                val f = x - k
                db[k] * (1 - f) + db[k + 1] * f
            } else {
                var peak = -200f
                for (k in k0..min(k1, last)) peak = max(peak, db[k])
                peak
            }
            out[i] = ((level + tilt[i] - FLOOR_DB) / RANGE_DB).coerceIn(0f, 1f)
        }
        var bass = -200f
        for (k in (40f / binHz).toInt()..min((140f / binHz).toInt(), last)) bass = max(bass, db[k])

        // Lows for the aurora: everything up to 250Hz, weighted so the deeper the note
        // the more it counts - sub-bass at full weight, easing to a third by 250Hz.
        var lows = 0f
        for (k in max(1, (25f / binHz).toInt())..min((250f / binHz).toInt(), last)) {
            val f = k * binHz
            val weight = if (f <= 60f) 1f else 1f - 0.65f * ((f - 60f) / 190f)
            val v = ((db[k] - FLOOR_DB) / RANGE_DB).coerceIn(0f, 1f) * weight
            if (v > lows) lows = v
        }
        return Frame(out, ((bass - FLOOR_DB) / RANGE_DB).coerceIn(0f, 1f), wave, lows)
    }

    companion object {
        private const val TILT_DB_PER_OCTAVE = 3f
        private const val FLOOR_DB = -80f
        private const val RANGE_DB = 70f
    }
}
