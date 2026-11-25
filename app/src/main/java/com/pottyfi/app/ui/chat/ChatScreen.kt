package com.pottyfi.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.data.pi.ActiveDownload
import com.pottyfi.shared.data.ai.ChatEntry

private val SUGGESTIONS = listOf(
    "What's on the server?",
    "Play something chill",
    "What's playing right now?",
    "Add a Denzel Curry song to Beatz",
)

@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val downloads by ServiceLocator.downloadMonitor.active.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    LaunchedEffect(state.entries.size) {
        if (state.entries.isNotEmpty()) listState.animateScrollToItem(state.entries.lastIndex)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, top = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Ask PottyfAI lmao",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (state.entries.isNotEmpty()) {
                var confirming by remember { mutableStateOf(false) }
                TextButton(onClick = { confirming = true }) { Text("Clear") }

                // The transcript is saved to disk now, so clearing throws away real
                // history rather than just tidying the screen.
                if (confirming) {
                    AlertDialog(
                        onDismissRequest = { confirming = false },
                        title = { Text("Clear this chat?") },
                        text = { Text("The whole conversation is deleted from this phone. Your music and playlists aren't touched.") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    viewModel.clear()
                                    confirming = false
                                }
                            ) { Text("Clear") }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirming = false }) { Text("Keep") }
                        },
                    )
                }
            }
        }

        if (!state.hasKey) {
            MissingKeyNotice()
        }

        if (state.entries.isEmpty()) {
            EmptyState(onPick = viewModel::send, modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.entries, key = { it.id }) { entry ->
                    when (entry) {
                        is ChatEntry.User -> Bubble(entry.text, fromUser = true)
                        is ChatEntry.Assistant -> Bubble(entry.text, fromUser = false)
                        is ChatEntry.Error -> ErrorBubble(entry.text)
                        is ChatEntry.Tool -> ToolChip(entry)
                    }
                }
                if (state.thinking) {
                    item { ThinkingDots() }
                }
                // Messages typed during this turn, waiting their go. Shown faded and
                // after the dots so it reads as "these are next", not "these were sent".
                itemsIndexed(state.queued) { index, text ->
                    QueuedBubble(text = text, onCancel = { viewModel.unqueue(index) })
                }
            }
        }

        // Sits between the transcript and the composer so it stays on screen while the
        // conversation scrolls. Downloads run on the Pi and take minutes; before this the
        // only way to know how far along one was, was to ask.
        DownloadProgressCard(downloads)

        Composer(
            // Always enabled. A turn that downloads an album holds the assistant for
            // minutes, and that is exactly when you want to type the next thing.
            value = state.input,
            enabled = true,
            canSend = state.canSend,
            queueing = state.thinking,
            onChange = viewModel::onInputChange,
            onSend = { viewModel.send() },
        )
    }
}

