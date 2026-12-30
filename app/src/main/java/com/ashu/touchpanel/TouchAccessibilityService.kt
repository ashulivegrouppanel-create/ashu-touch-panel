package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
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
        var delayMs: Long = 100L // Speed control (e.g. 0, 1, 60, 100 ms)
        var loopEnabled = true
    }

    private val handler = Handler(Looper.getMainLooper())
    private var currentCharIndex = 0
    private val currentText = StringBuilder()

    private val autoTypeRunnable = object : Runnable {
        override fun run() {
            if (!isAutoTyping || lines.isEmpty()) return

            val message = lines[currentIndex].trim()
            if (message.isEmpty()) {
                moveToNextLine()
                return
            }

            val rootNode = rootInActiveWindow
            val inputNode = findEditableNode(rootNode)
            if (inputNode == null) {
                // अगर इनपुट बॉक्स अभी नहीं मिला तो थोड़ी देर बाद दोबारा कोशिश करें
                handler.postDelayed(this, 200L)
                return
            }

            if (currentCharIndex < message.length) {
                currentText.append(message[currentCharIndex])
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        currentText.toString()
                    )
                }
                inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                currentCharIndex++
                handler.postDelayed(this, delayMs.coerceAtLeast(1L))
            } else {
                // लाइन पूरी होते ही अपने-आप Send बटन दबाओ
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    moveToNextLine()
                }, 100L)
            }
        }
    }

    private fun moveToNextLine() {
        currentCharIndex = 0
        currentText.clear()
        currentIndex++

        if (currentIndex >= lines.size) {
            if (loopEnabled) {
                currentIndex = 0 // वापस लाइन 1 से शुरू
            } else {
                stopAutoTyping()
                return
            }
        }
        handler.postDelayed(autoTypeRunnable, delayMs.coerceAtLeast(50L))
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event?.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN &&
            event.action == KeyEvent.ACTION_DOWN
        ) {
            if (isAutoTyping) {
                stopAutoTyping() // टाइपिंग रुकेगी और पैनल अपने-आप वापस दिखेगा
                return true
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
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
