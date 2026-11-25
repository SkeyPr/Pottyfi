package com.pottyfi.shared.subsonic

import java.security.MessageDigest
import kotlin.random.Random

/**
 * Subsonic token auth: never send the password. Each request carries a fresh salt
 * and t = md5(password + salt).
 */
object SubsonicAuth {

    const val API_VERSION = "1.16.1"
    const val CLIENT_NAME = "pottyfi"

    private const val SALT_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"

    fun newSalt(length: Int = 10): String =
        buildString(length) {
            repeat(length) { append(SALT_ALPHABET[Random.nextInt(SALT_ALPHABET.length)]) }
        }

    fun token(password: String, salt: String): String = md5(password + salt)

    /**
     * The auth + format params every Subsonic call needs. A new salt per call.
     */
    fun params(username: String, password: String): Map<String, String> {
        val salt = newSalt()
        return mapOf(
            "u" to username,
            "s" to salt,
            "t" to token(password, salt),
            "v" to API_VERSION,
            "c" to CLIENT_NAME,
            "f" to "json",
        )
    }

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            digest.forEach { byte -> append("%02x".format(byte)) }
        }
    }
}
