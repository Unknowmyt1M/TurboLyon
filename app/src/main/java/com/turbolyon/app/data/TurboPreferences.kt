package com.turbolyon.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class TurboPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("turbo_lyon_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<TurboSettings> = _settings.asStateFlow()

    private val _sessions = MutableStateFlow(loadSessions())
    val sessions: StateFlow<List<GamingSession>> = _sessions.asStateFlow()

    fun updateSettings(transform: (TurboSettings) -> TurboSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        saveSettings(next)
    }

    fun getCustomGames(): Set<String> =
        prefs.getStringSet(KEY_CUSTOM_GAMES, emptySet())?.toSet() ?: emptySet()

    fun toggleCustomGame(packageName: String) {
        val current = getCustomGames().toMutableSet()
        if (!current.add(packageName)) {
            current.remove(packageName)
        }
        prefs.edit().putStringSet(KEY_CUSTOM_GAMES, current).apply()
    }

    fun getPinnedGames(): Set<String> =
        prefs.getStringSet(KEY_PINNED_GAMES, emptySet())?.toSet() ?: emptySet()

    fun togglePin(packageName: String) {
        val current = getPinnedGames().toMutableSet()
        if (!current.add(packageName)) {
            current.remove(packageName)
        }
        prefs.edit().putStringSet(KEY_PINNED_GAMES, current).apply()
    }

    fun getGameProfile(packageName: String, fallback: TurboProfile): TurboProfile {
        val raw = prefs.getString("${KEY_GAME_PROFILE_PREFIX}$packageName", null) ?: return fallback
        return runCatching { TurboProfile.valueOf(raw) }.getOrDefault(fallback)
    }

    fun setGameProfile(packageName: String, profile: TurboProfile) {
        prefs.edit().putString("${KEY_GAME_PROFILE_PREFIX}$packageName", profile.name).apply()
    }

    fun pruneUninstalledApps(installedPackages: Set<String>) {
        if (installedPackages.isEmpty()) return
        val editor = prefs.edit()
        var changed = false

        val custom = getCustomGames()
        val keptCustom = custom.filterTo(mutableSetOf()) { it in installedPackages }
        if (keptCustom.size != custom.size) {
            editor.putStringSet(KEY_CUSTOM_GAMES, keptCustom)
            changed = true
        }

        val pinned = getPinnedGames()
        val keptPinned = pinned.filterTo(mutableSetOf()) { it in installedPackages }
        if (keptPinned.size != pinned.size) {
            editor.putStringSet(KEY_PINNED_GAMES, keptPinned)
            changed = true
        }

        prefs.all.keys
            .filter { it.startsWith(KEY_GAME_PROFILE_PREFIX) }
            .forEach { key ->
                val pkg = key.removePrefix(KEY_GAME_PROFILE_PREFIX)
                if (pkg !in installedPackages) {
                    editor.remove(key)
                    changed = true
                }
            }

        if (changed) editor.apply()
    }

    fun saveRestoreState(state: RestorableSystemState) {
        val obj = JSONObject()
            .put("dndChanged", state.dndChanged)
            .put("origDnd", state.originalDndFilter)
            .put("appDnd", state.appliedDndFilter)
            .put("rotChanged", state.rotateChanged)
            .put("origRot", state.originalAutoRotate)
            .put("appRot", state.appliedAutoRotate)
            .put("briChanged", state.brightnessChanged)
            .put("origBriMode", state.originalBrightnessMode)
            .put("origBri", state.originalBrightness)
            .put("appBriMode", state.appliedBrightnessMode)
            .put("appBri", state.appliedBrightness)
            .put("ts", state.activeTimestampMs)
        // Use commit() so restore state survives sudden process termination
        prefs.edit().putString(KEY_RESTORE_STATE, obj.toString()).commit()
    }

    fun loadRestoreState(): RestorableSystemState? {
        val raw = prefs.getString(KEY_RESTORE_STATE, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            RestorableSystemState(
                dndChanged = obj.optBoolean("dndChanged", false),
                originalDndFilter = obj.optInt("origDnd", -1),
                appliedDndFilter = obj.optInt("appDnd", -1),
                rotateChanged = obj.optBoolean("rotChanged", false),
                originalAutoRotate = obj.optInt("origRot", -1),
                appliedAutoRotate = obj.optInt("appRot", -1),
                brightnessChanged = obj.optBoolean("briChanged", false),
                originalBrightnessMode = obj.optInt("origBriMode", -1),
                originalBrightness = obj.optInt("origBri", -1),
                appliedBrightnessMode = obj.optInt("appBriMode", -1),
                appliedBrightness = obj.optInt("appBri", -1),
                activeTimestampMs = obj.optLong("ts", 0L)
            )
        }.getOrNull()?.takeIf { it.hasAnyChange }
    }

    fun clearRestoreState() {
        prefs.edit().remove(KEY_RESTORE_STATE).commit()
    }

    fun recordSession(session: GamingSession) {
        val updated = (listOf(session) + _sessions.value).take(30)
        _sessions.value = updated
        saveSessions(updated)
    }

    fun clearSessions() {
        _sessions.value = emptyList()
        prefs.edit().remove(KEY_SESSIONS).apply()
    }

    fun getFloatingNote(): String =
        prefs.getString(KEY_FLOATING_NOTE, "") ?: ""

    fun saveFloatingNote(text: String) {
        prefs.edit().putString(KEY_FLOATING_NOTE, text).apply()
    }

    fun getFloatingApps(): Set<String> =
        prefs.getStringSet(KEY_FLOATING_APPS, null)?.toSet() ?: DEFAULT_FLOATING_APPS

    fun toggleFloatingApp(packageName: String) {
        val current = getFloatingApps().toMutableSet()
        if (!current.add(packageName)) {
            current.remove(packageName)
        }
        prefs.edit().putStringSet(KEY_FLOATING_APPS, current).apply()
    }

    private fun loadSettings(): TurboSettings {
        val profileRaw = prefs.getString("default_profile", TurboProfile.PERFORMANCE.name)
        val profile = runCatching { TurboProfile.valueOf(profileRaw ?: "") }
            .getOrDefault(TurboProfile.PERFORMANCE)

        return TurboSettings(
            autoDnd = prefs.getBoolean("auto_dnd", true),
            lockRotation = prefs.getBoolean("lock_rotation", true),
            keepScreenAwake = prefs.getBoolean("keep_awake", true),
            overrideBrightness = prefs.getBoolean("override_brightness", false),
            gamingBrightness = prefs.getInt("gaming_brightness", 180).coerceIn(20, 255),
            showFloatingHud = prefs.getBoolean("show_hud", true),
            showMiniHud = prefs.getBoolean("show_mini_hud", false),
            sidebarOnRight = prefs.getBoolean("sidebar_right", true),
            hudOpacity = prefs.getFloat("hud_opacity", 0.88f).coerceIn(0.45f, 1.0f),
            pollingIntervalSec = prefs.getInt("poll_sec", 1).coerceIn(1, 3),
            pingHost = prefs.getString("ping_host", "1.1.1.1") ?: "1.1.1.1",
            defaultProfile = profile,
            onboardingDone = prefs.getBoolean("onboarding_done", false)
        )
    }

    private fun saveSettings(s: TurboSettings) {
        prefs.edit()
            .putBoolean("auto_dnd", s.autoDnd)
            .putBoolean("lock_rotation", s.lockRotation)
            .putBoolean("keep_awake", s.keepScreenAwake)
            .putBoolean("override_brightness", s.overrideBrightness)
            .putInt("gaming_brightness", s.gamingBrightness)
            .putBoolean("show_hud", s.showFloatingHud)
            .putBoolean("show_mini_hud", s.showMiniHud)
            .putBoolean("sidebar_right", s.sidebarOnRight)
            .putFloat("hud_opacity", s.hudOpacity)
            .putInt("poll_sec", s.pollingIntervalSec)
            .putString("ping_host", s.pingHost)
            .putString("default_profile", s.defaultProfile.name)
            .putBoolean("onboarding_done", s.onboardingDone)
            .apply()
    }

    private fun loadSessions(): List<GamingSession> {
        val raw = prefs.getString(KEY_SESSIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val profile = runCatching {
                        TurboProfile.valueOf(obj.optString("profile", TurboProfile.PERFORMANCE.name))
                    }.getOrDefault(TurboProfile.PERFORMANCE)
                    add(
                        GamingSession(
                            id = obj.getString("id"),
                            packageName = obj.getString("pkg"),
                            gameName = obj.getString("name"),
                            profile = profile,
                            startedAtMs = obj.getLong("start"),
                            durationMs = obj.getLong("dur"),
                            peakTempC = obj.getDouble("peakTemp").toFloat(),
                            avgPingMs = obj.getInt("avgPing")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSessions(list: List<GamingSession>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("pkg", s.packageName)
                    .put("name", s.gameName)
                    .put("profile", s.profile.name)
                    .put("start", s.startedAtMs)
                    .put("dur", s.durationMs)
                    .put("peakTemp", s.peakTempC.toDouble())
                    .put("avgPing", s.avgPingMs)
            )
        }
        prefs.edit().putString(KEY_SESSIONS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_CUSTOM_GAMES = "custom_games"
        private const val KEY_PINNED_GAMES = "pinned_games"
        private const val KEY_GAME_PROFILE_PREFIX = "profile_"
        private const val KEY_SESSIONS = "gaming_sessions"
        private const val KEY_FLOATING_NOTE = "floating_note_text"
        private const val KEY_FLOATING_APPS = "floating_dock_apps"
        private const val KEY_RESTORE_STATE = "pending_system_restore"

        val DEFAULT_FLOATING_APPS = setOf(
            "com.whatsapp",
            "com.discord",
            "org.telegram.messenger",
            "com.google.android.youtube",
            "com.android.chrome"
        )
    }
}
