package com.ashu.touchpanel

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.*
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast

class FloatingPanelService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: View
    private lateinit var params: WindowManager.LayoutParams

    // Key Popup overlay ke liye variables
    private var keyPopupView: TextView? = null
    private lateinit var keyPopupParams: WindowManager.LayoutParams
    private val popupHandler = Handler(Looper.getMainLooper())
    private val hidePopupRunnable = Runnable {
        keyPopupView?.visibility = View.GONE
    }

    companion object {
        var loadedFileLines: List<String> = listOf("Line 1", "Line 2", "Line 3")
        var instance: FloatingPanelService? = null
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        floatingView = LayoutInflater.from(this).inflate(R.layout.layout_floating_panel, null)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = 200
        }

        // Bada aur saaf Key Popup (keyboard ke upar beech mein dikhega)
        keyPopupView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            gravity = Gravity.CENTER
            setPadding(56, 22, 56, 22)
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61A1A1A"))
                cornerRadius = 28f
                setStroke(4, Color.parseColor("#00E676"))
            }
        }

        keyPopupParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 950 // Keyboard ke saaf upar
        }

        val btnMove = floatingView.findViewById<ImageButton>(R.id.btn_move)
        val btnPlay = floatingView.findViewById<ImageButton>(R.id.btn_play)
        val btnRecord = floatingView.findViewById<ImageButton>(R.id.btn_record)
        val btnMenu = floatingView.findViewById<ImageButton>(R.id.btn_menu)

        // Drag to move
        btnMove.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initialX - (event.rawX - initialTouchX).toInt()
                        params.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(floatingView, params)
                        return true
                    }
                }
                return false
            }
        })

        // Green Play button
        btnPlay.setOnClickListener {
            val service = TouchAccessibilityService.instance
            if (service == null) {
                Toast.makeText(this, "Pehle Accessibility Service ON karein!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (TouchAccessibilityService.isAutoTyping) {
                service.stopAutoTyping()
                showPanel()
                Toast.makeText(this, "Auto-Typer OFF", Toast.LENGTH_SHORT).show()
            } else {
                val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
                val speedMs = prefs.getLong("auto_type_speed", 100L)
                val loop = prefs.getBoolean("auto_type_loop", true)
                val hideDuringReplay = prefs.getBoolean("hide_panel_during_replay", true)

                if (loadedFileLines.isEmpty()) {
                    Toast.makeText(this, "Pehle Main App se .txt file select karein!", Toast.LENGTH_SHORT).show()
                } else {
                    if (hideDuringReplay) {
                        hidePanel()
                    }
                    service.startAutoTyping(loadedFileLines, speedMs, loop)
                    Toast.makeText(this, "Auto-Typer ON (${loadedFileLines.size} lines)", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Red Record button
        btnRecord.setOnClickListener {
            Toast.makeText(this, "Touch Record toggle", Toast.LENGTH_SHORT).show()
        }

        // 3-Dot Menu
        btnMenu.setOnClickListener { v ->
            val popup = PopupMenu(this, v)
            popup.menu.add("Save")
            popup.menu.add("Load")
            popup.menu.add("Editor")
            popup.menu.add("Merger")
            popup.menu.add("Settings")
            popup.menu.add("Exit")
            popup.setOnMenuItemClickListener { item ->
                when (item.title) {
                    "Load" -> {
                        val intent = Intent(this, MainActivity::class.java)
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                    }
                    "Settings" -> {
                        val intent = Intent(this, SettingsActivity::class.java)
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                    }
                    "Exit" -> {
                        TouchAccessibilityService.instance?.stopAutoTyping()
                        stopSelf()
                    }
                    else -> Toast.makeText(this, "${item.title} clicked", Toast.LENGTH_SHORT).show()
                }
                true
            }
            popup.show()
        }

        try {
            windowManager.addView(floatingView, params)
            windowManager.addView(keyPopupView, keyPopupParams)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun showKeyPopup(keyLabel: String) {
        popupHandler.post {
            val view = keyPopupView ?: return@post
            val label = when (keyLabel) {
                " " -> "SPACE"
                "\n" -> "ENTER"
                else -> keyLabel.uppercase()
            }
            view.text = label
            view.visibility = View.VISIBLE
            view.bringToFront()
            popupHandler.removeCallbacks(hidePopupRunnable)
            popupHandler.postDelayed(hidePopupRunnable, 300L)
        }
    }

    fun hideKeyPopup() {
        popupHandler.post {
            popupHandler.removeCallbacks(hidePopupRunnable)
            keyPopupView?.visibility = View.GONE
        }
    }

    fun hidePanel() {
        if (::floatingView.isInitialized) {
            floatingView.post { floatingView.visibility = View.GONE }
        }
    }

    fun showPanel() {
        if (::floatingView.isInitialized) {
            floatingView.post { floatingView.visibility = View.VISIBLE }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        popupHandler.removeCallbacksAndMessages(null)
        try {
            if (::floatingView.isInitialized) windowManager.removeView(floatingView)
            keyPopupView?.let { windowManager.removeView(it) }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
