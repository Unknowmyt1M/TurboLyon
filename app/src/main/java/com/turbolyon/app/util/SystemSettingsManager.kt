package com.turbolyon.app.util

import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import com.turbolyon.app.data.RestorableSystemState
import com.turbolyon.app.data.TurboPreferences
import com.turbolyon.app.data.TurboProfile
import com.turbolyon.app.data.TurboSettings

/**
 * Safely applies and restores DND, auto-rotation, and brightness changes.
 *
 * Reliability notes:
 * - Persists original + applied values synchronously via SharedPreferences.commit()
 *   so restoration can recover after unexpected process death on next app start.
 * - Never overwrites a setting if the user manually changed it while Turbo was active.
 * - Restores only settings that TurboLyon actually changed, and only once.
 * - Android may still prevent restoration if the user force-stops the app or revokes
 *   required system permissions until the app is opened again.
 */
object SystemSettingsManager {

    private val lock = Any()

    data class ApplyResult(
        val dndApplied: Boolean = false,
        val rotationLocked: Boolean = false,
        val brightnessOverridden: Boolean = false
    )

    fun applyForProfile(
        context: Context,
        prefs: TurboPreferences,
        settings: TurboSettings,
        profile: TurboProfile
    ): ApplyResult = synchronized(lock) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val resolver = context.contentResolver
        val existing = prefs.loadRestoreState() ?: RestorableSystemState()

        val shouldDnd = settings.autoDnd && profile != TurboProfile.BALANCED
        val shouldLockRot = settings.lockRotation && profile != TurboProfile.BALANCED
        val shouldBright = settings.overrideBrightness

        var dndChanged = existing.dndChanged
        var origDnd = existing.originalDndFilter
        var appDnd = existing.appliedDndFilter

        var rotChanged = existing.rotateChanged
        var origRot = existing.originalAutoRotate
        var appRot = existing.appliedAutoRotate

        var briChanged = existing.brightnessChanged
        var origBriMode = existing.originalBrightnessMode
        var origBri = existing.originalBrightness
        var appBriMode = existing.appliedBrightnessMode
        var appBri = existing.appliedBrightness

        var dndAppliedNow = false
        if (shouldDnd && PermissionUtils.hasDndAccess(context)) {
            val currentFilter = runCatching { nm.currentInterruptionFilter }.getOrNull()
            if (currentFilter != null && currentFilter != NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                if (!dndChanged) {
                    origDnd = currentFilter
                }
                val applied = runCatching {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    true
                }.getOrDefault(false)
                if (applied) {
                    dndChanged = true
                    appDnd = NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    dndAppliedNow = true
                }
            } else if (currentFilter == NotificationManager.INTERRUPTION_FILTER_PRIORITY) {
                dndAppliedNow = true
            }
        }

        var rotLockedNow = false
        var briAppliedNow = false
        if (Settings.System.canWrite(context)) {
            if (shouldLockRot) {
                val curRot = runCatching {
                    Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION)
                }.getOrNull()
                if (curRot != null && curRot != 0) {
                    if (!rotChanged) {
                        origRot = curRot
                    }
                    val ok = runCatching {
                        Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                    }.getOrDefault(false)
                    if (ok) {
                        rotChanged = true
                        appRot = 0
                        rotLockedNow = true
                    }
                } else if (curRot == 0) {
                    rotLockedNow = true
                }
            }

