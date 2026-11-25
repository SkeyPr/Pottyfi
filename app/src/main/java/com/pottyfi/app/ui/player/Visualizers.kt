package com.pottyfi.app.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The bottom-of-screen visualizer in whichever style Settings picked. [vertical] is
 * kept for a side-mounted layout. Ring is drawn round the cover instead (see
 * [drawRing]), so it draws nothing here.
 */
@Composable
fun Visualizer(
    holder: ReactorHolder,
    style: VisualizerStyle,
    color: Color,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    if (style == VisualizerStyle.Off || style == VisualizerStyle.Ring) return
    Canvas(modifier) {
        holder.frame // draw-phase read: redraw every frame, recompose never
        val axis = Axis(size, vertical)
        when (style) {
            VisualizerStyle.Wave -> drawMirroredWave(holder.reactor.levels, color, axis)
            VisualizerStyle.Spectrum -> drawSpectrum(holder, color, axis)
            VisualizerStyle.Bars -> drawMirroredBars(holder.reactor.levels, color, axis)
            VisualizerStyle.Mountains -> drawMountains(holder, color, axis)
            VisualizerStyle.Scope -> drawScope(holder, color, axis)
            else -> Unit
        }
    }
}

/** Maps (along, depth) onto the canvas: depth grows up from the bottom, or left from the right edge. */
private class Axis(val size: Size, val vertical: Boolean) {
    val length = if (vertical) size.height else size.width
    val depth = if (vertical) size.width else size.height
    fun pt(along: Float, d: Float) =
        if (vertical) Offset(size.width - d, along) else Offset(along, size.height - d)
    fun fade(color: Color, top: Float, bottom: Float, reach: Float = 0.9f): Brush =
        if (vertical) {
            Brush.horizontalGradient(
                0f to color.copy(alpha = top), 1f to color.copy(alpha = bottom),
                startX = size.width - depth * reach, endX = size.width,
            )
        } else {
            Brush.verticalGradient(
                0f to color.copy(alpha = top), 1f to color.copy(alpha = bottom),
                startY = size.height - depth * reach, endY = size.height,
            )
        }
}

/** A smooth curve through [values] laid evenly along the axis, as an open path. */
private fun DrawScope.curve(values: (Int) -> Float, count: Int, axis: Axis): Path {
    val step = axis.length / (count - 1)
    val path = Path()
    axis.pt(0f, values(0)).let { path.moveTo(it.x, it.y) }
    for (k in 1 until count) {
        val prev = axis.pt((k - 1) * step, values(k - 1))
        val mid = axis.pt((k - 0.5f) * step, (values(k - 1) + values(k)) / 2)
        path.quadraticTo(prev.x, prev.y, mid.x, mid.y)
    }
    axis.pt(axis.length, values(count - 1)).let { path.lineTo(it.x, it.y) }
    return path
}

private fun DrawScope.closeToBase(line: Path, axis: Axis) = Path().apply {
    addPath(line)
    axis.pt(axis.length, 0f).let { lineTo(it.x, it.y) }
    axis.pt(0f, 0f).let { lineTo(it.x, it.y) }
    close()
}

private fun DrawScope.glowLine(line: Path, color: Color, width: Float = 2.dp.toPx()) {
    drawPath(line, color.copy(alpha = 0.22f), style = Stroke(width = width * 5, cap = StrokeCap.Round))
    drawPath(line, color, style = Stroke(width = width, cap = StrokeCap.Round))
}

/** The original: one glowing curve mirrored round the middle, bass in the centre. */
private fun DrawScope.drawMirroredWave(levels: FloatArray, color: Color, axis: Axis) {
    val n = levels.size
    val line = curve({ k -> 3.dp.toPx() + levels[abs(k - (n - 1))] * axis.depth * 0.85f }, n * 2 - 1, axis)
    drawPath(closeToBase(line, axis), axis.fade(color, 0.6f, 0f))
    glowLine(line, color)
}

/**
 * Classic analyser: bass on the left to treble on the right, each bar with a cap that
 * jumps to its peak and falls back under gravity.
 */
