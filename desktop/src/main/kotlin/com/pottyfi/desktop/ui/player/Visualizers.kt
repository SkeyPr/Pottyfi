package com.pottyfi.desktop.ui.player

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
 * The bottom visualizer in whichever style Settings picked - the same styles as the
 * phone, drawn from the same shared [com.pottyfi.shared.audio.AudioReactor]. Ring is
 * drawn round the cover instead ([drawRing]), so it draws nothing here.
 */
@Composable
internal fun Visualizer(analysis: SpectrumAnalysis, style: VisualizerStyle, color: Color, modifier: Modifier = Modifier) {
    if (style == VisualizerStyle.Off || style == VisualizerStyle.Ring) return
    Canvas(modifier) {
        analysis.frame // draw-phase read: redraw every frame, recompose never
        when (style) {
            VisualizerStyle.Wave -> drawMirroredWave(analysis.levels, color)
            VisualizerStyle.Spectrum -> drawSpectrum(analysis, color)
            VisualizerStyle.Bars -> drawMirroredBars(analysis.levels, color)
            VisualizerStyle.Mountains -> drawMountains(analysis, color)
            else -> Unit
        }
    }
}

private fun DrawScope.curve(values: (Int) -> Float, count: Int): Path {
    val step = size.width / (count - 1)
    val path = Path()
    path.moveTo(0f, size.height - values(0))
    for (k in 1 until count) {
        val px = (k - 1) * step
        path.quadraticTo(px, size.height - values(k - 1), (k - 0.5f) * step, size.height - (values(k - 1) + values(k)) / 2)
    }
    path.lineTo(size.width, size.height - values(count - 1))
    return path
}

private fun DrawScope.closeToBase(line: Path) = Path().apply {
    addPath(line)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

private fun DrawScope.fade(color: Color, top: Float, bottom: Float, reach: Float = 0.9f) =
    Brush.verticalGradient(
        0f to color.copy(alpha = top), 1f to color.copy(alpha = bottom),
        startY = size.height * (1f - reach), endY = size.height,
    )

private fun DrawScope.glowLine(line: Path, color: Color, width: Float = 2.5f.dp.toPx()) {
    drawPath(line, color.copy(alpha = 0.22f), style = Stroke(width = width * 5, cap = StrokeCap.Round))
    drawPath(line, color, style = Stroke(width = width, cap = StrokeCap.Round))
}

/** One glowing curve mirrored round the middle, bass in the centre. */
private fun DrawScope.drawMirroredWave(levels: FloatArray, color: Color) {
    val n = levels.size
    val line = curve({ k -> 3.dp.toPx() + levels[abs(k - (n - 1))] * size.height * 0.85f }, n * 2 - 1)
    drawPath(closeToBase(line), fade(color, 0.6f, 0f))
    glowLine(line, color)
}

/** Classic analyser, bass left to treble right, with caps that fall back under gravity. */
private fun DrawScope.drawSpectrum(analysis: SpectrumAnalysis, color: Color) {
    val levels = analysis.levels
    val peaks = analysis.reactor.peaks
    val n = levels.size
    val gap = 3.dp.toPx()
    val w = (size.width - gap * (n - 1)) / n
    val cap = 3.dp.toPx()
    val brush = fade(color, 0.85f, 0.15f, reach = 1f)
    for (i in 0 until n) {
        val x = i * (w + gap)
        val h = (levels[i] * size.height * 0.9f).coerceAtLeast(2.dp.toPx())
        drawRoundRect(brush, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 4, w / 4))
        val p = peaks[i] * size.height * 0.9f + cap * 2
        drawRect(color, Offset(x, size.height - p), Size(w, cap))
    }
}

/** Rounded bars mirrored round the middle, like the wave. */
private fun DrawScope.drawMirroredBars(levels: FloatArray, color: Color) {
    val n = levels.size
    val count = n * 2
    val gap = 3.dp.toPx()
    val w = (size.width - gap * (count - 1)) / count
    val brush = fade(color, 0.75f, 0.08f, reach = 1f)
    for (i in 0 until count) {
        val band = if (i < n) n - 1 - i else i - n
        val h = (levels[band] * size.height).coerceAtLeast(2.dp.toPx())
        drawRoundRect(brush, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(w / 2, w / 2))
    }
}

/** Three ridges; the back two are slower copies, so a hit rolls back through them. */
private fun DrawScope.drawMountains(analysis: SpectrumAnalysis, color: Color) {
    val layers = listOf(
        Triple(analysis.slower, 0.18f, 1.0f),
        Triple(analysis.slow, 0.3f, 0.92f),
        Triple(analysis.levels, 0.55f, 0.85f),
    )
    for ((values, alpha, reach) in layers) {
        val line = curve({ k -> 2.dp.toPx() + values[k] * size.height * reach }, values.size)
        drawPath(closeToBase(line), fade(color, alpha, alpha * 0.15f, reach = 1f))
        if (values === analysis.levels) glowLine(line, color, 1.5f.dp.toPx())
    }
}

/**
 * Ring: spokes radiating from round the cover, bass at the top fanning down both sides
 * to treble at the bottom. Drawn on a canvas centred on the cover.
 */
internal fun DrawScope.drawRing(analysis: SpectrumAnalysis, colors: List<Color>, coverSide: Float) {
    analysis.frame
    val levels = analysis.levels
    val n = levels.size
    val radius = coverSide * 0.6f
    val spokes = n * 2
    val width = (2f * PI.toFloat() * radius / spokes) * 0.5f
    for (s in 0 until spokes) {
        val band = if (s < n) s else spokes - 1 - s
        val angle = (-90f + (s + 0.5f) * 360f / spokes) * (PI.toFloat() / 180f)
        val len = 3.dp.toPx() + levels[band] * coverSide * 0.3f
        val dir = Offset(cos(angle), sin(angle))
        drawLine(
            color = colors[band * colors.size / n].copy(alpha = 0.85f * (0.3f + 0.7f * analysis.gain)),
            start = center + dir * radius,
            end = center + dir * (radius + len),
            strokeWidth = width,
            cap = StrokeCap.Round,
        )
    }
}
