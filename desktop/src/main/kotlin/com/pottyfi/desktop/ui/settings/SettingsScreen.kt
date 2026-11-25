package com.pottyfi.desktop.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.foundation.shape.CircleShape
import com.pottyfi.shared.data.pi.DriveStatus
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.DesktopServices

/**
 * Server details, and proof they work.
 *
 * Laid out as one centred column rather than the phone's full-width list: a settings
 * form stretched across a 1180dp window is unreadable, and the fields are short.
 */
@Composable
fun SettingsScreen(
    model: SettingsModel,
    modifier: Modifier = Modifier,
    onDone: (() -> Unit)? = null,
) {
    val state by model.state.collectAsState()
    val saved by DesktopServices.settings.settings.collectAsState()
    var revealPassword by remember { mutableStateOf(false) }

    val dirty = state.draft != saved

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Server", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Where Navidrome lives. The LAN address is tried first, then the " +
                        "fallback, so this works at home and away without touching it again.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HostRow(
                label = "Primary address",
                placeholder = "192.168.1.35",
                host = state.draft.primaryHost,
                port = state.draft.primaryPort,
                onHostChange = { value -> model.edit { it.copy(primaryHost = value) } },
                onPortChange = { value -> model.edit { it.copy(primaryPort = value) } },
            )

            HostRow(
                label = "Fallback address (optional)",
                placeholder = "100.125.230.122",
                host = state.draft.fallbackHost,
                port = state.draft.fallbackPort,
                onHostChange = { value -> model.edit { it.copy(fallbackHost = value) } },
                onPortChange = { value -> model.edit { it.copy(fallbackPort = value) } },
            )

            OutlinedTextField(
                value = state.draft.username,
                onValueChange = { value -> model.edit { it.copy(username = value) } },
                label = { Text("Username") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().then(com.pottyfi.desktop.ui.TypingTarget),
            )

            OutlinedTextField(
                value = state.draft.password,
                onValueChange = { value -> model.edit { it.copy(password = value) } },
                label = { Text("Password") },
                singleLine = true,
                visualTransformation =
                    if (revealPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (state.canTest) model.testConnection() }),
                trailingIcon = {
                    IconButton(onClick = { revealPassword = !revealPassword }) {
                        Icon(
                            if (revealPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (revealPassword) "Hide password" else "Show password",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().then(com.pottyfi.desktop.ui.TypingTarget),
            )

            Text(
                "The password is encrypted with your Windows account before it touches " +
                    "the disk, and never stored in the clear.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            state.secretWarning?.let { warning ->
                Notice(
                    icon = Icons.Rounded.WarningAmber,
                    tint = MaterialTheme.colorScheme.tertiary,
                    title = "Password will not be remembered",
                    body = warning,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = model::testConnection,
                    enabled = state.canTest,
                ) {
                    if (state.connection is ConnectionState.Testing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Testing")
                    } else {
                        Text("Test and save")
                    }
                }
                OutlinedButton(
                    onClick = model::save,
                    enabled = dirty,
                ) { Text("Save only") }

                if (onDone != null) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDone) { Text("Done") }
                }
            }

            when (val connection = state.connection) {
                is ConnectionState.Connected -> Notice(
                    icon = Icons.Rounded.CheckCircle,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "Connected",
                    body = "Navidrome ${connection.serverVersion} at ${connection.via}",
                )
                is ConnectionState.Failed -> Notice(
                    icon = Icons.Rounded.ErrorOutline,
                    tint = MaterialTheme.colorScheme.error,
                    title = "Could not connect",
                    body = connection.message,
                )
                ConnectionState.Idle, ConnectionState.Testing -> if (state.savedAt > 0L) {
                    Text(
                        "Saved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.height(10.dp))

            DownloadsCard()

            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.height(10.dp))

            DriveCard(
                drive = state.drive,
                busy = state.driveBusy,
                message = state.driveMessage,
                onReset = model::resetDrive,
                onRefresh = model::refreshDrive,
            )

            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Keep playing", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "When the queue runs out, carry on with songs from your library that sit " +
                        "near whatever was playing. Nothing is downloaded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Auto radio", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = state.draft.autoRadio, onCheckedChange = model::setAutoRadio)
            }

            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.height(10.dp))

            PlayerSettingsCard()

            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Spacer(Modifier.height(10.dp))

            ThemePicker()

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Host and port together, because they are one address.
 *
 * The port gets a fixed narrow width rather than a weight: it is five characters at
 * most, and letting it grow with the window only shoves the host field around.
 */
@Composable
private fun HostRow(
    label: String,
    placeholder: String,
    host: String,
    port: Int,
    onHostChange: (String) -> Unit,
    onPortChange: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = host,
            onValueChange = onHostChange,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            singleLine = true,
            modifier = Modifier.weight(1f).then(com.pottyfi.desktop.ui.TypingTarget),
        )
        OutlinedTextField(
            value = if (port == 0) "" else port.toString(),
            // Digits only, and an empty box reads as 0 rather than refusing the
            // keystroke, otherwise clearing the field to retype it is impossible.
            onValueChange = { text ->
                val digits = text.filter { it.isDigit() }.take(5)
                onPortChange(digits.toIntOrNull() ?: 0)
            },
            label = { Text("Port") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.width(104.dp).then(com.pottyfi.desktop.ui.TypingTarget),
        )
    }
}

