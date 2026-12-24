package com.example.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

/**
 * Salted SHA-256 password hashing utility for local Room mode authentication.
 * (Python backend uses bcrypt/Argon2 for production PostgreSQL accounts.)
 */
object PasswordHasher {
    private val random = SecureRandom()

    fun hash(password: String): String {
        val salt = ByteArray(16)
        random.nextBytes(salt)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val digest = computeDigest(salt, password)
        return "$saltB64:$digest"
    }

    fun verify(password: String, stored: String): Boolean {
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = try {
            Base64.decode(parts[0], Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val expected = parts[1]
        val actual = computeDigest(salt, password)
        return MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())
    }

    private fun computeDigest(salt: ByteArray, password: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(salt)
        md.update(password.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(md.digest(), Base64.NO_WRAP)
    }
}
