package com.pottyfi.desktop.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.art.Artwork
import com.pottyfi.desktop.ui.CollectionRef
import com.pottyfi.desktop.ui.onHover
import androidx.compose.ui.unit.sp
import com.pottyfi.desktop.ui.theme.Space
import com.pottyfi.desktop.ui.theme.AppTheme
import com.pottyfi.desktop.ui.theme.toColor
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.runtime.rememberCoroutineScope
import com.pottyfi.desktop.ui.playlist.PlaylistPicker
import kotlinx.coroutines.launch
import com.pottyfi.shared.subsonic.Song

/**
 * One album, playlist or artist: a hero, then the tracks.
 *
 * The shape is the one every music app has converged on, and for good reason - the
 * cover is the thing you recognise, so it gets to be enormous, and everything else is
 * a list underneath it. The whole page scrolls as one, hero included, so the tracks
 * are not trapped in a short inner scroller.
 */
@Composable
fun CollectionScreen(
    model: CollectionModel,
    ref: CollectionRef,
    onOpenArtist: (String) -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by model.state.collectAsState()
    val queue by DesktopServices.player.queue.collectAsState()
    val pinned by DesktopServices.downloads.pinned.collectAsState()
    val nowPlayingId = queue.current?.id
    val scope = rememberCoroutineScope()

    var pickingFor by remember { mutableStateOf<List<Song>>(emptyList()) }
    var notice by remember { mutableStateOf<String?>(null) }

    val isPlaylist = ref is CollectionRef.OfPlaylist
    var renaming by remember { mutableStateOf(false) }
    var newName by remember(state.title) { mutableStateOf(state.title) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename playlist") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    modifier = Modifier.width(360.dp).then(com.pottyfi.desktop.ui.TypingTarget),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { model.rename(newName) { renaming = false } },
                    enabled = newName.isNotBlank(),
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${state.title}\"?") },
            // Says what survives, because the obvious fear is that this removes music.
            text = { Text("The playlist goes; the songs stay on the server.") },
            confirmButton = {
                TextButton(onClick = { model.delete { confirmDelete = false; onGone() } }) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    if (pickingFor.isNotEmpty()) {
        PlaylistPicker(
            songs = pickingFor,
            onDismiss = { pickingFor = emptyList() },
            onDone = { notice = it; pickingFor = emptyList() },
        )
    }

    if (state.loading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    state.error?.let { message ->
        Box(modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
            Text(message, style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item {
            Hero(
                kind = state.kind,
                title = state.title,
                facts = state.facts,
                artworkUrl = state.artworkUrl,
                mosaic = state.mosaic,
                round = ref is CollectionRef.OfArtist,
            )
        }

        item {
            ActionBar(
                onPlay = { model.play() },
                onShuffle = model::shuffle,
                onAddAll = { pickingFor = state.songs },
                onDownloadAll = {
                    scope.launch {
                        notice = "Downloading ${state.songs.size} tracks…"
                        DesktopServices.downloads.pin(state.songs)
                        notice = "Kept ${state.songs.size} tracks on this machine"
                    }
                },
                notice = notice,
                isPlaylist = isPlaylist,
                onRename = { renaming = true },
                onDelete = { confirmDelete = true },
            )
        }

        item { TrackHeader(showAlbum = state.showAlbumColumn) }

        itemsIndexed(state.songs, key = { index, song -> "$index-${song.id}" }) { index, song ->
            TrackRow(
                position = index + 1,
                song = song,
                showAlbum = state.showAlbumColumn,
                isPlaying = song.id == nowPlayingId,
                onPlay = { model.play(index) },
                onPlayNext = { model.playNext(song) },
                onEnqueue = { model.enqueue(song) },
                onOpenArtist = onOpenArtist,
                onAddToPlaylist = { pickingFor = listOf(song) },
                onRemove = if (isPlaylist) ({ model.removeAt(index) }) else null,
                isPinned = song.id in pinned,
                onTogglePin = {
                    if (song.id in pinned) {
                        DesktopServices.downloads.unpin(listOf(song))
                        notice = "Removed the local copy"
                    } else {
                        scope.launch {
                            DesktopServices.downloads.pin(listOf(song))
                            notice = "Kept \"${song.title}\" on this machine"
                        }
                    }
                },
            )
        }

        // The now-playing bar floats over the bottom of the window, so the last track
        // needs room or it can never be clicked.
        item { Spacer(Modifier.height(32.dp)) }
    }
}

/**
 * The big header.
 *
 * The gradient behind it is the palette's own container colour fading into the page,
 * which in Ambient mode means it is the record's colour - the cover appears to bleed
 * into the page rather than sit on it.
 */
@Composable
private fun Hero(
    kind: String,
    title: String,
    facts: String,
    artworkUrl: String?,
    mosaic: List<String>,
    round: Boolean,
) {
    val palette = AppTheme.palette

    Box(
        Modifier
            .fillMaxWidth()
            // Two stops, not one. A single fade from the palette colour to the page
            // leaves a visible band where it ends; holding the colour for the top
            // third and easing out below reads as light falling off the cover.
            .background(
                Brush.verticalGradient(
                    0.0f to palette.mid.toColor().copy(alpha = 0.55f),
                    0.45f to palette.mid.toColor().copy(alpha = 0.22f),
                    1.0f to MaterialTheme.colorScheme.background,
                )
            )
            .padding(horizontal = Space.xxl)
            .padding(top = 56.dp, bottom = Space.xl),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(Space.xl),
        ) {
            if (mosaic.isNotEmpty()) {
                com.pottyfi.desktop.art.PlaylistMosaic(
                    covers = mosaic,
                    modifier = Modifier
                        .size(224.dp)
                        .shadow(elevation = 36.dp, shape = RoundedCornerShape(8.dp), clip = false),
                )
            } else Artwork(
                url = artworkUrl,
                fallback = if (round) Icons.Rounded.Person else Icons.Rounded.Album,
                modifier = Modifier
                    .size(if (round) 200.dp else 224.dp)
                    // A heavy shadow is what makes the cover read as an object on the
                    // page rather than a rectangle painted on it.
                    .shadow(
                        elevation = 36.dp,
                        shape = if (round) CircleShape else RoundedCornerShape(8.dp),
                        clip = false,
                    )
                    .clip(if (round) CircleShape else RoundedCornerShape(8.dp)),
            )

            Column(
                modifier = Modifier.padding(bottom = Space.sm),
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                Text(
                    kind.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    title,
                    // Stepped rather than one size: a long record name must not push
                    // the facts line off the page, and "E" should not be set in the
                    // same type as "My Beautiful Dark Twisted Fantasy".
                    style = when {
                        title.length > 40 -> MaterialTheme.typography.headlineLarge
                        title.length > 22 -> MaterialTheme.typography.displaySmall
                        else -> MaterialTheme.typography.displayMedium
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    facts,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ActionBar(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onAddAll: () -> Unit,
    onDownloadAll: () -> Unit,
    notice: String?,
    isPlaylist: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xxl, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.lg),
    ) {
        // The one thing this page is for, at a size that says so.
        Surface(
            onClick = onPlay,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(32.dp),
                )
            }
        }

        SecondaryAction(Icons.Rounded.Shuffle, "Shuffle", onShuffle)
        SecondaryAction(Icons.Rounded.PlaylistAdd, "Add all to a playlist", onAddAll)
        SecondaryAction(Icons.Rounded.Download, "Keep all on this machine", onDownloadAll)

        if (isPlaylist) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                SecondaryAction(Icons.Rounded.MoreHoriz, "Playlist options") { menuOpen = true }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename…") },
                        onClick = { onRename(); menuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete playlist…") },
                        onClick = { onDelete(); menuOpen = false },
                    )
                }
            }
        }

        notice?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The quieter actions beside Play: same size, same hover, no competing fills. */
@Composable
private fun SecondaryAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(
                if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
            )
            .onHover { hovered = it }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (hovered) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun TrackHeader(showAlbum: Boolean) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.section, vertical = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "#",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp),
            )
            Text(
                "Title",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (showAlbum) {
                Text(
                    "Album",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.7f),
                )
            }
            Text(
                "Time",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(64.dp),
            )
            Spacer(Modifier.width(40.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Space.section)
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
    }
}

