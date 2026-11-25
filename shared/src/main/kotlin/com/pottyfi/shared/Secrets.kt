package com.pottyfi.shared

/**
 * API keys, handed in by whichever app is running.
 *
 * The clients that need these used to read Android's generated BuildConfig, which is
 * what tied them to one platform. Both apps take the same values from the same
 * local.properties at build time and set them here before anything else runs.
 *
 * Deliberately not persisted and never logged: these are build-time secrets, not
 * user settings.
 */
object Secrets {
    var groqApiKey: String = ""
    var lastFmApiKey: String = ""
    var pottyFiApiToken: String = ""

    val hasGroq: Boolean get() = groqApiKey.isNotBlank()
    val hasLastFm: Boolean get() = lastFmApiKey.isNotBlank()
    val hasPottyFiToken: Boolean get() = pottyFiApiToken.isNotBlank()
}
