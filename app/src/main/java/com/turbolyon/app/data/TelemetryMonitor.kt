package com.turbolyon.app.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.BatteryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.math.abs

/**
 * Single process-wide owner of device telemetry and TCP connection latency sampling.
 *
 * Concurrency & lifecycle guarantees:
 * - Reference-counted consumers via [acquire] / [release] so polling runs only while
 *   at least one screen or service actively observes telemetry.
 * - Single polling loop guarded by [sampleMutex] to prevent overlapping samples.
 * - Exposes immutable snapshots and rolling chart histories via [StateFlow].
 * - Clearly measures TCP handshake latency (not ICMP ping) and never reports failed
 *   probes as 0 ms.
 */
class TelemetryMonitor(
    context: Context,
    private val prefs: TurboPreferences
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sampleMutex = Mutex()
    private val consumerLock = Any()
    private val activeConsumers = mutableSetOf<String>()
    private var pollingJob: Job? = null

    private var lastRxBytes: Long = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
    private var lastTxBytes: Long = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
    private var lastSampleMs: Long = System.currentTimeMillis()
    private var lastNetworkKey: String? = null
    private var lastValidLatencyMs: Int? = null
    private var lastLatencyHost: String? = null
    private var probeTick = 0

    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val _snapshot = MutableStateFlow(TelemetrySnapshot())
    val snapshot: StateFlow<TelemetrySnapshot> = _snapshot.asStateFlow()

    private val _latencyHistory = MutableStateFlow<List<Float>>(emptyList())
    val latencyHistory: StateFlow<List<Float>> = _latencyHistory.asStateFlow()

    private val _speedHistory = MutableStateFlow<List<Float>>(emptyList())
    val speedHistory: StateFlow<List<Float>> = _speedHistory.asStateFlow()

    private val _tempHistory = MutableStateFlow<List<Float>>(emptyList())
    val tempHistory: StateFlow<List<Float>> = _tempHistory.asStateFlow()

    fun acquire(consumerId: String) {
        synchronized(consumerLock) {
            val wasEmpty = activeConsumers.isEmpty()
            activeConsumers.add(consumerId)
            if (wasEmpty && (pollingJob == null || pollingJob?.isActive != true)) {
                pollingJob = scope.launch {
                    while (isActive) {
                        sampleOnce(forceLatencyProbe = false)
                        val intervalSec = prefs.settings.value.pollingIntervalSec.coerceIn(1, 3)
                        delay(intervalSec * 1000L)
                    }
                }
            }
        }
    }

    fun release(consumerId: String) {
        synchronized(consumerLock) {
            activeConsumers.remove(consumerId)
            if (activeConsumers.isEmpty()) {
                pollingJob?.cancel()
                pollingJob = null
            }
        }
    }

    suspend fun refreshNow(): TelemetrySnapshot =
        sampleOnce(forceLatencyProbe = true)

    private suspend fun sampleOnce(forceLatencyProbe: Boolean): TelemetrySnapshot =
        withContext(Dispatchers.IO) {
            sampleMutex.withLock {
                val cfg = prefs.settings.value
                val host = cfg.pingHost.trim().ifEmpty { "1.1.1.1" }
                val now = System.currentTimeMillis()
                val elapsedSec = ((now - lastSampleMs).coerceAtLeast(250L)) / 1000.0

                // RAM
                val memInfo = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(memInfo)
                val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
                val availMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
                val usedMb = (totalMb - availMb).coerceAtLeast(0L)
                val ramPct = ((usedMb * 100L) / totalMb).toInt().coerceIn(0, 100)

                // Battery
                val batteryIntent =
                    appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
                val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
                val tempC = tempTenths / 10f
                val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

                // Connectivity & Wi-Fi details
                val netInfo = readNetworkInfo()
                val networkChanged = netInfo.networkKey != lastNetworkKey
                val hostChanged = host != lastLatencyHost
                if (networkChanged || hostChanged) {
                    lastNetworkKey = netInfo.networkKey
                    lastLatencyHost = host
                    lastValidLatencyMs = null
                    probeTick = 0
                }

                // Network Throughput (reset delta cleanly if counters unsupported or network changed)
                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()
                val downBps: Long
                val upBps: Long
                if (rx >= 0L && tx >= 0L && !networkChanged && rx >= lastRxBytes && tx >= lastTxBytes) {
                    downBps = ((rx - lastRxBytes) / elapsedSec).toLong()
                    upBps = ((tx - lastTxBytes) / elapsedSec).toLong()
                } else {
                    downBps = 0L
                    upBps = 0L
                }
                if (rx >= 0L) lastRxBytes = rx
                if (tx >= 0L) lastTxBytes = tx
                lastSampleMs = now

                // TCP handshake connection latency (NOT ICMP ping)
                var latencyMs = lastValidLatencyMs ?: -1
                var jitterMs = _snapshot.value.jitterMs
                var latencyStatus = _snapshot.value.latencyStatus

                if (netInfo.type == "Offline") {
                    lastValidLatencyMs = null
                    latencyMs = -1
                    jitterMs = 0
                    latencyStatus = LatencyStatus.OFFLINE
                } else if (forceLatencyProbe || probeTick % 2 == 0 || lastValidLatencyMs == null) {
                    val result = measureTcpLatency(host)
                    if (result.latencyMs != null) {
                        val prev = lastValidLatencyMs
                        jitterMs = if (prev != null) abs(result.latencyMs - prev) else 0
                        lastValidLatencyMs = result.latencyMs
                        latencyMs = result.latencyMs
                        latencyStatus = LatencyStatus.MEASURED
                    } else {
                        // Reset consecutive sample state on failure; never report 0 ms
                        lastValidLatencyMs = null
                        latencyMs = -1
                        jitterMs = 0
                        latencyStatus = result.status
                    }
                }
                probeTick++

                val snap = TelemetrySnapshot(
                    timestampMs = now,
                    ramUsedMb = usedMb,
                    ramTotalMb = totalMb,
                    ramPercent = ramPct,
                    batteryPercent = batteryPct,
                    batteryTempC = tempC,
                    isCharging = isCharging,
                    downloadBps = downBps,
                    uploadBps = upBps,
                    pingMs = latencyMs,
                    jitterMs = jitterMs,
                    latencyStatus = latencyStatus,
                    latencyHost = host,
                    wifiRssiDbm = netInfo.wifiRssiDbm,
                    wifiLinkMbps = netInfo.wifiLinkMbps,
                    networkType = netInfo.type
                )

                _snapshot.value = snap
                if (snap.pingMs >= 0 && snap.latencyStatus == LatencyStatus.MEASURED) {
                    _latencyHistory.value = (_latencyHistory.value + snap.pingMs.toFloat()).takeLast(32)
                }
                _speedHistory.value = (_speedHistory.value + (snap.downloadBps / 1024f)).takeLast(32)
                _tempHistory.value = (_tempHistory.value + snap.batteryTempC).takeLast(32)

                snap
            }
        }

    private data class NetworkInfo(
        val type: String,
        val networkKey: String,
        val wifiRssiDbm: Int?,
        val wifiLinkMbps: Int?
    )

    private data class TcpProbeResult(
        val latencyMs: Int?,
        val status: LatencyStatus
    )

    @Suppress("DEPRECATION")
    private fun readNetworkInfo(): NetworkInfo {
        val network = connectivityManager.activeNetwork
            ?: return NetworkInfo("Offline", "offline", null, null)
        val caps = connectivityManager.getNetworkCapabilities(network)
            ?: return NetworkInfo("Offline", "offline", null, null)
        val id = network.toString()
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                val info = runCatching { wifiManager.connectionInfo }.getOrNull()
                val rssi = info?.rssi?.takeIf { it in -120..-10 }
                val link = info?.linkSpeed?.takeIf { it > 0 }
                NetworkInfo("Wi-Fi", "wifi:$id", rssi, link)
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                NetworkInfo("Mobile", "mobile:$id", null, null)
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> {
                NetworkInfo("Ethernet", "eth:$id", null, null)
            }
            else -> NetworkInfo("Connected", "other:$id", null, null)
        }
    }

    /**
     * Measures TCP port-443 connection setup latency (NOT ICMP ping).
     * Never reports 0 ms on failure.
     */
    private fun measureTcpLatency(host: String): TcpProbeResult {
        val address = try {
            InetAddress.getByName(host)
        } catch (_: UnknownHostException) {
            return TcpProbeResult(null, LatencyStatus.DNS_ERROR)
        } catch (_: Exception) {
            return TcpProbeResult(null, LatencyStatus.UNREACHABLE)
        }

        return try {
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, 443), TCP_TIMEOUT_MS)
            }
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
            TcpProbeResult(elapsedMs, LatencyStatus.MEASURED)
        } catch (_: SocketTimeoutException) {
            TcpProbeResult(null, LatencyStatus.TIMEOUT)
        } catch (_: IOException) {
            TcpProbeResult(null, LatencyStatus.UNREACHABLE)
        } catch (_: Exception) {
            TcpProbeResult(null, LatencyStatus.UNREACHABLE)
        }
    }

    companion object {
        private const val TCP_TIMEOUT_MS = 900

        fun formatSpeed(bytesPerSec: Long): String {
            val kb = bytesPerSec / 1024.0
            val mb = kb / 1024.0
            return when {
                mb >= 10.0 -> String.format("%.1f MB/s", mb)
                mb >= 1.0 -> String.format("%.2f MB/s", mb)
                kb >= 1.0 -> String.format("%.0f KB/s", kb)
                else -> "$bytesPerSec B/s"
            }
        }
    }
}
