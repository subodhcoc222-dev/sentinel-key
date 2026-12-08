package com.sentinel.key.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sentinel.key.crypto.TotpEngine
import com.sentinel.key.ui.BreakGlassStatus
import com.sentinel.key.ui.SentinelUiState
import com.sentinel.key.ui.VaultSlot
import com.sentinel.key.ui.components.BleSignalIcon
import com.sentinel.key.ui.components.CloudVaultIcon
import com.sentinel.key.ui.components.HoldToRevealShutterButton
import com.sentinel.key.ui.components.HudModuleChassis
import com.sentinel.key.ui.components.HudStatusPill
import com.sentinel.key.ui.components.LanNodeIcon
import com.sentinel.key.ui.components.LockVectorIcon
import com.sentinel.key.ui.components.MicroGridBackdrop
import com.sentinel.key.ui.components.OverflowMenuIcon
import com.sentinel.key.ui.components.QrReticleIcon
import com.sentinel.key.ui.components.SettingsGearIcon
import com.sentinel.key.ui.components.ShieldVectorIcon
import com.sentinel.key.ui.components.TelemetryCodeWell
import com.sentinel.key.ui.components.TotpLedBar
import com.sentinel.key.ui.components.WarningTriIcon
import com.sentinel.key.ui.dialogs.formatDurationHms
import com.sentinel.key.ui.dialogs.formatDurationMs
import com.sentinel.key.ui.theme.SentinelPalette
import com.sentinel.key.ui.theme.SentinelTypeStyles
import kotlinx.coroutines.delay

