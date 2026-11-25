package com.pottyfi.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pottyfi.shared.data.pi.DriveStatus
import com.pottyfi.app.data.settings.ServerSettings
import com.pottyfi.app.ui.components.SectionCard
import com.pottyfi.app.ui.components.StatusDot
import com.pottyfi.app.ui.theme.AppTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.draw.clip
import com.pottyfi.app.ui.theme.AmbientPalette
import com.pottyfi.app.ui.theme.toColor
import com.pottyfi.shared.theme.Palettes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onConnected: (() -> Unit)? = null,
    viewModel: SettingsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    Scaffold(modifier = modifier) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                // Same keyboard problem as the search screen: this one has the server
                // address and password fields, so the keyboard was covering the very
                // inputs being filled in.
                .imePadding()
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(start = 20.dp, top = 12.dp),
            )

            ConnectionCard(
                state = state.connection,
                canTest = state.canTest,
                onTest = viewModel::testConnection,
            )

            SectionCard(
                title = "Server",
                subtitle = "PottyFi tries your home address first, then Tailscale — so it just works at home and away.",
            ) {
                OutlinedTextField(
                    value = state.draft.primaryHost,
                    onValueChange = { v -> viewModel.edit { it.copy(primaryHost = v) } },
                    label = { Text("Home address") },
                    placeholder = { Text("192.168.1.35") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.draft.fallbackHost,
                    onValueChange = { v -> viewModel.edit { it.copy(fallbackHost = v) } },
                    label = { Text("Away address (Tailscale)") },
                    placeholder = { Text("100.125.230.122") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.CloudOff, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                PortField(
                    label = "Port",
                    value = state.draft.primaryPort,
                    onValueChange = { p -> viewModel.edit { it.copy(primaryPort = p, fallbackPort = p) } },
                )
            }

            SectionCard(title = "Account") {
                OutlinedTextField(
                    value = state.draft.username,
                    onValueChange = { v -> viewModel.edit { it.copy(username = v) } },
                    label = { Text("Username") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                PasswordField(
                    value = state.draft.password,
                    onValueChange = { v -> viewModel.edit { it.copy(password = v) } },
                )
                Text(
                    text = "Stored encrypted on this phone only. PottyFi never sends your password — it sends a salted hash, per Subsonic's token scheme.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.drive?.let { drive ->
                SectionCard(
                    title = "Music drive",
                    subtitle = "The 500 GB drive the library lives on. If songs vanish or " +
                        "won't play, reset it here instead of unplugging it.",
                ) {
                    DriveCard(
                        drive = drive,
                        busy = state.driveBusy,
                        message = state.driveMessage,
                        onReset = viewModel::resetDrive,
                        onRefresh = viewModel::refreshDrive,
                    )
                }
            }

            SectionCard(
                title = "Look",
                subtitle = "Pick a palette, or let PottyFi choose a new one every launch.",
            ) {
                PalettePicker()
            }

            SectionCard(
                title = "Keep playing",
                subtitle = "When the queue runs out, carry on with songs from your " +
                    "library that sit near whatever was playing. Nothing is downloaded.",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Auto radio",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.draft.autoRadio,
                        onCheckedChange = { on ->
                            viewModel.edit { it.copy(autoRadio = on) }
                            viewModel.save()
                        },
                    )
                }
            }

            SectionCard(
                title = "Streaming quality",
                subtitle = "Navidrome transcodes on the fly. Lower bitrates save mobile data.",
            ) {
                BitrateRow(
                    label = "On Wi-Fi",
                    selected = state.draft.maxBitRateWifi,
                    onSelect = { b -> viewModel.edit { it.copy(maxBitRateWifi = b) } },
                )
                BitrateRow(
                    label = "On mobile data",
                    selected = state.draft.maxBitRateMobile,
                    onSelect = { b -> viewModel.edit { it.copy(maxBitRateMobile = b) } },
                )
            }

            SectionCard(
                title = "Storage",
                subtitle = "Songs you play are cached automatically and evicted oldest-first. Downloads you pin are kept separately and never evicted.",
            ) {
                Text("Cache limit", style = MaterialTheme.typography.bodyMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    ServerSettings.CACHE_OPTIONS.forEach { bytes ->
                        FilterChip(
                            selected = bytes == state.draft.maxCacheBytes,
                            onClick = { viewModel.setCacheLimit(bytes) },
                            label = { Text(if (bytes == 0L) "Unlimited" else "${bytes / (1024 * 1024 * 1024)} GB") },
                            shape = MaterialTheme.shapes.medium,
                        )
                    }
                }
                Text(
                    text = "Cached now: ${state.cacheUsage}   ·   Downloads: ${state.pinnedUsage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = viewModel::clearCache) { Text("Clear cache") }
                }
                Text(
                    text = "A new cache limit applies next time the app starts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(
                title = "Full player",
                subtitle = "The big player you open from the mini player.",
            ) {
                FullPlayerSettings()
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = viewModel::testConnection,
                    enabled = state.canTest,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Test connection")
                }
                TextButton(
                    onClick = viewModel::save,
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text("Save")
                }
            }

            if (onConnected != null && state.connection is ConnectionState.Connected) {
                Button(
                    onClick = onConnected,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                ) {
                    Text("Start listening")
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ConnectionCard(
    state: ConnectionState,
    canTest: Boolean,
    onTest: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val accent: Color = when (state) {
        is ConnectionState.Connected -> scheme.tertiary
        is ConnectionState.Failed -> scheme.error
        ConnectionState.Testing -> scheme.primary
        ConnectionState.Idle -> scheme.onSurfaceVariant
    }
    val container by animateColorAsState(
        when (state) {
            is ConnectionState.Connected -> scheme.tertiaryContainer
            is ConnectionState.Failed -> scheme.errorContainer
            else -> scheme.surfaceContainer
        },
        label = "connectionContainer",
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AnimatedContent(
                targetState = state,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "connectionIcon",
            ) { s ->
                when (s) {
                    ConnectionState.Testing -> CircularProgressIndicator(
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(26.dp),
                    )
                    is ConnectionState.Connected -> Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(26.dp),
                    )
                    is ConnectionState.Failed -> Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(26.dp),
                    )
                    ConnectionState.Idle -> StatusDot(color = accent, size = 12.dp)
                }
            }

            Column(Modifier.weight(1f)) {
                Text(
                    text = when (state) {
                        ConnectionState.Idle -> "Not tested yet"
                        ConnectionState.Testing -> "Reaching your server…"
                        is ConnectionState.Connected -> "Connected"
                        is ConnectionState.Failed -> "Couldn't connect"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                val detail = when (state) {
                    ConnectionState.Idle -> "Fill in your details, then tap Test connection."
                    ConnectionState.Testing -> "Trying home first, then Tailscale."
                    is ConnectionState.Connected -> "${state.via.trimEnd('/')} · Navidrome ${state.serverVersion}"
                    is ConnectionState.Failed -> state.message
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state is ConnectionState.Failed) {
                TextButton(onClick = onTest, enabled = canTest) { Text("Retry") }
            }
        }
    }
}

/**
 * Drive health plus the reset.
 *
 * The button stays enabled when the drive is healthy, because the useful moment to press
 * it is often before the watchdog has noticed anything — the server's own first step is
 * a read probe that returns "nothing to do" if all is well, so pressing it costs nothing.
 */
@Composable
private fun DriveCard(
    drive: DriveStatus,
    busy: Boolean,
    message: String?,
    onReset: () -> Unit,
    onRefresh: () -> Unit,
) {
    val (dotColour, headline) = when (drive.health) {
        "ok" -> MaterialTheme.colorScheme.primary to "Healthy"
        "failing" -> Color(0xFFE2A33C) to "Mounted but not responding"
        "read_only" -> Color(0xFFE2A33C) to "Read-only — writes are failing"
        "unmounted" -> MaterialTheme.colorScheme.error to "Not mounted"
        "gone" -> MaterialTheme.colorScheme.error to "Not detected at all"
        else -> MaterialTheme.colorScheme.onSurfaceVariant to "Unknown"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusDot(color = dotColour)
        Text(headline, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }

    val detail = buildList {
        drive.source?.let { add(it) }
        if (drive.readOnly) add("ro")
        drive.recoveryFailures?.takeIf { it > 0 }?.let { add("$it failed recovery attempt${if (it == 1) "" else "s"}") }
    }
    if (detail.isNotEmpty()) {
        Text(
            text = detail.joinToString("  ·  "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (drive.needsHuman) {
        Text(
            text = "Software recovery has failed repeatedly. This one needs the cable or " +
                "the power looked at.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onReset,
            enabled = !busy,
            shape = MaterialTheme.shapes.large,
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(8.dp))
                Text("Resetting…")
            } else {
                Text("Reset drive")
            }
        }
        TextButton(onClick = onRefresh, enabled = !busy) { Text("Refresh") }
    }

    if (busy) {
        Text(
            text = "Remount, then USB reset, then a power cycle if it comes to that. " +
                "Can take a few minutes — the drive has to spin up again.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    message?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = if (drive.isHealthy) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
        )
    }

    drive.recentLog.takeIf { it.isNotEmpty() }?.let { lines ->
        var expanded by remember { mutableStateOf(false) }
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide log" else "Show recovery log")
        }
        if (expanded) {
            Text(
                text = lines.takeLast(8).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text("Password") },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
        ),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide password" else "Show password",
                )
            }
        },
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PortField(label: String, value: Int, onValueChange: (Int) -> Unit) {
    OutlinedTextField(
        value = if (value == 0) "" else value.toString(),
        onValueChange = { text ->
            val digits = text.filter { it.isDigit() }.take(5)
            onValueChange(digits.toIntOrNull() ?: 0)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BitrateRow(label: String, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            ServerSettings.BITRATE_OPTIONS.forEach { rate ->
                val isSelected = rate == selected
                val scale by animateFloatAsState(if (isSelected) 1f else 0.96f, label = "chipScale")
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(rate) },
                    label = { Text(if (rate == 0) "Original" else "$rate kbps") },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
                )
            }
        }
    }
}


/**
 * Palette dropdown plus a reroll.
 *
 * Reads AppTheme directly rather than going through the view model: the palette is
 * process-wide state that every screen already observes, and routing it through this
 * one screen's state would only give it a second source of truth to disagree with.
 */
@Composable
private fun PalettePicker() {
    var open by remember { mutableStateOf(false) }
    val current = AppTheme.palette
    val pinned = AppTheme.pinnedName

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable { open = true }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatusDot(color = current.swatch.toColor(), size = 16.dp)
                Text(
                    text = pinned ?: "Surprise me each launch",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Rounded.ExpandMore, contentDescription = "Choose a palette")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text("Surprise me each launch") },
                    onClick = {
                        AppTheme.select(null)
                        open = false
                    },
                )
                DropdownMenuItem(
                    text = { Text("Ambient — follow the album art") },
                    leadingIcon = {
                        // The dot shows the palette currently derived from the cover,
                        // so in ambient mode it is a live preview rather than a label.
                        StatusDot(color = AppTheme.palette.swatch.toColor(), size = 14.dp)
                    },
                    onClick = {
                        AppTheme.select(AmbientPalette.NAME)
                        open = false
                    },
                )
                Palettes.all.forEach { palette ->
                    DropdownMenuItem(
                        text = { Text(palette.name) },
                        leadingIcon = { StatusDot(color = palette.swatch.toColor(), size = 14.dp) },
                        onClick = {
                            AppTheme.select(palette.name)
                            open = false
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // Worth stating even when one is pinned: shuffle changes what is pinned,
                // so the name above and the colours on screen must never disagree.
                text = "Showing ${current.name}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { AppTheme.shuffle() }) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text("Shuffle")
            }
        }
    }
}
