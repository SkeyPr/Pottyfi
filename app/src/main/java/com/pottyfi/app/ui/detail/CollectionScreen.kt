package com.pottyfi.app.ui.detail

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddToQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.app.ui.library.Artwork
import com.pottyfi.app.ui.playlist.DuplicateConfirmDialog
import com.pottyfi.app.ui.playlist.PlaylistPickerSheet
import com.pottyfi.app.ui.player.asTime

/**
 * Track list for a playlist or an album. Tapping a row plays from that row, keeping the
 * rest of the collection as the queue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
    target: CollectionTarget,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CollectionViewModel = viewModel(
        key = target.key,
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CollectionViewModel(target) as T
        },
    ),
) {
    BackHandler(onBack = onBack)
    // Runs on every visit, so a reopened playlist shows what the server has now.
    LaunchedEffect(viewModel) { viewModel.onShown() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme

    var pickerForSong by remember { mutableStateOf<Song?>(null) }
    val snackbarHost = remember { SnackbarHostState() }

    state.message?.let { message ->
        LaunchedEffect(message) {
            snackbarHost.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }
    // The playlist no longer exists, so this screen has nothing left to show.
    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    pickerForSong?.let { song ->
        PlaylistPickerSheet(
            onDismiss = { pickerForSong = null },
            onPicked = { name ->
                viewModel.addSongToPlaylist(song, name)
                pickerForSong = null
            },
            song = song,
        )
    }

    state.pendingAdd?.let { pending ->
        DuplicateConfirmDialog(
            pending = pending,
            onDismiss = viewModel::dismissPendingAdd,
            onAddAnyway = viewModel::confirmPendingAdd,
            onAddOnlyNew = viewModel::addOnlyNewFromPending,
        )
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
    ) {
    Box(modifier = Modifier.fillMaxSize()) {

        state.artworkUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .blur(60.dp)
                    .graphicsLayer { alpha = 0.5f },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, scheme.background.copy(alpha = 0.8f), scheme.background)
                    )
                )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(Modifier.weight(1f))
                    if (viewModel.isPlaylist) {
                        var headerMenu by remember { mutableStateOf(false) }
                        var confirmDelete by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { headerMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Playlist options")
                            }
                            DropdownMenu(expanded = headerMenu, onDismissRequest = { headerMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Delete playlist") },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                    onClick = { headerMenu = false; confirmDelete = true },
                                )
                            }
                        }
                        if (confirmDelete) {
                            AlertDialog(
                                onDismissRequest = { confirmDelete = false },
                                title = { Text("Delete \"${state.title}\"?") },
                                text = { Text("The playlist is removed from the server. The songs themselves stay in your library.") },
                                confirmButton = {
                                    TextButton(onClick = {
                                        confirmDelete = false
                                        viewModel.deleteThisPlaylist()
                                    }) { Text("Delete") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmDelete = false }) { Text("Keep") }
                                },
                            )
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Artwork(
                        url = state.artworkUrl,
                        fallback = Icons.Rounded.MusicNote,
                        modifier = Modifier
                            .size(200.dp)
                            .clip(MaterialTheme.shapes.extraLarge),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = state.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = state.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { viewModel.playAll() },
                            shape = MaterialTheme.shapes.large,
                            enabled = state.songs.isNotEmpty(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text("  Play")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.shuffleAll() },
                            shape = MaterialTheme.shapes.large,
                            enabled = state.songs.isNotEmpty(),
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text("  Shuffle")
                        }
                        PinButton(
                            pinned = state.pinned,
                            progress = state.pinFraction,
                            enabled = state.songs.isNotEmpty(),
                            onClick = viewModel::togglePinned,
                        )
                    }
                    if (state.pinFraction != null) {
                        Text(
                            text = "Saving for offline — ${(state.pinFraction!! * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    } else if (state.pinned) {
                        Text(
                            text = "Available offline",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.tertiary,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }

            if (state.loading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            state.error?.let { message ->
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                    )
                }
            }

            itemsIndexed(state.songs, key = { index, song -> "$index-${song.id}" }) { index, song ->
                SongRow(
                    // A playlist draws each song's own cover instead of a track number:
                    // the tracks come from everywhere, so the artwork is what makes one
                    // findable in a scroll. An album's tracks all share one cover, so
                    // there the number still carries the information.
                    index = if (viewModel.isPlaylist) null else index + 1,
                    song = song,
                    isCurrent = song.id == state.currentSongId,
                    onClick = { viewModel.playFrom(index) },
                    showArtwork = viewModel.isPlaylist,
                    artworkUrl = state.songArtwork[song.id],
                    onAddToPlaylist = { pickerForSong = song },
                    onRemoveFromPlaylist = if (viewModel.isPlaylist) {
                        { viewModel.removeSongAt(index) }
                    } else null,
                    onPlayNext = { viewModel.playNext(song) },
                    onAddToQueue = { viewModel.addToQueue(song) },
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    }
}

/**
 * Round pin toggle. While a download is running it becomes a progress ring you can tap
 * again to cancel.
 */
@Composable
private fun PinButton(
    pinned: Boolean,
    progress: Float?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (pinned) scheme.tertiaryContainer else scheme.surfaceContainerHigh,
        label = "pinContainer",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (progress != null) {
            CircularProgressIndicator(
                progress = { progress },
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(30.dp),
            )
        }
        Icon(
            imageVector = if (pinned) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
            contentDescription = if (pinned) "Remove download" else "Save offline",
            tint = if (pinned) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun SongRow(
    index: Int?,
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    artworkUrl: String? = null,
    showArtwork: Boolean = false,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (showArtwork) {
            Artwork(
                url = artworkUrl,
                fallback = Icons.Rounded.MusicNote,
                modifier = Modifier.size(46.dp),
            )
        }
        if (index != null) {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = if (isCurrent) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(width = 24.dp, height = 20.dp),
                textAlign = TextAlign.End,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOfNotNull(song.artist, song.album).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = ((song.duration ?: 0) * 1000L).asTime(),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )

        if (onAddToPlaylist != null || onRemoveFromPlaylist != null ||
            onPlayNext != null || onAddToQueue != null
        ) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    onPlayNext?.let { action ->
                        DropdownMenuItem(
                            text = { Text("Play next") },
                            leadingIcon = { Icon(Icons.Rounded.QueuePlayNext, contentDescription = null) },
                            onClick = { menuOpen = false; action() },
                        )
                    }
                    onAddToQueue?.let { action ->
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            leadingIcon = { Icon(Icons.Rounded.AddToQueue, contentDescription = null) },
                            onClick = { menuOpen = false; action() },
                        )
                    }
                    onAddToPlaylist?.let { action ->
                        DropdownMenuItem(
                            text = { Text("Add to playlist…") },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                            onClick = { menuOpen = false; action() },
                        )
                    }
                    onRemoveFromPlaylist?.let { action ->
                        DropdownMenuItem(
                            text = { Text("Remove from this playlist") },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistRemove, contentDescription = null) },
                            onClick = { menuOpen = false; action() },
                        )
                    }
                }
            }
        }
    }
}
