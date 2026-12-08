package com.sentinel.key.ui.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sentinel.key.ui.BreakGlassStatus
import com.sentinel.key.ui.SentinelUiState
import com.sentinel.key.ui.VaultSlot
import com.sentinel.key.ui.components.SettingsGearIcon
import com.sentinel.key.ui.components.WarningTriIcon
import com.sentinel.key.ui.theme.SentinelPalette
import com.sentinel.key.ui.theme.SentinelTypeStyles
import java.util.Locale

private const val REPLACE_PHRASE = "CONFIRM REPLACE"
private const val BREAK_GLASS_PHRASE = "EMERGENCY 24H OVERRIDE"

@Composable
private fun hudTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SentinelPalette.Cyan,
    unfocusedBorderColor = SentinelPalette.BorderSubtle,
    focusedLabelColor = SentinelPalette.Cyan,
    unfocusedLabelColor = SentinelPalette.TextSecondary,
    cursorColor = SentinelPalette.Cyan,
    focusedTextColor = SentinelPalette.TextPrimary,
    unfocusedTextColor = SentinelPalette.TextPrimary,
    focusedContainerColor = SentinelPalette.TelemetryWell,
    unfocusedContainerColor = SentinelPalette.TelemetryWell
)

@Composable
fun ManualProvisionDialog(
    slot: VaultSlot,
    onProvision: (String) -> Result<Unit>,
    onOpenQrScanner: () -> Unit,
    onDismiss: () -> Unit
) {
    val slotTitle = when (slot) {
        VaultSlot.SENTINEL -> "SENTINEL DESK VAULT"
        VaultSlot.WAKELOCK -> "WAKELOCK MASTER KEY"
    }
    val uriHint = when (slot) {
        VaultSlot.SENTINEL -> "otpauth://totp/SENTINEL:Admin?secret=..."
        VaultSlot.WAKELOCK -> "otpauth://totp/WakeLock:Master?secret=..."
    }

    var rawInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelPalette.Chassis,
        shape = RoundedCornerShape(6.dp),
        title = {
            Text(
                text = "PROVISION // $slotTitle",
                style = SentinelTypeStyles.HudHeader,
                color = SentinelPalette.Cyan
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Paste a 32-character RFC-4648 Base32 secret (20 bytes) or full $uriHint URI.",
                    style = SentinelTypeStyles.MonoTelemetry,
                    color = SentinelPalette.TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = {
                        rawInput = it
                        errorText = null
                    },
                    label = { Text("BASE32 SECRET OR OTPAUTH URI", style = SentinelTypeStyles.MonoBadge) },
                    singleLine = false,
                    maxLines = 3,
                    textStyle = SentinelTypeStyles.MonoTelemetry.copy(color = SentinelPalette.TextPrimary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii
                    ),
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorText != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorText.orEmpty(),
                        style = SentinelTypeStyles.MonoTelemetry,
                        color = SentinelPalette.Crimson
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onOpenQrScanner,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "SCAN QR CODE INSTEAD",
                        style = SentinelTypeStyles.MonoBadge,
                        color = SentinelPalette.Cyan
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = onProvision(rawInput)
                    result.fold(
                        onSuccess = { onDismiss() },
                        onFailure = { err -> errorText = err.message ?: "Invalid secret format." }
                    )
                },
                enabled = rawInput.isNotBlank(),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SentinelPalette.Cyan,
                    contentColor = SentinelPalette.VoidBg
                )
            ) {
                Text("SEAL IN KEYSTORE", style = SentinelTypeStyles.MonoBadge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", style = SentinelTypeStyles.MonoBadge, color = SentinelPalette.TextSecondary)
            }
        }
    )
}

@Composable
fun DestructiveConfirmDialog(
    title: String,
    description: String,
    actionLabel: String,
    onConfirmed: () -> Unit,
    onDismiss: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    val phraseMatches = typed.trim() == REPLACE_PHRASE

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelPalette.Chassis,
        shape = RoundedCornerShape(6.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningTriIcon(tint = SentinelPalette.Crimson, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = SentinelTypeStyles.HudHeader,
                    color = SentinelPalette.Crimson
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = description,
                    style = SentinelTypeStyles.MonoTelemetry,
                    color = SentinelPalette.TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "TYPE EXACTLY: $REPLACE_PHRASE",
                    style = SentinelTypeStyles.MonoBadge,
                    color = SentinelPalette.Amber
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    placeholder = { Text(REPLACE_PHRASE, style = SentinelTypeStyles.MonoTelemetry) },
                    textStyle = SentinelTypeStyles.MonoTelemetry.copy(color = SentinelPalette.TextPrimary),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false
                    ),
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Biometric / device credential verification will follow.",
                    style = SentinelTypeStyles.MonoTelemetry,
                    color = SentinelPalette.TextMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmed,
                enabled = phraseMatches,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SentinelPalette.Crimson,
                    contentColor = SentinelPalette.TextPrimary
                )
            ) {
                Text(actionLabel, style = SentinelTypeStyles.MonoBadge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ABORT", style = SentinelTypeStyles.MonoBadge, color = SentinelPalette.TextSecondary)
            }
        }
    )
}

