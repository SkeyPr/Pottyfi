package com.pottyfi.app.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.data.lyrics.Lyrics
import com.pottyfi.shared.subsonic.Song

/**
 * The song's words, in place of the cover. Mirrors the desktop panel; the parsing and
 * fetching underneath are shared, only the drawing is per-app.
 *
 *
 * Synced lyrics follow the playhead: the current line is bright and held in the upper
 * middle, the rest dimmed, and clicking any line jumps the song there. Plain lyrics are
 * shown as text; instrumentals and misses say so rather than showing an empty box.
 */
@Composable
fun LyricsPanel(
    song: Song,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    // null while loading; keyed on the song so skipping never shows the last track's words.
    val lyrics by produceState<Lyrics?>(initialValue = null, song.id) {
        value = ServiceLocator.lyricsClient.lyricsFor(song)
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (val l = lyrics) {
            null -> CircularProgressIndicator(strokeWidth = 2.dp)
            is Lyrics.Synced -> SyncedLyrics(l, positionMs, onSeek)
            is Lyrics.Plain -> PlainLyrics(l.lines)
            Lyrics.Instrumental -> Note("Instrumental")
            Lyrics.None -> Note("No lyrics found for this one")
        }
    }
}

@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, positionMs: Long, onSeek: (Long) -> Unit) {
    val current = lyrics.indexAt(positionMs)
    // One scroll state per song. A shared one carried the last song's position over,
    // so the next track's lyrics opened at their end instead of their first line.
    val listState = remember(lyrics) { LazyListState() }

    // Scroll only when the line changes, not on every position tick. The offset keeps
    // the current line about a third of the way down, so what is coming is visible.
    LaunchedEffect(current) {
        // Before the first line (the intro, or the instant a new song starts) the top
        // of the lyrics is where the reader should be.
        if (current < 0) {
            runCatching { listState.scrollToItem(0) }
        } else {
            runCatching {
                // An item lands at (top padding - offset), so the padding has to be taken
                // back out or the line sits a padding's height lower than a third.
                val info = listState.layoutInfo
                listState.animateScrollToItem(
                    current,
                    scrollOffset = info.beforeContentPadding - info.viewportSize.height / 3,
                )
            }
        }
    }

    // Padding is a share of the space, not a fixed size: a fixed 120dp ate most of a
    // short landscape column and pushed the lines into the controls.
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).fadedEdges(),
        contentPadding = PaddingValues(vertical = maxHeight * 0.3f, horizontal = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(lyrics.lines, key = { i, line -> "$i-${line.timeMs}" }) { i, line ->
            LyricLine(
                text = line.text.ifEmpty { "♪" },
                state = when {
                    i == current -> LineState.Now
                    i < current -> LineState.Past
                    else -> LineState.Ahead
                },
                onClick = { onSeek(line.timeMs) },
            )
        }
    }
    }
}

private enum class LineState { Past, Now, Ahead }

@Composable
private fun LyricLine(text: String, state: LineState, onClick: () -> Unit) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val color by animateColorAsState(
        when (state) {
            LineState.Now -> onSurface
            LineState.Past -> onSurface.copy(alpha = 0.35f)
            LineState.Ahead -> onSurface.copy(alpha = 0.55f)
        },
        tween(250),
    )
    // A visual scale, not a font-size change: resizing text re-measures the list and
    // makes the scroll position jump under the reader.
    val scale by animateFloatAsState(if (state == LineState.Now) 1.05f else 1f, tween(250))

    Text(
        text,
        color = color,
        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, lineHeight = 30.sp),
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    )
}

@Composable
private fun PlainLyrics(lines: List<String>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 760.dp).fadedEdges(),
        contentPadding = PaddingValues(vertical = 40.dp, horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(lines) { _, line ->
            Text(
                line,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Lines dissolve into the top and bottom instead of being sliced by the edge.
 *
 * Drawn offscreen and masked with DstIn, so it fades whatever is behind correctly
 * (aurora, gradient, ambient colour) rather than painting a solid band over it.
 */
private fun Modifier.fadedEdges(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                0.16f to Color.Black,
                0.84f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
