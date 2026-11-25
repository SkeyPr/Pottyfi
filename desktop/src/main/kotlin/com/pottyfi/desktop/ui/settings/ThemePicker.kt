package com.pottyfi.desktop.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.desktop.ui.theme.AppTheme
import com.pottyfi.desktop.ui.theme.toColor
import com.pottyfi.shared.theme.AmbientPalette
import com.pottyfi.shared.theme.Palettes

/**
 * Pick what the app wears.
 *
 * Twenty fixed palettes plus two behaviours: Ambient, which takes its colour from
 * whatever is playing, and Surprise me, which rerolls on every launch and is what a
 * fresh install does.
 *
 * Selecting applies instantly rather than on a Save button - the whole point is seeing
 * it, and the scheme animates between palettes so a wrong guess is cheap to undo.
 */
@Composable
fun ThemePicker(modifier: Modifier = Modifier) {
    val pinned = AppTheme.pinnedName
    val current = AppTheme.palette

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Look", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Currently wearing ${current.name}" +
                    if (pinned == null) " — a new one every launch." else ".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BehaviourChip(
                label = "Ambient",
                icon = Icons.Rounded.AutoAwesome,
                selected = AppTheme.isAmbient,
                onClick = { AppTheme.select(AmbientPalette.NAME) },
            )
            BehaviourChip(
                label = "Surprise me",
                icon = Icons.Rounded.Casino,
                selected = pinned == null,
                onClick = { AppTheme.select(null) },
            )
        }

        Text(
            if (AppTheme.isAmbient) {
                "Ambient takes one strong colour out of the cover that's playing and builds the rest around it."
            } else {
                "Ambient follows the album art. Surprise me rerolls every time you open the app."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(4.dp))
        ZoomControl()
        Spacer(Modifier.height(4.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Palettes.all.forEach { palette ->
                Swatch(
                    name = palette.name,
                    colour = palette.swatch.toColor(),
                    backdrop = palette.ink.toColor(),
                    // Only a pinned name counts as chosen. In Surprise-me or Ambient
                    // mode a palette can be *worn* without being picked, and ticking
                    // it would imply clicking it again does nothing.
                    selected = pinned == palette.name,
                    onClick = { AppTheme.select(palette.name) },
                )
            }
        }
    }
}

@Composable
private fun BehaviourChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .onHover { hovered = it }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val tint =
            if (selected) MaterialTheme.colorScheme.onPrimary
            else if (hovered) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = tint,
        )
    }
}

/**
 * One palette: its own background with its own accent on it.
 *
 * A flat dot would say nothing useful - what matters is how the accent sits on that
 * palette's near-black, since that pairing is most of what the app looks like.
 */
@Composable
private fun Swatch(
    name: String,
    colour: Color,
    backdrop: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.size(width = 78.dp, height = 86.dp),
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(backdrop)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = when {
                        selected -> colour
                        hovered -> colour.copy(alpha = 0.6f)
                        else -> MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = MaterialTheme.shapes.medium,
                )
                .onHover { hovered = it }
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = colour,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                Box(Modifier.size(24.dp).clip(CircleShape).background(colour))
            }
        }
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}


/**
 * How much fits on screen.
 *
 * Shown as a percentage because that is how every other app says it, and stepped
 * rather than free-sliding so it lands on round numbers instead of 94%.
 */
@Composable
private fun ZoomControl() {
    val zoom by AppTheme.zoomState

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Interface size", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "${(zoom * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            "Smaller fits more albums across the window. Everything scales together.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { AppTheme.setZoom(zoom - 0.1f) }, enabled = zoom > 0.6f) {
                Icon(Icons.Rounded.Remove, contentDescription = "Smaller")
            }
            Slider(
                value = zoom,
                onValueChange = { AppTheme.setZoom((it * 20).roundToInt() / 20f) },
                valueRange = 0.6f..1.4f,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { AppTheme.setZoom(zoom + 0.1f) }, enabled = zoom < 1.4f) {
                Icon(Icons.Rounded.Add, contentDescription = "Bigger")
            }
            TextButton(onClick = { AppTheme.setZoom(1f) }, enabled = zoom != 1f) { Text("Reset") }
        }
    }
}
