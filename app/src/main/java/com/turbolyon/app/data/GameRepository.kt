package com.turbolyon.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GameRepository(
    private val context: Context,
    private val prefs: TurboPreferences
) {
    private val pm: PackageManager = context.packageManager

    suspend fun loadGames(): List<GameApp> = withContext(Dispatchers.IO) {
        val custom = prefs.getCustomGames()
        val pinned = prefs.getPinnedGames()
        val defaultProfile = prefs.settings.value.defaultProfile
        val selfPkg = context.packageName

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = pm.queryIntentActivities(mainIntent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != selfPkg }

        // Clean up stale profile/pin/custom entries for uninstalled games
        prefs.pruneUninstalledApps(launchable.toSet())

        launchable.mapNotNull { pkg ->
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                ?: return@mapNotNull null
            val isGame = isGameApp(appInfo)
            if (!isGame && pkg !in custom) return@mapNotNull null
            GameApp(
                packageName = pkg,
                label = pm.getApplicationLabel(appInfo).toString(),
                icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull(),
                isDetectedGame = isGame,
                isPinned = pkg in pinned,
                profile = prefs.getGameProfile(pkg, defaultProfile)
            )
        }.sortedWith(compareByDescending<GameApp> { it.isPinned }.thenBy { it.label.lowercase() })
    }

    suspend fun loadAllLaunchableApps(): List<GameApp> = withContext(Dispatchers.IO) {
        val custom = prefs.getCustomGames()
        val selfPkg = context.packageName
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(mainIntent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != selfPkg }
            .mapNotNull { pkg ->
                val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                    ?: return@mapNotNull null
                val isGame = isGameApp(appInfo)
                GameApp(
                    packageName = pkg,
                    label = pm.getApplicationLabel(appInfo).toString(),
                    icon = runCatching { pm.getApplicationIcon(pkg) }.getOrNull(),
                    isDetectedGame = isGame,
                    isPinned = isGame || pkg in custom
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    @Suppress("DEPRECATION")
    private fun isGameApp(info: ApplicationInfo): Boolean {
        val categoryGame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            info.category == ApplicationInfo.CATEGORY_GAME
        } else {
            false
        }
        val flagGame = (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        return categoryGame || flagGame
    }
}
