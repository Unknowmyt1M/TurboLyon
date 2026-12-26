package com.turbolyon.app.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.turbolyon.app.TurboLyonApp
import com.turbolyon.app.data.GameApp
import com.turbolyon.app.data.GamingSession
import com.turbolyon.app.data.PermissionState
import com.turbolyon.app.data.TelemetrySnapshot
import com.turbolyon.app.data.TurboProfile
import com.turbolyon.app.data.TurboSettings
import com.turbolyon.app.service.TurboOverlayService
import com.turbolyon.app.util.PermissionUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TurboViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TurboLyonApp
    private val prefs = app.preferences
    private val repo = app.gameRepository
    private val monitor = app.telemetryMonitor

    val settings: StateFlow<TurboSettings> = prefs.settings
    val sessions: StateFlow<List<GamingSession>> = prefs.sessions

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    private val _pingHistory = MutableStateFlow<List<Float>>(emptyList())
    val pingHistory: StateFlow<List<Float>> = _pingHistory.asStateFlow()

    private val _speedHistory = MutableStateFlow<List<Float>>(emptyList())
    val speedHistory: StateFlow<List<Float>> = _speedHistory.asStateFlow()

    private val _tempHistory = MutableStateFlow<List<Float>>(emptyList())
    val tempHistory: StateFlow<List<Float>> = _tempHistory.asStateFlow()

    private val _games = MutableStateFlow<List<GameApp>>(emptyList())
    val games: StateFlow<List<GameApp>> = _games.asStateFlow()

    private val _allApps = MutableStateFlow<List<GameApp>>(emptyList())
    val allApps: StateFlow<List<GameApp>> = _allApps.asStateFlow()

    private val _floatingDockPkgs = MutableStateFlow(prefs.getFloatingApps())
    val floatingDockPkgs: StateFlow<Set<String>> = _floatingDockPkgs.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionUtils.checkAll(application))
    val permissions: StateFlow<PermissionState> = _permissions.asStateFlow()

    private val _turboActive = MutableStateFlow(TurboOverlayService.isRunning)
    val turboActive: StateFlow<Boolean> = _turboActive.asStateFlow()

    init {
        refreshGames()
        startTelemetry()
    }

    private fun startTelemetry() {
        viewModelScope.launch {
            while (isActive) {
                val cfg = settings.value
                val snap = monitor.sample(cfg.pingHost)
                _telemetry.value = snap
                _turboActive.value = TurboOverlayService.isRunning

                if (snap.pingMs >= 0) {
                    _pingHistory.value = (_pingHistory.value + snap.pingMs.toFloat()).takeLast(32)
                }
                val speedKb = (snap.downloadBps / 1024f)
                _speedHistory.value = (_speedHistory.value + speedKb).takeLast(32)
                _tempHistory.value = (_tempHistory.value + snap.batteryTempC).takeLast(32)

                delay(cfg.pollingIntervalSec * 1000L)
            }
        }
    }

    fun refreshPermissions() {
        _permissions.value = PermissionUtils.checkAll(app)
        _turboActive.value = TurboOverlayService.isRunning
    }

    fun refreshGames() {
        viewModelScope.launch {
            _games.value = repo.loadGames()
        }
    }

    fun loadAllAppsForPicker() {
        viewModelScope.launch {
            _allApps.value = repo.loadAllLaunchableApps()
        }
    }

    fun toggleCustomGame(packageName: String) {
        prefs.toggleCustomGame(packageName)
        refreshGames()
        loadAllAppsForPicker()
    }

    fun toggleFloatingDockApp(packageName: String) {
        prefs.toggleFloatingApp(packageName)
        _floatingDockPkgs.value = prefs.getFloatingApps()
    }

    fun togglePin(packageName: String) {
        prefs.togglePin(packageName)
        refreshGames()
    }

    fun setGameProfile(packageName: String, profile: TurboProfile) {
        prefs.setGameProfile(packageName, profile)
        refreshGames()
    }

    fun updateSettings(transform: (TurboSettings) -> TurboSettings) {
        prefs.updateSettings(transform)
    }

    fun clearSessions() {
        prefs.clearSessions()
    }

    fun toggleManualTurbo() {
        if (TurboOverlayService.isRunning) {
            TurboOverlayService.stop(app)
            _turboActive.value = false
        } else {
            TurboOverlayService.start(
                context = app,
                packageName = "manual",
                gameName = "Quick Turbo",
                profile = settings.value.defaultProfile
            )
            _turboActive.value = true
        }
    }

    fun launchGame(game: GameApp) {
        TurboOverlayService.start(
            context = app,
            packageName = game.packageName,
            gameName = game.label,
            profile = game.profile
        )
        _turboActive.value = true
        val launchIntent = app.packageManager.getLaunchIntentForPackage(game.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent != null) {
            runCatching { app.startActivity(launchIntent) }
        }
    }
}
