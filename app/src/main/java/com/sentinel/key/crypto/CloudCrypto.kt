package com.sentinel.key.crypto

import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class VaultBackupPayload(
    val sentinelSecret: String?,
    val wakeLockSecret: String?,
    val updatedAt: Long
)

data class EncryptedVaultEnvelope(
    val ciphertext: String,
    val salt: String,
    val iv: String,
    val iterations: Int,
    val schemaVersion: Int,
    val updatedAt: Long
)

/**
 * Client-side Zero-Knowledge E2EE vault encryption:
 * PBKDF2WithHmacSHA256 (120,000 iterations, 16-byte random salt) -> AES-256-GCM (12-byte random IV).
 */
object CloudCrypto {

    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    const val DEFAULT_ITERATIONS = 120_000
    const val SCHEMA_VERSION = 1
    const val MIN_PASSPHRASE_LENGTH = 6

    private val secureRandom = SecureRandom()

    fun encrypt(payload: VaultBackupPayload, passphrase: String): EncryptedVaultEnvelope {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
            "Recovery passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val passChars = passphrase.toCharArray()
        var derivedKey: ByteArray? = null

        try {
            derivedKey = deriveAesKey(passChars, salt, DEFAULT_ITERATIONS)
            val json = JSONObject().apply {
                put("sentinelSecret", payload.sentinelSecret ?: JSONObject.NULL)
                put("wakeLockSecret", payload.wakeLockSecret ?: JSONObject.NULL)
                put("updatedAt", payload.updatedAt)
            }.toString()

            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            val ciphertext = cipher.doFinal(json.toByteArray(Charsets.UTF_8))

            return EncryptedVaultEnvelope(
                ciphertext = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
                salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                iv = Base64.encodeToString(iv, Base64.NO_WRAP),
                iterations = DEFAULT_ITERATIONS,
                schemaVersion = SCHEMA_VERSION,
                updatedAt = payload.updatedAt
            )
        } finally {
            passChars.fill('\u0000')
            derivedKey?.fill(0)
        }
    }

    fun decrypt(envelope: EncryptedVaultEnvelope, passphrase: String): VaultBackupPayload {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
            "Recovery passphrase must be at least $MIN_PASSPHRASE_LENGTH characters."
        }
        require(envelope.iterations in 50_000..1_000_000) {
            "Unsupported key derivation parameters in cloud backup."
        }

        val salt = Base64.decode(envelope.salt, Base64.NO_WRAP)
        val iv = Base64.decode(envelope.iv, Base64.NO_WRAP)
        val ciphertext = Base64.decode(envelope.ciphertext, Base64.NO_WRAP)
        val passChars = passphrase.toCharArray()
        var derivedKey: ByteArray? = null

        try {
            derivedKey = deriveAesKey(passChars, salt, envelope.iterations)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )

            val plainBytes = try {
                cipher.doFinal(ciphertext)
            } catch (_: AEADBadTagException) {
                throw IllegalArgumentException("Incorrect recovery passphrase or tampered backup.")
            }

            val json = JSONObject(String(plainBytes, Charsets.UTF_8))
            val sentinel = if (json.isNull("sentinelSecret")) null else json.optString("sentinelSecret").takeIf { it.isNotBlank() }
            val wakeLock = if (json.isNull("wakeLockSecret")) null else json.optString("wakeLockSecret").takeIf { it.isNotBlank() }
            val updatedAt = json.optLong("updatedAt", envelope.updatedAt)

            return VaultBackupPayload(
                sentinelSecret = sentinel?.let { TotpEngine.normalizeBase32(it) },
                wakeLockSecret = wakeLock?.let { TotpEngine.normalizeBase32(it) },
                updatedAt = updatedAt
            )
        } finally {
            passChars.fill('\u0000')
            derivedKey?.fill(0)
        }
    }

    private fun deriveAesKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
