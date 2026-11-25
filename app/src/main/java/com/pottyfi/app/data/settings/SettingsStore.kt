package com.pottyfi.app.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Credentials at rest, AES-256 via the Android keystore.
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "pottyfi_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<ServerSettings> = _settings.asStateFlow()

    fun update(settings: ServerSettings) {
        prefs.edit()
            .putString(KEY_PRIMARY_HOST, settings.primaryHost)
            .putInt(KEY_PRIMARY_PORT, settings.primaryPort)
            .putString(KEY_FALLBACK_HOST, settings.fallbackHost)
            .putInt(KEY_FALLBACK_PORT, settings.fallbackPort)
            .putString(KEY_USERNAME, settings.username)
            .putString(KEY_PASSWORD, settings.password)
            .putInt(KEY_BITRATE_WIFI, settings.maxBitRateWifi)
            .putInt(KEY_BITRATE_MOBILE, settings.maxBitRateMobile)
            .putLong(KEY_CACHE_BYTES, settings.maxCacheBytes)
            .putBoolean(KEY_AUTO_RADIO, settings.autoRadio)
            .apply()
        _settings.value = settings
    }

    private fun read() = ServerSettings(
        primaryHost = prefs.getString(KEY_PRIMARY_HOST, "").orEmpty(),
        primaryPort = prefs.getInt(KEY_PRIMARY_PORT, 4533),
        fallbackHost = prefs.getString(KEY_FALLBACK_HOST, "").orEmpty(),
        fallbackPort = prefs.getInt(KEY_FALLBACK_PORT, 4533),
        username = prefs.getString(KEY_USERNAME, "").orEmpty(),
        password = prefs.getString(KEY_PASSWORD, "").orEmpty(),
        maxBitRateWifi = prefs.getInt(KEY_BITRATE_WIFI, 0),
        maxBitRateMobile = prefs.getInt(KEY_BITRATE_MOBILE, 192),
        maxCacheBytes = prefs.getLong(KEY_CACHE_BYTES, 2L * 1024 * 1024 * 1024),
        autoRadio = prefs.getBoolean(KEY_AUTO_RADIO, true),
    )

    private companion object {
        const val KEY_PRIMARY_HOST = "primary_host"
        const val KEY_PRIMARY_PORT = "primary_port"
        const val KEY_FALLBACK_HOST = "fallback_host"
        const val KEY_FALLBACK_PORT = "fallback_port"
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
        const val KEY_BITRATE_WIFI = "bitrate_wifi"
        const val KEY_BITRATE_MOBILE = "bitrate_mobile"
        const val KEY_CACHE_BYTES = "cache_bytes"
        const val KEY_AUTO_RADIO = "auto_radio"
    }
}
