package com.pottyfi.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pottyfi.app.playback.AudioSpectrum
import com.pottyfi.app.ui.player.PlayerLook
import com.pottyfi.app.ui.player.VisualizerStyle
import com.pottyfi.shared.audio.AudioReactor
import kotlinx.coroutines.delay

/**
 * The Full player section: the everyday choices up top, the fiddly ones folded away
 * under "Fine-tuning". It had grown into a wall of eleven sliders and switches with a
 * paragraph under each; most people set the style once and never touch timing.
 */
@Composable
fun FullPlayerSettings() {
    Chips("Visualizer", VisualizerStyle.entries, PlayerLook.visualizer, { it.label }, PlayerLook::chooseVisualizer)
    Chips("Feel", AudioReactor.Feel.entries, PlayerLook.feel, { it.label }, PlayerLook::chooseFeel)
    SliderRow(
        label = "Cover size",
        value = PlayerLook.coverScale,
        shown = "${(PlayerLook.coverScale * 100).toInt()}%",
        range = PlayerLook.MIN_COVER..PlayerLook.MAX_COVER,
        onChange = PlayerLook::chooseCoverScale,
    )
    SwitchRow("Aurora glow", PlayerLook.bassPulse, PlayerLook::chooseBassPulse)
    SwitchRow("Cover bounces", PlayerLook.coverBounce, PlayerLook::chooseCoverBounce)
    SwitchRow("Smooth motion (60fps)", PlayerLook.smoothMotion, PlayerLook::chooseSmoothMotion, hint = "Uses more battery")

    var open by rememberSaveable { mutableStateOf(false) }
    HorizontalDivider(Modifier.padding(vertical = 4.dp))
    Row(
        modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Fine-tuning", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
    }
    AnimatedVisibility(visible = open) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SliderRow(
                label = "Sensitivity",
                value = PlayerLook.sensitivity,
                shown = "%.1fx".format(PlayerLook.sensitivity),
                range = 0.5f..2f,
                onChange = PlayerLook::chooseSensitivity,
            )
            SliderRow(
                label = "Visualizer height",
                value = PlayerLook.vizHeight,
                shown = "${(PlayerLook.vizHeight * 100).toInt()}%",
                range = 0.5f..1.8f,
                onChange = PlayerLook::chooseVizHeight,
            )
            SyncControls()
        }
    }
}

/**
 * Auto sync (default): the delay is measured from the player itself and follows the
 * output - speaker, wired, Bluetooth - so only a small nudge is ever needed. Manual
 * keeps the old wide slider for when auto gets it wrong.
 */
@Composable
private fun SyncControls() {
    // The measured delay, refreshed while this is on screen.
    var measured by remember { mutableIntStateOf(AudioSpectrum.measuredLeadMs) }
    LaunchedEffect(Unit) {
        while (true) {
            measured = AudioSpectrum.measuredLeadMs
            delay(500)
        }
    }

    SwitchRow(
        label = "Auto sync",
        checked = PlayerLook.autoSync,
        onChange = PlayerLook::chooseAutoSync,
        hint = when {
            !PlayerLook.autoSync -> "Off: set the delay yourself"
            measured < 0 -> "Measures once the full player is playing"
            else -> "Measured delay: $measured ms"
        },
    )
    if (PlayerLook.autoSync) {
        NudgeSlider(
            label = "Fine tune",
            valueMs = PlayerLook.fineSyncMs,
            range = -PlayerLook.MAX_FINE..PlayerLook.MAX_FINE,
            onChange = PlayerLook::chooseFineSync,
            signed = true,
        )
    } else {
        NudgeSlider(
            label = "Delay",
            valueMs = PlayerLook.syncMs,
            range = PlayerLook.MIN_SYNC..PlayerLook.MAX_SYNC,
            onChange = PlayerLook::chooseSync,
        )
    }
    Text(
        "Visuals before the beat: increase. After it: decrease.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun <T> Chips(label: String, options: List<T>, selected: T, name: (T) -> String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onPick(option) },
                    label = { Text(name(option)) },
                    shape = MaterialTheme.shapes.medium,
                )
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    shown: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

/** A ms slider with -10 / +10 buttons, since a wide range is fiddly by thumb. */
@Composable
private fun NudgeSlider(
    label: String,
    valueMs: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    signed: Boolean = false,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            val prefix = if (signed && valueMs > 0) "+" else ""
            Text("$prefix$valueMs ms", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onChange(valueMs - 10) }) { Text("−10") }
            TextButton(onClick = { onChange(valueMs + 10) }) { Text("+10") }
        }
        Slider(
            value = valueMs.toFloat(),
            onValueChange = { onChange((it / 10).toInt() * 10) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
