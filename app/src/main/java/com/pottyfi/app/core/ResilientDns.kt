package com.pottyfi.app.core

import android.util.Log
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * DNS that keeps working while Tailscale is on.
 *
 * Tailscale installs itself as the system resolver so it can serve MagicDNS names. When
 * its upstream is slow or unreachable, ordinary internet lookups — api.groq.com,
 * ws.audioscrobbler.com — fail outright with "Unable to resolve host", even though the
 * connection itself is fine. The Pi is reached by raw IP so it is unaffected, which is
 * why music keeps playing while the assistant dies.
 *
 * So: try the system resolver first (fast, correct, handles any local/MagicDNS names),
 * and fall back to DNS-over-HTTPS only when it fails. DoH talks to Cloudflare over
 * plain HTTPS to a hardcoded IP, so it needs no working DNS to bootstrap itself.
 */
class ResilientDns(bootstrapClient: OkHttpClient) : Dns {

    private val doh: DnsOverHttps by lazy {
        DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            // Bootstrap addresses: without these, resolving cloudflare-dns.com would
            // itself need the resolver that is currently broken.
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1"),
            )
            .includeIPv6(false)
            .build()
    }

    override fun lookup(hostname: String): List<InetAddress> {
        try {
            val system = Dns.SYSTEM.lookup(hostname)
            if (system.isNotEmpty()) return system
        } catch (e: UnknownHostException) {
            Log.w(TAG, "System DNS failed for $hostname, trying DNS-over-HTTPS: ${e.message}")
        }

        return try {
            doh.lookup(hostname).also {
                Log.i(TAG, "Resolved $hostname via DNS-over-HTTPS (system resolver failed)")
            }
        } catch (e: Exception) {
            // Surface the original failure shape so callers still see a normal DNS error.
            throw UnknownHostException("Could not resolve $hostname via system DNS or DoH: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "ResilientDns"
    }
}
