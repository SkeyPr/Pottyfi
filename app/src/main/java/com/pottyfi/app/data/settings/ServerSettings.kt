package com.pottyfi.app.data.settings

/**
 * Everything needed to reach Navidrome. Credentials are user-entered and live only in
 * EncryptedSharedPreferences — never in source, never in BuildConfig.
 */
data class ServerSettings(
    val primaryHost: String = "",
    val primaryPort: Int = 4533,
    val fallbackHost: String = "",
    val fallbackPort: Int = 4533,
    val username: String = "",
    val password: String = "",
    val maxBitRateWifi: Int = 0,
    val maxBitRateMobile: Int = 192,
    /** LRU cache ceiling in bytes. 0 = unlimited. */
    val maxCacheBytes: Long = 2L * 1024 * 1024 * 1024,
    /**
     * Keep playing when the queue runs out, by appending songs from the library that
     * are similar to what is playing. Play one song and it becomes a station; reach the
     * end of a playlist and it carries on rather than falling silent.
     */
    val autoRadio: Boolean = true,
) {
    val isConfigured: Boolean
        get() = primaryHost.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    val primaryBaseUrl: String get() = baseUrl(primaryHost, primaryPort)
    val fallbackBaseUrl: String? get() = fallbackHost.takeIf { it.isNotBlank() }?.let { baseUrl(it, fallbackPort) }

    /** Primary first, then Tailscale — the order the client tries them in. */
    val candidateBaseUrls: List<String>
        get() = listOfNotNull(primaryBaseUrl.takeIf { primaryHost.isNotBlank() }, fallbackBaseUrl)

    private fun baseUrl(host: String, port: Int): String {
        val trimmed = host.trim().removeSuffix("/")
        // Accept a full URL, a bare host, or host:port — normalise all three.
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        val hasExplicitPort = withScheme.substringAfter("://").contains(':')
        return if (hasExplicitPort) "$withScheme/" else "$withScheme:$port/"
    }

    companion object {
        /** Common choices for the bitrate pickers. 0 = original, no transcode. */
        val BITRATE_OPTIONS = listOf(0, 96, 128, 192, 256, 320)

        /** Cache ceilings offered in settings. 0 = unlimited. */
        val CACHE_OPTIONS = listOf(
            1L * 1024 * 1024 * 1024,
            2L * 1024 * 1024 * 1024,
            5L * 1024 * 1024 * 1024,
            10L * 1024 * 1024 * 1024,
            0L,
        )
    }
}
