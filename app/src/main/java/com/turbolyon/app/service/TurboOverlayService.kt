package com.turbolyon.app.service

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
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
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.turbolyon.app.MainActivity
import com.turbolyon.app.R
import com.turbolyon.app.TurboLyonApp
import com.turbolyon.app.data.GamingSession
import com.turbolyon.app.data.TelemetryMonitor
import com.turbolyon.app.data.TelemetrySnapshot
import com.turbolyon.app.data.TurboProfile
import com.turbolyon.app.util.PermissionUtils
import com.turbolyon.app.util.SystemSettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs

class TurboOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private lateinit var windowManager: WindowManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private lateinit var miniApps: FloatingMiniApps

    private var handleView: View? = null
    private var groupView: View? = null
    private var sideBarView: View? = null
    private var miniHudView: TextView? = null
    private var isPanelOpen = false
    private var isCompactMode = false
    private var miniHudActive = false
    private var sideBarMode: String? = null // "bright" or "vol"
    private var boostResetRunnable: Runnable? = null

    private data class OverlayBounds(
        val screenW: Int,
        val screenH: Int,
        val safeMarginX: Int,
        val safeMarginTop: Int,
        val safeMarginBottom: Int,
        val stripWidth: Int,
        val panelWidth: Int,
        val gap: Int,
        val maxHeight: Int
    )

    private fun computeOverlayBounds(): OverlayBounds {
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val isLandscape = screenW > screenH
        val marginX = dp(if (isLandscape) 16 else 10)
        val marginTop = dp(if (isLandscape) 18 else 38)
        val marginBottom = dp(if (isLandscape) 18 else 48)
        val gap = dp(8)
        val usableW = (screenW - marginX * 2).coerceAtLeast(dp(240))
        val usableH = (screenH - marginTop - marginBottom).coerceAtLeast(dp(200))
        val stripW = dp(62).coerceAtMost((usableW * 0.22f).toInt().coerceAtLeast(dp(54)))
        val panelW = (usableW - stripW - gap).coerceIn(dp(220), dp(316))
        return OverlayBounds(
            screenW = screenW,
            screenH = screenH,
            safeMarginX = marginX,
            safeMarginTop = marginTop,
            safeMarginBottom = marginBottom,
            stripWidth = stripW,
            panelWidth = panelW,
            gap = gap,
            maxHeight = usableH
        )
    }

    // Saved panel position during session
    private var panelX = 0
    private var panelY = 0
    private var panelPosInitialized = false

    // Live UI references
    private var timerText: TextView? = null
    private var pingText: TextView? = null
    private var speedLineText: TextView? = null
    private var ramValText: TextView? = null
    private var tempValText: TextView? = null
    private var boostBtn: TextView? = null

    private var dndTile: LinearLayout? = null
    private var rotTile: LinearLayout? = null
    private var awakeTile: LinearLayout? = null
    private var brightTile: LinearLayout? = null
    private var hudTile: LinearLayout? = null
    private var volTile: LinearLayout? = null

    // Session tracking
    private var activePackage: String = ""
    private var activeGameName: String = "Game Session"
    private var activeProfile: TurboProfile = TurboProfile.PERFORMANCE
    private var sessionStartMs: Long = 0L
    private var timerStartMs: Long = 0L
    private var peakTempC: Float = 0f
    private var pingSum: Long = 0L
    private var pingCount: Int = 0
    private var sessionRecorded = false

    private var dndActive = false
    private var rotLocked = false
    private var awakeActive = false

    override fun onCreate() {
        super.onCreate()
        val app = application as TurboLyonApp
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        miniApps = FloatingMiniApps(applicationContext, windowManager, app.preferences)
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

        if (!isRunning) {
            sessionStartMs = System.currentTimeMillis()
            timerStartMs = sessionStartMs
            peakTempC = 0f
            pingSum = 0L
            pingCount = 0
            sessionRecorded = false
        }
        miniHudActive = settings.showMiniHud

        startForeground(NOTIFICATION_ID, buildNotification("Starting…"))
        val applied = SystemSettingsManager.applyForProfile(
            context = this,
            prefs = app.preferences,
            settings = settings,
            profile = activeProfile
        )
        dndActive = applied.dndApplied
        rotLocked = applied.rotationLocked
        awakeActive = settings.keepScreenAwake

        if (settings.showFloatingHud && Settings.canDrawOverlays(this)) {
            if (handleView == null) showEdgeHandle()
            if (miniHudActive && miniHudView == null) showMiniHud()
        } else if (!Settings.canDrawOverlays(this)) {
            removeOverlaysImmediate()
            miniApps.closeAll()
        }

        startObservingTelemetry()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Re-layout handle and open panel cleanly for new orientation/display dimensions
        val hadPanel = isPanelOpen
        if (hadPanel) {
            removeVerticalSideBar(immediate = true)
            clearPanelViewRefs()
            val g = groupView
            groupView = null
            safeRemoveView(g)
            isPanelOpen = false
            panelPosInitialized = false
            showTwoColumnGameTurbo()
        }
        handleView?.let { h ->
            if (h.isAttachedToWindow) {
                val lp = h.layoutParams as? WindowManager.LayoutParams
                if (lp != null) {
                    val bounds = computeOverlayBounds()
                    val maxY = (bounds.screenH - bounds.safeMarginBottom - dp(86)).coerceAtLeast(bounds.safeMarginTop)
                    lp.y = lp.y.coerceIn(bounds.safeMarginTop, maxY)
                    runCatching { windowManager.updateViewLayout(h, lp) }
                }
            }
        }
        clampOverlayToScreen(miniHudView)
        miniApps.onConfigurationChanged()
    }

    override fun onDestroy() {
        val app = application as TurboLyonApp
        collectJob?.cancel()
        collectJob = null
        app.telemetryMonitor.release(CONSUMER_ID)
        clearPendingCallbacks()
        miniApps.closeAll()
        removeOverlaysImmediate()
        SystemSettingsManager.restorePending(this, app.preferences)
        recordCurrentSessionOnce()
        scope.cancel()
        setRunning(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startObservingTelemetry() {
        val app = application as TurboLyonApp
        setRunning(true)
        app.telemetryMonitor.acquire(CONSUMER_ID)

        if (collectJob?.isActive == true) return
        collectJob = scope.launch {
            app.telemetryMonitor.snapshot.collect { snap ->
                // Gracefully tear down overlays if user revoked permission while running
                if (!Settings.canDrawOverlays(this@TurboOverlayService) &&
                    (handleView != null || groupView != null || miniHudView != null || sideBarView != null)
                ) {
                    miniApps.closeAll()
                    removeOverlaysImmediate()
                }
                processTelemetry(snap)
            }
        }
    }

    private fun processTelemetry(snap: TelemetrySnapshot) {
        if (snap.batteryTempC > peakTempC) peakTempC = snap.batteryTempC
        if (snap.pingMs >= 0) {
            pingSum += snap.pingMs
            pingCount++
        }
        updateOverlayMetrics(snap)
        val latencyText = if (snap.pingMs >= 0) "${snap.pingMs} ms TCP" else snap.latencyStatus.label
        val summary = "$latencyText  •  ↓${TelemetryMonitor.formatSpeed(snap.downloadBps)}  •  ${String.format("%.1f°C", snap.batteryTempC)}"
        runCatching { notificationManager.notify(NOTIFICATION_ID, buildNotification(summary)) }
    }

    private fun recordCurrentSessionOnce() {
        if (sessionRecorded || sessionStartMs <= 0L) return
        val duration = System.currentTimeMillis() - sessionStartMs
        if (duration < 5_000L) return
        sessionRecorded = true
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

    private fun safeAddView(view: View, params: WindowManager.LayoutParams): Boolean {
        if (!Settings.canDrawOverlays(this)) return false
        return runCatching {
            windowManager.addView(view, params)
            true
        }.getOrDefault(false)
    }

    private fun safeRemoveView(view: View?) {
        val v = view ?: return
        runCatching {
            if (v.isAttachedToWindow) {
                windowManager.removeView(v)
            }
        }
    }

    private fun clampOverlayToScreen(view: View?, onClamped: ((Int, Int) -> Unit)? = null) {
        val v = view ?: return
        if (!v.isAttachedToWindow) return
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return
        val dm = resources.displayMetrics
        val maxX = (dm.widthPixels - v.width.coerceAtLeast(dp(100))).coerceAtLeast(0)
        val maxY = (dm.heightPixels - v.height.coerceAtLeast(dp(80))).coerceAtLeast(0)
        lp.x = lp.x.coerceIn(0, maxX)
        lp.y = lp.y.coerceIn(0, maxY)
        onClamped?.invoke(lp.x, lp.y)
        runCatching { windowManager.updateViewLayout(v, lp) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showEdgeHandle() {
        if (handleView != null || !Settings.canDrawOverlays(this)) return
        val settings = (application as TurboLyonApp).preferences.settings.value
        val onRight = settings.sidebarOnRight
        val bounds = computeOverlayBounds()

        // Generous invisible touch target (24dp) around a slim 6dp glowing visual bar
        val touchContainer = FrameLayout(this).apply {
            alpha = 0f
        }
        val visualBar = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8).toFloat()
                setColor(Color.argb(215, 255, 255, 255))
                setStroke(dp(1), Color.argb(150, 124, 231, 255))
            }
        }
        val barGravity = (if (onRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
        touchContainer.addView(visualBar, FrameLayout.LayoutParams(dp(6), dp(72), barGravity))

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (awakeActive) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0)

        val params = WindowManager.LayoutParams(
            dp(24),
            dp(96),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (onRight) Gravity.END else Gravity.START) or Gravity.TOP
            y = bounds.safeMarginTop + dp(48)
        }

        var initialY = 0
        var touchY = 0f
        var moved = false
        touchContainer.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    touchY = event.rawY
                    moved = false
                    visualBar.animate().scaleX(1.45f).scaleY(0.95f).setDuration(110).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dy) > dp(6)) moved = true
                    val b = computeOverlayBounds()
                    val maxY = (b.screenH - b.safeMarginBottom - dp(96)).coerceAtLeast(b.safeMarginTop)
                    params.y = (initialY + dy).coerceIn(b.safeMarginTop, maxY)
                    if (touchContainer.isAttachedToWindow) {
                        runCatching { windowManager.updateViewLayout(touchContainer, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    visualBar.animate().scaleX(1f).scaleY(1f).setDuration(140)
                        .setInterpolator(OvershootInterpolator(1.2f)).start()
                    if (!moved && event.action == MotionEvent.ACTION_UP) togglePanel()
                    true
                }
                else -> false
            }
        }

        if (safeAddView(touchContainer, params)) {
            handleView = touchContainer
            touchContainer.animate().alpha(0.92f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private fun togglePanel() {
        if (isPanelOpen) closePanelAnimated() else showTwoColumnGameTurbo()
    }

    private fun switchCompactMode() {
        isCompactMode = !isCompactMode
        removeVerticalSideBar(immediate = true)
        clearPanelViewRefs()
        val g = groupView
        groupView = null
        safeRemoveView(g)
        isPanelOpen = false
        showTwoColumnGameTurbo()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showTwoColumnGameTurbo() {
        if (groupView != null || !Settings.canDrawOverlays(this)) return
        val app = application as TurboLyonApp
        val settings = app.preferences.settings.value
        val onRight = settings.sidebarOnRight
        val alphaInt = (settings.hudOpacity * 228).toInt().coerceIn(130, 245)
        val bounds = computeOverlayBounds()

        if (!panelPosInitialized) {
            val totalW = if (isCompactMode) bounds.panelWidth else bounds.stripWidth + bounds.gap + bounds.panelWidth
            panelX = if (onRight) {
                (bounds.screenW - totalW - bounds.safeMarginX).coerceAtLeast(bounds.safeMarginX)
            } else {
                bounds.safeMarginX
            }
            panelY = bounds.safeMarginTop
            panelPosInitialized = true
        } else {
            val totalW = if (isCompactMode) bounds.panelWidth else bounds.stripWidth + bounds.gap + bounds.panelWidth
            panelX = panelX.coerceIn(0, (bounds.screenW - totalW).coerceAtLeast(0))
            panelY = panelY.coerceIn(bounds.safeMarginTop, (bounds.screenH - bounds.safeMarginBottom - dp(120)).coerceAtLeast(bounds.safeMarginTop))
        }

        val group = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            alpha = 0f
            scaleX = 0.94f
            scaleY = 0.94f
            translationX = if (onRight) dp(28).toFloat() else -dp(28).toFloat()
        }

        if (isCompactMode) {
            group.addView(buildCompactGlassBar(alphaInt, bounds, group))
        } else {
            val appStrip = buildVerticalAppStrip(alphaInt, bounds)
            val mainPanel = buildMainGlassPanel(alphaInt, bounds, group)

            if (onRight) {
                group.addView(mainPanel)
                group.addView(spacerHorizontal(bounds.gap))
                group.addView(appStrip)
            } else {
                group.addView(appStrip)
                group.addView(spacerHorizontal(bounds.gap))
                group.addView(mainPanel)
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
            x = panelX
            y = panelY
        }

        group.tag = params

        if (safeAddView(group, params)) {
            groupView = group
            isPanelOpen = true
            updateOverlayMetrics(app.telemetryMonitor.snapshot.value)

            group.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .setDuration(240)
                .setInterpolator(OvershootInterpolator(0.85f))
                .start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildCompactGlassBar(
        alphaInt: Int,
        bounds: OverlayBounds,
        group: LinearLayout
    ): LinearLayout {
        val barWidth = bounds.panelWidth.coerceAtMost(dp(296))
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(alphaInt, 15, 19, 30))
                setStroke(dp(1), Color.argb(90, 124, 231, 255))
            }
            layoutParams = LinearLayout.LayoutParams(barWidth, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val statsCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pingText = TextView(this).apply {
            text = "— ms"
            setTextColor(Color.rgb(124, 231, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        tempValText = TextView(this).apply {
            text = "—°"
            setTextColor(Color.rgb(251, 191, 36))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(8), 0, 0, 0)
        }
        ramValText = TextView(this).apply {
            text = "—%"
            setTextColor(Color.rgb(167, 139, 250))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(8), 0, 0, 0)
        }
        titleRow.addView(pingText)
        titleRow.addView(tempValText)
        titleRow.addView(ramValText)
        statsCol.addView(titleRow)

        val expandBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(4) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(45, 124, 231, 255))
            }
            addView(
                makeVectorIcon(R.drawable.ic_gt_hud, Color.rgb(124, 231, 255), dp(18)),
                FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            )
            setOnClickListener { switchCompactMode() }
        }
        val closeBtn = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(30, 255, 255, 255))
            }
            addView(
                makeVectorIcon(R.drawable.ic_gt_close, Color.WHITE, dp(16)),
                FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
            )
            setOnClickListener { closePanelAnimated() }
        }

        bar.addView(statsCol)
        bar.addView(expandBtn)
        bar.addView(closeBtn)

        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        bar.setOnTouchListener { _, event ->
            val lp = group.tag as? WindowManager.LayoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = event.rawX; ty = event.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    val b = computeOverlayBounds()
                    val maxX = (b.screenW - group.width.coerceAtLeast(dp(120))).coerceAtLeast(0)
                    val maxY = (b.screenH - b.safeMarginBottom - group.height.coerceAtLeast(dp(48))).coerceAtLeast(b.safeMarginTop)
                    lp.x = (sx + (event.rawX - tx).toInt()).coerceIn(0, maxX)
                    lp.y = (sy + (event.rawY - ty).toInt()).coerceIn(b.safeMarginTop, maxY)
                    panelX = lp.x
                    panelY = lp.y
                    if (group.isAttachedToWindow) {
                        runCatching { windowManager.updateViewLayout(group, lp) }
                    }
                    true
                }
                else -> false
            }
        }
        return bar
    }

    private fun buildVerticalAppStrip(alphaInt: Int, bounds: OverlayBounds): LinearLayout {
        val stripHeight = bounds.maxHeight.coerceAtMost(dp(420))
        val stripShell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(alphaInt, 16, 20, 32))
                setStroke(dp(1), Color.argb(65, 255, 255, 255))
            }
            clipChildren = true
            clipToPadding = true
            layoutParams = LinearLayout.LayoutParams(bounds.stripWidth, stripHeight)
        }

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val iconList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(2), 0, dp(2))
        }

        val selectedPkgs = (application as TurboLyonApp).preferences.getFloatingApps()
        val validPkgs = selectedPkgs.filter { packageManager.getLaunchIntentForPackage(it) != null }

        validPkgs.forEach { pkg ->
            val iconDrawable = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()
            if (iconDrawable != null) {
                // Accessible 46dp touch target wrapping the app icon
                val holder = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                        bottomMargin = dp(4)
                    }
                    val img = ImageView(this@TurboOverlayService).apply {
                        setImageDrawable(iconDrawable)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = runCatching {
                            packageManager.getApplicationLabel(
                                packageManager.getApplicationInfo(pkg, 0)
                            ).toString()
                        }.getOrDefault(pkg)
                    }
                    addView(img, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
                    setOnClickListener { v ->
                        animatePress(v) {
                            closePanelAnimated()
                            launchInFreeform(pkg)
                        }
                    }
                }
                iconList.addView(holder)
            }
        }

        scroll.addView(iconList)
        stripShell.addView(scroll)

        val addBtn = FrameLayout(this).apply {
            contentDescription = "Edit floating apps"
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                topMargin = dp(6)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(42, 124, 231, 255))
                setStroke(dp(1), Color.argb(115, 124, 231, 255))
            }
            val plusIcon = makeVectorIcon(R.drawable.ic_gt_add, Color.rgb(124, 231, 255), dp(20))
            addView(plusIcon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            setOnClickListener { v ->
                animatePress(v) {
                    closePanelAnimated()
                    startActivity(
                        Intent(this@TurboOverlayService, MainActivity::class.java)
                            .putExtra(MainActivity.EXTRA_OPEN_DOCK_PICKER, true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
        stripShell.addView(addBtn)

        return stripShell
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildMainGlassPanel(
        alphaInt: Int,
        bounds: OverlayBounds,
        group: LinearLayout
    ): LinearLayout {
        val outerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(Color.argb(alphaInt, 15, 19, 30))
                setStroke(dp(1), Color.argb(72, 255, 255, 255))
            }
            clipChildren = true
            clipToPadding = true
            layoutParams = LinearLayout.LayoutParams(bounds.panelWidth, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        // Scrollable wrapper keeps every tool accessible even in short landscape height
        val contentScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Draggable Header Row
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, 0, dp(8))
        }
        val brandTitle = TextView(this).apply {
            text = "TURBO LYON"
            setTextColor(Color.rgb(74, 199, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.10f
        }
        timerText = TextView(this).apply {
            text = formatElapsed(System.currentTimeMillis() - timerStartMs)
            setTextColor(Color.rgb(94, 234, 212))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.argb(38, 94, 234, 212))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
            }
        }
        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        val compactBtn = FrameLayout(this).apply {
            contentDescription = "Compact mode"
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(28, 124, 231, 255))
            }
            addView(
                makeVectorIcon(R.drawable.ic_gt_hud, Color.rgb(124, 231, 255), dp(16)),
                FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
            )
            setOnClickListener { switchCompactMode() }
        }
        val closeBtn = FrameLayout(this).apply {
            contentDescription = "Close panel"
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(32, 255, 255, 255))
            }
            addView(
                makeVectorIcon(R.drawable.ic_gt_close, Color.argb(220, 255, 255, 255), dp(15)),
                FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER)
            )
            setOnClickListener { closePanelAnimated() }
        }
        header.addView(brandTitle)
        header.addView(timerText)
        header.addView(spacer)
        header.addView(compactBtn)
        header.addView(closeBtn)

        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        header.setOnTouchListener { _, event ->
            val lp = group.tag as? WindowManager.LayoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = lp.x; sy = lp.y; tx = event.rawX; ty = event.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val b = computeOverlayBounds()
                    val maxX = (b.screenW - group.width.coerceAtLeast(dp(160))).coerceAtLeast(0)
                    val maxY = (b.screenH - b.safeMarginBottom - group.height.coerceAtLeast(dp(160))).coerceAtLeast(b.safeMarginTop)
                    lp.x = (sx + (event.rawX - tx).toInt()).coerceIn(0, maxX)
                    lp.y = (sy + (event.rawY - ty).toInt()).coerceIn(b.safeMarginTop, maxY)
                    panelX = lp.x
                    panelY = lp.y
                    if (group.isAttachedToWindow) {
                        runCatching { windowManager.updateViewLayout(group, lp) }
                    }
                    true
                }
                else -> false
            }
        }
        outerPanel.addView(header)
        contentScroll.addView(panel)
        outerPanel.addView(
            contentScroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (bounds.maxHeight - dp(58)).coerceAtLeast(dp(140))
            )
        )

        // 2. Top Performance Split Box
        val topBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(9)
            }
        }

        val leftStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.MATCH_PARENT).apply {
                marginEnd = dp(8)
            }
        }
        val ramCard = makeMiniStatCard("RAM", "—%", Color.rgb(167, 139, 250)) { ramValText = it }
        (ramCard.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(7)
        val tempCard = makeMiniStatCard("Thermal", "—°", Color.rgb(251, 191, 36)) { tempValText = it }
        leftStack.addView(ramCard)
        leftStack.addView(tempCard)

        val rightHero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), dp(9), dp(11), dp(9))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb(26, 255, 255, 255))
                setStroke(dp(1), Color.argb(55, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val heroTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val heroTitle = TextView(this).apply {
            text = activeProfile.label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        pingText = TextView(this).apply {
            text = "— ms"
            setTextColor(Color.rgb(124, 231, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        heroTop.addView(heroTitle)
        heroTop.addView(pingText)
        rightHero.addView(heroTop)

        rightHero.addView(makeStatusLine("Auto-DND focus active", Color.rgb(124, 231, 255)))
        rightHero.addView(makeStatusLine("TCP latency (not ICMP)", Color.rgb(94, 234, 212)))
        speedLineText = makeStatusLine("Speed ↓0 KB/s", Color.rgb(167, 139, 250))
        rightHero.addView(speedLineText)

        boostBtn = TextView(this).apply {
            text = "Refresh Telemetry"
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(5, 17, 32))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(14, 165, 233), Color.rgb(124, 231, 255))
            ).apply {
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { v ->
                animatePress(v) {
                    val app = application as TurboLyonApp
                    scope.launch { app.telemetryMonitor.refreshNow() }
                    text = "Refreshed"
                    boostResetRunnable?.let { removeCallbacks(it) }
                    val r = Runnable { boostBtn?.text = "Refresh Telemetry" }
                    boostResetRunnable = r
                    postDelayed(r, 1100)
                }
            }
        }
        rightHero.addView(boostBtn)

        topBox.addView(leftStack)
        topBox.addView(rightHero)
        panel.addView(topBox)

        // 3. Middle 4-Column Crisp Icon Tools Grid
        val gridBox = GridLayout(this).apply {
            columnCount = 4
            rowCount = 3
            setPadding(dp(6), dp(6), dp(6), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb(24, 255, 255, 255))
                setStroke(dp(1), Color.argb(50, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(9)
            }
        }

        dndTile = makeIconGridTile(R.drawable.ic_gt_dnd, "DND", dndActive) {
            if (PermissionUtils.hasDndAccess(this)) {
                dndActive = !dndActive
                val filter = if (dndActive) {
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                } else {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                }
                val ok = runCatching {
                    notificationManager.setInterruptionFilter(filter)
                    true
                }.getOrDefault(false)
                if (ok) {
                    SystemSettingsManager.markUserAdjustedDnd((application as TurboLyonApp).preferences)
                    dndTile?.let { styleIconGridTile(it, dndActive) }
                } else {
                    dndActive = !dndActive
                }
            } else {
                PermissionUtils.openDndSettings(this)
            }
        }
        rotTile = makeIconGridTile(R.drawable.ic_gt_rotate, "Rotate", rotLocked) {
            if (PermissionUtils.checkAll(this).writeSettings) {
                rotLocked = !rotLocked
                val ok = runCatching {
                    Settings.System.putInt(
                        contentResolver,
                        Settings.System.ACCELEROMETER_ROTATION,
                        if (rotLocked) 0 else 1
                    )
                }.getOrDefault(false)
                if (ok) {
                    SystemSettingsManager.markUserAdjustedRotation((application as TurboLyonApp).preferences)
                    rotTile?.let { styleIconGridTile(it, rotLocked) }
                } else {
                    rotLocked = !rotLocked
                }
            } else {
                PermissionUtils.openWriteSettings(this)
            }
        }
        awakeTile = makeIconGridTile(R.drawable.ic_gt_awake, "Awake", awakeActive) {
            awakeActive = !awakeActive
            awakeTile?.let { styleIconGridTile(it, awakeActive) }
            refreshHandleFlags()
        }
        brightTile = makeIconGridTile(R.drawable.ic_gt_bright, "Bright", sideBarMode == "bright") {
            toggleVerticalSideBar("bright")
        }
        hudTile = makeIconGridTile(R.drawable.ic_gt_hud, "HUD", miniHudActive) {
            miniHudActive = !miniHudActive
            hudTile?.let { styleIconGridTile(it, miniHudActive) }
            if (miniHudActive) showMiniHud() else removeMiniHud()
        }
        volTile = makeIconGridTile(R.drawable.ic_gt_volume, "Vol", sideBarMode == "vol") {
            toggleVerticalSideBar("vol")
        }
        val notesTile = makeIconGridTile(R.drawable.ic_gt_notes, "Notes", false) {
            closePanelAnimated()
            miniApps.toggleNotes()
        }
        val browserTile = makeIconGridTile(R.drawable.ic_gt_browser, "Browser", false) {
            closePanelAnimated()
            miniApps.toggleBrowser()
        }
        val calcTile = makeIconGridTile(R.drawable.ic_gt_calc, "Calc", false) {
            closePanelAnimated()
            miniApps.toggleCalculator()
        }
        val resetTile = makeIconGridTile(R.drawable.ic_gt_reset, "Reset", false) {
            timerStartMs = System.currentTimeMillis()
            timerText?.text = "00:00"
        }
        val settingsTile = makeIconGridTile(R.drawable.ic_gt_settings, "App", false) {
            closePanelAnimated()
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        val stopTile = makeIconGridTile(R.drawable.ic_gt_stop, "Stop", false, Color.rgb(251, 113, 133)) {
            stopSelf()
        }

        listOf(
            dndTile!!, rotTile!!, awakeTile!!, brightTile!!,
            hudTile!!, volTile!!, notesTile, browserTile,
            calcTile, resetTile, settingsTile, stopTile
        ).forEach { gridBox.addView(it) }

        panel.addView(gridBox)

        // 4. Bottom 2 Big Hero Cards
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val timerHero = makeBottomHeroCard(R.drawable.ic_gt_timer, "Session Timer") {
            timerStartMs = System.currentTimeMillis()
            timerText?.text = "00:00"
        }
        (timerHero.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
        val guardHero = makeBottomHeroCard(R.drawable.ic_gt_guard, "Touch Guard") {
            closePanelAnimated()
            miniApps.toggleTouchGuard()
        }
        bottomRow.addView(timerHero)
        bottomRow.addView(guardHero)
        panel.addView(bottomRow)

        return outerPanel
    }

    private fun toggleVerticalSideBar(mode: String) {
        if (sideBarMode == mode) {
            removeVerticalSideBar()
            return
        }
        removeVerticalSideBar(immediate = true)
        sideBarMode = mode
        brightTile?.let { styleIconGridTile(it, mode == "bright") }
        volTile?.let { styleIconGridTile(it, mode == "vol") }
        showVerticalSideBar(mode)
    }

    private fun showVerticalSideBar(mode: String) {
        if (sideBarView != null || !Settings.canDrawOverlays(this)) return
        val app = application as TurboLyonApp
        val settings = app.preferences.settings.value
        val onRight = settings.sidebarOnRight
        val alphaInt = (settings.hudOpacity * 228).toInt().coerceIn(140, 245)

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(12), dp(8), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(alphaInt, 15, 20, 32))
                setStroke(dp(1), Color.argb(80, 255, 255, 255))
            }
            alpha = 0f
            translationX = if (onRight) -dp(24).toFloat() else dp(24).toFloat()
        }

        val iconRes = if (mode == "bright") R.drawable.ic_gt_bright else R.drawable.ic_gt_volume
        val icon = makeVectorIcon(iconRes, Color.rgb(124, 231, 255), dp(20))
        pill.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)).apply { bottomMargin = dp(10) })

        val valueLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }

        val isBright = mode == "bright"
        val maxVal = if (isBright) 255 else audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVal = if (isBright) {
            runCatching { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) }.getOrDefault(160)
        } else {
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        valueLabel.text = "${(curVal * 100 / maxVal)}%"

        val sliderHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(180))
        }
        val bar = SeekBar(this).apply {
            max = maxVal
            progress = curVal
            rotation = -90f
            layoutParams = FrameLayout.LayoutParams(dp(170), dp(34), Gravity.CENTER)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                    valueLabel.text = "${(value * 100 / maxVal)}%"
                    if (!fromUser) return
                    if (isBright) {
                        if (PermissionUtils.checkAll(this@TurboOverlayService).writeSettings) {
                            val ok = runCatching {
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
                            }.getOrDefault(false)
                            if (ok) {
                                SystemSettingsManager.markUserAdjustedBrightness(app.preferences)
                            }
                        } else {
                            PermissionUtils.openWriteSettings(this@TurboOverlayService)
                        }
                    } else {
                        runCatching {
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                        }
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        sliderHolder.addView(bar)
        pill.addView(sliderHolder)
        pill.addView(valueLabel)

        val params = WindowManager.LayoutParams(
            dp(48),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (onRight) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            x = dp(18)
        }

        if (safeAddView(pill, params)) {
            sideBarView = pill
            pill.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(220)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun removeVerticalSideBar(immediate: Boolean = false) {
        sideBarMode = null
        brightTile?.let { styleIconGridTile(it, false) }
        volTile?.let { styleIconGridTile(it, false) }
        val v = sideBarView ?: return
        sideBarView = null
        if (immediate) {
            safeRemoveView(v)
        } else {
            v.animate()
                .alpha(0f)
                .setDuration(150)
                .withEndAction { safeRemoveView(v) }
                .start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showMiniHud() {
        if (miniHudView != null || !Settings.canDrawOverlays(this)) return
        val settings = (application as TurboLyonApp).preferences.settings.value
        val pill = TextView(this).apply {
            text = "— ms TCP  |  —°C  |  —%"
            setTextColor(Color.rgb(124, 231, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb((settings.hudOpacity * 195).toInt(), 10, 15, 28))
                setStroke(dp(1), Color.argb(120, 124, 231, 255))
            }
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f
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
            y = dp(38)
        }

        var sx = 0
        var sy = 0
        var tx = 0f
        var ty = 0f
        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = params.x; sy = params.y; tx = event.rawX; ty = event.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dm = resources.displayMetrics
                    val maxX = (dm.widthPixels - pill.width.coerceAtLeast(dp(120))).coerceAtLeast(0)
                    val maxY = (dm.heightPixels - pill.height.coerceAtLeast(dp(40))).coerceAtLeast(0)
                    params.x = (sx + (event.rawX - tx).toInt()).coerceIn(0, maxX)
                    params.y = (sy + (event.rawY - ty).toInt()).coerceIn(0, maxY)
                    if (pill.isAttachedToWindow) {
                        runCatching { windowManager.updateViewLayout(pill, params) }
                    }
                    true
                }
                else -> false
            }
        }

        if (safeAddView(pill, params)) {
            miniHudView = pill
            pill.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
                .setInterpolator(OvershootInterpolator(1.0f)).start()
        }
    }

    private fun removeMiniHud() {
        val v = miniHudView ?: return
        miniHudView = null
        v.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(150)
            .withEndAction { safeRemoveView(v) }.start()
    }

    private fun makeMiniStatCard(
        label: String,
        initial: String,
        accent: Int,
        assign: (TextView) -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.argb(26, 255, 255, 255))
                setStroke(dp(1), Color.argb(55, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            val valTv = TextView(this@TurboOverlayService).apply {
                text = initial
                setTextColor(accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val lblTv = TextView(this@TurboOverlayService).apply {
                text = label
                setTextColor(Color.argb(175, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            }
            assign(valTv)
            addView(valTv)
            addView(lblTv)
        }
    }

    private fun makeStatusLine(text: String, dotColor: Int): TextView {
        return TextView(this).apply {
            this.text = "●  $text"
            setTextColor(Color.argb(200, 226, 232, 240))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(0, dp(3), 0, 0)
            setShadowLayer(
                4f, 0f, 0f,
                Color.argb(60, Color.red(dotColor), Color.green(dotColor), Color.blue(dotColor))
            )
        }
    }

    private fun makeIconGridTile(
        iconRes: Int,
        label: String,
        active: Boolean,
        customColor: Int? = null,
        onClick: () -> Unit
    ): LinearLayout {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(8), dp(4), dp(8))
            tag = Pair(iconRes, customColor)
            layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            val icon = makeVectorIcon(iconRes, customColor ?: Color.WHITE, dp(20))
            val lbl = TextView(this@TurboOverlayService).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setPadding(0, dp(4), 0, 0)
                gravity = Gravity.CENTER
            }
            addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)))
            addView(lbl)
            setOnClickListener { v -> animatePress(v) { onClick() } }
        }
        styleIconGridTile(tile, active)
        return tile
    }

    @Suppress("UNCHECKED_CAST")
    private fun styleIconGridTile(tile: LinearLayout, active: Boolean) {
        val pair = tile.tag as? Pair<Int, Int?>
        val customColor = pair?.second
        val tint = when {
            active -> Color.rgb(124, 231, 255)
            customColor != null -> customColor
            else -> Color.argb(230, 255, 255, 255)
        }
        tile.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            if (active) {
                setColor(Color.argb(56, 56, 189, 248))
                setStroke(dp(1), Color.argb(145, 124, 231, 255))
            } else {
                setColor(Color.argb(10, 255, 255, 255))
            }
        }
        val iv = tile.getChildAt(0) as? ImageView
        iv?.drawable?.let { DrawableCompat.setTint(it.mutate(), tint) }
        val tv = tile.getChildAt(1) as? TextView
        tv?.setTextColor(tint)
    }

    private fun makeBottomHeroCard(iconRes: Int, title: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(11), dp(10), dp(11))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.argb(28, 255, 255, 255))
                setStroke(dp(1), Color.argb(58, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val icon = makeVectorIcon(iconRes, Color.rgb(124, 231, 255), dp(19))
            val tv = TextView(this@TurboOverlayService).apply {
                text = title
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(dp(7), 0, 0, 0)
            }
            addView(icon, LinearLayout.LayoutParams(dp(19), dp(19)))
            addView(tv)
            setOnClickListener { v -> animatePress(v) { onClick() } }
        }
    }

    private fun makeVectorIcon(resId: Int, tint: Int, sizePx: Int): ImageView {
        val drawable = ContextCompat.getDrawable(this, resId)?.mutate()
        drawable?.let { DrawableCompat.setTint(it, tint) }
        return ImageView(this).apply {
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        }
    }

    private fun animatePress(view: View, action: () -> Unit) {
        view.animate()
            .scaleX(0.90f)
            .scaleY(0.90f)
            .setDuration(75)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(140)
                    .setInterpolator(OvershootInterpolator(1.6f))
                    .start()
                action()
            }
            .start()
    }

    private fun clearPendingCallbacks() {
        boostResetRunnable?.let { r -> boostBtn?.removeCallbacks(r) }
        boostResetRunnable = null
    }

    private fun clearPanelViewRefs() {
        clearPendingCallbacks()
        timerText = null
        pingText = null
        speedLineText = null
        ramValText = null
        tempValText = null
        boostBtn = null
        dndTile = null
        rotTile = null
        awakeTile = null
        brightTile = null
        hudTile = null
        volTile = null
    }

    private fun closePanelAnimated() {
        removeVerticalSideBar()
        val g = groupView ?: return
        groupView = null
        isPanelOpen = false
        clearPanelViewRefs()
        val onRight = (application as TurboLyonApp).preferences.settings.value.sidebarOnRight
        g.animate()
            .alpha(0f)
            .scaleX(0.93f)
            .scaleY(0.93f)
            .translationX(if (onRight) dp(24).toFloat() else -dp(24).toFloat())
            .setDuration(170)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { safeRemoveView(g) }
            .start()
    }

    private fun removeOverlaysImmediate() {
        clearPanelViewRefs()
        val sb = sideBarView; sideBarView = null; sideBarMode = null; safeRemoveView(sb)
        val g = groupView; groupView = null; safeRemoveView(g)
        val mh = miniHudView; miniHudView = null; safeRemoveView(mh)
        val h = handleView; handleView = null; safeRemoveView(h)
        isPanelOpen = false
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
        if (!handle.isAttachedToWindow) return
        val params = handle.layoutParams as? WindowManager.LayoutParams ?: return
        params.flags = if (awakeActive) {
            params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
        }
        runCatching { windowManager.updateViewLayout(handle, params) }
    }

    private fun updateOverlayMetrics(snap: TelemetrySnapshot) {
        val latencyStr = if (snap.pingMs >= 0) "${snap.pingMs} ms" else snap.latencyStatus.label
        val tempStr = String.format("%.1f°", snap.batteryTempC)
        pingText?.text = latencyStr
        ramValText?.text = "${snap.ramPercent}%"
        tempValText?.text = tempStr
        speedLineText?.text = "●  Speed ↓${TelemetryMonitor.formatSpeed(snap.downloadBps)}"
        timerText?.text = formatElapsed(System.currentTimeMillis() - timerStartMs)
        miniHudView?.text = "$latencyStr  |  ${String.format("%.1f°C", snap.batteryTempC)}  |  ${snap.ramPercent}%"
    }

    private fun formatElapsed(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    private fun spacerHorizontal(widthPx: Int): View =
        View(this).apply { layoutParams = LinearLayout.LayoutParams(widthPx, 1) }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, TurboOverlayService::class.java).setAction(ACTION_STOP),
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
        private const val CONSUMER_ID = "turbo_overlay_service"

        private val _isRunningFlow = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()

        @Volatile
        var isRunning: Boolean = false
            private set

        private fun setRunning(running: Boolean) {
            isRunning = running
            _isRunningFlow.value = running
        }

        fun start(context: Context, packageName: String, gameName: String, profile: TurboProfile) {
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
