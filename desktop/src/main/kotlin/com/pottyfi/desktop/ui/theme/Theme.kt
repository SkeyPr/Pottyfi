package com.pottyfi.desktop.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.shared.theme.AmbientPalette
import com.pottyfi.shared.theme.Palette
import com.pottyfi.shared.theme.Palettes

/** ARGB long from :shared, which has no Compose on it, into a Compose colour. */
fun Long.toColor(): Color = Color(this)

/**
 * A palette as a Material scheme.
 *
 * Dark only, deliberately. The phone offers light because a phone gets used outdoors;
 * a music app on a desktop is a dark room with cover art in it, and every palette here
 * was tuned against its `ink` background.
 */
fun Palette.scheme(): ColorScheme = darkColorScheme(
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

/**
 * The palette the app is wearing.
 *
 * A pinned choice is restored at startup and kept until it is changed. With nothing
 * pinned the app rolls a new look every launch, which is what a fresh install does.
 */
object AppTheme {

    private val _palette = mutableStateOf(Palettes.Amethyst)

    /**
     * How much of the screen the interface uses, as a density multiplier.
     *
     * Below 1 shrinks everything together, which is what "fit more on screen" has to
     * mean in Compose - the grids are sized in dp, so a smaller dp is the only change
     * that makes covers, type, padding and column count all move in step.
     */
    private val _zoom = mutableStateOf(1f)
    val zoomState: State<Float> get() = _zoom
    val zoom: Float get() = _zoom.value
    private val _pinned = mutableStateOf<String?>(null)

    /**
     * The palette derived from the cover that is playing. Only consulted in ambient
     * mode, and null until the first cover has been read - which is why the last fixed
     * palette is kept underneath rather than thrown away.
     */
    private val _ambient = mutableStateOf<Palette?>(null)

    val palette: Palette
        get() = if (isAmbient) _ambient.value ?: _palette.value else _palette.value

    /** The pinned palette's name, or null while the app rerolls on every launch. */
    val pinnedName: String? get() = _pinned.value

    /** True when the look should follow the album art instead of a fixed palette. */
    val isAmbient: Boolean get() = _pinned.value == AmbientPalette.NAME

    fun setZoom(scale: Float) {
        val clamped = scale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        _zoom.value = clamped
        DesktopServices.themeStore.zoom = clamped
    }

    fun init() {
        _zoom.value = DesktopServices.themeStore.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val saved = DesktopServices.themeStore.pinned
        _pinned.value = saved
        // A saved name that no longer matches anything - a palette renamed or dropped
        // in a later build - falls back to random rather than failing. "Ambient" never
        // matches byName on purpose, so it lands on a random palette to sit under the
        // derived one until the first cover is read.
        _palette.value = Palettes.byName(saved) ?: Palettes.random()
    }

    /**
     * Pin a palette by name, [AmbientPalette.NAME], or null to reroll every launch.
     *
     * Null also rerolls immediately. It used to only clear the pin, so pressing
     * "Surprise me" a second time looked broken - the setting had changed but the
     * app still wore the palette it rolled at launch, with nothing to show for the
     * click until the next restart.
     */
    fun select(name: String?) {
        _pinned.value = name
        DesktopServices.themeStore.pinned = name
        if (name != AmbientPalette.NAME) {
            // Drop the derived palette so switching away from ambient takes effect at
            // once rather than lingering until the next track.
            _ambient.value = null
            if (name == null) {
                _palette.value = Palettes.random(exclude = _palette.value)
            } else {
                Palettes.byName(name)?.let { _palette.value = it }
            }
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
        DesktopServices.themeStore.pinned = next.name
    }
}

private const val MIN_ZOOM = 0.6f
private const val MAX_ZOOM = 1.4f

val LocalPalette = compositionLocalOf { Palettes.Amethyst }

@Composable
fun PottyFiTheme(content: @Composable () -> Unit) {
    val palette = AppTheme.palette

    MaterialTheme(
        // Animated so picking a palette washes into it rather than snapping - and so
        // ambient mode drifts between records instead of flashing.
        colorScheme = palette.scheme().animated(),
        typography = PottyFiTypography,
        shapes = PottyFiShapes,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            content = content,
        )
    }
}

@Composable
private fun ColorScheme.animated(): ColorScheme {
    val spec = tween<Color>(durationMillis = 550)
    val primary by animateColorAsState(primary, spec, label = "primary")
    val onPrimary by animateColorAsState(onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(onPrimaryContainer, spec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(secondary, spec, label = "secondary")
    val secondaryContainer by animateColorAsState(secondaryContainer, spec, label = "secondaryContainer")
    val tertiary by animateColorAsState(tertiary, spec, label = "tertiary")
    val background by animateColorAsState(background, spec, label = "background")
    val surface by animateColorAsState(surface, spec, label = "surface")
    val surfaceVariant by animateColorAsState(surfaceVariant, spec, label = "surfaceVariant")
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
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
    )
}

/**
 * Heavier and tighter than Material's defaults.
 *
 * Music apps lean on very large, very bold titles - a record's name is the loudest
 * thing on its page - and Material's display sizes are set for prose.
 */
val PottyFiTypography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-2).sp),
        displayMedium = base.displayMedium.copy(fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp),
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
    )
}

val PottyFiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
