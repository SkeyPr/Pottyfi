package com.pottyfi.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.theme.Palette
import com.pottyfi.shared.theme.Palettes
import androidx.core.view.WindowCompat

/**
 * The palette the app is wearing.
 *
 * A pinned choice is restored at startup and kept until it is changed. With nothing
 * pinned the app behaves as it always did and rolls a new look every launch, which is
 * still what a fresh install does.
 */
object AppTheme {
    private val store get() = ServiceLocator.themeStore

    private val _palette = mutableStateOf(Palettes.Amethyst)
    private val _pinned = mutableStateOf<String?>(null)

    /**
     * The palette derived from the cover that is playing. Only consulted in ambient
     * mode, and null until the first cover has been analysed — which is why the last
     * fixed palette is kept underneath rather than being thrown away.
     */
    private val _ambient = mutableStateOf<Palette?>(null)

    val palette: Palette
        get() = if (isAmbient) _ambient.value ?: _palette.value else _palette.value

    /** The pinned palette's name, or null while the app rerolls on every launch. */
    val pinnedName: String? get() = _pinned.value

    /** True when the look should follow the album art instead of a fixed palette. */
    val isAmbient: Boolean get() = _pinned.value == AmbientPalette.NAME

    /** Called once the ServiceLocator is up, before the first frame is drawn. */
    fun init() {
        val saved = store.pinned
        _pinned.value = saved
        // A saved name that no longer matches anything - a palette renamed or dropped
        // in a later build - falls back to random rather than failing. "Ambient" never
        // matches byName on purpose, so it lands on a random palette to sit under the
        // derived one until the first cover is read.
        _palette.value = Palettes.byName(saved) ?: Palettes.random()
    }

    /** Pin a palette by name, [AmbientPalette.NAME], or null to reroll every launch. */
    fun select(name: String?) {
        _pinned.value = name
        store.pinned = name
        if (name != AmbientPalette.NAME) {
            // Drop the derived palette so switching away from ambient takes effect at
            // once rather than lingering until the next track.
            _ambient.value = null
            Palettes.byName(name)?.let { _palette.value = it }
        }
    }

    /** Hand in the palette derived from the current cover. Ignored outside ambient mode. */
    fun onAmbientArt(derived: Palette?) {
        if (isAmbient && derived != null) _ambient.value = derived
    }

    /** Reroll and keep it. Never repeats the current one, and leaves ambient mode. */
    fun shuffle() {
        val next = Palettes.random(exclude = _palette.value)
        _ambient.value = null
        _palette.value = next
        _pinned.value = next.name
        store.pinned = next.name
    }
}

val LocalPalette = compositionLocalOf { Palettes.Amethyst }

@Composable
fun PottyFiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = AppTheme.palette
    val target: ColorScheme = if (darkTheme) palette.dark() else palette.light()

    // Animated so hitting "shuffle" in settings washes into the new palette rather
    // than snapping.
    val colors = target.animated()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = PottyFiTypography,
        shapes = PottyFiShapes,
    ) {
        // Without a Surface at the root, any screen that paints its own Box background
        // inherits the default black LocalContentColor and its text disappears.
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}

@Composable
private fun ColorScheme.animated(): ColorScheme {
    val spec = tween<androidx.compose.ui.graphics.Color>(durationMillis = 550)
    val primary by animateColorAsState(primary, spec, label = "primary")
    val onPrimary by animateColorAsState(onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(onPrimaryContainer, spec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(secondary, spec, label = "secondary")
    val secondaryContainer by animateColorAsState(secondaryContainer, spec, label = "secondaryContainer")
    val tertiary by animateColorAsState(tertiary, spec, label = "tertiary")
    val tertiaryContainer by animateColorAsState(tertiaryContainer, spec, label = "tertiaryContainer")
    val background by animateColorAsState(background, spec, label = "background")
    val surface by animateColorAsState(surface, spec, label = "surface")
    val surfaceContainer by animateColorAsState(surfaceContainer, spec, label = "surfaceContainer")
    val surfaceContainerHigh by animateColorAsState(surfaceContainerHigh, spec, label = "surfaceContainerHigh")
    return copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        secondaryContainer = secondaryContainer,
        tertiary = tertiary,
        tertiaryContainer = tertiaryContainer,
        background = background,
        surface = surface,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
    )
}
