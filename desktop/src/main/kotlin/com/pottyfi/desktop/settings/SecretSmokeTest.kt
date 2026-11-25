package com.pottyfi.desktop.settings

import java.io.File

/**
 * Proves the password is encrypted by the OS and never written in the clear.
 *
 * Run: gradlew :desktop:secretSmoke
 *
 * The claim being tested is not "we called an encryption function" - it is that the
 * bytes on disk do not contain the password, and that a round trip through a real file
 * gives it back. Those are the two things a plaintext fallback would break.
 */
fun main() {
    var failures = 0
    fun check(name: String, ok: Boolean, detail: String = "") {
        if (!ok) failures++
        println("  %-52s %s%s".format(name, if (ok) "ok" else "FAIL", detail.let { if (it.isEmpty()) "" else "  ($it)" }))
    }

    println("  DPAPI available: ${SecretStore.isAvailable}\n")
    check("DPAPI is available on this machine", SecretStore.isAvailable)
    if (!SecretStore.isAvailable) {
        println("\n  cannot test further without DPAPI")
        kotlin.system.exitProcess(1)
    }

    val secret = "hunter2-" + System.nanoTime()

    val sealed = SecretStore.seal(secret)
    check("seal returns something", sealed != null)
    check("sealed text does not contain the password", sealed?.contains(secret) == false)
    check("unseal returns the original", SecretStore.unseal(sealed!!) == secret)
    check("sealing twice gives different blobs", SecretStore.seal(secret) != sealed,
        "DPAPI salts each call")

    // The real test: write through the settings file and read the bytes back.
    val appData = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "PottyFi")
    val file = File(appData, "settings.properties")
    val backup = if (file.exists()) file.readBytes() else null

    try {
        val store = DesktopSettings()
        store.update(
            ServerSettings(
                primaryHost = "pottyfi.local",
                username = "smoke-test-user",
                password = secret,
            )
        )
        check("settings file was written", file.exists())

        val onDisk = file.readText()
        check("file does NOT contain the password", !onDisk.contains(secret),
            "this is the whole point")
        check("file does contain a sealed blob", onDisk.contains("password.dpapi"))

        val reloaded = DesktopSettings().settings.value
        check("password survives a reload", reloaded.password == secret)
        check("host survives a reload", reloaded.primaryHost == "pottyfi.local")
    } finally {
        // Leave the user's real settings exactly as they were.
        if (backup != null) file.writeBytes(backup) else file.delete()
        println("\n  restored the previous settings file")
    }

    println(if (failures == 0) "\n  PASS - password is OS-encrypted and never on disk in the clear"
            else "\n  FAILURES: $failures")
    kotlin.system.exitProcess(if (failures == 0) 0 else 1)
}
