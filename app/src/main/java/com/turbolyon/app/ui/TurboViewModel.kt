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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TurboViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TurboLyonApp
    private val prefs = app.preferences
    private val repo = app.gameRepository
    private val monitor = app.telemetryMonitor

    val settings: StateFlow<TurboSettings> = prefs.settings
    val sessions: StateFlow<List<GamingSession>> = prefs.sessions

    // Single shared telemetry stream owned by TelemetryMonitor
    val telemetry: StateFlow<TelemetrySnapshot> = monitor.snapshot
    val pingHistory: StateFlow<List<Float>> = monitor.latencyHistory
    val speedHistory: StateFlow<List<Float>> = monitor.speedHistory
    val tempHistory: StateFlow<List<Float>> = monitor.tempHistory

    private val _games = MutableStateFlow<List<GameApp>>(emptyList())
    val games: StateFlow<List<GameApp>> = _games.asStateFlow()

    private val _allApps = MutableStateFlow<List<GameApp>>(emptyList())
    val allApps: StateFlow<List<GameApp>> = _allApps.asStateFlow()

    private val _floatingDockPkgs = MutableStateFlow(prefs.getFloatingApps())
    val floatingDockPkgs: StateFlow<Set<String>> = _floatingDockPkgs.asStateFlow()

    private val _permissions = MutableStateFlow(PermissionUtils.checkAll(application))
    val permissions: StateFlow<PermissionState> = _permissions.asStateFlow()

    val turboActive: StateFlow<Boolean> = TurboOverlayService.isRunningFlow

    init {
        refreshGames()
        monitor.acquire(CONSUMER_ID)
    }

    override fun onCleared() {
        monitor.release(CONSUMER_ID)
        super.onCleared()
    }

    fun refreshPermissions() {
        _permissions.value = PermissionUtils.checkAll(app)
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
        } else {
            TurboOverlayService.start(
                context = app,
                packageName = "manual",
                gameName = "Quick Turbo",
                profile = settings.value.defaultProfile
            )
        }
    }

    fun launchGame(game: GameApp) {
        val launchIntent = app.packageManager.getLaunchIntentForPackage(game.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent == null) {
            // Game may have been uninstalled; refresh list safely
            refreshGames()
            return
        }
        val assignedProfile = prefs.getGameProfile(game.packageName, settings.value.defaultProfile)
        TurboOverlayService.start(
            context = app,
            packageName = game.packageName,
            gameName = game.label,
            profile = assignedProfile
        )
        runCatching { app.startActivity(launchIntent) }
    }

    companion object {
        private const val CONSUMER_ID = "turbo_viewmodel"
    }
}
