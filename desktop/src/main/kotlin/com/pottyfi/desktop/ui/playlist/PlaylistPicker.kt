package com.pottyfi.desktop.ui.playlist

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.shared.subsonic.Playlist
import com.pottyfi.shared.subsonic.Song
import kotlinx.coroutines.launch

/**
 * "Add to playlist", as a dialog - for track menus, where there is no single button
 * for it to grow out of.
 */
@Composable
fun PlaylistPicker(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (songs.size == 1) "Add to playlist" else "Add ${songs.size} tracks to playlist")
        },
        text = { PickerBody(songs, onDone, onCancel = onDismiss, width = 420.dp) },
        confirmButton = {},
    )
}

/**
 * "Add to playlist" growing out of the button that opened it, and shrinking back into
 * it on the way out - it reads as the button unfolding, not a dialog appearing from
 * nowhere in the middle of the window. Sits above the button, since in the full
 * player that button is near the bottom.
 */
@Composable
fun PlaylistPickerPopup(
    songs: List<Song>,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
    var result by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    fun close(message: String? = null) {
        result = message
        closing = true
        shown.targetState = false
    }
    // Only tell the parent once the shrink has finished, or the popup is pulled out
    // from under its own exit animation.
    LaunchedEffect(closing, shown.currentState, shown.isIdle) {
        if (closing && shown.isIdle && !shown.currentState) result?.let(onDone) ?: onDismiss()
    }

    Popup(
        popupPositionProvider = AboveAnchor,
        onDismissRequest = { close() },
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = shown,
            enter = scaleIn(
                tween(220, easing = FastOutSlowInEasing),
                initialScale = 0.2f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) + fadeIn(tween(160)),
            exit = scaleOut(
                tween(180, easing = FastOutSlowInEasing),
                targetScale = 0.2f,
                transformOrigin = TransformOrigin(0.5f, 1f),
            ) + fadeOut(tween(140)),
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 18.dp,
                tonalElevation = 4.dp,
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (songs.size == 1) "Add to playlist" else "Add ${songs.size} tracks",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                    )
                    PickerBody(songs, onDone = { close(it) }, onCancel = { close() }, width = 340.dp)
                }
            }
        }
    }
}

/** Above the anchor, centred on it, kept inside the window. */
private object AboveAnchor : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val margin = 8
        val x = (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
        val y = (anchorBounds.top - popupContentSize.height - margin).coerceAtLeast(margin)
        return IntOffset(x, y)
    }
}

/**
 * The list and the "new playlist" flow, shared by both shells. Creating lives here
 * rather than behind another step, because the moment you find the playlist you
 * wanted does not exist is exactly this one.
 */
@Composable
private fun PickerBody(
    songs: List<Song>,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
    width: Dp,
) {
    val scope = rememberCoroutineScope()
    val repository = DesktopServices.repository

    var playlists by remember { mutableStateOf<List<Playlist>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        playlists = repository.playlists().getOrElse {
            error = it.message
            emptyList()
        }
    }

    fun addTo(playlist: Playlist) {
        if (busy) return
        busy = true
        scope.launch {
            repository.addToPlaylist(playlist.id, songs.map { it.id })
                .onSuccess {
                    onDone(
                        if (songs.size == 1) "Added to ${playlist.name}"
                        else "Added ${songs.size} tracks to ${playlist.name}"
                    )
                }
                .onFailure { error = it.message; busy = false }
        }
    }

    fun create() {
        val name = newName.trim()
        if (name.isBlank() || busy) return
        busy = true
        scope.launch {
            repository.createPlaylist(name, songs.map { it.id })
                .onSuccess { onDone("Created $name") }
                .onFailure { error = it.message; busy = false }
        }
    }

    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        error?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        if (creating) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("New playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().then(com.pottyfi.desktop.ui.TypingTarget),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { creating = false }) { Text("Back") }
                TextButton(onClick = ::create, enabled = newName.isNotBlank() && !busy) { Text("Create") }
            }
        } else {
            Row(
                Modifier.fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable { creating = true }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("New playlist", fontWeight = FontWeight.SemiBold)
            }

            when (val list = playlists) {
                null -> Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
                else -> LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(list, key = { it.id }) { playlist ->
                        var hovered by remember { mutableStateOf(false) }
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    if (hovered) MaterialTheme.colorScheme.surfaceContainerHighest
                                    else Color.Transparent
                                )
                                .onHover { hovered = it }
                                .clickable { addTo(playlist) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                playlist.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "${playlist.songCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}
