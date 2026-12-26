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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs

class TelemetryMonitor(private val context: Context) {

    private var lastRxBytes: Long = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
    private var lastTxBytes: Long = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
    private var lastSampleMs: Long = System.currentTimeMillis()
    private var lastPingMs: Int = -1
    private var pingCounter = 0

    private val activityManager =
        context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    suspend fun sample(pingHost: String): TelemetrySnapshot = withContext(Dispatchers.IO) {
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
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        // Network Throughput
        val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        val downBps = ((rx - lastRxBytes).coerceAtLeast(0L) / elapsedSec).toLong()
        val upBps = ((tx - lastTxBytes).coerceAtLeast(0L) / elapsedSec).toLong()
        lastRxBytes = rx
        lastTxBytes = tx
        lastSampleMs = now

        // Connectivity & Wi-Fi details
        val netInfo = readNetworkInfo()

        // TCP Ping every 2nd tick (keeps overhead minimal)
        var ping = lastPingMs
        var jitter = 0
        if (netInfo.first != "Offline" && (pingCounter % 2 == 0 || lastPingMs < 0)) {
            val measured = measureTcpPing(pingHost)
            if (measured >= 0) {
                jitter = if (lastPingMs >= 0) abs(measured - lastPingMs) else 0
                ping = measured
                lastPingMs = measured
            }
        }
        pingCounter++

        TelemetrySnapshot(
            timestampMs = now,
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            ramPercent = ramPct,
            batteryPercent = batteryPct,
            batteryTempC = tempC,
            isCharging = isCharging,
            downloadBps = downBps,
            uploadBps = upBps,
            pingMs = ping,
            jitterMs = jitter,
            wifiRssiDbm = netInfo.second,
            wifiLinkMbps = netInfo.third,
            networkType = netInfo.first
        )
    }

    @Suppress("DEPRECATION")
    private fun readNetworkInfo(): Triple<String, Int?, Int?> {
        val network = connectivityManager.activeNetwork ?: return Triple("Offline", null, null)
        val caps = connectivityManager.getNetworkCapabilities(network)
            ?: return Triple("Offline", null, null)
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                val info = runCatching { wifiManager.connectionInfo }.getOrNull()
                val rssi = info?.rssi?.takeIf { it in -120..-10 }
                val link = info?.linkSpeed?.takeIf { it > 0 }
                Triple("Wi-Fi", rssi, link)
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                Triple("Mobile", null, null)
            }
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> {
                Triple("Ethernet", null, null)
            }
            else -> Triple("Connected", null, null)
        }
    }

    private fun measureTcpPing(host: String): Int {
        return runCatching {
            val start = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, 443), 900)
            }
            ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
        }.getOrElse {
            -1
        }
    }

    companion object {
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
