package com.ashu.touchpanel

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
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

    // Keyboard jaisa Key Preview Popup (gol circle nahi, letter wala rounded box)
    private var wm: WindowManager? = null
    private var keyPreviewView: TextView? = null
    private var keyPreviewParams: WindowManager.LayoutParams? = null
    private val hidePreviewRunnable = Runnable {
        keyPreviewView?.visibility = View.GONE
    }

    private fun initKeyPreview() {
        if (keyPreviewView != null) return
        try {
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val d = resources.displayMetrics.density
            val boxW = (d * 40).toInt()
            val boxH = (d * 48).toInt()

            val tv = TextView(this).apply {
                visibility = View.GONE
                gravity = Gravity.CENTER
                setTextColor(Color.BLACK)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = d * 10
                    setColor(Color.parseColor("#F5FFFFFF"))
                    setStroke((d * 1).toInt(), Color.parseColor("#33000000"))
                }
            }

            val lp = WindowManager.LayoutParams(
                boxW,
                boxH,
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

            wm?.addView(tv, lp)
            keyPreviewView = tv
            keyPreviewParams = lp
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Sirf Q se M (aur ginati toggle ON ho to 0-9) tak ke key coordinates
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

    // Usi key ke theek upar letter wala keyboard preview popup dikhao
    private fun showKeyPreview(ch: Char) {
        val coords = getQtoMCoordinates(ch) ?: return
        handler.post {
            if (keyPreviewView == null) initKeyPreview()
            val tv = keyPreviewView ?: return@post
            val lp = keyPreviewParams ?: return@post
            val d = resources.displayMetrics.density

            tv.text = ch.uppercaseChar().toString()
            lp.x = coords.first.toInt() - (lp.width / 2)
            // Key ke theek upar popup dikhega (real keyboard jaisa)
            lp.y = coords.second.toInt() - lp.height - (d * 10).toInt()

            try {
                wm?.updateViewLayout(tv, lp)
                tv.visibility = View.VISIBLE
            } catch (e: Exception) {
                e.printStackTrace()
            }
            handler.removeCallbacks(hidePreviewRunnable)
            handler.postDelayed(hidePreviewRunnable, 90L)
        }
    }

    private fun hideKeyPreview() {
        handler.post {
            handler.removeCallbacks(hidePreviewRunnable)
            keyPreviewView?.visibility = View.GONE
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

            // 0 ms: poori line exact type (symbols samet) + keyboard preview popup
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
                        if (isAutoTyping) showKeyPreview(ch)
                    }, idx * 25L)
                }

                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    hideKeyPreview()
                    moveToNextLine()
                }, (effectChars.length * 25L).coerceAtLeast(35L))
                return
            }

            // 1 ms ya zyada: ek-ek akshar live typing + keyboard preview popup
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
                showKeyPreview(ch)
                currentCharIndex++
                handler.postDelayed(this, delayMs)
            } else {
                handler.postDelayed({
                    val sendNode = findSendButton(rootInActiveWindow)
                    sendNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    hideKeyPreview()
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
        initKeyPreview()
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
            keyPreviewView?.let { wm?.removeView(it) }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        keyPreviewView = null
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

    fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 20))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
