package com.pottyfi.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.pottyfi.shared.theme.Palette

/**
 * The twenty palettes now live in :shared as plain ARGB, so the phone and the desktop
 * cannot drift apart on what "Lagoon" means. Turning one into a Material scheme is the
 * only part that has to be per-platform, because the two apps are built against
 * different Compose artifacts.
 */
fun Long.toColor(): Color = Color(this)

fun Palette.dark(): ColorScheme = darkColorScheme(
    primary = light.toColor(),
    onPrimary = deep.toColor(),
    primaryContainer = mid.toColor(),
    onPrimaryContainer = light.toColor(),
    secondary = accentLight.toColor(),
    onSecondary = ink.toColor(),
    secondaryContainer = accentDeep.toColor(),
    onSecondaryContainer = accentLight.toColor(),
    tertiary = sparkLight.toColor(),
    onTertiary = ink.toColor(),
    tertiaryContainer = sparkDeep.toColor(),
    onTertiaryContainer = sparkLight.toColor(),
    background = ink.toColor(),
    onBackground = bone.toColor(),
    surface = ink.toColor(),
    onSurface = bone.toColor(),
    onSurfaceVariant = bone.toColor().copy(alpha = 0.66f),
    surfaceVariant = inkElevated.toColor(),
    surfaceContainerLowest = ink.toColor(),
    surfaceContainerLow = inkElevated.toColor(),
    surfaceContainer = inkElevated.toColor(),
    surfaceContainerHigh = inkHigh.toColor(),
    surfaceContainerHighest = inkHigh.toColor(),
    outline = bone.toColor().copy(alpha = 0.30f),
    outlineVariant = bone.toColor().copy(alpha = 0.16f),
)

fun Palette.light(): ColorScheme = lightColorScheme(
    primary = deep.toColor(),
    onPrimary = Color.White,
    primaryContainer = light.toColor(),
    onPrimaryContainer = deep.toColor(),
    secondary = accentDeep.toColor(),
    onSecondary = Color.White,
    secondaryContainer = accentLight.toColor(),
    onSecondaryContainer = accentDeep.toColor(),
    tertiary = sparkDeep.toColor(),
    tertiaryContainer = sparkLight.toColor(),
    onTertiaryContainer = sparkDeep.toColor(),
    background = bone.toColor(),
    onBackground = ink.toColor(),
    surface = bone.toColor(),
    onSurface = ink.toColor(),
    onSurfaceVariant = ink.toColor().copy(alpha = 0.62f),
    surfaceVariant = Color(0xFFEDE7F2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F2FA),
    surfaceContainer = Color(0xFFF2ECF6),
    surfaceContainerHigh = Color(0xFFEBE4F1),
    surfaceContainerHighest = Color(0xFFE4DCEC),
)
