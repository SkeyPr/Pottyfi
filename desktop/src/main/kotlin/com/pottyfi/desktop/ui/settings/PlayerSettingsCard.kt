package com.pottyfi.desktop.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.ui.player.PlayerPrefs
import com.pottyfi.desktop.ui.player.VisualizerStyle
import com.pottyfi.shared.audio.AudioReactor

/**
 * The full player's look. Everyday choices first; the fiddly ones (sensitivity,
 * height, sync) folded under "Fine-tuning" so the section isn't a wall of sliders.
 */
@Composable
internal fun PlayerSettingsCard() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Full player", style = MaterialTheme.typography.headlineMedium)

        ChipRow("Visualizer", VisualizerStyle.entries, PlayerPrefs.visualizer, { it.label }, PlayerPrefs::chooseVisualizer)
        ChipRow("Feel", AudioReactor.Feel.entries, PlayerPrefs.feel, { it.label }, PlayerPrefs::chooseFeel)
        SliderRow(
            label = "Cover size",
            value = PlayerPrefs.coverScale,
            shown = "${(PlayerPrefs.coverScale * 100).toInt()}%",
            range = PlayerPrefs.MIN_COVER..PlayerPrefs.MAX_COVER,
            onChange = PlayerPrefs::chooseCoverScale,
        )
        SwitchRow("Aurora glow", PlayerPrefs.bassPulse, PlayerPrefs::chooseBassPulse)
        SwitchRow("Cover bounces", PlayerPrefs.coverBounce, PlayerPrefs::chooseCoverBounce)

        var open by remember { mutableStateOf(false) }
        HorizontalDivider()
        Row(
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Fine-tuning", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(visible = open) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SliderRow(
                    label = "Sensitivity",
                    value = PlayerPrefs.sensitivity,
                    shown = "%.1fx".format(PlayerPrefs.sensitivity),
                    range = 0.5f..2f,
                    onChange = PlayerPrefs::chooseSensitivity,
                )
                SliderRow(
                    label = "Visualizer height",
                    value = PlayerPrefs.vizHeight,
                    shown = "${(PlayerPrefs.vizHeight * 100).toInt()}%",
                    range = 0.5f..1.8f,
                    onChange = PlayerPrefs::chooseVizHeight,
                )
                SwitchRow(
                    "Auto sync",
                    PlayerPrefs.autoSync,
                    PlayerPrefs::chooseAutoSync,
                    hint = if (PlayerPrefs.autoSync) "Timed from the player itself" else "Off: set the delay yourself",
                )
                if (PlayerPrefs.autoSync) {
                    NudgeRow("Fine tune", PlayerPrefs.fineSyncMs, -PlayerPrefs.MAX_FINE..PlayerPrefs.MAX_FINE, PlayerPrefs::chooseFineSync, signed = true)
                } else {
                    NudgeRow("Delay", PlayerPrefs.syncMs, 0..PlayerPrefs.MAX_SYNC, PlayerPrefs::chooseSync)
                }
                Text(
                    "Visuals before the beat: increase. After it: decrease.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun <T> ChipRow(label: String, options: List<T>, selected: T, name: (T) -> String, onPick: (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(150.dp))
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onPick(option) }, label = { Text(name(option)) })
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Float, shown: String, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(150.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(
            shown,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp).padding(start = 12.dp),
        )
    }
}

@Composable
private fun NudgeRow(label: String, valueMs: Int, range: IntRange, onChange: (Int) -> Unit, signed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(150.dp))
        Slider(
            value = valueMs.toFloat(),
            onValueChange = { onChange((it / 10).toInt() * 10) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            modifier = Modifier.weight(1f),
        )
        Text(
            (if (signed && valueMs > 0) "+" else "") + "$valueMs ms",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp).padding(start = 12.dp),
        )
        TextButton(onClick = { onChange(valueMs - 10) }) { Text("−10") }
        TextButton(onClick = { onChange(valueMs + 10) }) { Text("+10") }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String? = null) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
