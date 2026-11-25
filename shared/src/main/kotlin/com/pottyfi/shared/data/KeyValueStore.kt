package com.pottyfi.shared.data

/**
 * Somewhere to put one string.
 *
 * The play history is logic worth sharing and storage worth keeping platform-specific:
 * the phone writes it into EncryptedSharedPreferences, the desktop into a file under
 * %APPDATA%. Only get and put differ, so only get and put are abstracted.
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}
