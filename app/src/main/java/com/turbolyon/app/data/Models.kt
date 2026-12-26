package com.turbolyon.app.data

import android.graphics.drawable.Drawable

enum class TurboProfile(val label: String, val subtitle: String) {
    BALANCED("Balanced", "Light HUD & gentle defaults"),
    PERFORMANCE("Performance", "Auto-DND + locked brightness"),
    ULTRA_FOCUS("Ultra Focus", "Full focus, rotation lock & awake")
}

data class GameApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isDetectedGame: Boolean,
    val isPinned: Boolean = false,
    val profile: TurboProfile = TurboProfile.PERFORMANCE,
    val lastPlayedMs: Long = 0L,
    val totalPlayMs: Long = 0L
)

data class TelemetrySnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 1L,
    val ramPercent: Int = 0,
    val batteryPercent: Int = 0,
    val batteryTempC: Float = 0f,
    val isCharging: Boolean = false,
    val downloadBps: Long = 0L,
    val uploadBps: Long = 0L,
    val pingMs: Int = -1,
    val jitterMs: Int = 0,
    val wifiRssiDbm: Int? = null,
    val wifiLinkMbps: Int? = null,
    val networkType: String = "Offline"
)

data class GamingSession(
    val id: String,
    val packageName: String,
    val gameName: String,
    val profile: TurboProfile,
    val startedAtMs: Long,
    val durationMs: Long,
    val peakTempC: Float,
    val avgPingMs: Int
)

data class TurboSettings(
    val autoDnd: Boolean = true,
    val lockRotation: Boolean = true,
    val keepScreenAwake: Boolean = true,
    val overrideBrightness: Boolean = false,
    val gamingBrightness: Int = 180,
    val showFloatingHud: Boolean = true,
    val showMiniHud: Boolean = false,
    val sidebarOnRight: Boolean = true,
    val hudOpacity: Float = 0.88f,
    val pollingIntervalSec: Int = 1,
    val pingHost: String = "1.1.1.1",
    val defaultProfile: TurboProfile = TurboProfile.PERFORMANCE,
    val onboardingDone: Boolean = false
)

data class PermissionState(
    val overlay: Boolean = false,
    val dnd: Boolean = false,
    val usageAccess: Boolean = false,
    val writeSettings: Boolean = false,
    val notifications: Boolean = true
)
