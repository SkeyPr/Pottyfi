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

    val Vapor = Palette(
        name = "Vapor",
        light = 0xFFB9C6FFL, mid = 0xFF4256B8L, deep = 0xFF1D2B70L,
        accentLight = 0xFFFFB7E8L, accentDeep = 0xFF9B3D7CL,
        sparkLight = 0xFF9DE8FFL, sparkDeep = 0xFF0B5C74L,
        ink = 0xFF0A0C18L, inkElevated = 0xFF141728L, inkHigh = 0xFF1D2136L,
        bone = 0xFFF6F7FFL,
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

    val Lagoon = Palette(
        name = "Lagoon",
        light = 0xFF8AE8DCL, mid = 0xFF0E7A72L, deep = 0xFF02403CL,
        accentLight = 0xFFBFE8A8L, accentDeep = 0xFF3F6B22L,
        sparkLight = 0xFFA9D4FFL, sparkDeep = 0xFF1B4C85L,
        ink = 0xFF05100FL, inkElevated = 0xFF0D1E1CL, inkHigh = 0xFF142B28L,
        bone = 0xFFF2FFFDL,
    )

    val Clay = Palette(
        name = "Clay",
        light = 0xFFE8C0A4L, mid = 0xFF9C5A38L, deep = 0xFF542C18L,
        accentLight = 0xFFD8D3A8L, accentDeep = 0xFF6A6530L,
        sparkLight = 0xFFB9CBB0L, sparkDeep = 0xFF3F5A3CL,
        ink = 0xFF120C09L, inkElevated = 0xFF1F1612L, inkHigh = 0xFF2B1F19L,
        bone = 0xFFFFF8F3L,
    )

    val Acid = Palette(
        name = "Acid",
        light = 0xFFC8F94CL, mid = 0xFF5F8A06L, deep = 0xFF2F4A02L,
        accentLight = 0xFFFF9CE8L, accentDeep = 0xFF9E1F7EL,
        sparkLight = 0xFF7BE7FFL, sparkDeep = 0xFF065A72L,
        ink = 0xFF0A0F04L, inkElevated = 0xFF141B0CL, inkHigh = 0xFF1D2713L,
        bone = 0xFFFBFFF0L,
    )

    val Oxblood = Palette(
        name = "Oxblood",
        light = 0xFFE6A8B8L, mid = 0xFF8E2342L, deep = 0xFF4C0A20L,
        accentLight = 0xFFD9BBA0L, accentDeep = 0xFF6F4A2AL,
        sparkLight = 0xFFB3B8E8L, sparkDeep = 0xFF37408AL,
        ink = 0xFF110709L, inkElevated = 0xFF1E0F14L, inkHigh = 0xFF29161CL,
        bone = 0xFFFFF5F7L,
    )

    val Frost = Palette(
        name = "Frost",
        light = 0xFFCFE6F7L, mid = 0xFF5B7E99L, deep = 0xFF2B4356L,
        accentLight = 0xFFD5D0ECL, accentDeep = 0xFF5A5280L,
        sparkLight = 0xFFBCE3D8L, sparkDeep = 0xFF2F6356L,
        ink = 0xFF090D11L, inkElevated = 0xFF121920L, inkHigh = 0xFF1A242CL,
        bone = 0xFFF8FCFFL,
    )

    // The second batch fills hues the first fourteen never reached: warm earth, true
    // indigo, brown, and a near-black magenta. Deepsea and Lagoon already own the blues
    // and teals, so nothing here goes near them.

    val Sandstorm = Palette(
        name = "Sandstorm",
        light = 0xFFF0D9A8L, mid = 0xFFB8893CL, deep = 0xFF6B4A18L,
        accentLight = 0xFFE8C0A0L, accentDeep = 0xFF8A5538L,
        sparkLight = 0xFFA8D8C8L, sparkDeep = 0xFF1F5A4AL,
        ink = 0xFF110E08L, inkElevated = 0xFF1C170EL, inkHigh = 0xFF272016L,
        bone = 0xFFFFFCF5L,
    )

    val Ultraviolet = Palette(
        name = "Ultraviolet",
        light = 0xFFC3B5FFL, mid = 0xFF5438D4L, deep = 0xFF2A1670L,
        accentLight = 0xFFF0A8E8L, accentDeep = 0xFF7A2E78L,
        sparkLight = 0xFF8FE8FFL, sparkDeep = 0xFF00566BL,
        ink = 0xFF0A0812L, inkElevated = 0xFF131022L, inkHigh = 0xFF1C1830L,
        bone = 0xFFFAF8FFL,
    )

    val Seafoam = Palette(
        name = "Seafoam",
        light = 0xFFB8F0DCL, mid = 0xFF3FA384L, deep = 0xFF1A5945L,
        accentLight = 0xFFCDE8F5L, accentDeep = 0xFF3C6E88L,
        sparkLight = 0xFFF5E0A8L, sparkDeep = 0xFF7A6020L,
        ink = 0xFF06100CL, inkElevated = 0xFF0E1C17L, inkHigh = 0xFF16281FL,
        bone = 0xFFF5FFFBL,
    )

    val Cocoa = Palette(
        name = "Cocoa",
        light = 0xFFE0C0A8L, mid = 0xFF8A5F42L, deep = 0xFF4A3022L,
        accentLight = 0xFFF0CFC0L, accentDeep = 0xFF8A4A40L,
        sparkLight = 0xFFC8D8A8L, sparkDeep = 0xFF4F6020L,
        ink = 0xFF0F0B08L, inkElevated = 0xFF1A1410L, inkHigh = 0xFF251D18L,
        bone = 0xFFFFFAF5L,
    )

    val NeonNoir = Palette(
        name = "Neon Noir",
        light = 0xFFFF8FD8L, mid = 0xFFD4208FL, deep = 0xFF6B0A47L,
        accentLight = 0xFF9FE8FFL, accentDeep = 0xFF00627FL,
        sparkLight = 0xFFE8F08FL, sparkDeep = 0xFF6B6B10L,
        ink = 0xFF0A0610L, inkElevated = 0xFF160E1CL, inkHigh = 0xFF22162AL,
        bone = 0xFFFFF5FCL,
    )

    val Moss = Palette(
        name = "Moss",
        light = 0xFFC0DCA0L, mid = 0xFF5A7C38L, deep = 0xFF2A3F18L,
        accentLight = 0xFFD8CFA0L, accentDeep = 0xFF6B5F28L,
        sparkLight = 0xFFA0D8D0L, sparkDeep = 0xFF1F5A55L,
        ink = 0xFF090C06L, inkElevated = 0xFF12180EL, inkHigh = 0xFF1A2214L,
        bone = 0xFFFAFFF5L,
    )

    /**
     * Every fixed palette. [AmbientPalette] is deliberately absent: it is generated from
     * whatever is playing, so it has no place in a list used for shuffling or for
     * looking a saved name back up.
     */
    val all = listOf(
        Amethyst, Ember, Deepsea, Matcha, Bubblegum, Midas, Vapor, Slate,
        Firebrand, Lagoon, Clay, Acid, Oxblood, Frost,
        Sandstorm, Ultraviolet, Seafoam, Cocoa, NeonNoir, Moss,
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
