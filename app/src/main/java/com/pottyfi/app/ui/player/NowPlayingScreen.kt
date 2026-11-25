package com.pottyfi.app.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlaylistAdd
import com.pottyfi.shared.subsonic.Song
import androidx.compose.material3.LocalContentColor
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.pottyfi.app.playback.PlayerState
import com.pottyfi.app.playback.QueueEntry
import com.pottyfi.app.ui.library.Artwork
import java.util.Locale

/**
 * The full-screen player. Reached by tapping the mini-player; dismissed with the chevron,
 * a swipe down, or the back gesture.
 */
/**
 * Height of the lyrics band under the cover in portrait: about five lines, enough to
 * read ahead of the current one without taking the screen from the record.
 */
private val LYRICS_BAND = 190.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlayerState,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekToIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onDismiss)

    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    val lyricsSwap: AnimatedContentTransitionScope<Boolean>.() -> ContentTransform = {
        (fadeIn(tween(320, delayMillis = 60)) + scaleIn(tween(320), initialScale = 0.97f))
            .togetherWith(fadeOut(tween(180)))
    }
    // The lyrics lookup wants a Song; the player only knows these fields of one.
    val lyricSong = remember(state.currentMediaId, state.durationMs) {
        state.currentMediaId?.let { id ->
            Song(
                id = id,
                title = state.title.orEmpty(),
                artist = state.artist,
                album = state.album,
                duration = (state.durationMs / 1000).toInt().takeIf { it > 0 },
            )
        }
    }
    // While dragging, the slider must follow the finger, not the player's ticker.
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }

    val scheme = MaterialTheme.colorScheme
    val holder = rememberReactor(state.isPlaying)
    val slideDir = rememberSlideDirection(state.queueIndex)

    // Opaque base first — this is an overlay drawn on top of the rest of the app, and
    // without it whatever screen is behind shows through the artwork wash.
    // Left alone for a few seconds, the screen drops everything that isn't the music:
    // status bar, navigation buttons and the top row fade away. Any touch brings them
    // back. Paused while the queue sheet is up, since that's being used.
    var lastTouch by remember { mutableLongStateOf(0L) }
    var idle by remember { mutableStateOf(false) }
    // Touches wake it directly (below); this only counts down to idle. It never sets
    // idle back to false itself, so a tap that sends it idle on purpose isn't undone
    // by the timer restarting.
    LaunchedEffect(lastTouch, showQueue) {
        if (showQueue) {
            idle = false
            return@LaunchedEffect
        }
        delay(IDLE_MS)
        idle = true
    }
    ImmersiveSystemBars(hidden = idle)
    val idleNow by rememberUpdatedState(idle)
    val chromeAnim = animateFloatAsState(if (idle) 0f else 1f, tween(700), label = "chrome")
    // Handed around as lambdas and read only inside graphicsLayer blocks, so the fade
    // repaints each frame rather than recomposing the whole screen 40-odd times.
    val chromeAlpha: () -> Float = { chromeAnim.value }
    val idleness: () -> Float = { 1f - chromeAnim.value }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // Lifting a finger isn't activity; landing or dragging one is.
                        if (event.changes.none { it.pressed }) continue
                        // While idle the controls are invisible, so the first touch only
                        // wakes the screen - it mustn't press a button nobody can see.
                        if (idleNow) event.changes.forEach { it.consume() }
                        idle = false
                        lastTouch = System.currentTimeMillis()
                    }
                }
            }
            // A tap on empty space - cover, title, background, visualizer - goes idle
            // straight away. Buttons and the scrubber take their taps first, so only a
            // tap nothing else wanted reaches this.
            .pointerInput(Unit) {
                detectTapGestures(onTap = { if (!idleNow) idle = true })
            },
    ) {

        // No album-art backdrop: the aurora behind the cover is the colour on this
        // screen. (A blurred-cover wash was tried twice - live blur cost the most GPU of
        // anything here, the cheap stretched version looked rough.)

        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        // Laid out against the bars as if they were always there, so hiding them on idle
        // doesn't make the whole screen jump.
        @OptIn(ExperimentalLayoutApi::class)
        val safe = Modifier.windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility)

        val visualizer: @Composable (Modifier, Boolean) -> Unit = { m, vertical ->
            Visualizer(holder, PlayerLook.visualizer, scheme.primary, m, vertical)
        }
        val topBar: @Composable () -> Unit = {
            PlayerTopBar(
                state = state,
                alpha = chromeAlpha,
                onDismiss = onDismiss,
                onAddToPlaylist = onAddToPlaylist,
                onQueue = { showQueue = true },
                lyricsOn = showLyrics,
                onLyrics = { showLyrics = !showLyrics },
            )
        }
        val cover: @Composable (Modifier) -> Unit = { m ->
            Box(m, contentAlignment = Alignment.Center) {
                AuroraArtwork(
                    holder = holder,
                    mediaId = state.currentMediaId,
                    artworkUri = state.artworkUri,
                    slideDir = slideDir,
                )
            }
        }
        val details: @Composable () -> Unit = {
            TrackDetails(state, slideDir, idleness = idleness)
            Spacer(Modifier.height(18.dp))
            PlayerScrubber(state, onSeek, idleness = idleness)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.graphicsLayer { alpha = chromeAlpha() }) {
                Transport(state, onPlayPause, onNext, onPrevious, onToggleShuffle, onCycleRepeat)
            }
        }

        if (landscape) {
            // Cover and its aurora on the left, controls on the right, and the wave
            // running along the bottom of the screen, under both.
            visualizer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(110.dp * PlayerLook.vizHeight), false)
            Row(
                modifier = Modifier.fillMaxSize().then(safe).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showLyrics && lyricSong != null) {
                    // With the words taking the right column, the title, artist and album
                    // move under the cover so the screen still says what is playing.
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxHeight().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // The cover is the largest square that leaves room for the title
                        // under it, and the title is exactly that wide, so the two edges
                        // line up instead of the text overhanging the art.
                        val side = minOf(maxWidth * 0.9f, maxHeight - 124.dp)  // two title lines + the artist line
                        Column(Modifier.width(side)) {
                            cover(Modifier.size(side))
                            Spacer(Modifier.height(12.dp))
                            TrackDetails(state, slideDir)
                        }
                    }
                } else {
                    cover(Modifier.weight(1f).fillMaxHeight().padding(vertical = 20.dp))
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(start = 20.dp, end = 16.dp)) {
                    topBar()
                    AnimatedContent(
                        targetState = showLyrics && lyricSong != null,
                        transitionSpec = lyricsSwap,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        label = "lyrics-landscape",
                    ) { lyricsOn ->
                        Column(Modifier.fillMaxSize()) {
                            if (lyricsOn && lyricSong != null) {
                                // Cover stays on the left; the words get this column,
                                // with the scrubber and transport still under them.
                                LyricsPanel(lyricSong, state.positionMs, onSeek, Modifier.weight(1f).fillMaxWidth())
                                PlayerScrubber(state, onSeek, idleness = idleness)
                                Spacer(Modifier.height(6.dp))
                                Box(Modifier.graphicsLayer { alpha = chromeAlpha() }) {
                                    Transport(state, onPlayPause, onNext, onPrevious, onToggleShuffle, onCycleRepeat)
                                }
                                Spacer(Modifier.height(12.dp))
                            } else {
                                Spacer(Modifier.weight(1f))
                                details()
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        } else {
            visualizer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.dp * PlayerLook.vizHeight), false)
            Column(Modifier.fillMaxSize().then(safe).padding(horizontal = 24.dp)) {
                topBar()
                // Cover and title as one group, centred between the top row and the
                // controls, so the title sits right under the art instead of across a gap.
                AnimatedContent(
                    targetState = showLyrics && lyricSong != null,
                    transitionSpec = lyricsSwap,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    label = "lyrics-portrait",
                ) { lyricsOn ->
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                            if (lyricsOn && lyricSong != null) {
                                // The cover stays the hero: still big, still glowing, with the
                                // title under it as usual. The words are a band of a few lines
                                // beneath, not the whole screen - a thumbnail and a wall of text
                                // made the lyrics feel like the point and the record an icon.
                                Box(
                                    Modifier.fillMaxWidth(PlayerLook.coverScale * 0.82f)
                                        .weight(1f, fill = false)
                                        .aspectRatio(1f),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AuroraArtwork(
                                        holder = holder,
                                        mediaId = state.currentMediaId,
                                        artworkUri = state.artworkUri,
                                        slideDir = slideDir,
                                        fillBox = true,
                                    )
                                }
                                Spacer(Modifier.height(16.dp))
                                Box(Modifier.fillMaxWidth(PlayerLook.coverScale)) {
                                    TrackDetails(state, slideDir)
                                }
                                Spacer(Modifier.height(4.dp))
                                LyricsPanel(lyricSong, state.positionMs, onSeek, Modifier.fillMaxWidth().height(LYRICS_BAND))
                            } else Box(
                                Modifier.fillMaxWidth(PlayerLook.coverScale).weight(1f, fill = false).aspectRatio(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                AuroraArtwork(
                                    holder = holder,
                                    mediaId = state.currentMediaId,
                                    artworkUri = state.artworkUri,
                                    slideDir = slideDir,
                                    fillBox = true,
                                )
                            }
                            if (!(lyricsOn && lyricSong != null)) {
                                Spacer(Modifier.height(20.dp))
                                // Same width as the cover, so the title lines up with its edges.
                                Box(Modifier.fillMaxWidth(PlayerLook.coverScale)) {
                                    TrackDetails(state, slideDir, idleness = idleness)
                                }
                            }
                    }
                }
                Spacer(Modifier.height(18.dp))
                PlayerScrubber(state, onSeek, idleness = idleness)
                Spacer(Modifier.height(10.dp))
                Box(Modifier.graphicsLayer { alpha = chromeAlpha() }) {
                    Transport(state, onPlayPause, onNext, onPrevious, onToggleShuffle, onCycleRepeat)
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Text(
                text = "Up next",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, bottom = 8.dp),
            )

            // Open on the track that is playing instead of at the top of the queue.
            // With a long queue the current track can be hundreds of rows down, which
            // made "what is next" a scrolling exercise.
            val queueListState = rememberLazyListState()
            LaunchedEffect(state.queueIndex, state.queue.size) {
                if (state.queue.isNotEmpty()) {
                    // One row above the current track, so there is a little context
                    // and the next few songs sit comfortably in view below it.
                    queueListState.scrollToItem((state.queueIndex - 1).coerceAtLeast(0))
                }
            }

            LazyColumn(state = queueListState, modifier = Modifier.fillMaxHeight(0.8f)) {
                itemsIndexed(state.queue, key = { index, entry -> "$index-${entry.mediaId}" }) { index, entry ->
                    QueueRow(
                        entry = entry,
                        isCurrent = index == state.queueIndex,
                        onClick = {
                            onSeekToIndex(index)
                            showQueue = false
                        },
                        onRemove = { onRemoveFromQueue(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (isCurrent) scheme.primaryContainer.copy(alpha = 0.35f) else Color.Transparent)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Artwork(
            url = entry.artworkUri,
            fallback = Icons.Rounded.MusicNote,
            modifier = Modifier.size(44.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.artist.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Remove from queue",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

fun Long.asTime(): String {
    if (this <= 0) return "0:00"
    val totalSeconds = this / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}


/** Close, position in queue, add to playlist, queue - fades out with the system bars. */
@Composable
private fun PlayerTopBar(
    state: PlayerState,
    alpha: () -> Float,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onQueue: () -> Unit,
    lyricsOn: Boolean,
    onLyrics: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.ExpandMore, contentDescription = "Close", modifier = Modifier.size(30.dp))
        }
        Text(
            text = if (state.queue.isNotEmpty()) "${state.queueIndex + 1} of ${state.queue.size}" else "",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onLyrics) {
            Icon(
                Icons.Rounded.Lyrics,
                contentDescription = if (lyricsOn) "Show the cover" else "Show lyrics",
                tint = if (lyricsOn) MaterialTheme.colorScheme.primary else LocalContentColor.current,
            )
        }
        IconButton(onClick = onAddToPlaylist) {
            Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add to playlist")
        }
        IconButton(onClick = onQueue) {
            Icon(Icons.Rounded.QueueMusic, contentDescription = "Queue")
        }
    }
}

/** Title and artist, sliding sideways with the cover on a track change. */
@Composable
private fun TrackDetails(state: PlayerState, slideDir: Int, idleness: () -> Float = { 0f }) {
    AnimatedContent(
        targetState = state.currentMediaId to (state.title to state.artist),
        transitionSpec = { trackSlide(slideDir) },
        label = "trackText",
    ) { (_, titleArtist) ->
        val (title, artist) = titleArtist
        // Laid out once at its idle (large) size and scaled down to 70% when active,
        // from the top-left corner. Growing it by font size re-measured the text every
        // frame of the fade and nudged everything around it - that was the chop.
        Column(
            Modifier.fillMaxWidth().graphicsLayer {
                val scale = ACTIVE_TITLE_SCALE + (1f - ACTIVE_TITLE_SCALE) * idleness()
                scaleX = scale
                scaleY = scale
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            },
        ) {
            Text(
                text = title ?: "Nothing playing",
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 34.sp, lineHeight = 39.sp),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(artist, state.album).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 19.sp, lineHeight = 24.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Active-mode size of the track text, relative to its idle size. */
private const val ACTIVE_TITLE_SCALE = 0.7f

/**
 * The desktop's scrubber, sized for a thumb: a 4dp line with a small knob, which
 * thickens and takes the accent colour while it's being dragged. Tap to jump.
 */
@Composable
private fun PlayerScrubber(state: PlayerState, onSeek: (Long) -> Unit, idleness: () -> Float = { 0f }) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration by rememberUpdatedState(state.durationMs)
    val seek by rememberUpdatedState(onSeek)
    val shown = (scrub ?: state.progress).coerceIn(0f, 1f)
    val active = scrub != null
    val scheme = MaterialTheme.colorScheme

    fun finish() {
        val target = scrub ?: return
        scrub = null
        if (duration > 0) seek((target * duration).toLong())
    }

    Column {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(Unit) {
                    detectTapGestures { at ->
                        scrub = (at.x / size.width).coerceIn(0f, 1f)
                        finish()
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { at -> scrub = (at.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() },
                    ) { change, _ -> scrub = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Idle: just a hairline - no knob, no times.
            val track = if (active) 6.dp else 4.dp
            // Idle thins the line by squashing it at draw time, not by changing its height.
            val thin = Modifier.graphicsLayer { scaleY = if (active) 1f else 1f - 0.6f * idleness() }
            Box(Modifier.fillMaxWidth().height(track).then(thin).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.2f)))
            Box(
                Modifier.fillMaxWidth(shown).height(track).then(thin).clip(CircleShape)
                    .background(if (active) scheme.primary else scheme.onSurface)
            )
            val knob = if (active) 16.dp else 10.dp
            Box(
                Modifier.offset(x = maxWidth * shown - knob / 2).size(knob)
                    .graphicsLayer { alpha = 1f - idleness() }
                    .clip(CircleShape).background(scheme.onSurface)
            )
        }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { alpha = 1f - idleness() },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val position = scrub?.let { (it * state.durationMs).toLong() } ?: state.positionMs
            Text(position.asTime(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            Text(state.durationMs.asTime(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
        }
    }
}

/** Shuffle, previous, a white play disc (the desktop's look), next, repeat. */
@Composable
private fun Transport(
    state: PlayerState,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggleShuffle) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = "Shuffle",
                tint = if (state.shuffle) scheme.primary else scheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(40.dp))
        }
        val scale by animateFloatAsState(
            targetValue = if (state.isPlaying) 1f else 0.94f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "playScale",
        )
        Box(
            modifier = Modifier
                .size(72.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(scheme.onSurface)
                .clickable(onClick = onPlayPause),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = state.isPlaying,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.6f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.6f))
                },
                label = "playIcon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = scheme.surface,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(40.dp))
        }
        IconButton(onClick = onCycleRepeat) {
            Icon(
                imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = "Repeat",
                tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) scheme.onSurfaceVariant else scheme.primary,
            )
        }
    }
}

/**
 * Hides the status bar and navigation buttons while [hidden], showing them again on
 * change and whenever the player closes. A swipe from the edge still peeks them.
 */
@Composable
private fun ImmersiveSystemBars(hidden: Boolean) {
    val view = LocalView.current
    val window = remember(view) { view.context.findActivity()?.window }
    val controller = remember(window, view) { window?.let { WindowCompat.getInsetsController(it, view) } }
    LaunchedEffect(hidden, controller) {
        controller ?: return@LaunchedEffect
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) controller.hide(WindowInsetsCompat.Type.systemBars())
        else controller.show(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(controller) {
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val IDLE_MS = 3_500L
