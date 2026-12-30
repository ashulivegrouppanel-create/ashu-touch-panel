package com.ashu.touchpanel

import android.content.Context
import android.os.Bundle
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 40, 40, 60)
        }

        fun addSection(title: String) {
            root.addView(TextView(this).apply {
                text = "\n$title"
                textSize = 18f
                setTextColor(0xFF80CBC4.toInt())
            })
        }

        fun addToggle(key: String, label: String, default: Boolean = false) {
            root.addView(CheckBox(this).apply {
                text = label
                isChecked = prefs.getBoolean(key, default)
                setOnCheckedChangeListener { _, isChecked ->
                    prefs.edit().putBoolean(key, isChecked).apply()
                }
            })
        }

        fun addSeek(key: String, label: String, max: Int, default: Int) {
            val tv = TextView(this).apply { text = "$label: ${prefs.getInt(key, default)}" }
            val sb = SeekBar(this).apply {
                this.max = max
                progress = prefs.getInt(key, default)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        tv.text = "$label: $p"
                        prefs.edit().putInt(key, p).apply()
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            root.addView(tv)
            root.addView(sb)
        }

        addSection("Panel")
        addToggle("flip_panel", "Flip Panel (Horizontal / Vertical)")
        addToggle("panel_top_status", "Panel may be put on top of status bar")
        addSeek("icon_size", "Icon size (dp)", 100, 35)
        addSeek("icon_opacity", "Icon opacity (%)", 100, 100)

        addSection("Replay")
        addToggle("hide_panel_replay", "Hide panel during replay", true)
        addToggle("start_paused", "Start replay paused")
        addSeek("replay_speed", "Replay speed (x)", 100, 42)
        addToggle("dim_screen", "Dim the screen when replaying")
        addSeek("screen_brightness", "Screen brightness (%)", 100, 10)

        addSection("Miscellaneous")
        addToggle("start_on_boot", "Start on boot")
        addToggle("hide_loading", "Hide loading screen")
        addToggle("hide_panel_start", "Hide panel on start")
        addSeek("notif_priority", "Priority of notification", 2, 1)

        addSection("Advanced")
        addToggle("automation_tools", "Support for Automation Tools", true)
        addToggle("during_calls", "Enable operation during phone calls", true)
        addToggle("override_multitouch", "Override Multitouch Type")
        addToggle("additional_input", "Additional Input Events")

        addSection("Experimental")
        addToggle("allow_user_input", "Allow user input during replay", true)
        addToggle("alt_backlight", "Use alternative backlight control", true)
        addToggle("alt_reset", "Use alternative touchscreen reset method", true)
        addToggle("fix_indices", "Fix input event indices on start", true)
        addToggle("virtual_input", "Use virtual input device for replay", true)

        scroll.addView(root)
        setContentView(scroll)
    }
}