/** Live download status. Renders nothing at all when the server is idle. */
@Composable
private fun DownloadProgressCard(downloads: List<ActiveDownload>) {
    AnimatedVisibility(
        visible = downloads.isNotEmpty(),
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
    ) {
        val scheme = MaterialTheme.colorScheme
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(MaterialTheme.shapes.large)
                .background(scheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (downloads.size == 1) "Downloading" else "Downloading ${downloads.size} songs",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
            }

            // Only the handful actually moving; a 40-song radio would otherwise bury the
            // composer under a list of things that have not started yet.
            downloads.take(MAX_ROWS).forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.isQueued) {
                        Text(
                            text = "waiting its turn",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    } else {
                        val fraction = item.fraction
                        if (fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            // Only before the server has said anything at all.
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        // The number alone is not much use when most of the wait is spent
                        // solving a JS challenge and fetching a megabyte of cover art.
                        Text(
                            text = listOfNotNull(
                                item.stage,
                                item.fraction?.let { "${(it * 100).toInt()}%" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (downloads.size > MAX_ROWS) {
                Text(
                    text = "+${downloads.size - MAX_ROWS} more queued",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Enough to see what is happening without pushing the composer off screen. */
private const val MAX_ROWS = 3

@Composable
private fun Bubble(text: String, fromUser: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (fromUser) scheme.primaryContainer else scheme.surfaceContainerHigh,
            contentColor = if (fromUser) scheme.onPrimaryContainer else scheme.onSurface,
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (fromUser) 20.dp else 6.dp,
                bottomEnd = if (fromUser) 6.dp else 20.dp,
            ),
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            Text(
                text = text.withMarkdownBold(),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun ErrorBubble(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * A real tool call, shown as it happens. This is the check on the model claiming an
 * action it never took — if there's no chip, it didn't happen.
 */
@Composable
private fun ToolChip(entry: ChatEntry.Tool) {
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxWidth()) {
        AssistChip(
            onClick = { expanded = !expanded },
            label = {
                Text(
                    text = "${entry.name}(${entry.arguments.compact()})",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            },
            leadingIcon = {
                when {
                    entry.running -> SpinningIcon()
                    entry.ok -> Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = scheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                    else -> Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = scheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                }
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = scheme.surfaceContainer,
            ),
            border = null,
        )

        AnimatedVisibility(visible = expanded && entry.result != null, enter = fadeIn() + expandVertically()) {
            Text(
                text = entry.result.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 8.dp, top = 4.dp, end = 8.dp)
                    .horizontalScroll(rememberScrollState()),
            )
        }
    }
}

@Composable
private fun SpinningIcon() {
    val transition = rememberInfiniteTransition(label = "toolSpin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100)),
        label = "angle",
    )
    Icon(
        Icons.Rounded.Build,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .size(16.dp)
            .graphicsLayer { rotationZ = angle },
    )
}

@Composable
private fun ThinkingDots() {
    val transition = rememberInfiniteTransition(label = "thinking")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 8.dp)) {
        repeat(3) { index ->
            val alpha by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(560, delayMillis = index * 160),
                    RepeatMode.Reverse,
                ),
                label = "dot$index",
            )
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .graphicsLayer { this.alpha = alpha }
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
    }
}

/** A message queued behind the turn in flight. Tap the cross to drop it. */
@Composable
private fun QueuedBubble(text: String, onCancel: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Close,
            contentDescription = "Don't send this",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(18.dp)
                .clickable(onClick = onCancel),
        )
        Spacer(Modifier.size(6.dp))
        Box(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                    MaterialTheme.shapes.large,
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Column {
                Text(
                    text = "QUEUED",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                )
            }
        }
    }
}

@Composable
private fun Composer(
    value: String,
    enabled: Boolean,
    canSend: Boolean,
    queueing: Boolean,
    onChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            enabled = enabled,
            placeholder = {
                Text(if (queueing) "Queue your next message…" else "Tell PottyFi what you want…")
            },
            shape = MaterialTheme.shapes.extraLarge,
            maxLines = 4,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(
                    if (canSend) scheme.primary else scheme.surfaceContainerHigh,
                    CircleShape,
                )
                .clickable(enabled = canSend, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.Send,
                contentDescription = "Send",
                tint = if (canSend) scheme.onPrimary else scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun EmptyState(onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = "Just say what you want",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            text = "It can search, queue, build playlists and drive the player.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 20.dp),
        )
        SUGGESTIONS.forEach { suggestion ->
            AssistChip(
                onClick = { onPick(suggestion) },
                label = { Text(suggestion) },
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun MissingKeyNotice() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = "No Groq API key in this build. Add GROQ_API_KEY to local.properties and rebuild.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(14.dp),
        )
    }
}

/**
 * The model writes markdown. Only **bold** shows up in practice for a chat this short,
 * so render that and leave everything else as literal text.
 */
private fun String.withMarkdownBold(): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (true) {
        val open = indexOf("**", cursor)
        if (open < 0) break
        val close = indexOf("**", open + 2)
        if (close < 0) break

        append(substring(cursor, open))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(substring(open + 2, close))
        }
        cursor = close + 2
    }
    append(substring(cursor))
}

/** Tool arguments are shown inline, so they need to be short. */
private fun String.compact(): String = replace(Regex("\\s+"), " ")
    .removePrefix("{")
    .removeSuffix("}")
    .take(52)
