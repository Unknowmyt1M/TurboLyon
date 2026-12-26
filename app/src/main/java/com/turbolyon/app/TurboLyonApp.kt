package com.turbolyon.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.turbolyon.app.data.GameRepository
import com.turbolyon.app.data.TelemetryMonitor
import com.turbolyon.app.data.TurboPreferences
import com.turbolyon.app.service.TurboOverlayService
import com.turbolyon.app.util.SystemSettingsManager

class TurboLyonApp : Application() {

    lateinit var preferences: TurboPreferences
        private set

    lateinit var gameRepository: GameRepository
        private set

    lateinit var telemetryMonitor: TelemetryMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = TurboPreferences(this)
        gameRepository = GameRepository(this, preferences)
        telemetryMonitor = TelemetryMonitor(this, preferences)
        createNotificationChannels()

        // Recover any system setting changes left behind if the process was killed
        if (!TurboOverlayService.isRunning) {
            SystemSettingsManager.restorePending(this, preferences)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_OVERLAY,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.overlay_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_OVERLAY = "turbo_lyon_overlay"
    }
}
