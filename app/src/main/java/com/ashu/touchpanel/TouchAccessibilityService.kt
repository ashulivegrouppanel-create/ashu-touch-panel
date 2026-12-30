package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Bundle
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
    private val currentText = StringBuilder()

    // Sirf Q-M (aur ginati toggle ON ho to 0-9) ke liye real key tap coordinates
    private fun getRealKeyTapCoords(ch: Char, showNumbers: Boolean): Pair<Float, Float>? {
        val c = ch.lowercaseChar()
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()

        val yNum  = h * 0.720f  // 1 2 3 4 5 6 7 8 9 0
        val yRow1 = h * 0.775f  // Q W E R T Y U I O P
        val yRow2 = h * 0.830f  // A S D F G H J K L
        val yRow3 = h * 0.885f  // Z X C V B N M

        if (showNumbers && c in '0'..'9') {
            val numRow = "1234567890"
            val idx = numRow.indexOf(c)
            if (idx != -1) return Pair(w * (0.05f + idx * 0.10f), yNum)
        }

        if (c !in 'a'..'z') return null

        "qwertyuiop".indexOf(c).takeIf { it != -1 }?.let {
            return Pair(w * (0.05f + it * 0.10f), yRow1)
        }
        "asdfghjkl".indexOf(c).takeIf { it != -1 }?.let {
            return Pair(w * (0.10f + it * 0.10f), yRow2)
        }
        "zxcvbnm".indexOf(c).takeIf { it != -1 }?.let {
            return Pair(w * (0.20f + it * 0.10f), yRow3)
        }
        return null
    }

    private fun triggerRealKeyVisual(ch: Char) {
        val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
        val showNumbers = prefs.getBoolean("show_number_row_effect", false)
        val coords = getRealKeyTapCoords(ch, showNumbers) ?: return
        performTap(coords.first, coords.second)
    }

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
                handler.postDelayed(this, 100L)
                return
            }

            val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
            val showNumbers = prefs.getBoolean("show_number_row_effect", false)

            // 0ms: poori line exact set (symbols/brackets/numbers safe) + real key taps
            if (delayMs <= 0L) {
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        message
                    )
                }
                inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

                val tapChars = message.filter { ch ->
                    val c = ch.lowercaseChar()
                    c in 'a'..'z' || (showNumbers && c in '0'..'9')
                }

                tapChars.forEachIndexed { idx, ch ->
                    handler.postDelayed({
                        if (isAutoTyping) triggerRealKeyVisual(ch)
                    }, idx * 22L)
                }

                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    moveToNextLine()
                }, (tapChars.length * 22L).coerceAtLeast(35L))
                return
            }

            // 1ms+: character-by-character live text + real key tap
            if (currentCharIndex < message.length) {
                val ch = message[currentCharIndex]
                currentText.append(ch)
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        currentText.toString()
                    )
                }
                inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                triggerRealKeyVisual(ch)
                currentCharIndex++
                handler.postDelayed(this, delayMs)
            } else {
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    moveToNextLine()
                }, 50L)
            }
        }
    }

    private fun moveToNextLine() {
        currentCharIndex = 0
        currentText.clear()
        currentIndex++

        if (currentIndex >= lines.size) {
            if (loopEnabled) {
                currentIndex = 0
            } else {
                stopAutoTyping()
                return
            }
        }
        val nextDelay = if (delayMs <= 0L) 20L else delayMs.coerceAtLeast(15L)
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
        currentText.clear()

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
        currentText.clear()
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

    fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 15))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
