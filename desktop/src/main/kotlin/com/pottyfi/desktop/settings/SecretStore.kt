package com.pottyfi.desktop.settings

import com.sun.jna.platform.win32.Crypt32Util
import java.util.Base64

/**
 * The Navidrome password, encrypted by Windows rather than by us.
 *
 * The Android app keeps it in EncryptedSharedPreferences, which is backed by the
 * Android keystore. The desktop equivalent is DPAPI: CryptProtectData encrypts against
 * the logged-in Windows account, so the stored blob is useless to another user on the
 * machine and useless on any other machine. We never choose a key, never store one, and
 * never write the password in a form we could read back ourselves.
 *
 * The deliberate decision here is [isAvailable]. If DPAPI cannot be reached - a
 * non-Windows JVM, a stripped runtime, a JNA load failure - this refuses to store the
 * password at all rather than quietly falling back to a plaintext file. A silent
 * downgrade from "encrypted by the OS" to "sitting in AppData in the clear" is exactly
 * the kind of thing nobody notices until it matters.
 */
object SecretStore {

    /** True when the OS can encrypt for us. False means secrets must not be persisted. */
    val isAvailable: Boolean by lazy {
        runCatching {
            // A real round trip, not an OS-name check: the only answer that matters is
            // whether this JVM can actually call DPAPI right now.
            val probe = "pottyfi-probe".toByteArray(Charsets.UTF_8)
            val sealed = Crypt32Util.cryptProtectData(probe)
            Crypt32Util.cryptUnprotectData(sealed).contentEquals(probe)
        }.getOrDefault(false)
    }

    /** Encrypt for storage, or null if the OS cannot do it. */
    fun seal(plaintext: String): String? {
        if (plaintext.isEmpty()) return ""
        if (!isAvailable) return null
        return runCatching {
            val sealed = Crypt32Util.cryptProtectData(plaintext.toByteArray(Charsets.UTF_8))
            Base64.getEncoder().encodeToString(sealed)
        }.getOrNull()
    }

    /**
     * Decrypt what [seal] produced.
     *
     * Returns null when the blob cannot be read, which is normal rather than
     * exceptional: it is what happens to a settings file copied from another machine or
     * another Windows account. The caller should treat it as "no password saved" and
     * ask again, not as corruption.
     */
    fun unseal(stored: String): String? {
        if (stored.isEmpty()) return ""
        if (!isAvailable) return null
        return runCatching {
            val raw = Base64.getDecoder().decode(stored)
            String(Crypt32Util.cryptUnprotectData(raw), Charsets.UTF_8)
        }.getOrNull()
    }

    /** Why secrets cannot be stored, for showing in settings. */
    fun unavailableReason(): String =
        "Windows could not encrypt the password (DPAPI unavailable), so it will not be " +
            "saved. You will need to enter it each time."
}
