package com.pottyfi.desktop.ui.theme

import androidx.compose.ui.unit.dp

/**
 * The spacing scale, so padding stops being guessed.
 *
 * Everything is a multiple of 4. The screens were written with whatever number looked
 * right at the time - 18 here, 14 there, 26 somewhere else - and the result reads as
 * slightly wrong without it being obvious why. One scale fixes that for free.
 */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** Space above a section heading. Deliberately large; it is what groups things. */
    val section = 40.dp
}

/**
 * Sizes that several screens have to agree on.
 *
 * A cover is the same size in every rail, the sidebar is one width, the bars are one
 * height - when these drift the app stops looking like one app.
 */
object Sizes {
    val sidebar = 232.dp
    val titleBar = 38.dp
    // Two stacked rows in the middle zone - transport over scrubber - and an
    // IconButton is 48dp before it draws anything, so 84 clipped the scrubber.
    val playerBar = 104.dp
    val queuePanel = 340.dp

    /** Minimum cell widths; the grids are adaptive, so these set the density. */
    val albumCell = 172.dp
    val artistCell = 140.dp

    /** A rail card, which is fixed rather than adaptive so rails align with grids. */
    val railCard = 172.dp
}
