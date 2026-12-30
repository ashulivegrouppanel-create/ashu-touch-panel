package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView

class TouchAccessibilityService : AccessibilityService() {

    companion object {
        var instance: TouchAccessibilityService? = null
        var isAutoTyping = false
        var lines: List<String> = emptyList()
        var currentIndex = 0
        var delayMs: Long = 0L
        var loopEnabled = true
    }

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var previewView: TextView? = null
    private var isPreviewAdded = false

    // QWERTY कीबोर्ड पर हर अक्षर की अनुमानित स्क्रीन पोज़िशन (x: 0.0–1.0, y: कीबोर्ड के ऊपर से नीचे)
    private val keyPositions = mapOf(
        'q' to Pair(0.06f, 0.68f), 'w' to Pair(0.15f, 0.68f), 'e' to Pair(0.25f, 0.68f),
        'r' to Pair(0.35f, 0.68f), 't' to Pair(0.45f, 0.68f), 'y' to Pair(0.55f, 0.68f),
        'u' to Pair(0.65f, 0.68f), 'i' to Pair(0.75f, 0.68f), 'o' to Pair(0.85f, 0.68f),
        'p' to Pair(0.94f, 0.68f),
        'a' to Pair(0.10f, 0.76f), 's' to Pair(0.20f, 0.76f), 'd' to Pair(0.30f, 0.76f),
        'f' to Pair(0.40f, 0.76f), 'g' to Pair(0.50f, 0.76f), 'h' to Pair(0.60f, 0.76f),
        'j' to Pair(0.70f, 0.76f), 'k' to Pair(0.80f, 0.76f), 'l' to Pair(0.90f, 0.76f),
        'z' to Pair(0.20f, 0.84f), 'x' to Pair(0.30f, 0.84f), 'c' to Pair(0.40f, 0.84f),
        'v' to Pair(0.50f, 0.84f), 'b' to Pair(0.60f, 0.84f), 'n' to Pair(0.70f, 0.84f),
        'm' to Pair(0.80f, 0.84f),
        ' ' to Pair(0.50f, 0.92f)
    )

    private val autoTypeRunnable = object : Runnable {
        override fun run() {
            if (!isAutoTyping || lines.isEmpty()) return

            val message = lines[currentIndex].trim()
            if (message.isEmpty()) {
                moveToNextLine()
                return
            }

            val inputNode = findEditableNode(rootInActiveWindow)
            if (inputNode == null) {
                handler.postDelayed(this, 50L)
                return
            }

            // 1. विजुअल की-प्रेस बबल दिखाएं (बिना रियल टच किए)
            val firstLetters = message.lowercase().filter { it in keyPositions.keys }.take(4)
            firstLetters.forEachIndexed { idx, ch ->
                handler.postDelayed({
                    if (isAutoTyping) showKeyPreview(ch)
                }, (idx * 18L))
            }

            // 2. Super-fast: पूरी लाइन एक साथ मैसेज बॉक्स में डालें
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    message
                )
            }
            inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

            // 3. तुरंत Send बटन क्लिक करें
            val sendDelay = if (delayMs <= 0L) 15L else delayMs.coerceAtLeast(15L)
            handler.postDelayed({
                if (!isAutoTyping) return@postDelayed
                val sendNode = findSendButton(rootInActiveWindow)
                sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                moveToNextLine()
            }, sendDelay)
        }
    }

    private fun moveToNextLine() {
        currentIndex++
        if (currentIndex >= lines.size) {
            if (loopEnabled) {
                currentIndex = 0
            } else {
                stopAutoTyping()
                return
            }
        }
        val nextDelay = if (delayMs <= 0L) 15L else delayMs.coerceAtLeast(15L)
        handler.postDelayed(autoTypeRunnable, nextDelay)
    }

    private fun initPreviewOverlay() {
        if (windowManager == null) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        }
        if (previewView == null) {
            previewView = TextView(this).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 18f
                    setColor(Color.argb(210, 220, 38, 38)) // रेड की-प्रेस हाईलाइट
                }
                setPadding(24, 12, 24, 12)
            }
        }
    }

    private fun showKeyPreview(ch: Char) {
        try {
            initPreviewOverlay()
            val pos = keyPositions[ch] ?: return
            val metrics = resources.displayMetrics
            val screenW = metrics.widthPixels
            val screenH = metrics.heightPixels

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (screenW * pos.first).toInt() - 40
                y = (screenH * pos.second).toInt() - 40
            }

            previewView?.text = if (ch == ' ') "␣" else ch.uppercaseChar().toString()

            if (!isPreviewAdded) {
                windowManager?.addView(previewView, params)
                isPreviewAdded = true
            } else {
                windowManager?.updateViewLayout(previewView, params)
            }
        } catch (_: Exception) {
        }
    }

    private fun hideKeyPreview() {
        try {
            if (isPreviewAdded && previewView != null) {
                windowManager?.removeView(previewView)
                isPreviewAdded = false
            }
        } catch (_: Exception) {
            isPreviewAdded = false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        initPreviewOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event?.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (!isAutoTyping) {
                        val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
                        val speedMs = prefs.getLong("auto_type_speed", 0L)
                        val loop = prefs.getBoolean("auto_type_loop", true)
                        val savedLines = FloatingPanelService.loadedFileLines

                        if (savedLines.isNotEmpty()) {
                            FloatingPanelService.instance?.hidePanel()
                            startAutoTyping(savedLines, speedMs, loop)
                            return true
                        }
                    }
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (isAutoTyping) {
                        stopAutoTyping()
                        return true
                    }
                }
            }
        }
        return super.onKeyEvent(event)
    }

    override fun onInterrupt() {
        stopAutoTyping()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAutoTyping()
        instance = null
    }

    fun startAutoTyping(newLines: List<String>, speedMs: Long, loop: Boolean) {
        lines = newLines.filter { it.isNotBlank() }
        delayMs = speedMs
        loopEnabled = loop
        currentIndex = 0

        if (lines.isNotEmpty()) {
            isAutoTyping = true
            handler.removeCallbacksAndMessages(null)
            handler.post(autoTypeRunnable)
        }
    }

    fun stopAutoTyping() {
        isAutoTyping = false
        handler.removeCallbacksAndMessages(null)
        hideKeyPreview()
        FloatingPanelService.instance?.showPanel()
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val found = findEditableNode(node.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun findSendButton(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val viewId = node.viewIdResourceName?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""

        if (node.isClickable && (desc.contains("send") || viewId.contains("send") || text == "send" || text == "भेजें")) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findSendButton(node.getChild(i))
            if (found != null) return found
        }
        return null
    }
}
