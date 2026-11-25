package com.pottyfi.desktop.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.desktop.ui.theme.Sizes
import com.pottyfi.desktop.ui.theme.Space

/**
 * What is playing, along the bottom.
 *
 * Three zones: what, controls, and everything else. The controls are centred on the
 * window rather than packed in after the title, so they stay in the same place no
 * matter how long the track name is.
 *
 * No Material sliders: their 20dp thumbs and thick tracks made the bar look like a
 * settings form. Both bars here are a 4dp line that thickens and grows a knob only
 * under the mouse, and the played part takes the accent colour only then too.
 */
@Composable
fun NowPlayingBar(
    onToggleQueue: () -> Unit,
    queueOpen: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val player = DesktopServices.player
    val queue by player.queue.collectAsState()
    val playback by player.playback.collectAsState()
    val song = queue.current ?: return

    var artworkUrl by remember(song.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.id) {
        artworkUrl = DesktopServices.repository.coverArtUrl(song.coverArt ?: song.albumId, 200)
    }

    Column(modifier = modifier.fillMaxWidth().height(Sizes.playerBar)) {
        playback.error?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = Space.lg, vertical = Space.xs),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = Space.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NowPlayingTrack(
                title = song.title,
                artist = song.artist.orEmpty(),
                artworkUrl = artworkUrl,
                onExpand = onExpand,
                modifier = Modifier.weight(1f),
            )

            Transport(
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                hasNext = queue.hasNext,
                positionMs = playback.positionMs,
                durationMs = playback.durationMs,
                progress = playback.progress,
                onPlayPause = player::togglePlayPause,
                onNext = player::next,
                onPrevious = player::previous,
                onShuffle = player::toggleShuffle,
                onSeek = player::seekTo,
                modifier = Modifier.weight(1.3f),
            )

            SecondaryControls(
                queueOpen = queueOpen,
                onToggleQueue = onToggleQueue,
                onVolume = player::setVolume,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Left: cover, title, artist. The whole block opens the full player. */
@Composable
private fun NowPlayingTrack(
    title: String,
    artist: String,
    artworkUrl: String?,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hovered by remember { mutableStateOf(false) }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .onHover { hovered = it }
                .clickable(onClick = onExpand)
                .padding(Space.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.md),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Artwork(
                    url = artworkUrl,
                    fallback = Icons.Rounded.Album,
                    modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.small),
                )
                if (hovered) {
                    Box(
                        Modifier.size(56.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Open full player",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
            Column(Modifier.widthIn(max = 260.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Centre: transport above, scrubber below. */
@Composable
private fun Transport(
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasNext: Boolean,
    positionMs: Long,
    durationMs: Long,
    progress: Float,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onShuffle: () -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Dragging has to win over the position updates arriving behind it, or the knob
    // snaps back to the playhead between drag events.
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    val shownProgress = scrubbing ?: progress
    val shownPosition = scrubbing?.let { (it * durationMs).toLong() } ?: positionMs

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.lg),
        ) {
            BarIcon(Icons.Rounded.Shuffle, "Shuffle upcoming", onShuffle, size = 18.dp)
            BarIcon(Icons.Rounded.SkipPrevious, "Previous", onPrevious, size = 26.dp, strong = true)

            // White disc, dark glyph: the one control that should never be hunted for.
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface)
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center,
            ) {
                if (isBuffering && !isPlaying) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            BarIcon(Icons.Rounded.SkipNext, "Next", onNext, size = 26.dp, strong = true, enabled = hasNext)
            // Balances shuffle so play stays dead centre.
            Box(Modifier.size(26.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TimeLabel(shownPosition.asClock(), TextAlign.End)
            ThinSlider(
                value = shownProgress,
                onChange = { scrubbing = it },
                onChangeFinished = {
                    val target = scrubbing ?: return@ThinSlider
                    scrubbing = null
                    if (durationMs > 0) onSeek((target * durationMs).toLong())
                },
                modifier = Modifier.weight(1f),
            )
            TimeLabel(durationMs.asClock(), TextAlign.Start)
        }
    }
}

/** Right: queue and volume, right-aligned so the centre stays centred. */
@Composable
private fun SecondaryControls(
    queueOpen: Boolean,
    onToggleQueue: () -> Unit,
    onVolume: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var volume by remember { mutableStateOf(DesktopServices.engine.currentVolume) }
    var muted by remember { mutableStateOf(false) }
    val shown = if (muted) 0f else volume

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md, Alignment.End),
    ) {
        BarIcon(
            Icons.Rounded.QueueMusic,
            if (queueOpen) "Hide queue" else "Show queue",
            onToggleQueue,
            size = 20.dp,
            tint = if (queueOpen) MaterialTheme.colorScheme.primary else null,
        )
        BarIcon(
            when {
                shown == 0f -> Icons.Rounded.VolumeOff
                shown < 0.5f -> Icons.Rounded.VolumeDown
                else -> Icons.Rounded.VolumeUp
            },
            if (muted) "Unmute" else "Mute",
            {
                muted = !muted
                onVolume(if (muted) 0f else volume)
            },
            size = 20.dp,
        )
        ThinSlider(
            value = shown,
            onChange = {
                volume = it
                muted = false
                onVolume(it)
            },
            modifier = Modifier.width(104.dp),
        )
        Box(Modifier.width(Space.sm))
    }
}

@Composable
private fun BarIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: Dp,
    strong: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    var hovered by remember { mutableStateOf(false) }
    val base = if (strong) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .size(size + 8.dp)
            .clip(CircleShape)
            .onHover { hovered = it }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = when {
                !enabled -> base.copy(alpha = 0.35f)
                tint != null -> tint
                hovered -> MaterialTheme.colorScheme.onSurface
                else -> base
            },
            modifier = Modifier.size(size),
        )
    }
}

@Composable
private fun TimeLabel(text: String, align: TextAlign) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
        modifier = Modifier.width(40.dp),
    )
}

/**
 * A 4dp line with no thumb until hovered. Click anywhere to jump, drag to scrub.
 *
 * The callbacks go through rememberUpdatedState: pointerInput(Unit) arms once, and a
 * lambda captured then would keep writing to the first track's duration forever.
 */
@Composable
internal fun ThinSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onChangeFinished: () -> Unit = {},
    /** 0 = normal, 1 = an idle hairline. */
    thinness: Float = 0f,
) {
    var hovered by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    val finished by rememberUpdatedState(onChangeFinished)
    val active = hovered || dragging
    val fraction = value.coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = modifier
            .height(16.dp)
            .onHover { hovered = it }
            .pointerInput(Unit) {
                detectTapGestures { at ->
                    change((at.x / size.width).coerceIn(0f, 1f))
                    finished()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { at ->
                        dragging = true
                        change((at.x / size.width).coerceIn(0f, 1f))
                    },
                    onDragEnd = { dragging = false; finished() },
                    onDragCancel = { dragging = false; finished() },
                ) { pointer, _ ->
                    change((pointer.position.x / size.width).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = (4f - 2.5f * thinness).dp
        Box(
            Modifier.fillMaxWidth().height(track).clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
        )
        Box(
            Modifier.fillMaxWidth(fraction).height(track).clip(CircleShape)
                .background(
                    if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface
                )
        )
        if (active) {
            Box(
                Modifier
                    .offset(x = maxWidth * fraction - 6.dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface)
            )
        }
    }
}

internal fun Long.asClock(): String {
    if (this <= 0) return "0:00"
    val totalSeconds = this / 1000
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}
