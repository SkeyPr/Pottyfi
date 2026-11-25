package com.pottyfi.desktop.ui.chat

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.desktop.ui.theme.Space
import com.pottyfi.shared.data.ai.ChatEntry
import com.pottyfi.shared.data.ai.ChatSession

/**
 * Ask: the on-device agent, driving the same tools the phone's does.
 *
 * The whole agent - the model client, the tool definitions, the turn loop - lives in
 * :shared now, so this is only the transcript and an input box. Tool calls are shown
 * rather than hidden: when something takes twenty seconds it should be visible that it
 * is searching the library or talking to the Pi, not apparently stuck.
 */
@Composable
fun ChatScreen(session: ChatSession, modifier: Modifier = Modifier) {
    val state by session.state.collectAsState()
    val listState = rememberLazyListState()

    // Follow the conversation as it grows, including while a turn is still running.
    LaunchedEffect(state.entries.size, state.thinking) {
        if (state.entries.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(state.entries.lastIndex) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.xxl, vertical = Space.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ask", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.weight(1f))
            if (state.entries.isNotEmpty()) {
                TextButton(onClick = session::clear) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Clear")
                }
            }
        }

        if (!state.hasKey) {
            NoKey()
            return@Column
        }

        Column(
            // widthIn BEFORE fillMaxSize. The other way round, fillMaxSize pins the
            // width to the parent's and the clamp has nothing left to narrow.
            modifier = Modifier
                .widthIn(max = 920.dp)
                .fillMaxSize()
                .align(Alignment.CenterHorizontally),
        ) {
        Box(Modifier.weight(1f)) {
            if (state.entries.isEmpty()) {
                Suggestions(onPick = { session.send(it) })
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = Space.xxl, vertical = Space.sm),
                    verticalArrangement = Arrangement.spacedBy(Space.md),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(state.entries, key = { it.id }) { entry -> Entry(entry) }
                    if (state.thinking) {
                        item { Thinking() }
                    }
                }
            }
        }

        // Anything typed while a turn is running is held rather than dropped - the
        // phone does the same, because a turn can take twenty seconds and losing what
        // you typed in that window is maddening.
        if (state.queued.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.queued.forEachIndexed { index, text ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(50),
                    ) {
                        Row(
                            Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text, style = MaterialTheme.typography.labelMedium)
                            IconButton(onClick = { session.unqueue(index) }, modifier = Modifier.size(26.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove",
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(horizontal = Space.xxl, vertical = Space.md),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            OutlinedTextField(
                value = state.input,
                onValueChange = session::onInputChange,
                placeholder = { Text("Play something, download a track, build a playlist…") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (state.canSend) session.send() }),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.weight(1f).then(com.pottyfi.desktop.ui.TypingTarget),
            )
            IconButton(
                onClick = { session.send() },
                enabled = state.canSend,
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                Icon(
                    Icons.Rounded.Send,
                    contentDescription = "Send",
                    tint = if (state.canSend) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        }
    }
}

@Composable
private fun Entry(entry: ChatEntry) {
    when (entry) {
        is ChatEntry.User -> Bubble(
            text = entry.text,
            mine = true,
            background = MaterialTheme.colorScheme.primary,
            foreground = MaterialTheme.colorScheme.onPrimary,
        )

        is ChatEntry.Assistant -> Bubble(
            text = entry.text,
            mine = false,
            background = MaterialTheme.colorScheme.surfaceContainerHigh,
            foreground = MaterialTheme.colorScheme.onSurface,
        )

        is ChatEntry.Error -> Bubble(
            text = entry.text,
            mine = false,
            background = MaterialTheme.colorScheme.errorContainer,
            foreground = MaterialTheme.colorScheme.onErrorContainer,
            icon = Icons.Rounded.ErrorOutline,
        )

        is ChatEntry.Tool -> ToolRow(entry)
    }
}

@Composable
private fun Bubble(
    text: String,
    mine: Boolean,
    background: androidx.compose.ui.graphics.Color,
    foreground: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = background,
            // The square corner points at the speaker, which is what tells the two
            // sides apart at a glance without needing labels.
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomEnd = if (mine) 4.dp else 14.dp,
                bottomStart = if (mine) 14.dp else 4.dp,
            ),
            modifier = Modifier.widthIn(max = 620.dp),
        ) {
            Row(
                Modifier.padding(horizontal = Space.lg, vertical = Space.md),
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                icon?.let {
                    Icon(it, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp))
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, color = foreground)
            }
        }
    }
}

/**
 * One tool call, collapsed to a line.
 *
 * Expanding shows the arguments and whatever the tool returned - mostly useful when
 * something did the wrong thing and you want to see what it was actually asked.
 */
@Composable
private fun ToolRow(entry: ChatEntry.Tool) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = Color.Transparent,
        shape = MaterialTheme.shapes.small,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.widthIn(max = 620.dp).clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = Space.md, vertical = Space.sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    entry.running -> CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    entry.ok -> Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    else -> Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Icon(
                    Icons.Rounded.Build,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    entry.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                Text(
                    entry.arguments,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                entry.result?.let { result ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        result.take(1200),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Thinking() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        Text(
            "Thinking…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Suggestions(onPick: (String) -> Unit) {
    val ideas = listOf(
        "What's playing?" to "Ask about the current track",
        "Play something like what I just heard" to "Build a station from it",
        "Make me a playlist for a bike ride" to "It picks from your library",
        "Download the new Don Toliver album" to "Pulls it onto the server",
    )
    Column(
        Modifier.fillMaxSize().padding(Space.section),
        verticalArrangement = Arrangement.spacedBy(Space.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp),
        )
        Text("Ask for anything", style = MaterialTheme.typography.headlineSmall)
        Text(
            "It can search the library, queue things up, build playlists and pull new " +
                "tracks onto the server.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 460.dp),
        )
        Spacer(Modifier.height(Space.sm))

        // Two columns, so four suggestions read as a set rather than a queue.
        Column(
            verticalArrangement = Arrangement.spacedBy(Space.sm),
            modifier = Modifier.widthIn(max = 680.dp),
        ) {
            ideas.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    row.forEach { (prompt, hint) ->
                        SuggestionCard(prompt, hint, Modifier.weight(1f)) { onPick(prompt) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    prompt: String,
    hint: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Surface(
        color = if (hovered) MaterialTheme.colorScheme.surfaceContainerHigh
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.onHover { hovered = it }.clickable(onClick = onClick),
    ) {
        Column(
            Modifier.padding(Space.lg),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(prompt, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NoKey() {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(36.dp),
        )
        Text("No Groq API key", style = MaterialTheme.typography.titleMedium)
        Text(
            "Add GROQ_API_KEY to local.properties and rebuild. It is baked in at build time, " +
                "the same way the phone app gets it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 480.dp),
        )
    }
}
