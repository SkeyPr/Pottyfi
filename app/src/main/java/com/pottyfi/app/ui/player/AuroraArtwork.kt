package com.pottyfi.app.ui.player

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.pottyfi.app.playback.AudioSpectrum
import com.pottyfi.app.ui.library.Artwork
import com.pottyfi.shared.audio.AudioReactor
import com.pottyfi.shared.audio.CoverColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The shared per-frame motion, plus a frame counter the canvases read to redraw. */
class ReactorHolder {
    val reactor = AudioReactor()
    var frame by mutableLongStateOf(0L)
    /** Slower copies of the levels, for the Mountains style's back ridges. */
    val slow = FloatArray(reactor.bars)
    val slower = FloatArray(reactor.bars)
    /** Eased auto-gain for the Scope style. */
    var scopeScale = 1f
    /** Seconds of playback, eased by the play/pause fade: the aurora's own clock. */
    var auroraTime = 0f
}

/**
 * One [AudioReactor] stepped every frame from the live spectrum. The visualizer, the
 * cover's bounce and the aurora all read the same one, so they move together.
 */
@Composable
fun rememberReactor(isPlaying: Boolean): ReactorHolder {
    val holder = remember { ReactorHolder() }
    val playing by rememberUpdatedState(isPlaying)

    // The audio tap only analyses while this is on screen: started here, stopped when
    // the player closes or the app leaves the foreground (screen off included).
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> AudioSpectrum.enabled = true
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> AudioSpectrum.enabled = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        AudioSpectrum.enabled = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        onDispose {
            lifecycle.removeObserver(observer)
            AudioSpectrum.enabled = false
        }
    }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // Capped at 60fps: on a 120Hz screen every canvas here was redrawing
                // 120 times a second for no visible difference.
                val minFrame = if (PlayerLook.smoothMotion) MIN_FRAME_NS else MIN_FRAME_NS * 2
                if (last != 0L && now - last < minFrame) return@withFrameNanos
                val dt = if (last == 0L) 1f else ((now - last) / 16_666_667f).coerceIn(0.25f, 3f)
                last = now
                AudioSpectrum.wantWave = PlayerLook.visualizer == VisualizerStyle.Scope
                holder.reactor.feel = PlayerLook.feel
                holder.reactor.sensitivity = PlayerLook.sensitivity
                holder.auroraTime += dt / 60f * holder.reactor.gain
                holder.reactor.step(
                    // What's playing as this frame reaches the screen: vsync time plus
                    // about one frame for the display to actually show it.
                    AudioSpectrum.frameAt(now + 16_000_000L), playing, dt,
                    nowMs = now / 1_000_000,
                    barsDelayMs = PlayerLook.barsDelayMs,
                    bassDelayMs = PlayerLook.bassDelayMs,
                )
                val levels = holder.reactor.levels
                for (i in levels.indices) {
                    holder.slow[i] += (levels[i] - holder.slow[i]) * (0.12f * dt).coerceAtMost(1f)
                    holder.slower[i] += (levels[i] - holder.slower[i]) * (0.05f * dt).coerceAtMost(1f)
                }
                holder.frame = now
            }
        }
    }
    return holder
}

/** Which way a track change slides: +1 for next (right to left), -1 for previous. */
@Composable
fun rememberSlideDirection(queueIndex: Int): Int {
    val last = remember { intArrayOf(queueIndex) }
    return remember(queueIndex) {
        val dir = if (queueIndex >= last[0]) 1 else -1
        last[0] = queueIndex
        dir
    }
}

/** Next slides in from the right and the old one off to the left; previous reverses. */
fun <T> AnimatedContentTransitionScope<T>.trackSlide(dir: Int): ContentTransform {
    val move = tween<IntOffset>(460, easing = FastOutSlowInEasing)
    return (slideInHorizontally(move) { (it * 1.15f * dir).toInt() } + fadeIn(tween(320, delayMillis = 60)))
        .togetherWith(slideOutHorizontally(move) { (-it * 1.15f * dir).toInt() } + fadeOut(tween(260)))
        .using(SizeTransform(clip = false))
}

/**
 * The full player's cover: as big as [PlayerLook.coverScale] allows, hopping and
 * growing evenly on bass kicks, sliding sideways on a track change, with an aurora of the
 * cover's own colours - soft amoeba blobs that bounce with the bass and orbit slowly -
 * leaking out from behind it.
 */
