package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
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
        var delayMs: Long = 100L
        var loopEnabled = true
    }

    private val handler = Handler(Looper.getMainLooper())
    private var currentCharIndex = 0
    private val currentText = StringBuilder()

    // Seedha Accessibility Overlay Popup (Keyboard ke upar screen ke beech mein)
    private var wm: WindowManager? = null
    private var popupView: TextView? = null
    private val hidePopupRunnable = Runnable {
        popupView?.visibility = View.GONE
    }

    private fun initKeyPopup() {
        if (popupView != null) return
        try {
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val tv = TextView(this).apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
                gravity = Gravity.CENTER
                setPadding(64, 24, 64, 24)
                visibility = View.GONE
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#EE111111"))
                    cornerRadius = 30f
                    setStroke(5, Color.parseColor("#00E676"))
                }
            }

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
                y = 0
            }

            wm?.addView(tv, lp)
            popupView = tv
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun showKeyPopup(keyLabel: String) {
        handler.post {
            if (popupView == null) initKeyPopup()
            val tv = popupView ?: return@post
            val label = when (keyLabel) {
                " " -> "SPACE"
                "\n" -> "ENTER"
                else -> keyLabel.uppercase()
            }
            tv.text = label
            tv.visibility = View.VISIBLE
            handler.removeCallbacks(hidePopupRunnable)
            handler.postDelayed(hidePopupRunnable, 350L)
        }
    }

    private fun hideKeyPopup() {
        handler.post {
            handler.removeCallbacks(hidePopupRunnable)
            popupView?.visibility = View.GONE
        }
    }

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
                handler.postDelayed(this, 100L)
                return
            }

            // 0 ms par super-fast mode + har akshar ka popup
            if (delayMs <= 0L) {
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        message
                    )
                }
                inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

                message.forEachIndexed { index, ch ->
                    handler.postDelayed({
                        if (isAutoTyping) {
                            showKeyPopup(ch.toString())
                        }
                    }, (index * 15L))
                }

                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    showKeyPopup("SEND")
                    moveToNextLine()
                }, (message.length * 15L).coerceAtLeast(20L))
                return
            }

            // 1 ms ya zyada par: ek-ek akshar live typing + Key Popup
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
                showKeyPopup(ch.toString())
                currentCharIndex++
                handler.postDelayed(this, delayMs)
            } else {
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    showKeyPopup("SEND")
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
        val nextDelay = if (delayMs <= 0L) 10L else delayMs.coerceAtLeast(10L)
        handler.postDelayed(autoTypeRunnable, nextDelay)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        initKeyPopup()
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
                // Volume Down: Turant STOP + popup hide + panel wapas show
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
        try {
            popupView?.let { wm?.removeView(it) }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        popupView = null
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
        hideKeyPopup()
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
