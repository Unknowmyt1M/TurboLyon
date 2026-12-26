package com.turbolyon.app.service

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.turbolyon.app.MainActivity
import com.turbolyon.app.R
import com.turbolyon.app.TurboLyonApp
import com.turbolyon.app.data.GamingSession
import com.turbolyon.app.data.TelemetryMonitor
import com.turbolyon.app.data.TelemetrySnapshot
import com.turbolyon.app.data.TurboProfile
import com.turbolyon.app.util.PermissionUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs

class TurboOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private lateinit var windowManager: WindowManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private lateinit var miniApps: FloatingMiniApps

    private var handleView: View? = null
    private var panelView: View? = null
    private var miniHudView: TextView? = null
    private var isPanelOpen = false
    private var miniHudActive = false

    // Saved panel position so moving it persists during session
    private var panelX = 0
    private var panelY = 0
    private var panelPosInitialized = false

    // Live UI references inside expanded glass panel
    private var timerText: TextView? = null
    private var pingText: TextView? = null
    private var speedText: TextView? = null
    private var ramText: TextView? = null
    private var tempText: TextView? = null
    private var dndChip: TextView? = null
    private var rotChip: TextView? = null
    private var awakeChip: TextView? = null
    private var miniHudChip: TextView? = null

    // Session tracking
    private var activePackage: String = ""
    private var activeGameName: String = "Game Session"
    private var activeProfile: TurboProfile = TurboProfile.PERFORMANCE
    private var sessionStartMs: Long = 0L
    private var timerStartMs: Long = 0L
    private var peakTempC: Float = 0f
    private var pingSum: Long = 0L
    private var pingCount: Int = 0

    // Saved original system settings to restore cleanly on stop
    private var savedDndFilter: Int? = null
    private var savedAutoRotate: Int? = null
    private var savedBrightnessMode: Int? = null
    private var savedBrightness: Int? = null

    private var dndActive = false
    private var rotLocked = false
    private var awakeActive = false

    override fun onCreate() {
        super.onCreate()
        val app = application as TurboLyonApp
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        miniApps = FloatingMiniApps(this, windowManager, app.preferences)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val app = application as TurboLyonApp
        val settings = app.preferences.settings.value

        activePackage = intent?.getStringExtra(EXTRA_PACKAGE).orEmpty()
        activeGameName = intent?.getStringExtra(EXTRA_GAME_NAME) ?: "Turbo Session"
        activeProfile = runCatching {
            TurboProfile.valueOf(
                intent?.getStringExtra(EXTRA_PROFILE) ?: settings.defaultProfile.name
            )
        }.getOrDefault(settings.defaultProfile)

        sessionStartMs = System.currentTimeMillis()
        timerStartMs = sessionStartMs
        peakTempC = 0f
        pingSum = 0L
        pingCount = 0
        miniHudActive = settings.showMiniHud

        startForeground(NOTIFICATION_ID, buildNotification("Starting…"))
        applyGamingProfile()

        if (settings.showFloatingHud && Settings.canDrawOverlays(this)) {
            showEdgeHandle()
            if (miniHudActive) showMiniHud()
        }

        startTelemetryLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        miniApps.closeAll()
        removeOverlays()
        restoreSystemSettings()
        recordCurrentSession()
        scope.cancel()
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startTelemetryLoop() {
        isRunning = true
        monitorJob?.cancel()
        val app = application as TurboLyonApp
        monitorJob = scope.launch {
            while (isActive) {
                val settings = app.preferences.settings.value
                val snap = app.telemetryMonitor.sample(settings.pingHost)
                if (snap.batteryTempC > peakTempC) peakTempC = snap.batteryTempC
                if (snap.pingMs >= 0) {
                    pingSum += snap.pingMs
                    pingCount++
                }
                updateOverlayMetrics(snap)
                val summary = buildString {
                    append(if (snap.pingMs >= 0) "${snap.pingMs} ms" else "— ms")
                    append("  •  ↓${TelemetryMonitor.formatSpeed(snap.downloadBps)}")
                    append("  •  ${String.format("%.1f°C", snap.batteryTempC)}")
                }
                notificationManager.notify(NOTIFICATION_ID, buildNotification(summary))
                delay(settings.pollingIntervalSec * 1000L)
            }
        }
    }

    private fun applyGamingProfile() {
        val settings = (application as TurboLyonApp).preferences.settings.value
        val shouldDnd = settings.autoDnd && activeProfile != TurboProfile.BALANCED
        val shouldLockRot = settings.lockRotation && activeProfile != TurboProfile.BALANCED
        awakeActive = settings.keepScreenAwake

        if (shouldDnd && PermissionUtils.hasDndAccess(this)) {
            savedDndFilter = notificationManager.currentInterruptionFilter
            runCatching {
                notificationManager.setInterruptionFilter(
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                )
                dndActive = true
            }
        }

        if (PermissionUtils.checkAll(this).writeSettings) {
            if (shouldLockRot) {
                savedAutoRotate = runCatching {
                    Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION)
                }.getOrNull()
                runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.ACCELEROMETER_ROTATION,
                        0
                    )
                    rotLocked = true
                }
            }
            if (settings.overrideBrightness) {
                savedBrightnessMode = runCatching {
                    Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
                }.getOrNull()
                savedBrightness = runCatching {
                    Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                }.getOrNull()
                runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        settings.gamingBrightness.coerceIn(20, 255)
                    )
                }
            }
        }
    }

    private fun restoreSystemSettings() {
        savedDndFilter?.let { prev ->
            if (PermissionUtils.hasDndAccess(this)) {
                runCatching { notificationManager.setInterruptionFilter(prev) }
            }
        }
        if (PermissionUtils.checkAll(this).writeSettings) {
            savedAutoRotate?.let { prev ->
                runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.ACCELEROMETER_ROTATION,
                        prev
                    )
                }
            }
            savedBrightnessMode?.let { prev ->
                runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        prev
                    )
                }
            }
            savedBrightness?.let { prev ->
                runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        prev
                    )
                }
            }
        }
    }

    private fun recordCurrentSession() {
        val duration = System.currentTimeMillis() - sessionStartMs
        if (duration < 5_000L) return
        val avgPing = if (pingCount > 0) (pingSum / pingCount).toInt() else -1
        val session = GamingSession(
            id = UUID.randomUUID().toString(),
            packageName = activePackage.ifBlank { "manual" },
            gameName = activeGameName,
            profile = activeProfile,
            startedAtMs = sessionStartMs,
            durationMs = duration,
            peakTempC = peakTempC,
            avgPingMs = avgPing
        )
        (application as TurboLyonApp).preferences.recordSession(session)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showEdgeHandle() {
        if (handleView != null) return
        val settings = (application as TurboLyonApp).preferences.settings.value
        val onRight = settings.sidebarOnRight

        val handle = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
                setColor(Color.argb((settings.hudOpacity * 190).toInt(), 124, 231, 255))
                setStroke(dp(1), Color.argb(200, 255, 255, 255))
            }
        }

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (awakeActive) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0)

        val params = WindowManager.LayoutParams(
            dp(9),
            dp(78),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            y = -dp(60)
        }

        var initialY = 0
        var touchY = 0f
        var moved = false
        handle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dy) > dp(6)) moved = true
                    params.y = initialY + dy
                    runCatching { windowManager.updateViewLayout(handle, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(handle, params)
            handleView = handle
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showMiniHud() {
        if (miniHudView != null) return
        val settings = (application as TurboLyonApp).preferences.settings.value
        val pill = TextView(this).apply {
            text = "— ms  •  —°C  •  —%"
            setTextColor(Color.rgb(124, 231, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb((settings.hudOpacity * 185).toInt(), 8, 14, 28))
                setStroke(dp(1), Color.argb(110, 124, 231, 255))
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(44)
        }

        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = params.x
                    sy = params.y
                    tx = event.rawX
                    ty = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = sx + (event.rawX - tx).toInt()
                    params.y = sy + (event.rawY - ty).toInt()
                    runCatching { windowManager.updateViewLayout(pill, params) }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(pill, params)
            miniHudView = pill
        }
    }

    private fun removeMiniHud() {
        miniHudView?.let { runCatching { windowManager.removeView(it) } }
        miniHudView = null
    }

    private fun togglePanel() {
        if (isPanelOpen) {
            removePanel()
        } else {
            showGlassPanel()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showGlassPanel() {
        if (panelView != null) return
        val settings = (application as TurboLyonApp).preferences.settings.value

        if (!panelPosInitialized) {
            panelX = dp(22)
            panelY = dp(86)
            panelPosInitialized = true
        }

        val params = WindowManager.LayoutParams(
            dp(292),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = panelX
            y = panelY
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(Color.argb((settings.hudOpacity * 234).toInt(), 11, 17, 34))
                setStroke(dp(1), Color.argb(115, 255, 255, 255))
            }
        }

        // Draggable Header Bar (move entire panel anywhere!)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }
        val title = TextView(this).apply {
            text = "⠿  Turbo Lyon"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        timerText = TextView(this).apply {
            text = formatElapsed(System.currentTimeMillis() - timerStartMs)
            setTextColor(Color.rgb(94, 234, 212))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(0, 0, dp(10), 0)
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.argb(215, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { removePanel() }
        }
        headerRow.addView(title)
        headerRow.addView(timerText)
        headerRow.addView(closeBtn)

        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        headerRow.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = params.x
                    sy = params.y
                    tx = event.rawX
                    ty = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = sx + (event.rawX - tx).toInt()
                    params.y = sy + (event.rawY - ty).toInt()
                    panelX = params.x
                    panelY = params.y
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                else -> false
            }
        }
        root.addView(headerRow)

        val subtitle = TextView(this).apply {
            text = "$activeGameName • ${activeProfile.label} • Drag bar to move"
            setTextColor(Color.argb(165, 165, 210, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(dp(2), 0, 0, dp(10))
        }
        root.addView(subtitle)

        // Metrics Grid (2x2 Glass tiles)
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(10))
        }
        pingText = makeStatTile("PING", "— ms", Color.rgb(124, 231, 255)).also {
            row1.addView(it.first)
        }.second
        ramText = makeStatTile("RAM", "—%", Color.rgb(167, 139, 250)).also {
            row1.addView(it.first)
        }.second
        speedText = makeStatTile("SPEED", "0 KB/s", Color.rgb(94, 234, 212)).also {
            row2.addView(it.first)
        }.second
        tempText = makeStatTile("TEMP", "—°C", Color.rgb(251, 191, 36)).also {
            row2.addView(it.first)
        }.second
        root.addView(row1)
        root.addView(row2)

        // MIUI Game Turbo Quick Tools (2 rows of 3)
        root.addView(makeSectionLabel("QUICK TOOLS"))
        val toolsRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(5))
        }
        dndChip = makeToggleChip("DND", dndActive) {
            if (PermissionUtils.hasDndAccess(this)) {
                dndActive = !dndActive
                val filter = if (dndActive) {
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                } else {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                }
                runCatching { notificationManager.setInterruptionFilter(filter) }
                styleToggleChip(dndChip!!, dndActive)
            } else {
                PermissionUtils.openDndSettings(this)
            }
        }
        rotChip = makeToggleChip("Lock Rot", rotLocked) {
            if (PermissionUtils.checkAll(this).writeSettings) {
                rotLocked = !rotLocked
                runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.ACCELEROMETER_ROTATION,
                        if (rotLocked) 0 else 1
                    )
                }
                styleToggleChip(rotChip!!, rotLocked)
            } else {
                PermissionUtils.openWriteSettings(this)
            }
        }
        awakeChip = makeToggleChip("Awake", awakeActive) {
            awakeActive = !awakeActive
            styleToggleChip(awakeChip!!, awakeActive)
            refreshHandleFlags()
        }
        toolsRow1.addView(dndChip)
        toolsRow1.addView(rotChip)
        toolsRow1.addView(awakeChip)
        root.addView(toolsRow1)

        val toolsRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        miniHudChip = makeToggleChip("Mini HUD", miniHudActive) {
            miniHudActive = !miniHudActive
            styleToggleChip(miniHudChip!!, miniHudActive)
            if (miniHudActive) showMiniHud() else removeMiniHud()
        }
        val guardChip = makeToggleChip("Touch Guard", false) {
            removePanel()
            miniApps.toggleTouchGuard()
        }
        val resetTimerChip = makeToggleChip("Reset Timer", false) {
            timerStartMs = System.currentTimeMillis()
            timerText?.text = "00:00"
        }
        toolsRow2.addView(miniHudChip)
        toolsRow2.addView(guardChip)
        toolsRow2.addView(resetTimerChip)
        root.addView(toolsRow2)

        // Floating Apps Dock (MIUI Game Turbo style)
        root.addView(makeSectionLabel("FLOATING APPS"))
        val appsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, dp(4), 0, dp(10))
        }
        val appsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        appsRow.addView(makeAppPill("🌐 Browser") {
            removePanel()
            miniApps.toggleBrowser()
        })
        appsRow.addView(makeAppPill("📝 Notes") {
            removePanel()
            miniApps.toggleNotes()
        })
        appsRow.addView(makeAppPill("🧮 Calc") {
            removePanel()
            miniApps.toggleCalculator()
        })
        // Add shortcut pills for common installed apps in freeform/multi-window mode
        val quickPkgs = listOf(
            "com.whatsapp" to "WhatsApp",
            "com.discord" to "Discord",
            "org.telegram.messenger" to "Telegram",
            "com.google.android.youtube" to "YouTube"
        )
        quickPkgs.forEach { (pkg, name) ->
            if (packageManager.getLaunchIntentForPackage(pkg) != null) {
                appsRow.addView(makeAppPill("↗ $name") {
                    removePanel()
                    launchInFreeform(pkg)
                })
            }
        }
        appsScroll.addView(appsRow)
        root.addView(appsScroll)

        // Brightness slider (if allowed)
        if (PermissionUtils.checkAll(this).writeSettings) {
            val currentBright = runCatching {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrDefault(160)
            root.addView(makeSliderLabel("Brightness"))
            val slider = SeekBar(this).apply {
                max = 255
                progress = currentBright
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                        if (fromUser) {
                            runCatching {
                                Settings.System.putInt(
                                    contentResolver,
                                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                                )
                                Settings.System.putInt(
                                    contentResolver,
                                    Settings.System.SCREEN_BRIGHTNESS,
                                    value.coerceIn(10, 255)
                                )
                            }
                        }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            root.addView(slider)
        }

        // Media Volume slider
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        root.addView(makeSliderLabel("Media Volume"))
        val volSlider = SeekBar(this).apply {
            max = maxVol
            progress = curVol
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        runCatching {
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                        }
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(volSlider)

        // Bottom Action Buttons
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val openAppBtn = Button(this).apply {
            text = "Open App"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(72, 124, 231, 255))
                setStroke(dp(1), Color.argb(125, 124, 231, 255))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                removePanel()
                startActivity(
                    Intent(this@TurboOverlayService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        val stopBtn = Button(this).apply {
            text = "Stop Turbo"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(90, 248, 113, 113))
                setStroke(dp(1), Color.argb(140, 248, 113, 113))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener { stopSelf() }
        }
        btnRow.addView(openAppBtn)
        btnRow.addView(stopBtn)
        root.addView(btnRow)

        runCatching {
            windowManager.addView(root, params)
            panelView = root
            isPanelOpen = true
        }
    }

    private fun launchInFreeform(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        runCatching {
            val opts = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                opts.launchBounds = Rect(dp(40), dp(120), dp(340), dp(560))
            }
            startActivity(intent, opts.toBundle())
        }.onFailure {
            runCatching { startActivity(intent) }
        }
    }

    private fun refreshHandleFlags() {
        val handle = handleView ?: return
        val params = handle.layoutParams as? WindowManager.LayoutParams ?: return
        params.flags = if (awakeActive) {
            params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        }
        runCatching { windowManager.updateViewLayout(handle, params) }
    }

    private fun makeSectionLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.argb(140, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(dp(2), dp(2), 0, 0)
        }
    }

    private fun makeSliderLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(Color.argb(180, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(2), dp(2), 0, 0)
        }
    }

    private fun makeStatTile(label: String, initialValue: String, accent: Int): Pair<LinearLayout, TextView> {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(38, 255, 255, 255))
                setStroke(dp(1), Color.argb(45, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
        }
        val labelView = TextView(this).apply {
            text = label
            setTextColor(Color.argb(150, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valueView = TextView(this).apply {
            text = initialValue
            setTextColor(accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        tile.addView(labelView)
        tile.addView(valueView)
        return tile to valueView
    }

    private fun makeAppPill(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.argb(48, 167, 139, 250))
                setStroke(dp(1), Color.argb(95, 167, 139, 250))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeToggleChip(label: String, active: Boolean, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            styleToggleChip(this, active)
            setOnClickListener { onClick() }
        }
    }

    private fun styleToggleChip(chip: TextView, active: Boolean) {
        chip.setTextColor(if (active) Color.rgb(6, 12, 26) else Color.argb(220, 255, 255, 255))
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            if (active) {
                setColor(Color.rgb(124, 231, 255))
            } else {
                setColor(Color.argb(38, 255, 255, 255))
                setStroke(dp(1), Color.argb(65, 255, 255, 255))
            }
        }
    }

    private fun updateOverlayMetrics(snap: TelemetrySnapshot) {
        val pingStr = if (snap.pingMs >= 0) "${snap.pingMs} ms" else "— ms"
        val tempStr = String.format("%.1f°C", snap.batteryTempC)
        pingText?.text = pingStr
        ramText?.text = "${snap.ramPercent}%"
        speedText?.text = "↓${TelemetryMonitor.formatSpeed(snap.downloadBps)}"
        tempText?.text = tempStr
        timerText?.text = formatElapsed(System.currentTimeMillis() - timerStartMs)
        miniHudView?.text = "$pingStr  •  $tempStr  •  ${snap.ramPercent}%"
    }

    private fun formatElapsed(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun removePanel() {
        panelView?.let { runCatching { windowManager.removeView(it) } }
        panelView = null
        timerText = null
        pingText = null
        speedText = null
        ramText = null
        tempText = null
        dndChip = null
        rotChip = null
        awakeChip = null
        miniHudChip = null
        isPanelOpen = false
    }

    private fun removeOverlays() {
        removePanel()
        removeMiniHud()
        handleView?.let { runCatching { windowManager.removeView(it) } }
        handleView = null
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TurboOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, TurboLyonApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Turbo Lyon • $activeGameName")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val ACTION_STOP = "com.turbolyon.app.STOP_TURBO"
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_GAME_NAME = "extra_game_name"
        const val EXTRA_PROFILE = "extra_profile"
        private const val NOTIFICATION_ID = 7001

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(
            context: Context,
            packageName: String,
            gameName: String,
            profile: TurboProfile
        ) {
            val intent = Intent(context, TurboOverlayService::class.java).apply {
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_GAME_NAME, gameName)
                putExtra(EXTRA_PROFILE, profile.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TurboOverlayService::class.java))
        }
    }
}
