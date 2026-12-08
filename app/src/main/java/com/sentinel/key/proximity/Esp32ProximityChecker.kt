package com.sentinel.key.proximity

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Esp32Status(
    val reachable: Boolean = false,
    val activeIp: String? = null,
    val firmwareVersion: String? = null,
    val hwGate: Int = 0,
    val hwRemSeconds: Int = 0,
    val totpLock: Int = 0,
    val lastVerifiedMs: Long = 0L
)

/**
 * Direct LAN Hardware Handshake for SENTINEL V6.62 ESP32.
 * Concurrently probes 192.168.1.222 (Home Wi-Fi) and 192.168.4.1 (SENTINEL-OFFLINE AP)
 * every 1.5 seconds ONLY while the app is in the foreground.
 */
class Esp32ProximityChecker {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    private val _status = MutableStateFlow(Esp32Status())
    val status: StateFlow<Esp32Status> = _status.asStateFlow()

    @Synchronized
    fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive) {
                val verified = probeAllHostsConcurrently()
                _status.value = verified ?: Esp32Status()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    @Synchronized
    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        // Immediately lock and clear stale LAN state when backgrounded
        _status.value = Esp32Status()
    }

    fun shutdown() {
        stopPolling()
        scope.cancel()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    /**
     * Probes Home Wi-Fi (192.168.1.222) and Offline AP (192.168.4.1) concurrently.
     * Returns immediately on the first authenticated hardware response so the unreachable IP
     * never adds timeout lag to the responsive link.
     */
    private suspend fun probeAllHostsConcurrently(): Esp32Status? = coroutineScope {
        val resultChannel = Channel<Esp32Status?>(capacity = TARGET_HOSTS.size)
        val jobs = TARGET_HOSTS.map { ip ->
            async(Dispatchers.IO) {
                val res = probeSingleHost(ip)
                resultChannel.trySend(res)
            }
        }

        var verifiedResult: Esp32Status? = null
        try {
            repeat(TARGET_HOSTS.size) {
                val candidate = resultChannel.receive()
                if (candidate != null) {
                    verifiedResult = candidate
                    return@repeat
                }
            }
        } finally {
            jobs.forEach { it.cancel() }
            resultChannel.close()
        }
        verifiedResult
    }

    private suspend fun probeSingleHost(ip: String): Esp32Status? = withContext(Dispatchers.IO) {
        try {
            // 1. Verify /api/status contract
            val statusJson = fetchJson("http://$ip/api/status") ?: return@withContext null
            val sys = statusJson.optInt("sys", 0)
            val bootTsPresent = !statusJson.isNull("boot_ts") &&
                statusJson.opt("boot_ts")?.toString()?.trim().orEmpty().isNotEmpty()
            val heapKb = statusJson.optDouble("heap_kb", 0.0)

            if (sys != 1 || !bootTsPresent || heapKb <= 0.0) {
                return@withContext null
            }

            val hwGate = statusJson.optInt("hw_gate", 0)
            val hwRem = statusJson.optInt("hw_rem", 0).coerceAtLeast(0)
            val totpLock = statusJson.optInt("totp_lock", 0)

            // 2. Verify /api/ai firmware contract ("v" starts with "6.")
            val aiJson = fetchJson("http://$ip/api/ai") ?: return@withContext null
            val version = aiJson.optString("v", "").trim()
            if (!version.startsWith("6.")) {
                return@withContext null
            }

            Esp32Status(
                reachable = true,
                activeIp = ip,
                firmwareVersion = version,
                hwGate = if (hwGate == 1) 1 else 0,
                hwRemSeconds = hwRem,
                totpLock = totpLock,
                lastVerifiedMs = System.currentTimeMillis()
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchJson(url: String): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Connection", "close")
            .get()
            .build()

        val call = client.newCall(request)
        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                if (body.isBlank()) return null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val TARGET_HOSTS = listOf("192.168.1.222", "192.168.4.1")
        private const val POLL_INTERVAL_MS = 1_500L
        private const val HTTP_TIMEOUT_MS = 1_200L
        private const val CALL_TIMEOUT_MS = 2_400L
    }
}