@Composable
fun BiometricLockScreen(
    authError: String?,
    onRequestBiometric: () -> Unit
) {
    LaunchedEffect(Unit) {
        onRequestBiometric()
    }

    MicroGridBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HudModuleChassis(
                reticleColor = SentinelPalette.Cyan
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ShieldVectorIcon(
                        tint = SentinelPalette.Cyan,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "SENTINEL KEY // SEALED",
                        style = SentinelTypeStyles.HudHeader,
                        color = SentinelPalette.Cyan
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Hardware proximity authenticator is locked. Verify biometric or device credential to enter.",
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    if (!authError.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = authError,
                            style = SentinelTypeStyles.MonoTelemetry,
                            color = SentinelPalette.Crimson,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(22.dp))
                    Button(
                        onClick = onRequestBiometric,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SentinelPalette.Cyan,
                            contentColor = SentinelPalette.VoidBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text(
                            text = "AUTHENTICATE TO UNLOCK",
                            style = SentinelTypeStyles.MonoBadge
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SentinelHudScreen(
    uiState: SentinelUiState,
    onOpenDateTimeSettings: () -> Unit,
    onOpenCloudVault: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestProvisionQr: (VaultSlot, Boolean) -> Unit,
    onRequestProvisionManual: (VaultSlot, Boolean) -> Unit,
    onRequestDeleteKey: (VaultSlot) -> Unit,
    onRequestBlePermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onWakeLockHoldComplete: () -> Unit,
    onLockWakeLockImmediately: () -> Unit,
    onOpenBreakGlassDialog: () -> Unit,
    onCancelBreakGlass: () -> Unit,
    onClearStatusMessage: () -> Unit
) {
    LaunchedEffect(uiState.statusMessage) {
        if (uiState.statusMessage != null) {
            delay(4_000L)
            onClearStatusMessage()
        }
    }

    MicroGridBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HudTopBar(
                cloudEmail = uiState.cloudEmail,
                onOpenCloudVault = onOpenCloudVault,
                onOpenSettings = onOpenSettings
            )

            // Anti-Time-Travel Crimson Lockout Banner
            if (!uiState.autoTimeEnabled) {
                AutoTimeAlertBanner(onOpenDateTimeSettings = onOpenDateTimeSettings)
            }

            // Transient HUD Status Strip
            if (!uiState.statusMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(SentinelPalette.CyanDim)
                        .border(1.dp, SentinelPalette.Cyan.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = uiState.statusMessage,
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.Cyan
                    )
                }
            }

            // Card 1 — SENTINEL DESK VAULT (ESP32 Direct LAN)
            SentinelDeskVaultCard(
                uiState = uiState,
                onProvisionQr = { replace -> onRequestProvisionQr(VaultSlot.SENTINEL, replace) },
                onProvisionManual = { replace -> onRequestProvisionManual(VaultSlot.SENTINEL, replace) },
                onDeleteKey = { onRequestDeleteKey(VaultSlot.SENTINEL) }
            )

            // Card 2 — WAKELOCK MASTER KEY (Direct BLE + 5s Shutter + 24h Break-Glass)
            WakeLockMasterKeyCard(
                uiState = uiState,
                onProvisionQr = { replace -> onRequestProvisionQr(VaultSlot.WAKELOCK, replace) },
                onProvisionManual = { replace -> onRequestProvisionManual(VaultSlot.WAKELOCK, replace) },
                onDeleteKey = { onRequestDeleteKey(VaultSlot.WAKELOCK) },
                onRequestBlePermissions = onRequestBlePermissions,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
                onHoldComplete = onWakeLockHoldComplete,
                onLockNow = onLockWakeLockImmediately,
                onOpenBreakGlass = onOpenBreakGlassDialog,
                onCancelBreakGlass = onCancelBreakGlass
            )

            // Footer System Telemetry Line
            HudFooterTelemetry(autoTimeEnabled = uiState.autoTimeEnabled)
        }
    }
}

@Composable
private fun HudTopBar(
    cloudEmail: String?,
    onOpenCloudVault: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShieldVectorIcon(
                tint = SentinelPalette.Cyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "SENTINEL KEY",
                    style = SentinelTypeStyles.HudHeader,
                    color = SentinelPalette.TextPrimary
                )
                Text(
                    text = "DUAL-ISOLATED PROXIMITY VAULT",
                    style = SentinelTypeStyles.MonoTelemetry,
                    color = SentinelPalette.TextMuted
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TopBarIconButton(
                borderColor = if (cloudEmail != null) SentinelPalette.Cyan else SentinelPalette.BorderSubtle,
                onClick = onOpenCloudVault
            ) {
                CloudVaultIcon(
                    tint = if (cloudEmail != null) SentinelPalette.Cyan else SentinelPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            TopBarIconButton(
                borderColor = SentinelPalette.BorderSubtle,
                onClick = onOpenSettings
            ) {
                SettingsGearIcon(
                    tint = SentinelPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TopBarIconButton(
    borderColor: Color,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(SentinelPalette.Chassis)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun AutoTimeAlertBanner(
    onOpenDateTimeSettings: () -> Unit
) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SentinelPalette.CrimsonDim)
            .border(1.2.dp, SentinelPalette.Crimson, shape)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WarningTriIcon(
                tint = SentinelPalette.Crimson,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "ENABLE AUTOMATIC NETWORK TIME",
                style = SentinelTypeStyles.MonoBadge,
                color = SentinelPalette.Crimson
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Anti-time-travel lock engaged. Both vaults remain sealed until Automatic Date & Time is enabled in Android Settings.",
            style = SentinelTypeStyles.MonoTelemetry,
            color = SentinelPalette.TextPrimary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onOpenDateTimeSettings,
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SentinelPalette.Crimson,
                contentColor = SentinelPalette.TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "OPEN DATE & TIME SETTINGS",
                style = SentinelTypeStyles.MonoBadge
            )
        }
    }
}

@Composable
private fun SentinelDeskVaultCard(
    uiState: SentinelUiState,
    onProvisionQr: (Boolean) -> Unit,
    onProvisionManual: (Boolean) -> Unit,
    onDeleteKey: () -> Unit
) {
    val esp = uiState.espStatus
    val isUnlocked = uiState.sentinelCode != null
    var menuExpanded by remember { mutableStateOf(false) }

    val (pillText, pillFg, pillBg, reticleColor) = when {
        !uiState.hasSentinelSecret -> Quad(
            "UNPROVISIONED",
            SentinelPalette.TextSecondary,
            SentinelPalette.Elevated,
            SentinelPalette.ReticleBracket
        )
        !uiState.autoTimeEnabled -> Quad(
            "TIME LOCK",
            SentinelPalette.Crimson,
            SentinelPalette.CrimsonDim,
            SentinelPalette.Crimson
        )
        isUnlocked -> Quad(
            "GATE OPEN",
            SentinelPalette.Cyan,
            SentinelPalette.CyanDim,
            SentinelPalette.Cyan
        )
        esp.reachable -> Quad(
            "LAN VERIFIED",
            SentinelPalette.Amber,
            SentinelPalette.AmberDim,
            SentinelPalette.Amber
        )
        else -> Quad(
            "OUT OF RANGE",
            SentinelPalette.Crimson,
            SentinelPalette.CrimsonDim,
            SentinelPalette.ReticleBracket
        )
    }

    HudModuleChassis(reticleColor = reticleColor) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                LanNodeIcon(
                    tint = if (isUnlocked) SentinelPalette.Cyan else pillFg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "SENTINEL DESK VAULT",
                        style = SentinelTypeStyles.HudHeader
                    )
                    Text(
                        text = "ESP32 V6.62 // DIRECT LAN HANDSHAKE",
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.TextMuted
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                HudStatusPill(text = pillText, accentColor = pillFg, backgroundColor = pillBg)
                if (uiState.hasSentinelSecret) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { menuExpanded = true },
                            contentAlignment = Alignment.Center
                        ) {
                            OverflowMenuIcon(
                                tint = SentinelPalette.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier.background(SentinelPalette.Elevated)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "REPLACE KEY (QR SCAN)",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.TextPrimary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onProvisionQr(true)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "REPLACE KEY (MANUAL BASE32)",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.TextPrimary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onProvisionManual(true)
                                }
                            )
                            HorizontalDivider(color = SentinelPalette.BorderSubtle)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "DELETE VAULT KEY",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.Crimson
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteKey()
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (!uiState.hasSentinelSecret) {
            UnprovisionedSlotPanel(
                subtitle = "Scan ESP32 SENTINEL QR or paste its 20-byte Base32 secret to bind Card 1.",
                onScanQr = { onProvisionQr(false) },
                onManualEntry = { onProvisionManual(false) }
            )
            return@HudModuleChassis
        }

        // Recessed Telemetry Code Well (Strictly View-Only — NO Copy Button)
        TelemetryCodeWell(
            showHazardStripes = !isUnlocked,
            accentColor = if (isUnlocked) SentinelPalette.Cyan else pillFg
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isUnlocked && uiState.sentinelCode != null) {
                    Text(
                        text = TotpEngine.formatSixDigit(uiState.sentinelCode),
                        style = SentinelTypeStyles.MonoCode,
                        color = SentinelPalette.Cyan
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TotpLedBar(
                        remainingSeconds = uiState.totpRemainingSeconds,
                        progress = uiState.totpProgress
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    HudStatusPill(
                        text = "GATE CLOSES IN ${formatDurationMs(esp.hwRemSeconds)}",
                        accentColor = SentinelPalette.Amber,
                        backgroundColor = SentinelPalette.AmberDim
                    )
                } else {
                    Text(
                        text = "\u2022\u2022\u2022 \u2022\u2022\u2022",
                        style = SentinelTypeStyles.MonoCode,
                        color = SentinelPalette.TextMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val statusLine = when {
                        !uiState.autoTimeEnabled ->
                            "LOCKED — Enable Automatic Network Time to verify TOTP window."
                        !esp.reachable ->
                            "OUT OF RANGE — Connect to Home Wi-Fi or SENTINEL-OFFLINE near desk unit."
                        else ->
                            "DESK LINK VERIFIED [${esp.activeIp}] — Bridge D26+D27 pins on box (3–5s) to open 2-min gate."
                    }
                    Text(
                        text = statusLine,
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = if (esp.reachable && uiState.autoTimeEnabled) {
                            SentinelPalette.Amber
                        } else {
                            SentinelPalette.Crimson
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // LAN Telemetry Footer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (esp.reachable) {
                    "HOST ${esp.activeIp} // FW ${esp.firmwareVersion.orEmpty()}"
                } else {
                    "PROBES: 192.168.1.222 | 192.168.4.1"
                },
                style = SentinelTypeStyles.MonoTelemetry,
                color = SentinelPalette.TextMuted
            )
            Text(
                text = if (esp.reachable) {
                    if (esp.hwGate == 1) "HW_GATE=1" else "HW_GATE=0"
                } else {
                    "OFFLINE"
                },
                style = SentinelTypeStyles.MonoBadge,
                color = if (esp.reachable && esp.hwGate == 1) SentinelPalette.Cyan else SentinelPalette.TextMuted
            )
        }
    }
}

@Composable
private fun WakeLockMasterKeyCard(
    uiState: SentinelUiState,
    onProvisionQr: (Boolean) -> Unit,
    onProvisionManual: (Boolean) -> Unit,
    onDeleteKey: () -> Unit,
    onRequestBlePermissions: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onHoldComplete: () -> Unit,
    onLockNow: () -> Unit,
    onOpenBreakGlass: () -> Unit,
    onCancelBreakGlass: () -> Unit
) {
    val ble = uiState.bleState
    val breakGlass = uiState.breakGlassStatus
    val isBreakGlassOpen = breakGlass is BreakGlassStatus.ActiveWindow && uiState.wakeLockCode != null
    val isShutterOpen = uiState.bleVerified && uiState.wakeLockRevealRemainingSec > 0 && uiState.wakeLockCode != null
    val isCodeRevealed = isBreakGlassOpen || isShutterOpen

    var menuExpanded by remember { mutableStateOf(false) }

    val (pillText, pillFg, pillBg, reticleColor) = when {
        !uiState.hasWakeLockSecret -> Quad(
            "UNPROVISIONED",
            SentinelPalette.TextSecondary,
            SentinelPalette.Elevated,
            SentinelPalette.ReticleBracket
        )
        !uiState.autoTimeEnabled -> Quad(
            "TIME LOCK",
            SentinelPalette.Crimson,
            SentinelPalette.CrimsonDim,
            SentinelPalette.Crimson
        )
        isBreakGlassOpen -> Quad(
            "BREAK-GLASS OPEN",
            SentinelPalette.Amber,
            SentinelPalette.AmberDim,
            SentinelPalette.Amber
        )
        isShutterOpen -> Quad(
            "REVEALED",
            SentinelPalette.Cyan,
            SentinelPalette.CyanDim,
            SentinelPalette.Cyan
        )
        uiState.bleVerified -> Quad(
            "BLE VERIFIED",
            SentinelPalette.Cyan,
            SentinelPalette.CyanDim,
            SentinelPalette.Cyan
        )
        !ble.hasPermission || !ble.bluetoothEnabled -> Quad(
            "BLE REQUIRED",
            SentinelPalette.Amber,
            SentinelPalette.AmberDim,
            SentinelPalette.Amber
        )
        else -> Quad(
            "SCANNING BLE",
            SentinelPalette.Crimson,
            SentinelPalette.CrimsonDim,
            SentinelPalette.ReticleBracket
        )
    }

    HudModuleChassis(reticleColor = reticleColor) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                BleSignalIcon(
                    tint = if (uiState.bleVerified || isCodeRevealed) SentinelPalette.Cyan else pillFg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "WAKELOCK MASTER KEY",
                        style = SentinelTypeStyles.HudHeader
                    )
                    Text(
                        text = "DIRECT BLE PROXIMITY // DECOUPLED",
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.TextMuted
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                HudStatusPill(text = pillText, accentColor = pillFg, backgroundColor = pillBg)
                if (uiState.hasWakeLockSecret) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { menuExpanded = true },
                            contentAlignment = Alignment.Center
                        ) {
                            OverflowMenuIcon(
                                tint = SentinelPalette.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier.background(SentinelPalette.Elevated)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "BREAK-GLASS EMERGENCY (24H)",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.Amber
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenBreakGlass()
                                }
                            )
                            HorizontalDivider(color = SentinelPalette.BorderSubtle)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "REPLACE KEY (QR SCAN)",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.TextPrimary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onProvisionQr(true)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "REPLACE KEY (MANUAL BASE32)",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.TextPrimary
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onProvisionManual(true)
                                }
                            )
                            HorizontalDivider(color = SentinelPalette.BorderSubtle)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "DELETE VAULT KEY",
                                        style = SentinelTypeStyles.MonoBadge,
                                        color = SentinelPalette.Crimson
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDeleteKey()
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (!uiState.hasWakeLockSecret) {
            UnprovisionedSlotPanel(
                subtitle = "Scan WakeLock Master QR or paste its 20-byte Base32 secret to bind Card 2.",
                onScanQr = { onProvisionQr(false) },
                onManualEntry = { onProvisionManual(false) }
            )
            return@HudModuleChassis
        }

        // Active 24-Hour Break-Glass Countdown Strip (cancelable anytime)
        if (breakGlass is BreakGlassStatus.CountingDown) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .background(SentinelPalette.AmberDim)
                    .border(1.dp, SentinelPalette.Amber, RoundedCornerShape(4.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BREAK-GLASS TIMER ARMED",
                        style = SentinelTypeStyles.MonoBadge,
                        color = SentinelPalette.Amber
                    )
                    Text(
                        text = "REVEAL IN ${formatDurationHms(breakGlass.remainingSeconds)}",
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.TextPrimary
                    )
                }
                TextButton(onClick = onCancelBreakGlass) {
                    Text("CANCEL", style = SentinelTypeStyles.MonoBadge, color = SentinelPalette.Crimson)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Recessed Telemetry Code Well (Strictly View-Only — NO Copy Button)
        TelemetryCodeWell(
            showHazardStripes = !isCodeRevealed,
            accentColor = when {
                isBreakGlassOpen -> SentinelPalette.Amber
                isShutterOpen -> SentinelPalette.Cyan
                uiState.bleVerified -> SentinelPalette.Amber
                else -> pillFg
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isCodeRevealed && uiState.wakeLockCode != null) {
                    Text(
                        text = TotpEngine.formatSixDigit(uiState.wakeLockCode),
                        style = SentinelTypeStyles.MonoCode,
                        color = if (isBreakGlassOpen) SentinelPalette.Amber else SentinelPalette.Cyan
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    TotpLedBar(
                        remainingSeconds = uiState.totpRemainingSeconds,
                        progress = uiState.totpProgress
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isBreakGlassOpen && breakGlass is BreakGlassStatus.ActiveWindow) {
                            HudStatusPill(
                                text = "EMERGENCY WINDOW ${formatDurationMs(breakGlass.remainingSeconds)}",
                                accentColor = SentinelPalette.Crimson,
                                backgroundColor = SentinelPalette.CrimsonDim
                            )
                        } else {
                            HudStatusPill(
                                text = "AUTO-LOCK IN ${formatDurationMs(uiState.wakeLockRevealRemainingSec)}",
                                accentColor = SentinelPalette.Amber,
                                backgroundColor = SentinelPalette.AmberDim
                            )
                        }

                        TextButton(
                            onClick = {
                                if (isBreakGlassOpen) onCancelBreakGlass() else onLockNow()
                            }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LockVectorIcon(
                                    unlocked = false,
                                    tint = SentinelPalette.TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "RE-MASK",
                                    style = SentinelTypeStyles.MonoBadge,
                                    color = SentinelPalette.TextSecondary
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "\u2022\u2022\u2022 \u2022\u2022\u2022",
                        style = SentinelTypeStyles.MonoCode,
                        color = SentinelPalette.TextMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val statusLine = when {
                        !uiState.autoTimeEnabled ->
                            "LOCKED — Enable Automatic Network Time to verify BLE handshake."
                        !ble.hasPermission ->
                            "BLUETOOTH SCAN PERMISSION REQUIRED — Tap below to authorize nearby WakeLock detection."
                        !ble.bluetoothEnabled ->
                            "BLUETOOTH RADIO OFF — Enable Bluetooth to detect WakeLock beacon."
                        uiState.bleVerified ->
                            "WAKELOCK BLE VERIFIED (${ble.lastRssi ?: -60} dBm) — Hold shutter 5s to reveal code."
                        else ->
                            "OUT OF BLE RANGE — Bring paired WakeLock phone within 3–5m of this device."
                    }
                    Text(
                        text = statusLine,
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = when {
                            !uiState.autoTimeEnabled -> SentinelPalette.Crimson
                            uiState.bleVerified -> SentinelPalette.Cyan
                            !ble.hasPermission || !ble.bluetoothEnabled -> SentinelPalette.Amber
                            else -> SentinelPalette.TextSecondary
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Control Row: One-Tap Bluetooth Prompt OR 5-Second Hold-to-Reveal Shutter
        when {
            isCodeRevealed -> {
                // Code is actively revealed; auto-lock countdown is shown inside the well.
            }
            !ble.hasPermission -> {
                Button(
                    onClick = onRequestBlePermissions,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SentinelPalette.Amber,
                        contentColor = SentinelPalette.VoidBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = "ENABLE BLUETOOTH TO DETECT WAKELOCK",
                        style = SentinelTypeStyles.MonoBadge
                    )
                }
            }
            !ble.bluetoothEnabled -> {
                Button(
                    onClick = onOpenBluetoothSettings,
                    shape = RoundedCornerShape(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SentinelPalette.Amber,
                        contentColor = SentinelPalette.VoidBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = "ENABLE BLUETOOTH TO DETECT WAKELOCK",
                        style = SentinelTypeStyles.MonoBadge
                    )
                }
            }
            else -> {
                HoldToRevealShutterButton(
                    enabled = uiState.bleVerified && uiState.autoTimeEnabled,
                    onHoldCompleted = onHoldComplete
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // BLE Telemetry Footer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "UUID 0xA5E1 // MIN RSSI -82 dBm",
                style = SentinelTypeStyles.MonoTelemetry,
                color = SentinelPalette.TextMuted
            )
            Text(
                text = when {
                    uiState.bleVerified && ble.lastRssi != null -> "RSSI ${ble.lastRssi} dBm"
                    ble.isScanning -> "LISTENING"
                    else -> "IDLE"
                },
                style = SentinelTypeStyles.MonoBadge,
                color = if (uiState.bleVerified) SentinelPalette.Cyan else SentinelPalette.TextMuted
            )
        }
    }
}

@Composable
private fun UnprovisionedSlotPanel(
    subtitle: String,
    onScanQr: () -> Unit,
    onManualEntry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(SentinelPalette.TelemetryWell)
            .border(1.dp, SentinelPalette.BorderSubtle, RoundedCornerShape(4.dp))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = subtitle,
            style = SentinelTypeStyles.MonoTelemetry,
            color = SentinelPalette.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onScanQr,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SentinelPalette.Cyan,
                    contentColor = SentinelPalette.VoidBg
                ),
                modifier = Modifier.weight(1f)
            ) {
                QrReticleIcon(
                    tint = SentinelPalette.VoidBg,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("SCAN QR", style = SentinelTypeStyles.MonoBadge)
            }

            OutlinedButton(
                onClick = onManualEntry,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = "MANUAL BASE32",
                    style = SentinelTypeStyles.MonoBadge,
                    color = SentinelPalette.TextPrimary
                )
            }
        }
    }
}

@Composable
private fun HudFooterTelemetry(autoTimeEnabled: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "FLAG_SECURE // VIEW-ONLY // OFFLINE TOTP",
            style = SentinelTypeStyles.MonoTelemetry,
            color = SentinelPalette.TextMuted
        )
        Text(
            text = if (autoTimeEnabled) "SYNC: OK" else "SYNC: LOCKED",
            style = SentinelTypeStyles.MonoBadge,
            color = if (autoTimeEnabled) SentinelPalette.Cyan else SentinelPalette.Crimson
        )
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
