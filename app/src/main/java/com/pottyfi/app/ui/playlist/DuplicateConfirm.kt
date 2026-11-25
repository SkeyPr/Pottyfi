package com.pottyfi.app.ui.playlist

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryAddCheck
import com.pottyfi.shared.subsonic.Song

/**
 * An add that is waiting on the user because it would duplicate something.
 *
 * [songs] is everything they originally picked, kept so "add anyway" can be replayed
 * without asking the server what was in the playlist a second time.
 */
data class PendingAdd(
    val playlistName: String,
    val songs: List<Song>,
    val duplicates: List<Song>,
    val fresh: List<Song>,
) {
    val allDuplicates: Boolean get() = fresh.isEmpty()

    val message: String
        get() = when {
            duplicates.size == 1 -> "\"${duplicates.first().title}\" is already in $playlistName."
            allDuplicates -> "All ${duplicates.size} of these are already in $playlistName."
            else -> "${duplicates.size} of ${songs.size} are already in $playlistName: " +
                duplicates.take(3).joinToString { it.title } +
                if (duplicates.size > 3) " and ${duplicates.size - 3} more" else ""
        }
}

fun AddOutcome.NeedsConfirm.toPending(songs: List<Song>) = PendingAdd(
    playlistName = playlistName,
    songs = songs,
    duplicates = duplicates,
    fresh = fresh,
)

/**
 * Subsonic stores a second copy silently, so this is the only chance to say something.
 * When only some are duplicates the useful default is "add the rest", which is offered as
 * its own button rather than making the user choose between all and nothing.
 */
@Composable
fun DuplicateConfirmDialog(
    pending: PendingAdd,
    onDismiss: () -> Unit,
    onAddAnyway: () -> Unit,
    onAddOnlyNew: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.LibraryAddCheck, contentDescription = null) },
        title = { Text(if (pending.duplicates.size == 1) "Already in there" else "Some already in there") },
        text = {
            Text(
                text = pending.message + "\n\n" + if (pending.allDuplicates) {
                    "Add a second copy anyway?"
                } else {
                    "Add the ${pending.fresh.size} new one(s), or add everything again?"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            if (pending.allDuplicates) {
                TextButton(onClick = onAddAnyway) { Text("Add anyway") }
            } else {
                TextButton(onClick = onAddOnlyNew) { Text("Add ${pending.fresh.size} new") }
            }
        },
        dismissButton = {
            if (pending.allDuplicates) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            } else {
                TextButton(onClick = onAddAnyway) { Text("Add all") }
            }
        },
    )
}