@Composable
fun BreakGlassDialog(
    status: BreakGlassStatus,
    onStartCountdown: () -> Unit,
    onCancelCountdown: () -> Unit,
    onDismiss: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    val phraseMatches = typed.trim() == BREAK_GLASS_PHRASE

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelPalette.Chassis,
        shape = RoundedCornerShape(6.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningTriIcon(tint = SentinelPalette.Amber, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "BREAK-GLASS EMERGENCY",
                    style = SentinelTypeStyles.HudHeader,
                    color = SentinelPalette.Amber
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                when (status) {
                    is BreakGlassStatus.Idle -> {
                        Text(
                            text = "Use ONLY if the paired phone's Bluetooth radio has failed permanently. Arms a mandatory 24-hour delay, then reveals the WakeLock code for 5 minutes without BLE before auto-locking.",
                            style = SentinelTypeStyles.MonoTelemetry,
                            color = SentinelPalette.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "TYPE EXACTLY: $BREAK_GLASS_PHRASE",
                            style = SentinelTypeStyles.MonoBadge,
                            color = SentinelPalette.Amber
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            singleLine = true,
                            placeholder = { Text(BREAK_GLASS_PHRASE, style = SentinelTypeStyles.MonoTelemetry) },
                            textStyle = SentinelTypeStyles.MonoTelemetry.copy(color = SentinelPalette.TextPrimary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false
                            ),
                            colors = hudTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is BreakGlassStatus.CountingDown -> {
                        Text(
                            text = "24-hour delay timer is currently armed. Cancel anytime to restore strict BLE proximity enforcement.",
                            style = SentinelTypeStyles.MonoTelemetry,
                            color = SentinelPalette.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(SentinelPalette.AmberDim)
                                .border(1.dp, SentinelPalette.Amber, RoundedCornerShape(4.dp))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "UNLOCK IN ${formatDurationHms(status.remainingSeconds)}",
                                style = SentinelTypeStyles.MonoBadge,
                                color = SentinelPalette.Amber
                            )
                        }
                    }

                    is BreakGlassStatus.ActiveWindow -> {
                        Text(
                            text = "Emergency 5-minute reveal window is currently open. You can lock it immediately below.",
                            style = SentinelTypeStyles.MonoTelemetry,
                            color = SentinelPalette.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(SentinelPalette.CrimsonDim)
                                .border(1.dp, SentinelPalette.Crimson, RoundedCornerShape(4.dp))
                                .padding(12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "WINDOW CLOSES IN ${formatDurationMs(status.remainingSeconds)}",
                                style = SentinelTypeStyles.MonoBadge,
                                color = SentinelPalette.Crimson
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (status) {
                is BreakGlassStatus.Idle -> {
                    Button(
                        onClick = {
                            onStartCountdown()
                            onDismiss()
                        },
                        enabled = phraseMatches,
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SentinelPalette.Amber,
                            contentColor = SentinelPalette.VoidBg
                        )
                    ) {
                        Text("ARM 24H TIMER", style = SentinelTypeStyles.MonoBadge)
                    }
                }

                is BreakGlassStatus.CountingDown,
                is BreakGlassStatus.ActiveWindow -> {
                    Button(
                        onClick = {
                            onCancelCountdown()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SentinelPalette.Crimson,
                            contentColor = SentinelPalette.TextPrimary
                        )
                    ) {
                        Text("CANCEL & LOCK", style = SentinelTypeStyles.MonoBadge)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", style = SentinelTypeStyles.MonoBadge, color = SentinelPalette.TextSecondary)
            }
        }
    )
}

@Composable
fun SettingsDialog(
    uiState: SentinelUiState,
    onToggleBiometric: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelPalette.Chassis,
        shape = RoundedCornerShape(6.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SettingsGearIcon(tint = SentinelPalette.Cyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SECURITY PARAMETERS",
                    style = SentinelTypeStyles.HudHeader,
                    color = SentinelPalette.Cyan
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "BIOMETRIC ENTRY GATE",
                            style = SentinelTypeStyles.MonoBadge,
                            color = SentinelPalette.TextPrimary
                        )
                        Text(
                            text = if (uiState.biometricHardwareAvailable) {
                                "Require fingerprint or device lock on app launch."
                            } else {
                                "No device lock screen or biometric hardware enrolled."
                            },
                            style = SentinelTypeStyles.MonoTelemetry,
                            color = SentinelPalette.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = uiState.biometricEnabled && uiState.biometricHardwareAvailable,
                        onCheckedChange = onToggleBiometric,
                        enabled = uiState.biometricHardwareAvailable,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SentinelPalette.VoidBg,
                            checkedTrackColor = SentinelPalette.Cyan,
                            uncheckedThumbColor = SentinelPalette.TextSecondary,
                            uncheckedTrackColor = SentinelPalette.TelemetryWell
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = SentinelPalette.BorderSubtle)
                Spacer(modifier = Modifier.height(14.dp))

                SecurityReadoutRow("SCREEN CAPTURE GUARD", "FLAG_SECURE ACTIVE", SentinelPalette.Cyan)
                Spacer(modifier = Modifier.height(6.dp))
                SecurityReadoutRow("CODE EXPORT", "VIEW-ONLY (NO COPY)", SentinelPalette.Cyan)
                Spacer(modifier = Modifier.height(6.dp))
                SecurityReadoutRow("LOCAL STORAGE", "ANDROID KEYSTORE AES-GCM", SentinelPalette.Cyan)
                Spacer(modifier = Modifier.height(6.dp))
                SecurityReadoutRow("NETWORK MODE", "100% OFFLINE // ZERO CLOUD", SentinelPalette.Cyan)
                Spacer(modifier = Modifier.height(6.dp))
                SecurityReadoutRow("UPI / BANKING IMPACT", "ZERO OVERLAY / ZERO ACCESSIBILITY", SentinelPalette.Cyan)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", style = SentinelTypeStyles.MonoBadge, color = SentinelPalette.TextPrimary)
            }
        }
    )
}

@Composable
private fun SecurityReadoutRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = SentinelTypeStyles.MonoTelemetry,
            color = SentinelPalette.TextMuted
        )
        Text(
            text = value,
            style = SentinelTypeStyles.MonoBadge,
            color = valueColor
        )
    }
}

fun formatDurationHms(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hrs = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
}

fun formatDurationMs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
