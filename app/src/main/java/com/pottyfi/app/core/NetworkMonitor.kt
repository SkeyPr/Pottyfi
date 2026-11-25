package com.pottyfi.app.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.util.Log
import com.pottyfi.shared.subsonic.SubsonicClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drops the cached server address whenever the network changes.
 *
 * The client remembers which address answered (LAN at home, Tailscale away). Without
 * this, walking out of the house — or Tailscale connecting and adding a VPN interface —
 * leaves the old address cached, so the next request has to fail before failover kicks
 * in. Re-resolving on the change means the first request after the switch already goes
 * to the right place.
 */
class NetworkMonitor(
    private val context: Context,
    private val subsonicClient: SubsonicClient,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _networkChanges = MutableStateFlow(0L)

    /**
     * Bumped whenever connectivity changes. Screens observe this to re-fetch, so bringing
     * Tailscale up no longer requires killing and reopening the app.
     */
    val networkChanges: StateFlow<Long> = _networkChanges.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = invalidate("available")
        override fun onLost(network: Network) = invalidate("lost")
    }

    fun start() {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            manager.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        }.onFailure { Log.w(TAG, "Couldn't watch network changes: ${it.message}") }
    }

    private fun invalidate(reason: String) {
        Log.i(TAG, "Network $reason — re-resolving server address")
        scope.launch {
            subsonicClient.invalidateHost()
            // Clearing the cached host is not enough on its own: whatever is on screen
            // already rendered from cache and will happily sit there forever. Tell it to
            // reload too.
            _networkChanges.value = System.currentTimeMillis()
        }
    }

    private companion object {
        const val TAG = "NetworkMonitor"
    }
}
