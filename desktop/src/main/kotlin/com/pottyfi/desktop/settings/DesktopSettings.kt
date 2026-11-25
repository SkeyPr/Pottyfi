package com.pottyfi.desktop.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Properties

data class ServerSettings(
    val primaryHost: String = "",
    val primaryPort: Int = 4533,
    /** Tailscale, usually: tried when the primary does not answer. */
    val fallbackHost: String = "",
    val fallbackPort: Int = 4533,
    val username: String = "",
    val password: String = "",
    /** Keep playing past the end of the queue with more of the same. */
    val autoRadio: Boolean = true,
) {
    val isConfigured: Boolean
        get() = primaryHost.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    val candidateBaseUrls: List<String>
        get() = listOfNotNull(
            primaryHost.takeIf { it.isNotBlank() }?.let { baseUrl(it, primaryPort) },
            fallbackHost.takeIf { it.isNotBlank() }?.let { baseUrl(it, fallbackPort) },
        )

    private fun baseUrl(host: String, port: Int): String {
        val trimmed = host.trim().removeSuffix("/")
        return if (trimmed.startsWith("http")) trimmed else "http://$trimmed:$port"
    }
}

/**
 * Where the desktop client keeps its server details.
 *
 * Everything except the password is ordinary configuration and lives in plain text in
 * %APPDATA%\PottyFi\settings.properties, the conventional place for it. The password
 * goes through [SecretStore], so what lands on disk is a DPAPI blob.
 *
 * If DPAPI is unavailable the password is simply not written. It stays in memory for
 * the session and has to be entered again next launch - a worse experience, but the
 * alternative is writing it in the clear while the UI implies otherwise.
 */
class DesktopSettings {

    private val file: File = File(appDataDir(), "settings.properties")

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<ServerSettings> = _settings.asStateFlow()

    /** True when the last save could not persist the password. */
    var passwordNotSaved: Boolean = false
        private set

    fun update(next: ServerSettings) {
        _settings.value = next
        save(next)
    }

    private fun load(): ServerSettings {
        if (!file.exists()) return ServerSettings()
        val props = Properties()
        runCatching { file.inputStream().use(props::load) }.onFailure { return ServerSettings() }

        // A blob that will not decrypt is not corruption - it is a settings file from
        // another machine or another Windows account. Treat it as no password.
        val password = props.getProperty(KEY_PASSWORD_SEALED, "")
            .let { if (it.isEmpty()) "" else SecretStore.unseal(it) ?: "" }

        return ServerSettings(
            primaryHost = props.getProperty(KEY_PRIMARY_HOST, ""),
            primaryPort = props.getProperty(KEY_PRIMARY_PORT, "4533").toIntOrNull() ?: 4533,
            fallbackHost = props.getProperty(KEY_FALLBACK_HOST, ""),
            fallbackPort = props.getProperty(KEY_FALLBACK_PORT, "4533").toIntOrNull() ?: 4533,
            username = props.getProperty(KEY_USERNAME, ""),
            autoRadio = props.getProperty(KEY_AUTO_RADIO, "true").toBooleanStrictOrNull() ?: true,
            password = password,
        )
    }

    private fun save(settings: ServerSettings) {
        val props = Properties().apply {
            setProperty(KEY_PRIMARY_HOST, settings.primaryHost)
            setProperty(KEY_PRIMARY_PORT, settings.primaryPort.toString())
            setProperty(KEY_FALLBACK_HOST, settings.fallbackHost)
            setProperty(KEY_FALLBACK_PORT, settings.fallbackPort.toString())
            setProperty(KEY_USERNAME, settings.username)
            setProperty(KEY_AUTO_RADIO, settings.autoRadio.toString())
        }

        val sealed = SecretStore.seal(settings.password)
        passwordNotSaved = sealed == null
        if (sealed != null) props.setProperty(KEY_PASSWORD_SEALED, sealed)

        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { props.store(it, "PottyFi desktop. Password is DPAPI-encrypted.") }
        }
    }

    private companion object {
        const val KEY_PRIMARY_HOST = "primary.host"
        const val KEY_PRIMARY_PORT = "primary.port"
        const val KEY_FALLBACK_HOST = "fallback.host"
        const val KEY_FALLBACK_PORT = "fallback.port"
        const val KEY_USERNAME = "username"
        const val KEY_AUTO_RADIO = "auto.radio"

        /** Named so nobody mistakes the value for something readable. */
        const val KEY_PASSWORD_SEALED = "password.dpapi"

        fun appDataDir(): File {
            val appData = System.getenv("APPDATA")
                ?: System.getProperty("user.home")
            return File(appData, "PottyFi")
        }
    }
}
