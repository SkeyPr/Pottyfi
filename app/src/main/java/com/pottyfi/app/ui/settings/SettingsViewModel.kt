package com.pottyfi.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pottyfi.app.core.ServiceLocator
import com.pottyfi.shared.data.pi.DriveStatus
import com.pottyfi.app.data.settings.ServerSettings
import com.pottyfi.shared.subsonic.SubsonicException
import com.pottyfi.app.playback.MediaCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Testing : ConnectionState
    data class Connected(val via: String, val serverVersion: String) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

data class SettingsUiState(
    val draft: ServerSettings = ServerSettings(),
    val connection: ConnectionState = ConnectionState.Idle,
    val savedAt: Long = 0L,
    val cacheUsage: String = "0 MB",
    val pinnedUsage: String = "0 MB",
    val drive: DriveStatus? = null,
    val driveBusy: Boolean = false,
    /** Result of the last reset this screen asked for, cleared when a new one starts. */
    val driveMessage: String? = null,
) {
    val canTest: Boolean get() = draft.isConfigured && connection !is ConnectionState.Testing
}

class SettingsViewModel : ViewModel() {

    private val store = ServiceLocator.settingsStore
    private val client = ServiceLocator.subsonicClient
    private val pi = ServiceLocator.pottyFiApiClient

    private val _state = MutableStateFlow(SettingsUiState(draft = store.settings.value))
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        refreshUsage()
        refreshDrive()
    }

    fun refreshDrive() {
        viewModelScope.launch {
            pi.drive().onSuccess { status ->
                _state.update { it.copy(drive = status, driveBusy = status.reset.running) }
            }
            // A failure here is left silent on purpose: the drive card only appears once
            // something is known, and an unreachable Pi is already reported by the
            // connection card above it.
        }
    }

    /**
     * Ask the Pi to recover the drive, then watch until it finishes.
     *
     * The POST returns immediately because a full recovery ends in a USB power cycle and
     * a spin-up from stopped. Progress is therefore read by polling, which is also what
     * keeps the card honest if the drive comes back by some other route meanwhile.
     */
    fun resetDrive() {
        if (_state.value.driveBusy) return
        _state.update { it.copy(driveBusy = true, driveMessage = null) }

        viewModelScope.launch {
            val started = pi.resetDrive()
            if (started.isFailure) {
                _state.update {
                    it.copy(
                        driveBusy = false,
                        driveMessage = started.exceptionOrNull()?.message ?: "Couldn't start recovery",
                    )
                }
                return@launch
            }

            // Bounded: the server's own cap is 10 minutes, so stop a little after that
            // rather than polling forever if the API restarts mid-recovery.
            repeat(MAX_POLLS) {
                delay(POLL_MS)
                val status = pi.drive().getOrNull() ?: return@repeat
                _state.update { it.copy(drive = status) }
                if (!status.reset.running) {
                    _state.update {
                        it.copy(
                            driveBusy = false,
                            driveMessage = when {
                                status.isHealthy -> "Drive is back: ${status.reset.detail}"
                                status.reset.ok == true -> status.reset.detail
                                else -> status.reset.detail.ifBlank { "Recovery failed" }
                            },
                        )
                    }
                    return@launch
                }
            }
            _state.update {
                it.copy(driveBusy = false, driveMessage = "Still working after ${MAX_POLLS * POLL_MS / 60_000} min — check the log")
            }
        }
    }

    /** Cache size is applied when the caches are opened, i.e. on next app start. */
    fun setCacheLimit(bytes: Long) {
        edit { it.copy(maxCacheBytes = bytes) }
        save()
    }

    fun clearCache() {
        MediaCache.clearRecent()
        refreshUsage()
    }

    private fun refreshUsage() {
        _state.update {
            it.copy(
                cacheUsage = MediaCache.recentBytes().asFileSize(),
                pinnedUsage = MediaCache.pinnedBytes().asFileSize(),
            )
        }
    }

    fun edit(transform: (ServerSettings) -> ServerSettings) {
        _state.update {
            // Any edit invalidates a previous "Connected ✓" — it may no longer be true.
            it.copy(draft = transform(it.draft), connection = ConnectionState.Idle)
        }
    }

    fun save() {
        store.update(_state.value.draft)
        viewModelScope.launch { client.invalidateHost() }
        _state.update { it.copy(savedAt = System.currentTimeMillis()) }
    }

    /** Saves first — the client reads credentials from the store, not from the draft. */
    fun testConnection() {
        val draft = _state.value.draft
        if (!draft.isConfigured) return
        store.update(draft)
        _state.update { it.copy(connection = ConnectionState.Testing) }

        viewModelScope.launch {
            client.invalidateHost()
            val result = client.ping()
            _state.update { current ->
                current.copy(
                    connection = result.fold(
                        onSuccess = { version ->
                            val via = client.currentBaseUrlOrNull() ?: draft.primaryBaseUrl
                            ConnectionState.Connected(via = via, serverVersion = version)
                        },
                        onFailure = { error ->
                            val message = (error as? SubsonicException)?.failure?.message
                                ?: error.message
                                ?: "Connection failed"
                            ConnectionState.Failed(message)
                        },
                    ),
                    savedAt = System.currentTimeMillis(),
                )
            }
        }
    }

    private companion object {
        const val POLL_MS = 4_000L
        const val MAX_POLLS = 165          // ~11 min, just past the server's own cap
    }
}

private fun Long.asFileSize(): String = when {
    this >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f GB", this / (1024.0 * 1024 * 1024))
    this >= 1024L * 1024 -> "${this / (1024 * 1024)} MB"
    this > 0 -> "${this / 1024} KB"
    else -> "0 MB"
}
