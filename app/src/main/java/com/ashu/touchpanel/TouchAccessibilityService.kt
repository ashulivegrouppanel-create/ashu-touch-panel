package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class TouchAccessibilityService : AccessibilityService() {

    companion object {
        var instance: TouchAccessibilityService? = null
        var isAutoTyping = false
        var lines: List<String> = emptyList()
        var currentIndex = 0
        var delayMs: Long = 100L
        var loopEnabled = true
    }

    private val handler = Handler(Looper.getMainLooper())
    private var currentCharIndex = 0

    // Universal QWERTY + Number Row Relative Map (sabhi keyboards ke liye)
    private fun getKeyCoordinates(ch: Char): Pair<Float, Float>? {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()

        // Standard keyboard height ke hisaab se 5 rows
        val yNum   = h * 0.720f  // 1 2 3 4 5 6 7 8 9 0
        val yRow1  = h * 0.775f  // Q W E R T Y U I O P
        val yRow2  = h * 0.830f  // A S D F G H J K L
        val yRow3  = h * 0.885f  // Z X C V B N M
        val ySpace = h * 0.940f  // SPACEBAR

        val c = ch.lowercaseChar()

        val numRow = "1234567890"
        numRow.indexOf(c).takeIf { it != -1 }?.let { idx ->
            return Pair(w * (0.05f + idx * 0.10f), yNum)
        }

        val row1 = "qwertyuiop"
        row1.indexOf(c).takeIf { it != -1 }?.let { idx ->
            return Pair(w * (0.05f + idx * 0.10f), yRow1)
        }

        val row2 = "asdfghjkl"
        row2.indexOf(c).takeIf { it != -1 }?.let { idx ->
            return Pair(w * (0.10f + idx * 0.10f), yRow2)
        }

        val row3 = "zxcvbnm"
        row3.indexOf(c).takeIf { it != -1 }?.let { idx ->
            return Pair(w * (0.20f + idx * 0.10f), yRow3)
        }

        if (c == ' ') {
            return Pair(w * 0.50f, ySpace)
        }

        return null
    }

    private val autoTypeRunnable = object : Runnable {
        override fun run() {
            if (!isAutoTyping || lines.isEmpty()) return

            val message = lines[currentIndex].trim()
            if (message.isEmpty()) {
                moveToNextLine()
                return
            }

            if (currentCharIndex < message.length) {
                val ch = message[currentCharIndex]
                val coords = getKeyCoordinates(ch)

                if (coords != null) {
                    performTap(coords.first, coords.second)
                }

                currentCharIndex++
                // 0 ms par bhi 55ms rakha hai taaki keyboard ka asli press popup dikhe
                val nextTapDelay = if (delayMs <= 0L) 55L else delayMs.coerceAtLeast(30L)
                handler.postDelayed(this, nextTapDelay)
            } else {
                // Line poori hone par turant Send button click karo
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    moveToNextLine()
                }, 80L)
            }
        }
    }

    private fun moveToNextLine() {
        currentCharIndex = 0
        currentIndex++

        if (currentIndex >= lines.size) {
            if (loopEnabled) {
                currentIndex = 0
            } else {
                stopAutoTyping()
                return
            }
        }
        val nextDelay = if (delayMs <= 0L) 60L else delayMs.coerceAtLeast(40L)
        handler.postDelayed(autoTypeRunnable, nextDelay)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event?.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                // Volume Up: Turant START (bina panel dikhaye)
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (!isAutoTyping) {
                        val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
                        val speedMs = prefs.getLong("auto_type_speed", 100L)
                        val loop = prefs.getBoolean("auto_type_loop", true)
                        val savedLines = FloatingPanelService.loadedFileLines

                        if (savedLines.isNotEmpty()) {
                            FloatingPanelService.instance?.hidePanel()
                            startAutoTyping(savedLines, speedMs, loop)
                            return true
                        }
                    }
                }
                // Volume Down: Turant STOP aur panel wapas dikhao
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
        currentCharIndex = 0

        if (lines.isNotEmpty()) {
            isAutoTyping = true
            handler.removeCallbacksAndMessages(null)
            handler.post(autoTypeRunnable)
        }
    }

    fun stopAutoTyping() {
        isAutoTyping = false
        handler.removeCallbacksAndMessages(null)
        currentCharIndex = 0
        FloatingPanelService.instance?.showPanel()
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

    fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 35))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
