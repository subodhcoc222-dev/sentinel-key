package com.sentinel.key.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sentinel.key.crypto.LocalVaultStore
import com.sentinel.key.crypto.TotpEngine
import com.sentinel.key.proximity.BleProximityState
import com.sentinel.key.proximity.Esp32ProximityChecker
import com.sentinel.key.proximity.Esp32Status
import com.sentinel.key.proximity.WakeLockBleScanner
import com.sentinel.key.security.FirebaseVaultSync
import com.sentinel.key.security.SystemGuard
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class VaultSlot {
    SENTINEL,
    WAKELOCK
}

sealed interface BreakGlassStatus {
    data object Idle : BreakGlassStatus
    data class CountingDown(val remainingSeconds: Long) : BreakGlassStatus
    data class ActiveWindow(val remainingSeconds: Int) : BreakGlassStatus
}

data class SentinelUiState(
    // Entry gate & integrity
    val biometricEnabled: Boolean = true,
    val biometricHardwareAvailable: Boolean = false,
    val isAppUnlocked: Boolean = false,
    val autoTimeEnabled: Boolean = true,

    // Shared 30-second RFC-6238 cadence
    val totpRemainingSeconds: Int = 30,
    val totpProgress: Float = 1f,

    // Card 1 — SENTINEL DESK VAULT (ESP32 Direct LAN)
    val hasSentinelSecret: Boolean = false,
    val espStatus: Esp32Status = Esp32Status(),
    val sentinelCode: String? = null,

    // Card 2 — WAKELOCK MASTER KEY (Direct BLE + 5s Shutter + 24h Break-Glass)
    val hasWakeLockSecret: Boolean = false,
    val bleState: BleProximityState = BleProximityState(),
    val bleVerified: Boolean = false,
    val wakeLockRevealRemainingSec: Int = 0,
    val breakGlassStatus: BreakGlassStatus = BreakGlassStatus.Idle,
    val wakeLockCode: String? = null,

    // Zero-Knowledge Cloud Backup
    val isCloudConfigured: Boolean = false,
    val cloudEmail: String? = null,
    val lastCloudSyncAtMs: Long = 0L,
    val cloudBusy: Boolean = false,
    val cloudMessage: String? = null,
    val cloudError: String? = null,

    // Transient HUD status notice
    val statusMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val vaultStore = LocalVaultStore(appContext)
    private val cloudSync = FirebaseVaultSync(appContext)
    private val esp32Checker = Esp32ProximityChecker()
    private val bleScanner = WakeLockBleScanner(appContext)

    private var sentinelSecret: String? = null
    private var wakeLockSecret: String? = null
    private var breakGlassTargetMs: Long = 0L
    private var wakeLockRevealUntilMs: Long = 0L

    private var foregroundLoopJob: Job? = null
    private var lastAutoTimeCheckMs: Long = 0L
    private var isForeground: Boolean = false

    private val _uiState = MutableStateFlow(SentinelUiState())
    val uiState: StateFlow<SentinelUiState> = _uiState.asStateFlow()

    init {
        loadFromVault()
        observeProximityStreams()
    }

    private fun loadFromVault() {
        val snapshot = vaultStore.loadSnapshot()
        sentinelSecret = snapshot.sentinelSecret
        wakeLockSecret = snapshot.wakeLockSecret
        breakGlassTargetMs = snapshot.breakGlassTargetMs
        bleScanner.setWakeLockSecretBase32(wakeLockSecret)

        val bioAvailable = SystemGuard.canUseBiometricOrCredential(appContext)
        val shouldStartUnlocked = !snapshot.biometricEnabled || !bioAvailable
        val autoTime = SystemGuard.isAutoTimeEnabled(appContext)

        _uiState.update { current ->
            current.copy(
                biometricEnabled = snapshot.biometricEnabled,
                biometricHardwareAvailable = bioAvailable,
                isAppUnlocked = if (current.isAppUnlocked) true else shouldStartUnlocked,
                autoTimeEnabled = autoTime,
                hasSentinelSecret = !sentinelSecret.isNullOrBlank(),
                hasWakeLockSecret = !wakeLockSecret.isNullOrBlank(),
                isCloudConfigured = cloudSync.isCloudConfigured(),
                cloudEmail = cloudSync.currentUserEmail(),
                lastCloudSyncAtMs = snapshot.lastCloudSyncAtMs
            )
        }
        recomputeDynamicState(forceAutoTimeCheck = true)
    }

    private fun observeProximityStreams() {
        viewModelScope.launch {
            esp32Checker.status.collect { esp ->
                _uiState.update { it.copy(espStatus = esp) }
                recomputeDynamicState(forceAutoTimeCheck = false)
            }
        }
        viewModelScope.launch {
            bleScanner.state.collect { ble ->
                _uiState.update { it.copy(bleState = ble) }
                recomputeDynamicState(forceAutoTimeCheck = false)
            }
        }
    }

    fun onAppResume() {
        isForeground = true
        recomputeDynamicState(forceAutoTimeCheck = true)

        esp32Checker.startPolling()
        bleScanner.refreshHardwareStatus()
        bleScanner.startScanning()

        startForegroundTicker()
    }

    fun onAppPause() {
        isForeground = false
        foregroundLoopJob?.cancel()
        foregroundLoopJob = null

        // Stop all radios & polling immediately when backgrounded
        esp32Checker.stopPolling()
        bleScanner.stopScanning()

        // Always re-mask Card 2 shutter when app leaves foreground
        wakeLockRevealUntilMs = 0L
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    fun refreshBleStatus() {
        bleScanner.refreshHardwareStatus()
        if (isForeground) {
            bleScanner.startScanning()
        }
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    private fun startForegroundTicker() {
        if (foregroundLoopJob?.isActive == true) return
        foregroundLoopJob = viewModelScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                val checkSystem = (now - lastAutoTimeCheckMs) >= AUTO_TIME_POLL_MS
                if (checkSystem) {
                    bleScanner.refreshHardwareStatus()
                    if (SystemGuard.hasBleScanPermission(appContext) &&
                        SystemGuard.isBluetoothEnabled(appContext) &&
                        !_uiState.value.bleState.isScanning
                    ) {
                        bleScanner.startScanning()
                    }
                }
                recomputeDynamicState(forceAutoTimeCheck = checkSystem)
                delay(TICK_INTERVAL_MS)
            }
        }
    }

    private fun recomputeDynamicState(forceAutoTimeCheck: Boolean) {
        val nowMs = System.currentTimeMillis()
        val autoTime = if (forceAutoTimeCheck) {
            lastAutoTimeCheckMs = nowMs
            SystemGuard.isAutoTimeEnabled(appContext)
        } else {
            _uiState.value.autoTimeEnabled
        }

        val current = _uiState.value
        val remSec = TotpEngine.remainingSeconds(nowMs)
        val msInPeriod = Math.floorMod(nowMs, 30_000L)
        val progress = ((30_000L - msInPeriod).toFloat() / 30_000f).coerceIn(0f, 1f)

        // Card 1 — SENTINEL DESK VAULT unlock rule
        val sentinelUnlocked = current.isAppUnlocked &&
            autoTime &&
            !sentinelSecret.isNullOrBlank() &&
            current.espStatus.reachable &&
            current.espStatus.hwGate == 1

        val sentinelCode = if (sentinelUnlocked) {
            safeGenerateCode(sentinelSecret!!, nowMs)
        } else {
            null
        }

        // Card 2 — WakeLock BLE proximity verification
        val ble = current.bleState
        val bleVerified = !wakeLockSecret.isNullOrBlank() &&
            ble.hasPermission &&
            ble.bluetoothEnabled &&
            ble.lastValidBleSeenMs > 0L &&
            (nowMs - ble.lastValidBleSeenMs) <= WakeLockBleScanner.PROXIMITY_VALID_WINDOW_MS

        // If BLE proximity drops or auto-time fails, immediately close the 30s reveal shutter
        if (!bleVerified || !autoTime) {
            wakeLockRevealUntilMs = 0L
        }

        val revealRemMs = (wakeLockRevealUntilMs - nowMs).coerceAtLeast(0L)
        val revealRemSec = if (revealRemMs > 0L) ((revealRemMs + 999L) / 1000L).toInt() else 0

        // Card 2 — 24-Hour Break-Glass state machine
        val breakGlassStatus = evaluateBreakGlass(nowMs)

        val wakeLockUnlocked = current.isAppUnlocked &&
            autoTime &&
            !wakeLockSecret.isNullOrBlank() &&
            (
                (bleVerified && revealRemSec > 0) ||
                    breakGlassStatus is BreakGlassStatus.ActiveWindow
                )

        val wakeLockCode = if (wakeLockUnlocked) {
            safeGenerateCode(wakeLockSecret!!, nowMs)
        } else {
            null
        }

        _uiState.update { state ->
            state.copy(
                autoTimeEnabled = autoTime,
                totpRemainingSeconds = remSec,
                totpProgress = progress,
                hasSentinelSecret = !sentinelSecret.isNullOrBlank(),
                hasWakeLockSecret = !wakeLockSecret.isNullOrBlank(),
                sentinelCode = sentinelCode,
                bleVerified = bleVerified,
                wakeLockRevealRemainingSec = revealRemSec,
                breakGlassStatus = breakGlassStatus,
                wakeLockCode = wakeLockCode
            )
        }
    }

    private fun evaluateBreakGlass(nowMs: Long): BreakGlassStatus {
        val target = breakGlassTargetMs
        if (target <= 0L) return BreakGlassStatus.Idle

        if (nowMs < target) {
            val remSec = ((target - nowMs) + 999L) / 1000L
            return BreakGlassStatus.CountingDown(remSec)
        }

        val windowEnd = target + LocalVaultStore.BREAK_GLASS_WINDOW_MS
        if (nowMs < windowEnd) {
            val remSec = (((windowEnd - nowMs) + 999L) / 1000L).toInt()
            return BreakGlassStatus.ActiveWindow(remSec)
        }

        // 5-minute emergency reveal window expired -> auto-lock and clear timer
        breakGlassTargetMs = 0L
        vaultStore.clearBreakGlass()
        return BreakGlassStatus.Idle
    }

    private fun safeGenerateCode(base32Secret: String, epochMs: Long): String? {
        return try {
            TotpEngine.generateCodeFromBase32(base32Secret, epochMs)
        } catch (_: Exception) {
            null
        }
    }

    // --- App Gate & Security Preferences ---

    fun unlockApp() {
        _uiState.update { it.copy(isAppUnlocked = true) }
        recomputeDynamicState(forceAutoTimeCheck = true)
    }

    fun setBiometricEnabled(enabled: Boolean) {
        vaultStore.setBiometricEnabled(enabled)
        _uiState.update {
            it.copy(
                biometricEnabled = enabled,
                statusMessage = if (enabled) "Biometric entry gate enabled." else "Biometric entry gate disabled."
            )
        }
    }

    // --- Key Provisioning (QR or Manual Base32) ---

    fun provisionSecret(slot: VaultSlot, rawInput: String): Result<Unit> {
        val trimmed = rawInput.trim()
        val normalizedSecret = if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
            val parsed = TotpEngine.parseOtpAuthUri(trimmed)
                ?: return Result.failure(
                    IllegalArgumentException("Invalid otpauth:// TOTP URI. Expected SHA1, 6 digits, 30s period, 20-byte secret.")
                )
            parsed.secretBase32
        } else {
            val cleaned = TotpEngine.normalizeBase32(trimmed)
            if (!TotpEngine.isValid20ByteSecret(cleaned)) {
                return Result.failure(
                    IllegalArgumentException("Secret must be a valid 32-character RFC-4648 Base32 string (20 bytes).")
                )
            }
            cleaned
        }

        when (slot) {
            VaultSlot.SENTINEL -> {
                sentinelSecret = normalizedSecret
                vaultStore.saveSentinelSecret(normalizedSecret)
            }
            VaultSlot.WAKELOCK -> {
                wakeLockSecret = normalizedSecret
                vaultStore.saveWakeLockSecret(normalizedSecret)
                bleScanner.setWakeLockSecretBase32(normalizedSecret)
                wakeLockRevealUntilMs = 0L
                breakGlassTargetMs = 0L
                vaultStore.clearBreakGlass()
            }
        }

        _uiState.update {
            it.copy(
                statusMessage = when (slot) {
                    VaultSlot.SENTINEL -> "SENTINEL Desk Vault key sealed in Android Keystore."
                    VaultSlot.WAKELOCK -> "WakeLock Master Key sealed in Android Keystore."
                }
            )
        }
        recomputeDynamicState(forceAutoTimeCheck = false)
        return Result.success(Unit)
    }

    fun deleteSecret(slot: VaultSlot) {
        when (slot) {
            VaultSlot.SENTINEL -> {
                sentinelSecret = null
                vaultStore.saveSentinelSecret(null)
            }
            VaultSlot.WAKELOCK -> {
                wakeLockSecret = null
                vaultStore.saveWakeLockSecret(null)
                bleScanner.setWakeLockSecretBase32(null)
                wakeLockRevealUntilMs = 0L
                breakGlassTargetMs = 0L
                vaultStore.clearBreakGlass()
            }
        }
        _uiState.update {
            it.copy(
                statusMessage = when (slot) {
                    VaultSlot.SENTINEL -> "SENTINEL Desk Vault key wiped."
                    VaultSlot.WAKELOCK -> "WakeLock Master Key wiped."
                }
            )
        }
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    // --- Card 2 Shutter & 24h Break-Glass Controls ---

    fun onWakeLockHoldComplete() {
        val state = _uiState.value
        if (!state.autoTimeEnabled || !state.bleVerified || wakeLockSecret.isNullOrBlank()) return
        wakeLockRevealUntilMs = System.currentTimeMillis() + SHUTTER_REVEAL_MS
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    fun lockWakeLockImmediately() {
        wakeLockRevealUntilMs = 0L
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    fun startBreakGlassCountdown() {
        if (wakeLockSecret.isNullOrBlank()) return
        val target = System.currentTimeMillis() + LocalVaultStore.BREAK_GLASS_DELAY_MS
        breakGlassTargetMs = target
        vaultStore.setBreakGlassTargetMs(target)
        _uiState.update {
            it.copy(statusMessage = "24-hour Break-Glass countdown armed. Cancelable anytime.")
        }
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    fun cancelBreakGlass() {
        breakGlassTargetMs = 0L
        vaultStore.clearBreakGlass()
        _uiState.update {
            it.copy(statusMessage = "24-hour Break-Glass countdown cancelled.")
        }
        recomputeDynamicState(forceAutoTimeCheck = false)
    }

    // --- Zero-Knowledge E2EE Cloud Backup / Restore ---

    fun signInCloud(activityContext: Context) {
        viewModelScope.launch {
            _uiState.update { it.copy(cloudBusy = true, cloudError = null, cloudMessage = null) }
            val result = cloudSync.signInWithGoogle(activityContext)
            result.fold(
                onSuccess = { email ->
                    _uiState.update {
                        it.copy(
                            cloudBusy = false,
                            cloudEmail = email,
                            cloudMessage = "Signed in as $email"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            cloudBusy = false,
                            cloudError = err.message ?: "Google Sign-In failed."
                        )
                    }
                }
            )
        }
    }

    fun signOutCloud() {
        cloudSync.signOut()
        _uiState.update {
            it.copy(
                cloudEmail = null,
                cloudMessage = "Signed out of Google Cloud Vault.",
                cloudError = null
            )
        }
    }

    fun backupToCloud(passphrase: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(cloudBusy = true, cloudError = null, cloudMessage = null) }
            val result = cloudSync.uploadEncryptedBackup(
                sentinelSecret = sentinelSecret,
                wakeLockSecret = wakeLockSecret,
                passphrase = passphrase
            )
            result.fold(
                onSuccess = { syncedAt ->
                    vaultStore.setLastCloudSyncAtMs(syncedAt)
                    _uiState.update {
                        it.copy(
                            cloudBusy = false,
                            lastCloudSyncAtMs = syncedAt,
                            cloudMessage = "Zero-knowledge backup encrypted and uploaded."
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            cloudBusy = false,
                            cloudError = err.message ?: "Backup upload failed."
                        )
                    }
                }
            )
        }
    }

    fun restoreFromCloud(passphrase: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(cloudBusy = true, cloudError = null, cloudMessage = null) }
            val result = cloudSync.restoreEncryptedBackup(passphrase)
            result.fold(
                onSuccess = { payload ->
                    sentinelSecret = payload.sentinelSecret
                    wakeLockSecret = payload.wakeLockSecret
                    vaultStore.saveBothSecrets(payload.sentinelSecret, payload.wakeLockSecret)
                    vaultStore.setLastCloudSyncAtMs(payload.updatedAt)
                    bleScanner.setWakeLockSecretBase32(wakeLockSecret)
                    wakeLockRevealUntilMs = 0L

                    _uiState.update {
                        it.copy(
                            cloudBusy = false,
                            lastCloudSyncAtMs = payload.updatedAt,
                            cloudMessage = "Vault decrypted and restored to local Keystore."
                        )
                    }
                    recomputeDynamicState(forceAutoTimeCheck = false)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            cloudBusy = false,
                            cloudError = err.message ?: "Cloud restore failed."
                        )
                    }
                }
            )
        }
    }

    fun clearCloudFeedback() {
        _uiState.update { it.copy(cloudMessage = null, cloudError = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        foregroundLoopJob?.cancel()
        esp32Checker.shutdown()
        bleScanner.stopScanning()
    }

    companion object {
        private const val TICK_INTERVAL_MS = 250L
        private const val AUTO_TIME_POLL_MS = 2_000L
        private const val SHUTTER_REVEAL_MS = 30_000L
    }
}
