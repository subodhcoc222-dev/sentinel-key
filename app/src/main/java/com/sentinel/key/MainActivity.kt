package com.sentinel.key

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sentinel.key.security.SystemGuard
import com.sentinel.key.ui.MainViewModel
import com.sentinel.key.ui.VaultSlot
import com.sentinel.key.ui.dialogs.BreakGlassDialog
import com.sentinel.key.ui.dialogs.CloudVaultDialog
import com.sentinel.key.ui.dialogs.DestructiveConfirmDialog
import com.sentinel.key.ui.dialogs.ManualProvisionDialog
import com.sentinel.key.ui.dialogs.SettingsDialog
import com.sentinel.key.ui.scanner.QrScannerScreen
import com.sentinel.key.ui.screens.BiometricLockScreen
import com.sentinel.key.ui.screens.SentinelHudScreen
import com.sentinel.key.ui.theme.SentinelKeyTheme

private sealed interface PendingProtectedAction {
    val slot: VaultSlot

    data class ReplaceViaQr(override val slot: VaultSlot) : PendingProtectedAction
    data class ReplaceViaManual(override val slot: VaultSlot) : PendingProtectedAction
    data class DeleteKey(override val slot: VaultSlot) : PendingProtectedAction
}

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by lazy {
        ViewModelProvider(this)[MainViewModel::class.java]
    }

    private var hasCameraPermission by mutableStateOf(false)
    private var biometricError by mutableStateOf<String?>(null)

    // Active screens & dialogs
    private var activeQrSlot by mutableStateOf<VaultSlot?>(null)
    private var manualProvisionSlot by mutableStateOf<VaultSlot?>(null)
    private var pendingProtectedAction by mutableStateOf<PendingProtectedAction?>(null)
    private var showBreakGlassDialog by mutableStateOf(false)
    private var showCloudDialog by mutableStateOf(false)
    private var showSettingsDialog by mutableStateOf(false)

    private val blePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshBleStatus()
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Anti-tamper screenshot, screen recording, and Recents preview block
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        hasCameraPermission = SystemGuard.hasCameraPermission(this)

        setContent {
            SentinelKeyTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                if (!uiState.isAppUnlocked) {
                    BiometricLockScreen(
                        authError = biometricError,
                        onRequestBiometric = { promptEntryUnlock() }
                    )
                    return@SentinelKeyTheme
                }

                val qrSlot = activeQrSlot
                if (qrSlot != null) {
                    QrScannerScreen(
                        slot = qrSlot,
                        hasCameraPermission = hasCameraPermission,
                        onRequestCameraPermission = {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onCodeCaptured = { rawPayload ->
                            val result = viewModel.provisionSecret(qrSlot, rawPayload)
                            if (result.isSuccess) {
                                activeQrSlot = null
                            }
                        },
                        onSwitchToManual = {
                            activeQrSlot = null
                            manualProvisionSlot = qrSlot
                        },
                        onDismiss = { activeQrSlot = null }
                    )
                    return@SentinelKeyTheme
                }

                SentinelHudScreen(
                    uiState = uiState,
                    onOpenDateTimeSettings = { openSystemSettings(Settings.ACTION_DATE_SETTINGS) },
                    onOpenCloudVault = {
                        viewModel.clearCloudFeedback()
                        showCloudDialog = true
                    },
                    onOpenSettings = { showSettingsDialog = true },
                    onRequestProvisionQr = { slot, requiresOverwriteGuard ->
                        if (requiresOverwriteGuard) {
                            pendingProtectedAction = PendingProtectedAction.ReplaceViaQr(slot)
                        } else {
                            openQrScanner(slot)
                        }
                    },
                    onRequestProvisionManual = { slot, requiresOverwriteGuard ->
                        if (requiresOverwriteGuard) {
                            pendingProtectedAction = PendingProtectedAction.ReplaceViaManual(slot)
                        } else {
                            manualProvisionSlot = slot
                        }
                    },
                    onRequestDeleteKey = { slot ->
                        pendingProtectedAction = PendingProtectedAction.DeleteKey(slot)
                    },
                    onRequestBlePermissions = {
                        blePermissionLauncher.launch(SystemGuard.requiredBlePermissions())
                    },
                    onOpenBluetoothSettings = {
                        openSystemSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                    },
                    onWakeLockHoldComplete = { viewModel.onWakeLockHoldComplete() },
                    onLockWakeLockImmediately = { viewModel.lockWakeLockImmediately() },
                    onOpenBreakGlassDialog = { showBreakGlassDialog = true },
                    onCancelBreakGlass = { viewModel.cancelBreakGlass() },
                    onClearStatusMessage = { viewModel.clearStatusMessage() }
                )

                // Manual Base32 / otpauth:// URI Provisioning Dialog
                val manualSlot = manualProvisionSlot
                if (manualSlot != null) {
                    ManualProvisionDialog(
                        slot = manualSlot,
                        onProvision = { rawInput -> viewModel.provisionSecret(manualSlot, rawInput) },
                        onOpenQrScanner = {
                            manualProvisionSlot = null
                            openQrScanner(manualSlot)
                        },
                        onDismiss = { manualProvisionSlot = null }
                    )
                }

                // Overwrite / Delete Guard ("CONFIRM REPLACE" + Biometric)
                val protectedAction = pendingProtectedAction
                if (protectedAction != null) {
                    val slotLabel = when (protectedAction.slot) {
                        VaultSlot.SENTINEL -> "SENTINEL DESK VAULT"
                        VaultSlot.WAKELOCK -> "WAKELOCK MASTER KEY"
                    }
                    val isDelete = protectedAction is PendingProtectedAction.DeleteKey
                    DestructiveConfirmDialog(
                        title = if (isDelete) "WIPE VAULT KEY" else "REPLACE VAULT KEY",
                        description = if (isDelete) {
                            "This will permanently wipe the stored secret for $slotLabel from Android Keystore."
                        } else {
                            "Replacing the secret for $slotLabel will overwrite the current key in Android Keystore."
                        },
                        actionLabel = if (isDelete) "VERIFY & WIPE" else "VERIFY & REPLACE",
                        onConfirmed = {
                            pendingProtectedAction = null
                            authorizeProtectedAction(
                                title = if (isDelete) "Confirm Key Wipe" else "Confirm Key Replacement",
                                subtitle = slotLabel
                            ) {
                                when (protectedAction) {
                                    is PendingProtectedAction.ReplaceViaQr -> openQrScanner(protectedAction.slot)
                                    is PendingProtectedAction.ReplaceViaManual -> manualProvisionSlot = protectedAction.slot
                                    is PendingProtectedAction.DeleteKey -> viewModel.deleteSecret(protectedAction.slot)
                                }
                            }
                        },
                        onDismiss = { pendingProtectedAction = null }
                    )
                }

                // 24-Hour Break-Glass Emergency Dialog (Card 2)
                if (showBreakGlassDialog) {
                    BreakGlassDialog(
                        status = uiState.breakGlassStatus,
                        onStartCountdown = { viewModel.startBreakGlassCountdown() },
                        onCancelCountdown = { viewModel.cancelBreakGlass() },
                        onDismiss = { showBreakGlassDialog = false }
                    )
                }

                // Zero-Knowledge Cloud Backup / Restore Dialog
                if (showCloudDialog) {
                    CloudVaultDialog(
                        uiState = uiState,
                        onSignInGoogle = { viewModel.signInCloud(this@MainActivity) },
                        onSignOutGoogle = { viewModel.signOutCloud() },
                        onBackup = { passphrase -> viewModel.backupToCloud(passphrase) },
                        onRestore = { passphrase -> viewModel.restoreFromCloud(passphrase) },
                        onDismiss = {
                            viewModel.clearCloudFeedback()
                            showCloudDialog = false
                        }
                    )
                }

                // Security Parameters Settings Dialog
                if (showSettingsDialog) {
                    SettingsDialog(
                        uiState = uiState,
                        onToggleBiometric = { enabled -> viewModel.setBiometricEnabled(enabled) },
                        onOpenCloudVault = {
                            viewModel.clearCloudFeedback()
                            showCloudDialog = true
                        },
                        onDismiss = { showSettingsDialog = false }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasCameraPermission = SystemGuard.hasCameraPermission(this)
        viewModel.onAppResume()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppPause()
    }

    private fun openQrScanner(slot: VaultSlot) {
        hasCameraPermission = SystemGuard.hasCameraPermission(this)
        activeQrSlot = slot
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun promptEntryUnlock() {
        if (!SystemGuard.canUseBiometricOrCredential(this)) {
            viewModel.unlockApp()
            return
        }
        biometricError = null
        SystemGuard.authenticate(
            activity = this,
            title = "Unlock SENTINEL KEY",
            subtitle = "Verify identity to access proximity authenticators",
            onSuccess = {
                biometricError = null
                viewModel.unlockApp()
            },
            onError = { message ->
                biometricError = message
            }
        )
    }

    private fun authorizeProtectedAction(
        title: String,
        subtitle: String,
        onAuthorized: () -> Unit
    ) {
        if (!SystemGuard.canUseBiometricOrCredential(this)) {
            onAuthorized()
            return
        }
        SystemGuard.authenticate(
            activity = this,
            title = title,
            subtitle = subtitle,
            onSuccess = onAuthorized,
            onError = { /* Abort destructive action if authentication is cancelled or fails */ }
        )
    }

    private fun openSystemSettings(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
                // Ignore on devices without settings handler
            }
        }
    }
}
