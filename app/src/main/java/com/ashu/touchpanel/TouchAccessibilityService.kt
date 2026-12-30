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
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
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

    // Touch highlight overlay (dot)
    private var wm: WindowManager? = null
    private var dotView: View? = null
    private var dotParams: WindowManager.LayoutParams? = null
    private val hideDotRunnable = Runnable {
        dotView?.visibility = View.GONE
    }

    private fun initTouchDot() {
        if (dotView != null) return
        try {
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val v = View(this).apply {
                visibility = View.GONE
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#88FFFFFF"))
                    setStroke(3, Color.parseColor("#00E676"))
                }
            }
            val size = (resources.displayMetrics.density * 34).toInt()
            val lp = WindowManager.LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
            }
            wm?.addView(v, lp)
            dotView = v
            dotParams = lp
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Agar ginati wala ON hai to 0-9 + Q-M dikhega, warna sirf Q-M
    private fun getQtoMCoordinates(ch: Char): Pair<Float, Float>? {
        val c = ch.lowercaseChar()
        val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
        val showNumbers = prefs.getBoolean("show_number_row_effect", false)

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
            if (idx != -1) {
                return Pair(w * (0.05f + idx * 0.10f), yNum)
            }
        }

        if (c !in 'a'..'z') return null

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

        return null
    }

    private fun showKeyTouch(ch: Char) {
        val coords = getQtoMCoordinates(ch) ?: return
        handler.post {
            if (dotView == null) initTouchDot()
            val v = dotView ?: return@post
            val lp = dotParams ?: return@post
            val half = lp.width / 2
            lp.x = coords.first.toInt() - half
            lp.y = coords.second.toInt() - half
            try {
                wm?.updateViewLayout(v, lp)
                v.visibility = View.VISIBLE
            } catch (e: Exception) {
                e.printStackTrace()
            }
            handler.removeCallbacks(hideDotRunnable)
            handler.postDelayed(hideDotRunnable, 80L)
        }
    }

    private fun hideKeyTouch() {
        handler.post {
            handler.removeCallbacks(hideDotRunnable)
            dotView?.visibility = View.GONE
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

            val inputNode = findEditableNode(rootInActiveWindow)
            if (inputNode == null) {
                handler.postDelayed(this, 100L)
                return
            }

            // 0 ms: poori line exact type (symbols samet) + Q-M (aur toggle ON ho to 0-9) touch effect
            if (delayMs <= 0L) {
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        message
                    )
                }
                inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

                val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
                val showNumbers = prefs.getBoolean("show_number_row_effect", false)
                val effectChars = message.filter { ch ->
                    val c = ch.lowercaseChar()
                    c in 'a'..'z' || (showNumbers && c in '0'..'9')
                }

                effectChars.forEachIndexed { idx, ch ->
                    handler.postDelayed({
                        if (isAutoTyping) showKeyTouch(ch)
                    }, idx * 20L)
                }

                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    hideKeyTouch()
                    moveToNextLine()
                }, (effectChars.length * 20L).coerceAtLeast(30L))
                return
            }

            // 1 ms ya zyada: ek-ek akshar live typing + touch effect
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
                showKeyTouch(ch)
                currentCharIndex++
                handler.postDelayed(this, delayMs)
            } else {
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    hideKeyTouch()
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
        initTouchDot()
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
        try {
            dotView?.let { wm?.removeView(it) }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        dotView = null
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
        hideKeyTouch()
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
            .addStroke(GestureDescription.StrokeDescription(path, 0, 20))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
