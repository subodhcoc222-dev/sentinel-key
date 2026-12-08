package com.sentinel.key.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class LocalVaultSnapshot(
    val sentinelSecret: String?,
    val wakeLockSecret: String?,
    val biometricEnabled: Boolean,
    val breakGlassTargetMs: Long,
    val lastCloudSyncAtMs: Long
)

/**
 * Hardware-backed Android Keystore AES-256-GCM vault storing secrets in private SharedPreferences.
 * Uses native Android Keystore APIs directly (zero deprecated/alpha security-crypto dependencies).
 */
class LocalVaultStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadSnapshot(): LocalVaultSnapshot {
        return LocalVaultSnapshot(
            sentinelSecret = readEncryptedString(KEY_SENTINEL_SECRET),
            wakeLockSecret = readEncryptedString(KEY_WAKELOCK_SECRET),
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true),
            breakGlassTargetMs = prefs.getLong(KEY_BREAK_GLASS_TARGET_MS, 0L),
            lastCloudSyncAtMs = prefs.getLong(KEY_LAST_CLOUD_SYNC_MS, 0L)
        )
    }

    @Synchronized
    fun saveSentinelSecret(base32: String?) {
        writeEncryptedString(KEY_SENTINEL_SECRET, base32?.let { TotpEngine.normalizeBase32(it) })
    }

    @Synchronized
    fun saveWakeLockSecret(base32: String?) {
        writeEncryptedString(KEY_WAKELOCK_SECRET, base32?.let { TotpEngine.normalizeBase32(it) })
    }

    @Synchronized
    fun saveBothSecrets(sentinelBase32: String?, wakeLockBase32: String?) {
        val editor = prefs.edit()
        if (sentinelBase32.isNullOrBlank()) {
            editor.remove(KEY_SENTINEL_SECRET)
        } else {
            editor.putString(KEY_SENTINEL_SECRET, encrypt(TotpEngine.normalizeBase32(sentinelBase32)))
        }
        if (wakeLockBase32.isNullOrBlank()) {
            editor.remove(KEY_WAKELOCK_SECRET)
        } else {
            editor.putString(KEY_WAKELOCK_SECRET, encrypt(TotpEngine.normalizeBase32(wakeLockBase32)))
        }
        editor.apply()
    }

    @Synchronized
    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
    }

    @Synchronized
    fun setBreakGlassTargetMs(targetEpochMs: Long) {
        prefs.edit().putLong(KEY_BREAK_GLASS_TARGET_MS, targetEpochMs).apply()
    }

    @Synchronized
    fun clearBreakGlass() {
        prefs.edit().putLong(KEY_BREAK_GLASS_TARGET_MS, 0L).apply()
    }

    @Synchronized
    fun setLastCloudSyncAtMs(epochMs: Long) {
        prefs.edit().putLong(KEY_LAST_CLOUD_SYNC_MS, epochMs).apply()
    }

    private fun readEncryptedString(key: String): String? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            decrypt(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun writeEncryptedString(key: String, plaintext: String?) {
        val editor = prefs.edit()
        if (plaintext.isNullOrBlank()) {
            editor.remove(key)
        } else {
            editor.putString(key, encrypt(plaintext))
        }
        editor.apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decrypt(encoded: String): String {
        val parts = encoded.split(':')
        require(parts.size == 2) { "Corrupted encrypted payload format" }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext)
        return String(plaintext, Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "sentinel_key_vault_aes256_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private const val PREFS_NAME = "sentinel_key_vault_store"
        private const val KEY_SENTINEL_SECRET = "enc_sentinel_secret"
        private const val KEY_WAKELOCK_SECRET = "enc_wakelock_secret"
        private const val KEY_BIOMETRIC_ENABLED = "pref_biometric_enabled"
        private const val KEY_BREAK_GLASS_TARGET_MS = "pref_break_glass_target_ms"
        private const val KEY_LAST_CLOUD_SYNC_MS = "pref_last_cloud_sync_ms"

        const val BREAK_GLASS_DELAY_MS = 86_400_000L     // 24 hours
        const val BREAK_GLASS_WINDOW_MS = 300_000L       // 5 minutes reveal window
    }
}