@Composable
fun AuroraArtwork(
    holder: ReactorHolder,
    mediaId: String?,
    artworkUri: String?,
    slideDir: Int,
    modifier: Modifier = Modifier,
    /** True when the caller has already sized the box to the cover (portrait). */
    fillBox: Boolean = false,
) {
    val pulseOn = PlayerLook.bassPulse
    val glowColors = rememberCoverColors(artworkUri, fallback = MaterialTheme.colorScheme.primary)

    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * (if (fillBox) 1f else PlayerLook.coverScale)
        Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            if (pulseOn) {
                // Drawn and blurred at half resolution, then scaled up 2x: a quarter of
                // the pixels for the GPU to blur every frame, and a soft glow looks the
                // same either way. drawAurora sizes everything off the canvas, so it
                // needs no changes.
                Canvas(
                    Modifier.requiredSize(side * AURORA_SPAN / 2)
                        .graphicsLayer { scaleX = 2f; scaleY = 2f }
                        .blur(18.dp, BlurredEdgeTreatment.Unbounded)
                ) { drawAurora(holder, glowColors) }
            }
            if (PlayerLook.visualizer == VisualizerStyle.Ring) {
                Canvas(Modifier.requiredSize(side * 1.9f)) {
                    drawRing(holder, glowColors, side.toPx())
                }
            }
            AnimatedContent(
                targetState = mediaId to artworkUri,
                transitionSpec = { trackSlide(slideDir) },
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Reading the frame subscribes this layer to it. Without it the
                        // layer only updated when something else redrew, so the bounce
                        // mostly never showed.
                        holder.frame
                        if (pulseOn && PlayerLook.coverBounce) {
                            val r = holder.reactor
                            // Uniform scale only: the old squash-and-stretch made the cover up to 8%
                            // taller than wide at each kick, which read as a stretched cover.
                            scaleX = r.scale
                            scaleY = r.scale
                            translationY = -(r.scale - 1f) * size.height * 0.45f
                        }
                    },
                label = "cover",
            ) { (_, uri) ->
                Artwork(
                    url = uri,
                    fallback = Icons.Rounded.MusicNote,
                    shape = RectangleShape,
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(28.dp, RectangleShape, clip = false)
                        .clip(RectangleShape),
                )
            }
        }
    }
}

private fun DrawScope.drawAurora(holder: ReactorHolder, colors: List<Color>) {
    val frame = holder.frame // draw-phase read: redraw every frame
    if (colors.isEmpty()) return
    val r = holder.reactor
    // Static aurora: it doesn't follow the music, it just turns. Its clock only runs
    // while something is playing (scaled by the play/pause fade), so it rotates
    // steadily, glides to a stop on pause and picks up again on play.
    val t = holder.auroraTime
    val base = size.width / AURORA_SPAN
    val bounce = 0f
    // Driven by the lows as they play: the deeper and louder the bass, the brighter,
    // bigger and further out the glow. The kick bounce only adds a little on top.
    val low = 0f
    val strength = 0.4f * (0.3f + 0.7f * r.gain)
    for (i in 0 until AURORA_BLOBS) {
        val angle = (i * (360f / AURORA_BLOBS) + 25f + t * ORBIT_DEG_PER_S + sin(t * 0.21f + i * 1.7f) * 18f) *
            (PI.toFloat() / 180f)
        val reach = base * (0.28f + 0.07f * low + 0.03f * sin(t * 0.37f + i))
        val c = center + Offset(cos(angle) * reach, sin(angle) * reach)
        val radius = base * (0.34f + 0.03f * (i % 2)) * (1f + 0.26f * low)
        amoeba(c, radius, t, seed = i * 2.3f, color = colors[i % colors.size], alpha = strength)
    }
}

private fun DrawScope.amoeba(c: Offset, radius: Float, t: Float, seed: Float, color: Color, alpha: Float) {
    val points = 40
    val path = Path()
    var firstX = 0f
    var firstY = 0f
    var prevX = 0f
    var prevY = 0f
    for (k in 0..points) {
        val theta = (k % points) * (2f * PI.toFloat() / points)
        val wobble = 1f +
            0.13f * sin(3f * theta + t * 0.8f + seed) +
            0.08f * sin(5f * theta - t * 1.1f + seed * 1.9f) +
            0.05f * sin(2f * theta + t * 0.5f + seed * 0.7f)
        val x = c.x + cos(theta) * radius * wobble
        val y = c.y + sin(theta) * radius * wobble
        if (k == 0) {
            path.moveTo(x, y); firstX = x; firstY = y
        } else {
            path.quadraticTo(prevX, prevY, (prevX + x) / 2, (prevY + y) / 2)
        }
        prevX = x
        prevY = y
    }
    path.quadraticTo(prevX, prevY, firstX, firstY)
    path.close()
    drawPath(
        path,
        Brush.radialGradient(
            0f to color.copy(alpha = alpha),
            1f to color.copy(alpha = 0f),
            center = c,
            radius = radius * 1.25f,
        ),
    )
}

/** The cover's three strongest colours, decoded small off the main thread. */
@Composable
private fun rememberCoverColors(artworkUri: String?, fallback: Color): List<Color> {
    val context = LocalContext.current
    // Keyed on the cover's identity, not the salted URL, which changes for the same picture.
    val key = artworkUri?.substringBefore('?') + artworkUri?.let { Regex("[?&]id=([^&]+)").find(it)?.value }
    var colors by remember(key) { mutableStateOf(listOf(fallback)) }
    LaunchedEffect(key) {
        if (artworkUri.isNullOrBlank()) return@LaunchedEffect
        val request = ImageRequest.Builder(context)
            .data(artworkUri)
            .allowHardware(false) // pixels must be readable on the CPU
            .size(96)
            .scale(Scale.FILL)
            .build()
        val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
        val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@LaunchedEffect
        colors = withContext(Dispatchers.Default) {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            CoverColors.dominant(pixels, step = 2).map { Color(it) }
        }.ifEmpty { listOf(fallback) }
    }
    return colors
}

private const val AURORA_SPAN = 1.7f
/** ~60fps; a hair under 16.7ms so a 60Hz display never skips its own frames. */
private const val MIN_FRAME_NS = 15_500_000L
private const val AURORA_BLOBS = 5
/** One lap of the cover about every 70 seconds. */
private const val ORBIT_DEG_PER_S = 8f
