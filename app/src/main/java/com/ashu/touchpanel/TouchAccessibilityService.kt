package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.content.Context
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

            // 0ms: poori line ek saath type (symbols/numbers sab safe) aur turant Send
            if (delayMs <= 0L) {
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        message
                    )
                }
                inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    moveToNextLine()
                }, 40L)
                return
            }

            // 1ms+: ek-ek akshar live type hokar Send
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
                handler.postDelayed(this, delayMs)
            } else {
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    moveToNextLine()
                }, 60L)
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
                // Volume Up: Turant Start (panel hide)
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
                // Volume Down: Turant Stop (panel wapas show)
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
}
