package com.pottyfi.desktop.ui.settings

import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.settings.SecretStore
import com.pottyfi.desktop.settings.ServerSettings
import com.pottyfi.shared.data.pi.DriveStatus
import com.pottyfi.shared.subsonic.SubsonicException
import kotlinx.coroutines.CoroutineScope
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
    /** Non-null when the password cannot be persisted, with the reason to show. */
    val secretWarning: String? = null,
    val drive: DriveStatus? = null,
    val driveBusy: Boolean = false,
    /** Result of the last reset this screen asked for, cleared when a new one starts. */
    val driveMessage: String? = null,
) {
    val canTest: Boolean get() = draft.isConfigured && connection !is ConnectionState.Testing
}

/**
 * The settings screen's state, minus Android.
 *
 * The phone's version is a ViewModel; there is no equivalent on the desktop, so this is
 * a plain holder owned by the composition and handed the window's scope. The logic is
 * otherwise the same, and deliberately so - test is still save-then-ping, because the
 * client reads credentials from the store rather than from the draft.
 */
class SettingsModel(private val scope: CoroutineScope) {

    private val store = DesktopServices.settings
    private val client = DesktopServices.subsonic
    private val pi = DesktopServices.pottyFiApi

    private val _state = MutableStateFlow(
        SettingsUiState(
            draft = store.settings.value,
            // Surfaced up front rather than after a failed save: if DPAPI is missing,
            // the user should know before typing a password that will not be kept.
            secretWarning = if (SecretStore.isAvailable) null else SecretStore.unavailableReason(),
        )
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        refreshDrive()
    }

    fun refreshDrive() {
        scope.launch {
            // A failure here stays silent on purpose: the drive card only appears once
            // something is known, and an unreachable Pi is already reported by the
            // connection card above it.
            pi.drive().onSuccess { status ->
                _state.update { it.copy(drive = status, driveBusy = status.reset.running) }
            }
        }
    }

    /**
     * Ask the Pi to recover the drive, then watch until it finishes.
     *
     * The POST returns immediately because a full recovery ends in a USB power cycle
     * and a spin-up from stopped, so progress is polled - which also keeps the card
     * honest if the drive comes back by some other route meanwhile.
     */
    fun resetDrive() {
        if (_state.value.driveBusy) return
        _state.update { it.copy(driveBusy = true, driveMessage = null) }

        scope.launch {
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

            // Bounded: the server's own cap is ten minutes, so stop a little past it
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
                it.copy(
                    driveBusy = false,
                    driveMessage = "Still working after ${MAX_POLLS * POLL_MS / 60_000} min — check the log",
                )
            }
        }
    }

    fun setAutoRadio(enabled: Boolean) {
        edit { it.copy(autoRadio = enabled) }
        save()
    }

    fun edit(transform: (ServerSettings) -> ServerSettings) {
        _state.update {
            // Any edit invalidates a previous "Connected" - it may no longer be true.
            it.copy(draft = transform(it.draft), connection = ConnectionState.Idle)
        }
    }

    fun save() {
        store.update(_state.value.draft)
        scope.launch { client.invalidateHost() }
        _state.update {
            it.copy(
                savedAt = System.currentTimeMillis(),
                secretWarning = warningAfterSave(),
            )
        }
    }

    /** Saves first - the client reads credentials from the store, not from the draft. */
    fun testConnection() {
        val draft = _state.value.draft
        if (!draft.isConfigured) return
        store.update(draft)
        _state.update { it.copy(connection = ConnectionState.Testing, secretWarning = warningAfterSave()) }

        scope.launch {
            client.invalidateHost()
            val result = client.ping()
            _state.update { current ->
                current.copy(
                    connection = result.fold(
                        onSuccess = { version ->
                            val via = client.currentBaseUrlOrNull()
                                ?: draft.candidateBaseUrls.firstOrNull().orEmpty()
                            ConnectionState.Connected(via = via, serverVersion = version)
                        },
                        onFailure = { error ->
                            ConnectionState.Failed(
                                (error as? SubsonicException)?.failure?.message
                                    ?: error.message
                                    ?: "Connection failed"
                            )
                        },
                    ),
                    savedAt = System.currentTimeMillis(),
                )
            }
        }
    }

    /**
     * Why the password is not on disk, if it is not.
     *
     * Two different situations read the same to a user staring at a filled-in field, so
     * they are told apart: DPAPI missing entirely, versus a seal that failed this time.
     */
    private fun warningAfterSave(): String? = when {
        !SecretStore.isAvailable -> SecretStore.unavailableReason()
        store.passwordNotSaved -> "Couldn't encrypt the password, so it wasn't saved. You'll need to enter it again next launch."
        else -> null
    }

    private companion object {
        const val POLL_MS = 4_000L
        const val MAX_POLLS = 165          // ~11 min, just past the server's own cap
    }
}