private fun DrawScope.drawSpectrum(holder: ReactorHolder, color: Color, axis: Axis) {
    val levels = holder.reactor.levels
    val peaks = holder.reactor.peaks
    val n = levels.size
    val gap = 3.dp.toPx()
    val w = (axis.length - gap * (n - 1)) / n
    val cap = 3.dp.toPx()
    val brush = axis.fade(color, 0.85f, 0.15f, reach = 1f)
    for (i in 0 until n) {
        val along = i * (w + gap)
        val h = (levels[i] * axis.depth * 0.9f).coerceAtLeast(2.dp.toPx())
        drawRoundRect(
            brush = brush,
            topLeft = if (axis.vertical) Offset(size.width - h, along) else Offset(along, size.height - h),
            size = if (axis.vertical) Size(h, w) else Size(w, h),
            cornerRadius = CornerRadius(w / 4, w / 4),
        )
        val p = peaks[i] * axis.depth * 0.9f + cap * 2
        drawRect(
            color = color,
            topLeft = if (axis.vertical) Offset(size.width - p, along) else Offset(along, size.height - p),
            size = if (axis.vertical) Size(cap, w) else Size(w, cap),
        )
    }
}

/** Rounded bars mirrored round the middle, like the wave. */
private fun DrawScope.drawMirroredBars(levels: FloatArray, color: Color, axis: Axis) {
    val n = levels.size
    val count = n * 2
    val gap = 2.dp.toPx()
    val w = (axis.length - gap * (count - 1)) / count
    val brush = axis.fade(color, 0.75f, 0.08f, reach = 1f)
    for (i in 0 until count) {
        val band = if (i < n) n - 1 - i else i - n
        val h = (levels[band] * axis.depth).coerceAtLeast(2.dp.toPx())
        val along = i * (w + gap)
        drawRoundRect(
            brush = brush,
            topLeft = if (axis.vertical) Offset(size.width - h, along) else Offset(along, size.height - h),
            size = if (axis.vertical) Size(h, w) else Size(w, h),
            cornerRadius = CornerRadius(w / 2, w / 2),
        )
    }
}

/**
 * Three ridges, bass left to treble right. The back two are slower copies of the
 * front one, so a hit rises in front and rolls back through the range behind it.
 */
private fun DrawScope.drawMountains(holder: ReactorHolder, color: Color, axis: Axis) {
    val layers = listOf(
        Triple(holder.slower, 0.18f, 1.0f),
        Triple(holder.slow, 0.3f, 0.92f),
        Triple(holder.reactor.levels, 0.55f, 0.85f),
    )
    for ((values, alpha, reach) in layers) {
        val n = values.size
        val line = curve({ k -> 2.dp.toPx() + values[k] * axis.depth * reach }, n, axis)
        drawPath(closeToBase(line, axis), axis.fade(color, alpha, alpha * 0.15f, reach = 1f))
        if (values === holder.reactor.levels) glowLine(line, color, 1.5f.dp.toPx())
    }
}

/**
 * The waveform itself, oscilloscope style - trigger-aligned so it holds still, scaled
 * to fill the height, and fading with play/pause. Raw rather than analysed, which is
 * the point: it's the sound's actual shape.
 */
private fun DrawScope.drawScope(holder: ReactorHolder, color: Color, axis: Axis) {
    val wave = holder.reactor.wave ?: return
    var peak = 0.05f
    for (v in wave) if (abs(v) > peak) peak = abs(v)
    // Ease the scale so quiet passages don't snap to full height.
    holder.scopeScale += (1f / peak - holder.scopeScale) * 0.1f
    val mid = axis.depth / 2
    val amp = axis.depth * 0.42f * holder.reactor.gain
    val line = curve({ k -> mid + (wave[k] * holder.scopeScale).coerceIn(-1f, 1f) * amp }, wave.size, axis)
    glowLine(line, color, 2.dp.toPx())
}

/**
 * Ring: spokes radiating from round the cover, bass at the top fanning down both sides
 * to treble at the bottom, scaled with the cover's bounce. Drawn on a canvas centred on
 * the cover; [coverSide] is the cover's size in px.
 */
fun DrawScope.drawRing(holder: ReactorHolder, colors: List<Color>, coverSide: Float) {
    holder.frame
    val r = holder.reactor
    val levels = r.levels
    val n = levels.size
    val radius = coverSide * 0.6f * r.scale
    val spokes = n * 2
    val width = (2f * PI.toFloat() * radius / spokes) * 0.5f
    for (s in 0 until spokes) {
        val band = if (s < n) s else spokes - 1 - s
        val angle = (-90f + (s + 0.5f) * 360f / spokes) * (PI.toFloat() / 180f)
        val len = 3.dp.toPx() + levels[band] * coverSide * 0.3f
        val dir = Offset(cos(angle), sin(angle))
        val color = colors[band * colors.size / n]
        drawLine(
            color = color.copy(alpha = 0.85f * (0.3f + 0.7f * r.gain)),
            start = center + dir * radius,
            end = center + dir * (radius + len),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}