            if (shouldBright) {
                val targetBri = settings.gamingBrightness.coerceIn(20, 255)
                val curMode = runCatching {
                    Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
                }.getOrNull()
                val curBri = runCatching {
                    Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
                }.getOrNull()

                if (curMode != null && curBri != null) {
                    if (!briChanged) {
                        origBriMode = curMode
                        origBri = curBri
                    }
                    val okMode = runCatching {
                        Settings.System.putInt(
                            resolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                    }.getOrDefault(false)
                    val okBri = if (okMode) {
                        runCatching {
                            Settings.System.putInt(
                                resolver,
                                Settings.System.SCREEN_BRIGHTNESS,
                                targetBri
                            )
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (okMode && okBri) {
                        briChanged = true
                        appBriMode = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        appBri = targetBri
                        briAppliedNow = true
                    }
                }
            }
        }

        val updated = RestorableSystemState(
            dndChanged = dndChanged,
            originalDndFilter = origDnd,
            appliedDndFilter = appDnd,
            rotateChanged = rotChanged,
            originalAutoRotate = origRot,
            appliedAutoRotate = appRot,
            brightnessChanged = briChanged,
            originalBrightnessMode = origBriMode,
            originalBrightness = origBri,
            appliedBrightnessMode = appBriMode,
            appliedBrightness = appBri,
            activeTimestampMs = System.currentTimeMillis()
        )
        if (updated.hasAnyChange) {
            prefs.saveRestoreState(updated)
        }

        ApplyResult(
            dndApplied = dndAppliedNow,
            rotationLocked = rotLockedNow,
            brightnessOverridden = briAppliedNow
        )
    }

    /**
     * Records that the user manually modified brightness while Turbo was active,
     * so we avoid overwriting their manual adjustment when Turbo ends.
     */
    fun markUserAdjustedBrightness(prefs: TurboPreferences) = synchronized(lock) {
        val state = prefs.loadRestoreState() ?: return
        if (!state.brightnessChanged) return
        val next = state.copy(brightnessChanged = false)
        if (next.hasAnyChange) prefs.saveRestoreState(next) else prefs.clearRestoreState()
    }

    /**
     * Records that the user manually toggled rotation while Turbo was active.
     */
    fun markUserAdjustedRotation(prefs: TurboPreferences) = synchronized(lock) {
        val state = prefs.loadRestoreState() ?: return
        if (!state.rotateChanged) return
        val next = state.copy(rotateChanged = false)
        if (next.hasAnyChange) prefs.saveRestoreState(next) else prefs.clearRestoreState()
    }

    /**
     * Records that the user manually toggled DND while Turbo was active.
     */
    fun markUserAdjustedDnd(prefs: TurboPreferences) = synchronized(lock) {
        val state = prefs.loadRestoreState() ?: return
        if (!state.dndChanged) return
        val next = state.copy(dndChanged = false)
        if (next.hasAnyChange) prefs.saveRestoreState(next) else prefs.clearRestoreState()
    }

    /**
     * Restores persisted original values once, respecting any changes the user made
     * while Turbo mode was active.
     */
    fun restorePending(context: Context, prefs: TurboPreferences) = synchronized(lock) {
        val state = prefs.loadRestoreState() ?: return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val resolver = context.contentResolver

        // Restore DND only if we changed it, still have permission, and user didn't alter it
        if (state.dndChanged && state.originalDndFilter >= 0 && PermissionUtils.hasDndAccess(context)) {
            val current = runCatching { nm.currentInterruptionFilter }.getOrNull()
            if (current == state.appliedDndFilter) {
                runCatching { nm.setInterruptionFilter(state.originalDndFilter) }
            }
        }

        if (Settings.System.canWrite(context)) {
            // Restore auto-rotation only if current still matches what we applied
            if (state.rotateChanged && state.originalAutoRotate >= 0) {
                val curRot = runCatching {
                    Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION)
                }.getOrNull()
                if (curRot == state.appliedAutoRotate) {
                    runCatching {
                        Settings.System.putInt(
                            resolver,
                            Settings.System.ACCELEROMETER_ROTATION,
                            state.originalAutoRotate
                        )
                    }
                }
            }

            // Restore brightness only if mode & value still match what we applied
            if (state.brightnessChanged && state.originalBrightnessMode >= 0 && state.originalBrightness >= 0) {
                val curMode = runCatching {
                    Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
                }.getOrNull()
                val curBri = runCatching {
                    Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
                }.getOrNull()
                if (curMode == state.appliedBrightnessMode && curBri == state.appliedBrightness) {
                    runCatching {
                        Settings.System.putInt(
                            resolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            state.originalBrightnessMode
                        )
                        Settings.System.putInt(
                            resolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            state.originalBrightness
                        )
                    }
                }
            }
        }

        // Clear restore state once handled to prevent duplicate restores
        prefs.clearRestoreState()
    }
}
