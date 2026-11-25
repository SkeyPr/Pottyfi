package com.pottyfi.app.data.settings

import android.content.Context

/**
 * Which palette the app should wear, remembered between launches.
 *
 * Plain preferences rather than the encrypted store next door: this is a colour choice,
 * and it is read on the very first frame — not worth a keystore round trip to protect
 * the word "Lagoon".
 *
 * No stored value means "roll a new one every launch", which is how the app behaved
 * before any of this was selectable, and is still what a fresh install does.
 */
class ThemeStore(context: Context) {

    private val prefs = context.getSharedPreferences("pottyfi_theme", Context.MODE_PRIVATE)

    /** The palette the user pinned, or null to keep surprising them. */
    var pinned: String?
        get() = prefs.getString(KEY_PALETTE, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_PALETTE) else putString(KEY_PALETTE, value)
            }.apply()
        }

    private companion object {
        const val KEY_PALETTE = "palette_name"
    }
}