@Composable
private fun Notice(
    icon: ImageVector,
    tint: Color,
    title: String,
    body: String,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}


/**
 * The drive the library lives on, and the button that un-sticks it.
 *
 * The 500GB disk drops off the Pi's USB bus under load - a power fault, not a
 * software one - and the fix until the powered hub arrives is a staged recovery on
 * the server: remount, USB reset, unbind/rebind, then cutting port power. That takes
 * minutes and ends with a disk spinning up from stopped, so the POST returns at once
 * and this polls.
 */
@Composable
private fun DriveCard(
    drive: DriveStatus?,
    busy: Boolean,
    message: String?,
    onReset: () -> Unit,
    onRefresh: () -> Unit,
) {
    if (drive == null) return

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Music drive", style = MaterialTheme.typography.headlineMedium)
        Text(
            "The drive the library lives on. If songs vanish or won't play, reset it here " +
                "instead of unplugging it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(10.dp).clip(CircleShape).background(
                    when {
                        drive.isHealthy -> MaterialTheme.colorScheme.primary
                        drive.needsHuman -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                )
            )
            Text(
                when (drive.health) {
                    "ok" -> "Healthy"
                    "failing" -> "Failing"
                    "read_only" -> "Mounted read-only"
                    "unmounted" -> "Not mounted"
                    "gone" -> "Not detected"
                    else -> drive.health.replaceFirstChar { it.uppercase() }
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            drive.source?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (drive.needsHuman) {
            Notice(
                icon = Icons.Rounded.WarningAmber,
                tint = MaterialTheme.colorScheme.error,
                title = "Software recovery keeps failing",
                body = "The cable or the power needs attention — this is the powered-hub problem, " +
                    "not something the server can fix by itself.",
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onReset, enabled = !busy) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Recovering…")
                } else {
                    Text("Reset drive")
                }
            }
            TextButton(onClick = onRefresh, enabled = !busy) { Text("Refresh") }
        }

        if (busy) {
            Text(
                drive.reset.detail.ifBlank { "Working through the recovery steps…" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


/**
 * What is held on this machine, and the way to get rid of it.
 *
 * Only pinned tracks live here - there is no rolling play cache on the desktop, so
 * every byte in this number is something that was asked for and will stay until it
 * is cleared.
 */
@Composable
private fun DownloadsCard() {
    val downloads = DesktopServices.downloads
    val pinned by downloads.pinned.collectAsState()
    val working by downloads.working.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    // Recomputed whenever the set changes, since the size follows from it.
    val size = remember(pinned, working) { downloads.bytesOnDisk() }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Remove all local copies?") },
            text = { Text("${pinned.size} tracks, ${size.asFileSize()}. They stay on the server.") },
            confirmButton = {
                TextButton(onClick = { downloads.unpinAll(); confirm = false }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Downloads", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Tracks you keep on this machine play with the server switched off. Pin them " +
                "from a track's menu or the full player.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (pinned.isEmpty()) "Nothing kept yet"
                else "${pinned.size} tracks · ${size.asFileSize()}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (working.isNotEmpty()) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(
                    "${working.size} downloading",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pinned.isNotEmpty()) {
                TextButton(onClick = { confirm = true }) { Text("Remove all") }
            }
        }
    }
}

private fun Long.asFileSize(): String = when {
    this >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", this / (1024.0 * 1024 * 1024))
    this >= 1024L * 1024 -> "${this / (1024 * 1024)} MB"
    this > 0 -> "${this / 1024} KB"
    else -> "0 MB"
}
