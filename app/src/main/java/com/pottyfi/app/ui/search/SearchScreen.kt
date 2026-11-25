package com.pottyfi.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pottyfi.shared.subsonic.Album
import com.pottyfi.shared.subsonic.Song
import com.pottyfi.app.ui.detail.SongRow
import com.pottyfi.app.ui.library.Artwork
import com.pottyfi.app.ui.playlist.DuplicateConfirmDialog
import com.pottyfi.app.ui.playlist.PlaylistPickerSheet

@Composable
fun SearchScreen(
    onOpenAlbum: (Album) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickerForSong by remember { mutableStateOf<Song?>(null) }
    val snackbarHost = remember { SnackbarHostState() }

    state.message?.let { message ->
        LaunchedEffect(message) {
            snackbarHost.showSnackbar(message)
            viewModel.consumeMessage()
        }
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

    Box(modifier = modifier.fillMaxSize()) {
    // imePadding, because the app draws edge to edge and the shell has already consumed
    // the bottom bar's insets. Without it the keyboard sits on top of the results and
    // the last few rows cannot be reached at all — you had to dismiss the keyboard to
    // scroll, which is the opposite of useful while typing a search.
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text("Songs, albums, artists…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )

        if (state.searching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        if (state.query.isBlank()) {
            EmptyHint()
            return@Column
        }

        if (!state.searching && state.isEmpty) {
            Text(
                text = "Nothing matching \"${state.query}\".\nThe library is plain-text searchable only — try an artist or exact title.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
            )
            return@Column
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (state.songs.isNotEmpty()) {
                item { SectionLabel("Songs") }
                items(state.songs, key = { it.id }) { song ->
                    SongRow(
                        index = null,
                        song = song,
                        isCurrent = false,
                        onClick = { viewModel.playSong(song) },
                        artworkUrl = state.artworkUrls[song.id],
                        showArtwork = true,
                        onAddToPlaylist = { pickerForSong = song },
                        onPlayNext = { viewModel.playNext(song) },
                        onAddToQueue = { viewModel.addToQueue(song) },
                    )
                }
            }
            if (state.albums.isNotEmpty()) {
                item { SectionLabel("Albums") }
                items(state.albums, key = { it.id }) { album ->
                    AlbumResultRow(
                        title = album.name,
                        subtitle = album.artist.orEmpty(),
                        artworkUrl = state.artworkUrls[album.id],
                        onClick = { onOpenAlbum(album) },
                    )
                }
            }
            if (state.artists.isNotEmpty()) {
                item { SectionLabel("Artists") }
                items(state.artists, key = { it.id }) { artist ->
                    SimpleRow(
                        title = artist.name,
                        subtitle = "${artist.albumCount} albums",
                        onClick = { viewModel.playArtist(artist) },
                        icon = Icons.Rounded.Person,
                    )
                }
            }
        }
    }

        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun AlbumResultRow(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Artwork(
            url = artworkUrl,
            fallback = Icons.Rounded.Album,
            modifier = Modifier.size(46.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SimpleRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyHint() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(46.dp),
        )
        Text(
            text = "Find anything on the server",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            text = "Type a song, album or artist. Results come straight from Navidrome.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
