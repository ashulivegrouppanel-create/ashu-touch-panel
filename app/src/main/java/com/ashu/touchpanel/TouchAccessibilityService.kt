package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
    private val autoTypeRunnable = object : Runnable {
        override fun run() {
            if (!isAutoTyping || lines.isEmpty()) return

            val message = lines[currentIndex].trim()
            if (message.isNotEmpty()) {
                typeAndSendText(message)
            }

            currentIndex++
            if (currentIndex >= lines.size) {
                if (loopEnabled) {
                    currentIndex = 0 // Wapas 1 se shuru
                } else {
                    isAutoTyping = false
                    return
                }
            }
            handler.postDelayed(this, delayMs)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        isAutoTyping = false
    }

    override fun onDestroy() {
        super.onDestroy()
        isAutoTyping = false
        handler.removeCallbacks(autoTypeRunnable)
        instance = null
    }

    fun startAutoTyping(newLines: List<String>, speedMs: Long, loop: Boolean) {
        lines = newLines.filter { it.isNotBlank() }
        delayMs = speedMs
        loopEnabled = loop
        currentIndex = 0
        if (lines.isNotEmpty()) {
            isAutoTyping = true
            handler.removeCallbacks(autoTypeRunnable)
            handler.post(autoTypeRunnable)
        }
    }

    fun stopAutoTyping() {
        isAutoTyping = false
        handler.removeCallbacks(autoTypeRunnable)
    }

    private fun typeAndSendText(text: String) {
        val rootNode = rootInActiveWindow ?: return
        val inputNode = findEditableNode(rootNode)
        if (inputNode != null) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

            // Send button dhundh kar click karo (WhatsApp / FB Lite / General)
            handler.postDelayed({
                val sendNode = findSendButton(rootInActiveWindow)
                sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }, 30)
        }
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
        if (node.isClickable && (desc.contains("send") || viewId.contains("send"))) {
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
