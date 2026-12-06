package com.example.dsatracker.data.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PasswordHashResult(
    val hashHex: String,
    val saltHex: String,
)

/**
 * Local credential hashing using per-user random salt and PBKDF2-HMAC-SHA256.
 * Never persists plaintext passwords in SQLite or preferences.
 */
object PasswordHasher {

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val SALT_BYTES = 16
    private const val KEY_LENGTH_BITS = 256
    private const val ITERATIONS = 100_000

    private val secureRandom = SecureRandom()

    /**
     * Converts a validated ISO-8601 date (yyyy-MM-dd) into the default DDMMYYYY password format.
     */
    fun defaultPasswordFromDobIso(isoDate: String): String {
        val parts = isoDate.trim().split("-")
        require(parts.size == 3) { "Invalid ISO date format." }
        val year = parts[0]
        val month = parts[1]
        val day = parts[2]
        return "$day$month$year"
    }

    fun hashPassword(password: String): PasswordHashResult {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = deriveKey(password.toCharArray(), salt)
        return PasswordHashResult(
            hashHex = derived.toHexString(),
            saltHex = salt.toHexString(),
        )
    }

    fun verifyPassword(
        password: String,
        expectedHashHex: String,
        saltHex: String,
    ): Boolean {
        if (expectedHashHex.isBlank() || saltHex.isBlank()) return false
        val salt = saltHex.hexToByteArrayOrNull() ?: return false
        val expectedHash = expectedHashHex.hexToByteArrayOrNull() ?: return false
        val candidateHash = deriveKey(password.toCharArray(), salt)
        return MessageDigest.isEqual(candidateHash, expectedHash)
    }

    private fun deriveKey(passwordChars: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passwordChars, salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            passwordChars.fill('\u0000')
        }
    }

    private fun ByteArray.toHexString(): String {
        val builder = StringBuilder(size * 2)
        for (byte in this) {
            val unsigned = byte.toInt() and 0xFF
            builder.append(HEX_CHARS[unsigned ushr 4])
            builder.append(HEX_CHARS[unsigned and 0x0F])
        }
        return builder.toString()
    }

    private fun String.hexToByteArrayOrNull(): ByteArray? {
        if (length % 2 != 0) return null
        val result = ByteArray(length / 2)
        for (i in result.indices) {
            val high = Character.digit(this[i * 2], 16)
            val low = Character.digit(this[i * 2 + 1], 16)
            if (high == -1 || low == -1) return null
            result[i] = ((high shl 4) or low).toByte()
        }
        return result
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
