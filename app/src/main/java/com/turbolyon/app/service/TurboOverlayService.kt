package com.turbolyon.app.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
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

    private var handleView: View? = null
    private var panelView: View? = null
    private var isPanelOpen = false

    // Live UI references inside expanded glass panel
    private var pingText: TextView? = null
    private var speedText: TextView? = null
    private var ramText: TextView? = null
    private var tempText: TextView? = null
    private var dndChip: TextView? = null
    private var rotChip: TextView? = null
    private var awakeChip: TextView? = null

    // Session tracking
    private var activePackage: String = ""
    private var activeGameName: String = "Game Session"
    private var activeProfile: TurboProfile = TurboProfile.PERFORMANCE
    private var sessionStartMs: Long = 0L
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
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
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
        peakTempC = 0f
        pingSum = 0L
        pingCount = 0

        startForeground(NOTIFICATION_ID, buildNotification("Starting…"))
        applyGamingProfile()

        if (settings.showFloatingHud && Settings.canDrawOverlays(this)) {
            showEdgeHandle()
        }

        startTelemetryLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        monitorJob?.cancel()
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
                setColor(Color.argb((settings.hudOpacity * 170).toInt(), 124, 231, 255))
                setStroke(dp(1), Color.argb(180, 255, 255, 255))
            }
        }

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (awakeActive) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0)

        val params = WindowManager.LayoutParams(
            dp(8),
            dp(72),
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

    private fun togglePanel() {
        if (isPanelOpen) {
            removePanel()
        } else {
            showGlassPanel()
        }
    }

    private fun showGlassPanel() {
        if (panelView != null) return
        val settings = (application as TurboLyonApp).preferences.settings.value
        val onRight = settings.sidebarOnRight

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb((settings.hudOpacity * 225).toInt(), 14, 20, 38))
                setStroke(dp(1), Color.argb(95, 255, 255, 255))
            }
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "Turbo Lyon"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(8), dp(2), dp(2), dp(2))
            setOnClickListener { removePanel() }
        }
        titleRow.addView(title)
        titleRow.addView(closeBtn)
        root.addView(titleRow)

        val subtitle = TextView(this).apply {
            text = "$activeGameName • ${activeProfile.label}"
            setTextColor(Color.argb(175, 165, 210, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(0, dp(2), 0, dp(10))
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

        // Quick Toggles
        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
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
        chipsRow.addView(dndChip)
        chipsRow.addView(rotChip)
        chipsRow.addView(awakeChip)
        root.addView(chipsRow)

        // Brightness slider (if allowed)
        if (PermissionUtils.checkAll(this).writeSettings) {
            val currentBright = runCatching {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrDefault(160)
            val sliderLabel = TextView(this).apply {
                text = "Brightness"
                setTextColor(Color.argb(180, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            }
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
            root.addView(sliderLabel)
            root.addView(slider)
        }

        // Action Buttons
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        val openAppBtn = Button(this).apply {
            text = "Open App"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(70, 124, 231, 255))
                setStroke(dp(1), Color.argb(120, 124, 231, 255))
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
                setColor(Color.argb(85, 248, 113, 113))
                setStroke(dp(1), Color.argb(130, 248, 113, 113))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginStart = dp(6)
            }
            setOnClickListener { stopSelf() }
        }
        btnRow.addView(openAppBtn)
        btnRow.addView(stopBtn)
        root.addView(btnRow)

        val params = WindowManager.LayoutParams(
            dp(260),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            x = dp(14)
        }

        runCatching {
            windowManager.addView(root, params)
            panelView = root
            isPanelOpen = true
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

    private fun makeToggleChip(label: String, active: Boolean, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            styleToggleChip(this, active)
            setOnClickListener { onClick() }
        }
    }

    private fun styleToggleChip(chip: TextView, active: Boolean) {
        chip.setTextColor(if (active) Color.rgb(6, 12, 26) else Color.argb(215, 255, 255, 255))
        chip.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            if (active) {
                setColor(Color.rgb(124, 231, 255))
            } else {
                setColor(Color.argb(35, 255, 255, 255))
                setStroke(dp(1), Color.argb(65, 255, 255, 255))
            }
        }
    }

    private fun updateOverlayMetrics(snap: TelemetrySnapshot) {
        pingText?.text = if (snap.pingMs >= 0) "${snap.pingMs} ms" else "— ms"
        ramText?.text = "${snap.ramPercent}%"
        speedText?.text = "↓${TelemetryMonitor.formatSpeed(snap.downloadBps)}"
        tempText?.text = String.format("%.1f°C", snap.batteryTempC)
    }

    private fun removePanel() {
        panelView?.let { runCatching { windowManager.removeView(it) } }
        panelView = null
        pingText = null
        speedText = null
        ramText = null
        tempText = null
        dndChip = null
        rotChip = null
        awakeChip = null
        isPanelOpen = false
    }

    private fun removeOverlays() {
        removePanel()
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
