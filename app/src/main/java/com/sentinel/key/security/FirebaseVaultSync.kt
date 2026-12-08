package com.sentinel.key.security

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.sentinel.key.crypto.CloudCrypto
import com.sentinel.key.crypto.EncryptedVaultEnvelope
import com.sentinel.key.crypto.VaultBackupPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Zero-Knowledge E2EE Cloud Backup & Restore via Firebase Auth (Credential Manager) + Firestore.
 * Gracefully degrades to offline-only mode if app/google-services.json was not provisioned.
 */
class FirebaseVaultSync(private val appContext: Context) {

    fun isCloudConfigured(): Boolean {
        return getWebClientId() != null && ensureFirebaseInitialized()
    }

    fun currentUserEmail(): String? {
        if (!isCloudConfigured()) return null
        return try {
            FirebaseAuth.getInstance().currentUser?.email
        } catch (_: Exception) {
            null
        }
    }

    fun signOut() {
        if (!isCloudConfigured()) return
        try {
            FirebaseAuth.getInstance().signOut()
        } catch (_: Exception) {
            // Ignore when uninitialized
        }
    }

    /**
     * Launches AndroidX Credential Manager Google Sign-In using an Activity context.
     */
    suspend fun signInWithGoogle(activityContext: Context): Result<String> {
        val webClientId = getWebClientId()
            ?: return Result.failure(
                IllegalStateException("Cloud backup is not configured (missing app/google-services.json).")
            )

        if (!ensureFirebaseInitialized()) {
            return Result.failure(
                IllegalStateException("Firebase initialization failed. Check google-services.json.")
            )
        }

        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()

            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val credentialManager = CredentialManager.create(activityContext)
            val response = credentialManager.getCredential(
                request = request,
                context = activityContext
            )

            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return Result.failure(IllegalStateException("Unexpected credential type returned."))
            }

            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = FirebaseAuth.getInstance().signInWithCredential(firebaseCredential).await()
            val email = authResult.user?.email ?: googleIdTokenCredential.id
            Result.success(email)
        } catch (_: GetCredentialCancellationException) {
            Result.failure(IllegalStateException("Google Sign-In cancelled."))
        } catch (_: NoCredentialException) {
            Result.failure(IllegalStateException("No Google account available on this device."))
        } catch (e: GetCredentialException) {
            Result.failure(IllegalStateException(e.message ?: "Google Sign-In failed."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Authentication failed."))
        }
    }

    /**
     * Encrypts secrets locally with PBKDF2-SHA256 + AES-256-GCM and uploads ciphertext only to vaults/{uid}.
     */
    suspend fun uploadEncryptedBackup(
        sentinelSecret: String?,
        wakeLockSecret: String?,
        passphrase: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!isCloudConfigured()) {
            return@withContext Result.failure(
                IllegalStateException("Cloud backup requires app/google-services.json.")
            )
        }
        val user = FirebaseAuth.getInstance().currentUser
            ?: return@withContext Result.failure(IllegalStateException("Sign in with Google first."))

        if (sentinelSecret.isNullOrBlank() && wakeLockSecret.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Provision at least one key before backing up."))
        }

        try {
            val now = System.currentTimeMillis()
            val payload = VaultBackupPayload(
                sentinelSecret = sentinelSecret,
                wakeLockSecret = wakeLockSecret,
                updatedAt = now
            )
            val envelope = CloudCrypto.encrypt(payload, passphrase)

            val documentData = hashMapOf(
                "ciphertext" to envelope.ciphertext,
                "salt" to envelope.salt,
                "iv" to envelope.iv,
                "iterations" to envelope.iterations,
                "schemaVersion" to envelope.schemaVersion,
                "updatedAt" to envelope.updatedAt
            )

            FirebaseFirestore.getInstance()
                .collection(COLLECTION_VAULTS)
                .document(user.uid)
                .set(documentData)
                .await()

            Result.success(now)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Cloud upload failed."))
        }
    }

    /**
     * Downloads ciphertext from vaults/{uid} and decrypts locally using the recovery passphrase.
     */
    suspend fun restoreEncryptedBackup(passphrase: String): Result<VaultBackupPayload> =
        withContext(Dispatchers.IO) {
            if (!isCloudConfigured()) {
                return@withContext Result.failure(
                    IllegalStateException("Cloud restore requires app/google-services.json.")
                )
            }
            val user = FirebaseAuth.getInstance().currentUser
                ?: return@withContext Result.failure(IllegalStateException("Sign in with Google first."))

            try {
                val snapshot = FirebaseFirestore.getInstance()
                    .collection(COLLECTION_VAULTS)
                    .document(user.uid)
                    .get()
                    .await()

                if (!snapshot.exists()) {
                    return@withContext Result.failure(
                        IllegalStateException("No encrypted vault backup found for this Google account.")
                    )
                }

                val ciphertext = snapshot.getString("ciphertext")
                    ?: return@withContext Result.failure(IllegalStateException("Backup missing ciphertext."))
                val salt = snapshot.getString("salt")
                    ?: return@withContext Result.failure(IllegalStateException("Backup missing salt."))
                val iv = snapshot.getString("iv")
                    ?: return@withContext Result.failure(IllegalStateException("Backup missing IV."))
                val iterations = snapshot.getLong("iterations")?.toInt() ?: CloudCrypto.DEFAULT_ITERATIONS
                val schemaVersion = snapshot.getLong("schemaVersion")?.toInt() ?: CloudCrypto.SCHEMA_VERSION
                val updatedAt = snapshot.getLong("updatedAt") ?: 0L

                val envelope = EncryptedVaultEnvelope(
                    ciphertext = ciphertext,
                    salt = salt,
                    iv = iv,
                    iterations = iterations,
                    schemaVersion = schemaVersion,
                    updatedAt = updatedAt
                )

                val decrypted = CloudCrypto.decrypt(envelope, passphrase)
                Result.success(decrypted)
            } catch (e: Exception) {
                Result.failure(IllegalStateException(e.message ?: "Cloud restore failed."))
            }
        }

    private fun ensureFirebaseInitialized(): Boolean {
        return try {
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                true
            } else {
                FirebaseApp.initializeApp(appContext) != null
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun getWebClientId(): String? {
        val resId = appContext.resources.getIdentifier(
            "default_web_client_id",
            "string",
            appContext.packageName
        )
        if (resId == 0) return null
        return appContext.getString(resId).takeIf { it.isNotBlank() }
    }

    companion object {
        private const val COLLECTION_VAULTS = "vaults"
    }
}
