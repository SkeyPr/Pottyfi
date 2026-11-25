package com.pottyfi.desktop.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import com.pottyfi.shared.audio.AudioReactor
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.pottyfi.desktop.ui.theme.Sizes
import kotlin.math.pow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.ui.playlist.PlaylistPickerPopup
import com.pottyfi.desktop.ui.theme.AppTheme
import com.pottyfi.desktop.ui.theme.toColor
import kotlinx.coroutines.launch

/**
 * The full-window player.
 *
 * Everything the bottom bar has, with the cover at a size worth looking at. Opened
 * from the bar and dismissed back to wherever you were - it is a sheet over the app,
 * not a destination, so it does not belong in the navigator's back stack.
 */
@Composable
fun NowPlayingScreen(onCollapse: () -> Unit, modifier: Modifier = Modifier) {
    val player = DesktopServices.player
    val downloads = DesktopServices.downloads
    val scope = rememberCoroutineScope()

    val queue by player.queue.collectAsState()
    val playback by player.playback.collectAsState()
    val pinned by downloads.pinned.collectAsState()
    val working by downloads.working.collectAsState()
    val song = queue.current ?: return

    var artworkUrl by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.id) {
        artworkUrl = DesktopServices.repository.coverArtUrl(song.coverArt ?: song.albumId, 800)
    }

    var scrubbing by remember { mutableStateOf<Float?>(null) }
    var picking by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }


    val palette = AppTheme.palette
    val accent = palette.mid.toColor()

    val analysis = rememberSpectrumAnalysis()

    // Chrome fades after a still mouse; any movement over the player brings it back.
    // Only counts down; waking is poke()'s job, so a click-to-idle isn't undone here.
    LaunchedEffect(PlayerHud.lastActivity) {
        delay(PlayerHud.IDLE_MS)
        PlayerHud.idle = true
    }
    DisposableEffect(Unit) { onDispose { PlayerHud.idle = false } }
    val hudAlpha by animateFloatAsState(if (PlayerHud.idle) 0f else 1f, tween(700))

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        PlayerHud.poke(event.changes.firstOrNull()?.position)
                    }
                }
            }
            // A click on empty space goes idle at once; buttons take their clicks first.
            .pointerInput(Unit) {
                detectTapGestures(onTap = { PlayerHud.goIdle(it) })
            }
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = 0.45f),
                        MaterialTheme.colorScheme.background,
                    )
                )
            ),
    ) {
        // Along the very bottom, behind the controls: wide and low, so it reads as
        // the room the music is in rather than a widget competing with the cover.
        Visualizer(
            analysis = analysis,
            style = PlayerPrefs.visualizer,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(190.dp * PlayerPrefs.vizHeight),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                // Clears the floating title bar, which this screen draws under.
                .padding(top = Sizes.titleBar + 8.dp, bottom = 28.dp, start = 40.dp, end = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // The cover takes every bit of space the text and controls don't need:
            // the largest square that fits, not a fixed 340dp stamp in the middle.
            // Lyrics take the cover's place rather than squeezing in beside it: the words
            // need the width, and the cover is still in the bar the moment you close this.
            // Crossfades rather than snapping; the incoming view arrives a beat after the
            // outgoing one starts leaving, so the swap never shows a doubled frame.
            AnimatedContent(
                targetState = showLyrics,
                transitionSpec = {
                    (fadeIn(tween(320, delayMillis = 60)) + scaleIn(tween(320), initialScale = 0.97f))
                        .togetherWith(fadeOut(tween(180)))
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = "lyrics",
            ) { lyricsOn ->
            if (lyricsOn) {
                // The cover stays on screen beside the words instead of being replaced
                // by them; the words get the wider side.
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    BoxWithConstraints(Modifier.weight(0.42f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        val side = minOf(maxWidth, maxHeight) * 0.9f
                        CoverArt(
                            song = song,
                            modifier = Modifier
                                .size(side)
                                .shadow(40.dp, RoundedCornerShape(COVER_CORNER_DP.dp), clip = false)
                                .clip(RoundedCornerShape(COVER_CORNER_DP.dp)),
                        )
                    }
                    LyricsPanel(
                        song = song,
                        positionMs = playback.positionMs,
                        onSeek = player::seekTo,
                        modifier = Modifier.weight(0.58f).fillMaxHeight(),
                    )
                }
            } else BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val side = minOf(maxWidth, maxHeight) * PlayerPrefs.coverScale
                val pulseOn = PlayerPrefs.bassPulse
                val glowColors = rememberCoverColors(song, fallback = accent)
                Box(
                    modifier = Modifier.size(side),
                    contentAlignment = Alignment.Center,
                ) {
                    if (pulseOn) {
                        // Larger than the cover and blurred hard, so the colour bleeds
                        // out from behind its edges as light rather than a drawn shape.
                        // Half resolution, scaled up 2x: a quarter of the blur work.
                        Canvas(
                            Modifier.requiredSize(side * AURORA_SPAN / 2)
                                .graphicsLayer { scaleX = 2f; scaleY = 2f }
                                .blur(22.dp, BlurredEdgeTreatment.Unbounded)
                        ) { drawAurora(analysis, glowColors) }
                    }
                    if (PlayerPrefs.visualizer == VisualizerStyle.Ring) {
                        Canvas(Modifier.requiredSize(side * 1.9f)) {
                            drawRing(analysis, glowColors, side.toPx())
                        }
                    }
                    // Next slides the old cover off to the left and the new one in from
                    // the right; previous does the reverse. The bounce sits on the
                    // container, so it carries on through the slide.
                    AnimatedContent(
                        targetState = TrackKey(queue.index, song),
                        transitionSpec = { trackSlide() },
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                // Subscribes the layer to the frame; without it the bounce
                                // only moved when something else happened to redraw.
                                analysis.frame
                                if (pulseOn && PlayerPrefs.coverBounce) {
                                    val lift = analysis.scale - 1f
                                    // Squash and stretch: taller while flying up, wider
                                    // while landing - the jelly in the bounce.
                                    // Uniform scale only: the old squash-and-stretch made the cover up to 8%
                                    // taller than wide at each kick, which read as a stretched cover.
                                    scaleX = analysis.scale
                                    scaleY = analysis.scale
                                    // And an actual hop, not just a swell in place.
                                    translationY = -lift * size.height * 0.45f
                                }
                            },
                        label = "cover",
                    ) { key ->
                        CoverArt(
                            song = key.song,
                            modifier = Modifier
                                .fillMaxSize()
                                .shadow(40.dp, RoundedCornerShape(COVER_CORNER_DP.dp), clip = false)
                                .clip(RoundedCornerShape(COVER_CORNER_DP.dp)),
                        )
                    }
                }
            }

            }

            AnimatedContent(
                targetState = TrackKey(queue.index, song),
                transitionSpec = { trackSlide() },
                contentAlignment = Alignment.Center,
                label = "title",
            ) { key ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Grows when idle as a pure visual scale, never a font-size change: that
                    // re-measured the text every frame and shoved the cover and controls
                    // around in the centred column, which is what made the fade judder.
                    Text(
                        key.song.title,
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 32.sp),
                        modifier = Modifier.graphicsLayer {
                            val grow = 1f + 0.5f * (1f - hudAlpha)
                            scaleX = grow
                            scaleY = grow
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(key.song.artist, key.song.album).joinToString(" · "),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    (scrubbing?.let { (it * playback.durationMs).toLong() } ?: playback.positionMs).asClock(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(44.dp).graphicsLayer { alpha = hudAlpha },
                )
                ThinSlider(
                    value = scrubbing ?: playback.progress,
                    onChange = { scrubbing = it },
                    onChangeFinished = {
                        val target = scrubbing ?: return@ThinSlider
                        scrubbing = null
                        if (playback.durationMs > 0) player.seekTo((target * playback.durationMs).toLong())
                    },
                    modifier = Modifier.weight(1f),
                    thinness = 1f - hudAlpha,
                )
                Text(
                    playback.durationMs.asClock(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(44.dp).graphicsLayer { alpha = hudAlpha },
                )
            }

            Row(
                // Fades with the rest of the chrome when the mouse goes still.
                modifier = Modifier.graphicsLayer { alpha = hudAlpha },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                IconButton(onClick = player::toggleShuffle) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = "Shuffle what's next",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = player::previous) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface)
                        .clickable(onClick = player::togglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(34.dp),
                    )
                }
                IconButton(onClick = player::next, enabled = queue.hasNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
                }

                // Keeping a copy on this machine, so it plays with the Pi switched off.
                val isWorking = song.id in working
                val isPinned = song.id in pinned
                IconButton(
                    onClick = {
                        if (isPinned) {
                            downloads.unpin(listOf(song))
                            notice = "Removed the local copy"
                        } else {
                            scope.launch {
                                downloads.pin(listOf(song))
                                notice = "Kept on this machine"
                            }
                        }
                    },
                    enabled = !isWorking,
                ) {
                    when {
                        isWorking -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        isPinned -> Icon(
                            Icons.Rounded.CloudDone,
                            contentDescription = "Remove the local copy",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        else -> Icon(
                            Icons.Rounded.Download,
                            contentDescription = "Keep on this machine",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                IconButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(
                        Icons.Rounded.Lyrics,
                        contentDescription = if (showLyrics) "Show the cover" else "Show lyrics",
                        tint = if (showLyrics) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Box {
                    IconButton(onClick = { picking = !picking }) {
                        Icon(
                            Icons.Rounded.PlaylistAdd,
                            contentDescription = "Add to playlist",
                            tint = if (picking) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (picking) {
                        PlaylistPickerPopup(
                            songs = listOf(song),
                            onDismiss = { picking = false },
                            onDone = { notice = it; picking = false },
                        )
                    }
                }
            }

            notice?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Below the floating title bar, not under it - its buttons own the top strip.
        IconButton(
            onClick = onCollapse,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = Sizes.titleBar + 4.dp)
                .graphicsLayer { alpha = hudAlpha },
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", modifier = Modifier.size(28.dp))
        }
    }
}

/**
 * The shared [AudioReactor] (same maths and tuning as the phone) stepped every frame
 * from the engine's spectrum, plus a frame counter the canvases read to redraw.
 */
internal class SpectrumAnalysis {
    val reactor = AudioReactor(VIS_BARS)
    val levels: FloatArray get() = reactor.levels
    var frame by mutableLongStateOf(0L)
    val pulse: Float get() = reactor.pulse
    val scale: Float get() = reactor.scale
    val velocity: Float get() = reactor.velocity
    val gain: Float get() = reactor.gain
    val low: Float get() = reactor.low
    /** Seconds of playback, eased by the play/pause fade: the aurora's own clock. */
    var auroraTime = 0f
    val glow: Float get() = reactor.glow
    /** Slower copies of the levels, for the Mountains style's back ridges. */
    val slow = FloatArray(VIS_BARS)
    val slower = FloatArray(VIS_BARS)
}

@Composable
private fun rememberSpectrumAnalysis(): SpectrumAnalysis {
    val engine = DesktopServices.engine
    val analysis = remember { SpectrumAnalysis() }
    androidx.compose.runtime.DisposableEffect(Unit) {
        engine.spectrumEnabled = true
        onDispose { engine.spectrumEnabled = false }
    }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // Capped at ~60fps: a 144Hz monitor was redrawing the blur 144 times a second.
                if (last != 0L && now - last < 15_500_000L) return@withFrameNanos
                val dt = if (last == 0L) 1f else ((now - last) / 16_666_667f).coerceIn(0.25f, 3f)
                last = now
                analysis.auroraTime += dt / 60f * analysis.reactor.gain
                analysis.reactor.feel = PlayerPrefs.feel
                analysis.reactor.sensitivity = PlayerPrefs.sensitivity
                engine.autoSync = PlayerPrefs.autoSync
                engine.fineMs = PlayerPrefs.fineSyncMs
                engine.syncMs = PlayerPrefs.syncMs
                // Timing lives in the engine now: each frame carries when it's heard.
                analysis.reactor.step(engine.frameAt(now + 16_000_000L), engine.state.value.isPlaying, dt)
                for (i in analysis.levels.indices) {
                    analysis.slow[i] += (analysis.levels[i] - analysis.slow[i]) * (0.12f * dt).coerceAtMost(1f)
                    analysis.slower[i] += (analysis.levels[i] - analysis.slower[i]) * (0.05f * dt).coerceAtMost(1f)
                }
                analysis.frame = now
            }
        }
    }
    return analysis
}

/**
 * The aurora: soft amoeba blobs in the cover's own colours, tucked behind its edges.
 *
 * Nothing spins. Each blob's outline wobbles slowly on its own (a few sine waves
 * round its edge, drifting at different speeds), and the whole set bounces on the
 * same spring as the cover - swelling and pushing outward on a kick, sagging back
 * after. The canvas is blurred heavily, so what shows is coloured light leaking out
 * from behind the art rather than shapes.
 */
private fun DrawScope.drawAurora(analysis: SpectrumAnalysis, colors: List<Color>) {
    analysis.frame // draw-phase read: redraw every frame
    if (colors.isEmpty()) return
    // Static aurora: it doesn't follow the music, it just turns. Its clock only runs
    // while something is playing (scaled by the play/pause fade), so it rotates
    // steadily, glides to a stop on pause and picks up again on play.
    val t = analysis.auroraTime
    val base = size.width / AURORA_SPAN
    val bounce = 0f
    // Driven by the lows as they play: the deeper and louder the bass, the brighter,
    // bigger and further out the glow. The kick bounce only adds a little on top.
    val low = 0f
    val strength = 0.4f * (0.3f + 0.7f * analysis.gain)

    for (i in 0 until AURORA_BLOBS) {
        val color = colors[i % colors.size]
        // Spread round the cover, each wandering a little around its own spot.
        val angle = (i * (360f / AURORA_BLOBS) + 25f + t * AURORA_ORBIT_DEG_PER_S + sin(t * 0.21f + i * 1.7f) * 18f) * (PI.toFloat() / 180f)
        val reach = base * (0.28f + 0.07f * low + 0.03f * sin(t * 0.37f + i))
        val c = center + Offset(cos(angle) * reach, sin(angle) * reach)
        val radius = base * (0.34f + 0.03f * (i % 2)) * (1f + 0.26f * low)
        amoeba(c, radius, t, seed = i * 2.3f, color = color, alpha = strength)
    }
}

/** A filled wobbly blob: a circle whose radius is nudged by slow sine waves round it. */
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
        when (k) {
            0 -> { path.moveTo(x, y); firstX = x; firstY = y }
            // Curve through midpoints, so the outline has no corners.
            else -> path.quadraticTo(prevX, prevY, (prevX + x) / 2, (prevY + y) / 2)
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

/**
 * The cover's three strongest colours, for the aurora.
 *
 * Pixels are voted into twelve hue buckets, weighted towards saturated, bright ones so
 * a black border or a grey sky can't win. The top buckets' average colours are then
 * lifted a little, since a glow in the cover's exact muddy mid-tones reads as dirt. A
 * greyscale cover stays grey-white rather than being given a hue it doesn't have.
 */
@Composable
private fun rememberCoverColors(song: Song, fallback: Color): List<Color> {
    var colors by remember(song.id) { mutableStateOf(listOf(fallback)) }
    LaunchedEffect(song.id) {
        val url = DesktopServices.repository.coverArtUrl(song.coverArt ?: song.albumId, 200)
        val bitmap = DesktopServices.coverArt.load(url) ?: return@LaunchedEffect
        colors = withContext(Dispatchers.Default) {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.readPixels(pixels)
            dominantColors(pixels)
        }.ifEmpty { listOf(fallback) }
    }
    return colors
}

private fun dominantColors(pixels: IntArray): List<Color> {
    val bins = 12
    val weight = FloatArray(bins)
    val sumR = FloatArray(bins)
    val sumG = FloatArray(bins)
    val sumB = FloatArray(bins)
    val sumS = FloatArray(bins)
    val hsb = FloatArray(3)
    var i = 0
    while (i < pixels.size) {
        val p = pixels[i]
        i += 5
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        java.awt.Color.RGBtoHSB(r, g, b, hsb)
        if (hsb[2] < 0.12f) continue
        val w = hsb[1] * hsb[1] * hsb[2] + 0.015f
        val bin = ((hsb[0] * bins).toInt()).coerceIn(0, bins - 1)
        weight[bin] += w
        sumR[bin] += r * w
        sumG[bin] += g * w
        sumB[bin] += b * w
        sumS[bin] += hsb[1] * w
    }
    return (0 until bins)
        .filter { weight[it] > 0f }
        .sortedByDescending { weight[it] }
        .take(3)
        .map { bin ->
            val w = weight[bin]
            java.awt.Color.RGBtoHSB(
                (sumR[bin] / w).toInt(), (sumG[bin] / w).toInt(), (sumB[bin] / w).toInt(), hsb,
            )
            val grey = sumS[bin] / w < 0.12f
            val sat = if (grey) hsb[1] else maxOf(hsb[1], 0.5f)
            val value = maxOf(hsb[2], 0.75f)
            Color(java.awt.Color.HSBtoRGB(hsb[0], sat, value) or (0xFF shl 24))
        }
}

private const val AURORA_BLOBS = 5
/** The blobs orbit the cover very slowly - one lap every ~70 seconds. */
private const val AURORA_ORBIT_DEG_PER_S = 8f

/** Queue position plus song: the position is what says next (forward) from previous. */
private data class TrackKey(val index: Int, val song: Song)

private fun AnimatedContentTransitionScope<TrackKey>.trackSlide(): ContentTransform {
    val dir = if (targetState.index >= initialState.index) 1 else -1
    val move = tween<IntOffset>(460, easing = FastOutSlowInEasing)
    return (slideInHorizontally(move) { (it * 1.15f * dir).toInt() } + fadeIn(tween(320, delayMillis = 60)))
        .togetherWith(slideOutHorizontally(move) { (-it * 1.15f * dir).toInt() } + fadeOut(tween(260)))
        // Unclipped, so the covers really travel across rather than wiping in a frame.
        .using(SizeTransform(clip = false))
}

/** One cover at full-player size, resolving its own URL so the outgoing one keeps its art. */
@Composable
private fun CoverArt(song: Song, modifier: Modifier = Modifier) {
    var url by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.id) {
        url = DesktopServices.repository.coverArtUrl(song.coverArt ?: song.albumId, 800)
    }
    Artwork(url = url, fallback = Icons.Rounded.Album, modifier = modifier)
}

/** The glow canvases are this many times the cover's size, so light can spill out. */
private const val AURORA_SPAN = 1.7f
/** Square: the cover is shown as the record sleeve it is, no rounding. */
private const val COVER_CORNER_DP = 0
private const val PULSE_DEPTH = 0.12f
private const val SPRING_STIFFNESS = 0.12f
private const val SPRING_DAMPING = 0.17f
private const val RIPPLE_FRAMES = 42f
/** 0.5s at 60Hz - the same length as the audio fade on play/pause. */
private const val FADE_FRAMES = 30f

private const val VIS_BARS = AudioReactor.BARS

