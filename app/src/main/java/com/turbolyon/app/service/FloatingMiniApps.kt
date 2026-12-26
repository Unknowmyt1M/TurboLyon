package com.turbolyon.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.turbolyon.app.data.TurboPreferences

class FloatingMiniApps(
    private val context: Context,
    private val windowManager: WindowManager,
    private val prefs: TurboPreferences
) {
    private var browserView: View? = null
    private var webView: WebView? = null
    private var notesView: View? = null
    private var calcView: View? = null
    private var touchGuardView: View? = null

    fun closeAll() {
        closeBrowser()
        closeNotes()
        closeCalculator()
        closeTouchGuard()
    }

    fun toggleBrowser() {
        if (browserView != null) closeBrowser() else openBrowser()
    }

    fun toggleNotes() {
        if (notesView != null) closeNotes() else openNotes()
    }

    fun toggleCalculator() {
        if (calcView != null) closeCalculator() else openCalculator()
    }

    fun toggleTouchGuard() {
        if (touchGuardView != null) closeTouchGuard() else openTouchGuard()
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun openBrowser() {
        val params = createFloatingParams(dp(300), dp(390), focusable = true)

        val root = createGlassFrame()
        val header = createDraggableHeader("Mini Browser", params, root) { closeBrowser() }
        root.addView(header)

        // Address bar row
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(6))
        }
        val backBtn = makeIconBtn("‹") {
            if (webView?.canGoBack() == true) webView?.goBack()
        }
        val urlInput = EditText(context).apply {
            hint = "Search or URL"
            setText("https://duckduckgo.com")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(130, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.argb(40, 255, 255, 255))
                setStroke(dp(1), Color.argb(55, 255, 255, 255))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
        }
        val reloadBtn = makeIconBtn("↻") { webView?.reload() }

        bar.addView(backBtn)
        bar.addView(urlInput)
        bar.addView(reloadBtn)
        root.addView(bar)

        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!url.isNullOrBlank()) urlInput.setText(url)
                }
            }
            loadUrl("https://duckduckgo.com")
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        webView = wv

        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                val raw = urlInput.text.toString().trim()
                val target = when {
                    raw.startsWith("http://") || raw.startsWith("https://") -> raw
                    raw.contains(".") && !raw.contains(" ") -> "https://$raw"
                    else -> "https://duckduckgo.com/?q=${raw.replace(" ", "+")}"
                }
                wv.loadUrl(target)
                true
            } else false
        }

        root.addView(wv)

        runCatching {
            windowManager.addView(root, params)
            browserView = root
        }
    }

    private fun closeBrowser() {
        webView?.destroy()
        webView = null
        browserView?.let { runCatching { windowManager.removeView(it) } }
        browserView = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openNotes() {
        val params = createFloatingParams(dp(260), dp(260), focusable = true)

        val root = createGlassFrame()
        root.addView(createDraggableHeader("Quick Notes", params, root) { closeNotes() })

        val editor = EditText(context).apply {
            setText(prefs.getFloatingNote())
            hint = "Redeem codes, builds, reminders…"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(120, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12), dp(8), dp(12), dp(12))
            background = null
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    prefs.saveFloatingNote(s?.toString().orEmpty())
                }
            })
        }
        root.addView(editor)

        runCatching {
            windowManager.addView(root, params)
            notesView = root
        }
    }

    private fun closeNotes() {
        notesView?.let { runCatching { windowManager.removeView(it) } }
        notesView = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openCalculator() {
        val params = createFloatingParams(dp(230), WindowManager.LayoutParams.WRAP_CONTENT, focusable = false)

        val root = createGlassFrame()
        root.addView(createDraggableHeader("Calculator", params, root) { closeCalculator() })

        var expr = ""
        var currentOp = ""
        var firstVal = 0.0
        var resetNext = false

        val display = TextView(context).apply {
            text = "0"
            setTextColor(Color.rgb(124, 231, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.END
            setPadding(dp(12), dp(6), dp(12), dp(8))
        }
        root.addView(display)

        fun eval(a: Double, b: Double, op: String): Double = when (op) {
            "+" -> a + b
            "−" -> a - b
            "×" -> a * b
            "÷" -> if (b != 0.0) a / b else 0.0
            else -> b
        }

        fun formatNum(d: Double): String {
            return if (d == d.toLong().toDouble()) d.toLong().toString() else String.format("%.4f", d).trimEnd('0').trimEnd('.')
        }

        val grid = GridLayout(context).apply {
            columnCount = 4
            rowCount = 4
            setPadding(dp(8), dp(2), dp(8), dp(10))
        }

        val buttons = listOf(
            "7", "8", "9", "÷",
            "4", "5", "6", "×",
            "1", "2", "3", "−",
            "C", "0", "=", "+"
        )

        buttons.forEach { label ->
            val isOp = label in listOf("÷", "×", "−", "+", "=")
            val isClear = label == "C"
            val btn = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(
                    when {
                        isClear -> Color.rgb(251, 113, 133)
                        isOp -> Color.rgb(124, 231, 255)
                        else -> Color.WHITE
                    }
                )
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(
                        if (isOp) Color.argb(48, 124, 231, 255)
                        else Color.argb(30, 255, 255, 255)
                    )
                }
                layoutParams = GridLayout.LayoutParams().apply {
                    width = dp(48)
                    height = dp(40)
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
                setOnClickListener {
                    when (label) {
                        "C" -> {
                            expr = ""
                            currentOp = ""
                            firstVal = 0.0
                            resetNext = false
                            display.text = "0"
                        }
                        "÷", "×", "−", "+" -> {
                            firstVal = expr.toDoubleOrNull() ?: firstVal
                            currentOp = label
                            resetNext = true
                        }
                        "=" -> {
                            if (currentOp.isNotEmpty()) {
                                val second = expr.toDoubleOrNull() ?: firstVal
                                val res = eval(firstVal, second, currentOp)
                                expr = formatNum(res)
                                display.text = expr
                                currentOp = ""
                                resetNext = true
                            }
                        }
                        else -> {
                            if (resetNext) {
                                expr = ""
                                resetNext = false
                            }
                            if (expr.length < 10) {
                                expr += label
                                display.text = expr
                            }
                        }
                    }
                }
            }
            grid.addView(btn)
        }
        root.addView(grid)

        runCatching {
            windowManager.addView(root, params)
            calcView = root
        }
    }

    private fun closeCalculator() {
        calcView?.let { runCatching { windowManager.removeView(it) } }
        calcView = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun openTouchGuard() {
        if (touchGuardView != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )

        val shield = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(218, 4, 7, 16))
        }

        val lockLabel = TextView(context).apply {
            text = "Touch Guard Active"
            setTextColor(Color.rgb(124, 231, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val hintLabel = TextView(context).apply {
            text = "Game stays running with accidental touches blocked"
            setTextColor(Color.argb(170, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(6), 0, dp(22))
        }
        val unlockBtn = TextView(context).apply {
            text = "Tap twice to Unlock"
            setTextColor(Color.rgb(6, 12, 26))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(22), dp(12), dp(22), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.rgb(124, 231, 255))
            }
            var lastTap = 0L
            setOnClickListener {
                val now = System.currentTimeMillis()
                if (now - lastTap < 450L) {
                    closeTouchGuard()
                } else {
                    lastTap = now
                    text = "Tap once more!"
                }
            }
        }

        shield.addView(lockLabel)
        shield.addView(hintLabel)
        shield.addView(unlockBtn)

        runCatching {
            windowManager.addView(shield, params)
            touchGuardView = shield
        }
    }

    private fun closeTouchGuard() {
        touchGuardView?.let { runCatching { windowManager.removeView(it) } }
        touchGuardView = null
    }

    private fun createGlassFrame(): LinearLayout {
        val opacity = prefs.settings.value.hudOpacity
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb((opacity * 238).toInt(), 11, 17, 34))
                setStroke(dp(1), Color.argb(105, 255, 255, 255))
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createDraggableHeader(
        title: String,
        params: WindowManager.LayoutParams,
        hostView: View,
        onClose: () -> Unit
    ): LinearLayout {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(10), dp(8))
        }
        val titleTv = TextView(context).apply {
            text = "⠿  $title"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeTv = TextView(context).apply {
            text = "✕"
            setTextColor(Color.argb(210, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(10), dp(2), dp(6), dp(2))
            setOnClickListener { onClose() }
        }
        header.addView(titleTv)
        header.addView(closeTv)

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        header.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    runCatching { windowManager.updateViewLayout(hostView, params) }
                    true
                }
                else -> false
            }
        }
        return header
    }

    private fun makeIconBtn(symbol: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = symbol
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener { onClick() }
        }
    }

    private fun createFloatingParams(
        width: Int,
        height: Int,
        focusable: Boolean
    ): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(32)
            y = dp(110)
        }
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()
}
