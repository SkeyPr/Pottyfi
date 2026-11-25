package com.pottyfi.shared.subsonic

/**
 * What [SubsonicClient] needs to know about the server.
 *
 * The client used to read the Android `SettingsStore` directly, which is what tied it
 * to one platform. Everything it actually used was these three things, so they are
 * passed in instead: Android supplies them from its encrypted preferences, the desktop
 * from DPAPI-backed settings, and neither has to know about the other.
 */
data class SubsonicConfig(
    val candidateBaseUrls: List<String>,
    val username: String,
    val password: String,
) {
    val isConfigured: Boolean
        get() = candidateBaseUrls.isNotEmpty() && username.isNotBlank() && password.isNotBlank()

    /**
     * Identifies this configuration, so a cached host is dropped when the server
     * details change but kept across unrelated updates.
     */
    val fingerprint: String
        get() = candidateBaseUrls.joinToString("|") + "|" + username
}

/**
 * Logging, without a platform.
 *
 * android.util.Log was the only Android dependency left in the client. Rather than
 * drag it along, the host app plugs in whatever it uses: Logcat on the phone, stderr
 * on the desktop. Silent by default so a library never prints uninvited.
 */
object SharedLog {
    enum class Level { DEBUG, INFO, WARN }

    var sink: ((Level, String, String) -> Unit)? = null

    fun d(tag: String, message: String) = sink?.invoke(Level.DEBUG, tag, message)
    fun i(tag: String, message: String) = sink?.invoke(Level.INFO, tag, message)
    fun w(tag: String, message: String) = sink?.invoke(Level.WARN, tag, message)
}
