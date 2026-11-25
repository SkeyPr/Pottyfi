package com.pottyfi.shared.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Builds an app palette out of the album art that is currently playing.
 *
 * The whole scheme is derived from one hue so the result still hangs together. Picking
 * several colours straight off the cover sounds better than it looks: covers are full of
 * near-blacks and muddy mid-tones, and using them directly gives unreadable text and
 * surfaces that are almost but not quite the same shade. So one strong hue is taken from
 * the cover and the other eleven roles are generated around it, the same way the
 * hand-written palettes in [Palettes] relate to each other.
 *
 * The colour maths is plain Kotlin rather than androidx.palette, so the desktop can do
 * this as well - it has no such library, and reimplementing the eleven-role derivation
 * per platform would guarantee the two apps drifted apart.
 */
object AmbientPalette {

    /** Shown in the picker and written to disk as the chosen "palette". */
    const val NAME = "Ambient"

    /**
     * Derive a palette from raw ARGB pixels, or null if nothing in them is usable.
     *
     * Callers should hand in a downsampled image - a few thousand pixels is plenty and
     * a full-size cover is a hundred times the work for the same answer.
     */
    fun fromPixels(pixels: IntArray): Palette? = dominantHue(pixels)?.let { build(it) }

    /**
     * The colour a person would say the cover "is".
     *
     * Not the most common colour: that is almost always a near-black or near-white
     * background, which yields a palette of eleven greys. Instead every pixel votes for
     * its hue bucket, weighted by how colourful and how mid-toned it is, so a small
     * area of strong colour beats a large dull one - the same instinct behind
     * androidx.palette preferring its "vibrant" swatch over its "dominant" one.
     */
    private fun dominantHue(pixels: IntArray): Triple<Float, Float, Float>? {
        if (pixels.isEmpty()) return null

        val buckets = FloatArray(HUE_BUCKETS)
        val satSum = FloatArray(HUE_BUCKETS)
        val lightSum = FloatArray(HUE_BUCKETS)

        for (argb in pixels) {
            // Fully transparent pixels are padding, not picture.
            if ((argb ushr 24 and 0xFF) < 128) continue
            val (h, s, l) = toHsl(argb)
            val (vividness, value) = hsv(argb)
            // Near-black, near-white and near-grey carry no hue worth taking.
            if (vividness < 0.22f || value < 0.18f || l > 0.92f) continue

            // Votes go to colours that are actually vivid. HSL saturation alone rates
            // dark, muddy tones - shadowed skin, brown backgrounds - as strongly as a
            // bright red, so photos of people (most covers here) kept electing orange,
            // and an orange theme at app darkness is brown. HSV saturation squared,
            // times brightness, lets a small vivid patch beat a big dull one.
            val weight = vividness * vividness * value
            val bucket = ((h / 360f) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
            buckets[bucket] += weight
            satSum[bucket] += s * weight
            lightSum[bucket] += l * weight
        }

        val ranked = buckets.indices.sortedByDescending { buckets[it] }
        var best = ranked.firstOrNull() ?: return null
        // Skin tones lose close calls. Most covers here are photos of people, so the
        // orange of skin wins by sheer area even when the art has a real colour of its
        // own - a blue sky, a red jacket. If the runner-up is outside skin range and
        // not far behind, it's the colour the cover is actually about.
        fun isSkin(bucket: Int) = ((bucket + 0.5f) / HUE_BUCKETS * 360f).let { it in 10f..48f }
        val runnerUp = ranked.getOrNull(1)
        if (isSkin(best) && runnerUp != null && !isSkin(runnerUp) && buckets[runnerUp] >= buckets[best] * 0.55f) {
            best = runnerUp
        }
        // Every pixel was grey, black or white - a monochrome cover has no hue to take.
        if (buckets[best] <= 0f) return null

        val total = buckets[best]
        val hue = (best + 0.5f) / HUE_BUCKETS * 360f
        return Triple(hue, satSum[best] / total, lightSum[best] / total)
    }

    private fun build(base: Triple<Float, Float, Float>): Palette {
        val (hue, rawSat, _) = base
        // Clamped: a washed-out cover would otherwise produce a palette of greys, and a
        // neon one would produce something painful to look at for a whole album.
        val sat = rawSat.coerceIn(0.35f, 0.82f)

        return Palette(
            name = NAME,
            light = hsl(hue, sat * 0.85f, 0.80f),
            mid = hsl(hue, sat, 0.50f),
            deep = hsl(hue, sat, 0.26f),
            // A neighbouring hue rather than a clashing one, so accents feel related.
            accentLight = hsl(hue + 35f, sat * 0.80f, 0.78f),
            accentDeep = hsl(hue + 35f, sat, 0.38f),
            // Near-complementary, for the few places that need to stand apart.
            sparkLight = hsl(hue + 170f, sat * 0.70f, 0.75f),
            sparkDeep = hsl(hue + 170f, sat, 0.30f),
            // Surfaces carry a trace of the hue instead of being neutral black, which is
            // what makes the whole app feel like it belongs to the record.
            // Only a trace: at this darkness a warm hue at 30% saturation is brown,
            // and covers here are mostly warm, so ambient mode was mostly brown.
            ink = hsl(hue, 0.12f, 0.055f),
            inkElevated = hsl(hue, 0.11f, 0.100f),
            inkHigh = hsl(hue, 0.10f, 0.145f),
            bone = hsl(hue, 0.10f, 0.985f),
        )
    }

    /** HSV saturation and value (0-1): how vivid and how bright a pixel is. */
    private fun hsv(argb: Int): Pair<Float, Float> {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        return Pair(if (hi == 0f) 0f else (hi - lo) / hi, hi)
    }

    /** ARGB to hue (0-360), saturation and lightness (both 0-1). */
    private fun toHsl(argb: Int): Triple<Float, Float, Float> {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val delta = hi - lo
        val lightness = (hi + lo) / 2f

        if (delta == 0f) return Triple(0f, 0f, lightness)

        val saturation = delta / (1f - abs(2f * lightness - 1f)).coerceAtLeast(1e-6f)
        val hue = when (hi) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return Triple((hue + 360f) % 360f, saturation.coerceIn(0f, 1f), lightness)
    }

    /** HSL to opaque ARGB. Hue wraps, since the callers above add offsets past 360. */
    private fun hsl(hue: Float, saturation: Float, lightness: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f

        val (r, g, b) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        fun channel(value: Float): Long =
            ((value + m).coerceIn(0f, 1f) * 255f + 0.5f).toLong()

        return (0xFFL shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }

    /**
     * How finely hues are split when voting.
     *
     * 36 is ten degrees a bucket: fine enough to tell orange from red, coarse enough
     * that dithering and JPEG noise across a flat area still land together.
     */
    private const val HUE_BUCKETS = 36
}