/**
 * One track.
 *
 * The row number turns into a play arrow on hover, which is the convention and also
 * the only affordance a desktop list gets - there is no long-press and no swipe, so
 * hover has to carry everything.
 */
@Composable
private fun TrackRow(
    position: Int,
    song: Song,
    showAlbum: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemove: (() -> Unit)?,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.xxl)
            .clip(MaterialTheme.shapes.small)
            .background(
                if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent
            )
            .onHover { hovered = it }
            .clickable(onClick = onPlay)
            .padding(horizontal = Space.sm, vertical = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(32.dp), contentAlignment = Alignment.CenterStart) {
            when {
                hovered -> Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Play",
                    modifier = Modifier.size(20.dp),
                )
                isPlaying -> Icon(
                    Icons.Rounded.VolumeUp,
                    contentDescription = "Playing",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp),
                )
                else -> Text(
                    "$position",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (isPlaying) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            song.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                Text(
                    artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    // The lead credit only: "Drake, 21 Savage" opens Drake, which is
                    // the merged artist page and therefore holds both anyway.
                    modifier = Modifier.clickable {
                        artist.split(",", "&").first().trim().takeIf { it.isNotBlank() }
                            ?.let(onOpenArtist)
                    },
                )
            }
        }

        if (showAlbum) {
            Text(
                song.album.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.7f).padding(end = 12.dp),
            )
        }

        Text(
            song.duration.asTrackLength(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(64.dp),
        )

        Box(Modifier.width(40.dp)) {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = "More",
                    tint = if (hovered) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Play next") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                    onClick = { onPlayNext(); menuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, contentDescription = null) },
                    onClick = { onEnqueue(); menuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist…") },
                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                    onClick = { onAddToPlaylist(); menuOpen = false },
                )
                onRemove?.let { remove ->
                    DropdownMenuItem(
                        text = { Text("Remove from this playlist") },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                        onClick = { remove(); menuOpen = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (isPinned) "Remove local copy" else "Keep on this machine") },
                    leadingIcon = {
                        Icon(
                            if (isPinned) Icons.Rounded.CloudDone else Icons.Rounded.Download,
                            contentDescription = null,
                        )
                    },
                    onClick = { onTogglePin(); menuOpen = false },
                )
            }
        }
    }
}
