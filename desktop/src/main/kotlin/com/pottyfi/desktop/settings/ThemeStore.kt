package com.pottyfi.desktop.settings

import com.pottyfi.shared.data.KeyValueStore

/**
 * Which palette the app should wear, remembered between launches.
 *
 * Its own file rather than a key in settings.properties: that one holds the server
 * details and is read before anything is drawn, while this is written every time a
 * palette is picked. Keeping them apart means fiddling with colours can never rewrite
 * the file that holds the sealed password.
 *
 * No stored value means "roll a new one every launch", which is what a fresh install
 * does.
 */
class ThemeStore(private val store: KeyValueStore) {

    /** The palette the user pinned, or null to keep surprising them. */
    var pinned: String?
        get() = store.getString(KEY_PALETTE)?.takeIf { it.isNotEmpty() }
        set(value) {
            if (value == null) store.remove(KEY_PALETTE) else store.putString(KEY_PALETTE, value)
        }

    /**
     * Interface scale, where 1 is the system default.
     *
     * Ships at 0.85 rather than 1: Compose sizes everything against the system
     * density, and on a 1080p screen at 125% that left a music app showing five
     * albums across. Ctrl +/- changes it, Ctrl+0 goes back to the system size.
     */
    var zoom: Float
        get() = store.getString(KEY_ZOOM)?.toFloatOrNull() ?: 0.85f
        set(value) = store.putString(KEY_ZOOM, value.toString())

    private companion object {
        const val KEY_PALETTE = "palette_name"
        const val KEY_ZOOM = "ui_zoom"
    }
}
