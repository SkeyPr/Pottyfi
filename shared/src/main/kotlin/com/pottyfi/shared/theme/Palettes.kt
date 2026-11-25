package com.pottyfi.shared.theme

/**
 * A named colour identity for the whole app.
 *
 * Plain ARGB rather than Compose colours, because :shared has no Compose on it and the
 * two apps do not even use the same Compose artifacts - the phone has the Android one,
 * the desktop has Multiplatform. What is actually worth sharing is the twenty palettes
 * themselves and the rules relating their roles, so that is what lives here; each
 * platform turns them into a ColorScheme with its own one-file mapping.
 */
data class Palette(
    val name: String,
    /** Soft tone: primary text and accents on dark. */
    val light: Long,
    /** Mid tone: containers. */
    val mid: Long,
    /** Deep tone: pressed and inverse. */
    val deep: Long,
    val accentLight: Long,
    val accentDeep: Long,
    val sparkLight: Long,
    val sparkDeep: Long,
    /** Background. */
    val ink: Long,
    val inkElevated: Long,
    val inkHigh: Long,
    /** Near-white, tinted toward the palette. */
    val bone: Long,
) {
    /** One representative colour, for the dot beside the name in a picker. */
    val swatch: Long get() = light
}

object Palettes {

    val Amethyst = Palette(
        name = "Amethyst",
        light = 0xFFD4BBFFL, mid = 0xFF6C41C7L, deep = 0xFF3D1F7AL,
        accentLight = 0xFFF3B9DEL, accentDeep = 0xFF8E3E70L,
        sparkLight = 0xFF9EF0D2L, sparkDeep = 0xFF00694EL,
        ink = 0xFF0E0B14L, inkElevated = 0xFF171226L, inkHigh = 0xFF211A33L,
        bone = 0xFFFDFAFFL,
    )

    val Ember = Palette(
        name = "Ember",
        light = 0xFFFFB59BL, mid = 0xFFB4471FL, deep = 0xFF6B2409L,
        accentLight = 0xFFFFD9A0L, accentDeep = 0xFF8A5A17L,
        sparkLight = 0xFFF7B5C8L, sparkDeep = 0xFF7D2E45L,
        ink = 0xFF150C08L, inkElevated = 0xFF241612L, inkHigh = 0xFF31201AL,
        bone = 0xFFFFF8F5L,
    )

    val Deepsea = Palette(
        name = "Deepsea",
        light = 0xFF8ED8FFL, mid = 0xFF15628FL, deep = 0xFF04324DL,
        accentLight = 0xFF9FEFE4L, accentDeep = 0xFF0C6157L,
        sparkLight = 0xFFC5C6FFL, sparkDeep = 0xFF3A3D96L,
        ink = 0xFF060F16L, inkElevated = 0xFF0E1B25L, inkHigh = 0xFF152634L,
        bone = 0xFFF4FBFFL,
    )

    val Matcha = Palette(
        name = "Matcha",
        light = 0xFFB6E88CL, mid = 0xFF4A7F26L, deep = 0xFF244310L,
        accentLight = 0xFFE4E39BL, accentDeep = 0xFF6E6C1FL,
        sparkLight = 0xFF8FE7C6L, sparkDeep = 0xFF14664CL,
        ink = 0xFF0B1206L, inkElevated = 0xFF152010L, inkHigh = 0xFF1E2C17L,
        bone = 0xFFF8FFF1L,
    )

    val Bubblegum = Palette(
        name = "Bubblegum",
        light = 0xFFFFB1D8L, mid = 0xFFB03A78L, deep = 0xFF67133FL,
        accentLight = 0xFFE3C0FFL, accentDeep = 0xFF6F42A8L,
        sparkLight = 0xFFFFD6A5L, sparkDeep = 0xFF8A5518L,
        ink = 0xFF14080FL, inkElevated = 0xFF23111BL, inkHigh = 0xFF301826L,
        bone = 0xFFFFF5FAL,
    )

    val Midas = Palette(
        name = "Midas",
        light = 0xFFF3D188L, mid = 0xFF9A7419L, deep = 0xFF574009L,
        accentLight = 0xFFEBC4A4L, accentDeep = 0xFF7E5330L,
        sparkLight = 0xFFCFE0A0L, sparkDeep = 0xFF4F6A22L,
        ink = 0xFF12100AL, inkElevated = 0xFF1F1B12L, inkHigh = 0xFF2B251AL,
        bone = 0xFFFFFBF2L,
    )

    val Slate = Palette(
        name = "Slate",
        light = 0xFFCBD3DDL, mid = 0xFF4E5C6BL, deep = 0xFF27313CL,
        accentLight = 0xFFA8DCE0L, accentDeep = 0xFF2C5F63L,
        sparkLight = 0xFFE0C9A8L, sparkDeep = 0xFF6A4E28L,
        ink = 0xFF0C0F12L, inkElevated = 0xFF161B20L, inkHigh = 0xFF1F262DL,
        bone = 0xFFF7FAFCL,
    )

    val Firebrand = Palette(
        name = "Firebrand",
        light = 0xFFFFB3B0L, mid = 0xFFC02B28L, deep = 0xFF6E0E10L,
        accentLight = 0xFFFFC9A3L, accentDeep = 0xFF8C4A16L,
        sparkLight = 0xFFE7C2FFL, sparkDeep = 0xFF5B2A8CL,
        ink = 0xFF140809L, inkElevated = 0xFF231012L, inkHigh = 0xFF30171AL,
        bone = 0xFFFFF6F5L,
    )

    // The second batch fills hues the first fourteen never reached: warm earth, true
    // indigo, brown, and a near-black magenta. Deepsea and Lagoon already own the blues
    // and teals, so nothing here goes near them.

    /**
     * Every fixed palette. [AmbientPalette] is deliberately absent: it is generated from
     * whatever is playing, so it has no place in a list used for shuffling or for
     * looking a saved name back up.
     */
    /**
     * Eight, one per region of the colour wheel plus a neutral. There were twenty, and
     * most of the extra twelve were near-twins of these (Lagoon and Seafoam beside
     * Deepsea and Matcha, Ultraviolet and Vapor beside Amethyst): a long list of
     * lookalikes made picking one harder, not better.
     */
    val all = listOf(
        Amethyst, Deepsea, Matcha, Midas, Ember, Firebrand, Bubblegum, Slate,
    )

    fun random(exclude: Palette? = null): Palette =
        all.filter { it != exclude }.random()

    /**
     * Look one up by the name that was saved to disk.
     *
     * Null when nothing matches, which happens if a palette is ever renamed or
     * dropped - the caller then falls back to a random one rather than crashing on
     * a stale preference.
     */
    fun byName(name: String?): Palette? = all.firstOrNull { it.name == name }
}
