package com.sentinel.key.proximity

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.sentinel.key.crypto.TotpEngine
import com.sentinel.key.security.SystemGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class BleProximityState(
    val isScanning: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val hasPermission: Boolean = false,
    val lastValidBleSeenMs: Long = 0L,
    val lastRssi: Int? = null,
    val scanError: String? = null
)

/**
 * Foreground-only BLE Proximity Verifier matching WakeLock's 12-byte Service Data beacon:
 *   UUID: 0000A5E1-0000-1000-8000-00805F9B34FB
 *   Header: [0x57 ('W'), 0x4C ('L'), 0x01 (ver), 0x00 (flags)]
 *   Tag [4..11]: First 8 bytes of HMAC-SHA256(raw20ByteWakeLockSecret, "WL_PROX_V1:" + timeStep)
 *   RSSI Threshold: >= -82 dBm (~3-5m physical room range)
 *   Hold window: 10 seconds since last valid authenticated frame
 */
class WakeLockBleScanner(context: Context) {

    private val appContext = context.applicationContext
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    @Volatile
    private var wakeLockSecretBytes: ByteArray? = null

    private var activeScanner: BluetoothLeScanner? = null
    private var scanStarted = false

    private val _state = MutableStateFlow(BleProximityState())
    val state: StateFlow<BleProximityState> = _state.asStateFlow()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            processScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (result in results) {
                processScanResult(result)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            scanStarted = false
            _state.update {
                it.copy(
                    isScanning = false,
                    scanError = "BLE scan error code $errorCode"
                )
            }
        }
    }

    fun setWakeLockSecretBase32(base32: String?) {
        val decoded = if (base32.isNullOrBlank()) {
            null
        } else {
            try {
                TotpEngine.decodeBase32(base32).takeIf { it.size == 20 }
            } catch (_: Exception) {
                null
            }
        }
        wakeLockSecretBytes = decoded
        if (decoded == null) {
            _state.update { it.copy(lastValidBleSeenMs = 0L, lastRssi = null) }
        }
    }

    fun refreshHardwareStatus() {
        val hasPerm = SystemGuard.hasBleScanPermission(appContext)
        val btOn = SystemGuard.isBluetoothEnabled(appContext)
        _state.update { current ->
            current.copy(
                hasPermission = hasPerm,
                bluetoothEnabled = btOn,
                isScanning = if (!hasPerm || !btOn) false else current.isScanning,
                lastValidBleSeenMs = if (!hasPerm || !btOn) 0L else current.lastValidBleSeenMs,
                lastRssi = if (!hasPerm || !btOn) null else current.lastRssi,
                scanError = if (hasPerm && btOn) null else current.scanError
            )
        }
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun startScanning() {
        val hasPerm = SystemGuard.hasBleScanPermission(appContext)
        val adapter = bluetoothManager?.adapter
        val btOn = adapter?.isEnabled == true

        if (!hasPerm || !btOn) {
            stopScanningInternal(clearVerification = true)
            _state.update {
                it.copy(
                    hasPermission = hasPerm,
                    bluetoothEnabled = btOn,
                    isScanning = false,
                    scanError = null
                )
            }
            return
        }

        if (scanStarted) {
            _state.update {
                it.copy(hasPermission = true, bluetoothEnabled = true, isScanning = true)
            }
            return
        }

        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            _state.update {
                it.copy(
                    hasPermission = true,
                    bluetoothEnabled = false,
                    isScanning = false,
                    scanError = "BLE scanner unavailable on this device."
                )
            }
            return
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        try {
            // Empty hardware filter list ensures OEM stacks deliver AD type 0x16 Service Data reliably.
            // Strict cryptographic & UUID filtering occurs in processScanResult().
            scanner.startScan(emptyList(), settings, scanCallback)
            activeScanner = scanner
            scanStarted = true
            _state.update {
                it.copy(
                    hasPermission = true,
                    bluetoothEnabled = true,
                    isScanning = true,
                    scanError = null
                )
            }
        } catch (se: SecurityException) {
            scanStarted = false
            _state.update {
                it.copy(
                    hasPermission = false,
                    isScanning = false,
                    scanError = "Bluetooth scan permission denied."
                )
            }
        } catch (e: Exception) {
            scanStarted = false
            _state.update {
                it.copy(
                    isScanning = false,
                    scanError = e.message ?: "Failed to start BLE scanner."
                )
            }
        }
    }

    @Synchronized
    fun stopScanning() {
        stopScanningInternal(clearVerification = true)
    }

    @SuppressLint("MissingPermission")
    private fun stopScanningInternal(clearVerification: Boolean) {
        if (scanStarted) {
            try {
                if (SystemGuard.hasBleScanPermission(appContext) &&
                    bluetoothManager?.adapter?.isEnabled == true
                ) {
                    activeScanner?.stopScan(scanCallback)
                }
            } catch (_: Exception) {
                // Safe teardown during BT toggle or permission revocation
            }
        }
        scanStarted = false
        activeScanner = null
        _state.update { current ->
            current.copy(
                isScanning = false,
                lastValidBleSeenMs = if (clearVerification) 0L else current.lastValidBleSeenMs,
                lastRssi = if (clearVerification) null else current.lastRssi
            )
        }
    }

    private fun processScanResult(result: ScanResult) {
        val secret = wakeLockSecretBytes ?: return
        val data = result.scanRecord?.getServiceData(SERVICE_PARCEL_UUID) ?: return

        // Validate exact 12-byte payload and 4-byte protocol header
        if (data.size != PAYLOAD_LENGTH) return
        if (data[0] != HEADER_W || data[1] != HEADER_L || data[2] != PROTOCOL_VERSION || data[3] != RESERVED_FLAGS) {
            return
        }

        // Enforce same-room physical distance (~3-5m)
        if (result.rssi < MIN_RSSI_DBM) return

        val receivedTag = data.copyOfRange(4, 12)
        val nowMs = System.currentTimeMillis()
        val curStep = TotpEngine.currentStep(nowMs)

        // Verify constant-time HMAC-SHA256 tag across [curStep, curStep - 1, curStep + 1]
        val matched = isTagValidForStep(secret, curStep, receivedTag) ||
            isTagValidForStep(secret, curStep - 1L, receivedTag) ||
            isTagValidForStep(secret, curStep + 1L, receivedTag)

        if (matched) {
            _state.update { current ->
                current.copy(
                    lastValidBleSeenMs = nowMs,
                    lastRssi = result.rssi,
                    scanError = null
                )
            }
        }
    }

    private fun isTagValidForStep(secret: ByteArray, step: Long, receivedTag: ByteArray): Boolean {
        val expected = TotpEngine.computeWakeLockProximityTag(secret, step)
        return TotpEngine.constantTimeEquals(receivedTag, expected)
    }

    companion object {
        const val SERVICE_UUID_STRING = "0000A5E1-0000-1000-8000-00805F9B34FB"
        private val SERVICE_PARCEL_UUID: ParcelUuid = ParcelUuid.fromString(SERVICE_UUID_STRING)

        private const val PAYLOAD_LENGTH = 12
        private const val HEADER_W: Byte = 0x57
        private const val HEADER_L: Byte = 0x4C
        private const val PROTOCOL_VERSION: Byte = 0x01
        private const val RESERVED_FLAGS: Byte = 0x00

        const val MIN_RSSI_DBM = -82
        const val PROXIMITY_VALID_WINDOW_MS = 10_000L
    }
}
