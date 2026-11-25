package com.pottyfi.app.data.settings

import android.content.Context
import com.pottyfi.shared.data.KeyValueStore

/**
 * [KeyValueStore] over SharedPreferences.
 *
 * The stores that moved into :shared kept their logic and gave up their storage, so
 * this is the Android half of that bargain. The desktop writes the same strings to a
 * file instead.
 */
class PrefsKeyValueStore(context: Context, name: String) : KeyValueStore {

    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun getString(key: String): String? =
        // A key that exists with an empty value is a real answer, not a miss: that is
        // how ArtistImages records "Deezer does not know this artist".
        if (prefs.contains(key)) prefs.getString(key, "").orEmpty() else null

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}
