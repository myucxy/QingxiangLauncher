package com.qingxiang.launcher.data.prefs

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Salted PBKDF2-HMAC-SHA256 hashing for guardian PIN and recovery passphrase.
 * Pure JVM implementation for deterministic unit testing and offline security.
 */
object PinSecurityHelper {
    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    data class HashedSecret(
        val hashBase64: String,
        val saltBase64: String
    )

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length == 6 && pin.all { it.isDigit() }
    }

    fun isValidRecoveryCode(code: String): Boolean {
        val trimmed = code.trim()
        return trimmed.length in 4..32
    }

    fun hashSecret(secret: String, random: SecureRandom = SecureRandom()): HashedSecret {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        val derived = deriveKey(secret.trim(), salt)
        return HashedSecret(
            hashBase64 = Base64.getEncoder().encodeToString(derived),
            saltBase64 = Base64.getEncoder().encodeToString(salt)
        )
    }

    fun verifySecret(candidate: String, expectedHashBase64: String, saltBase64: String): Boolean {
        if (expectedHashBase64.isBlank() || saltBase64.isBlank()) return false
        return try {
            val salt = Base64.getDecoder().decode(saltBase64)
            val expected = Base64.getDecoder().decode(expectedHashBase64)
            val actual = deriveKey(candidate.trim(), salt)
            MessageDigest.isEqual(actual, expected)
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun deriveKey(secret: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
