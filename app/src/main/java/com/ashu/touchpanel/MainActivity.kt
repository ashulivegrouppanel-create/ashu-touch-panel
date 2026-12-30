package com.ashu.touchpanel

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.BufferedReader
import java.io.InputStreamReader

class MainActivity : AppCompatActivity() {

    private lateinit var tvFileStatus: TextView

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                readTextFile(uri)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("ashu_panel_prefs", Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 60, 40, 40)
        }

        tvFileStatus = TextView(this).apply {
            text = "File loaded: ${FloatingPanelService.loadedFileLines.size} lines"
            textSize = 16f
        }

        val btnPickFile = Button(this).apply {
            text = "Select Text File (.txt)"
            setOnClickListener {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                }
                filePickerLauncher.launch(intent)
            }
        }

        val etSpeed = EditText(this).apply {
            hint = "Typing speed in ms (e.g. 0, 1, 60, 100)"
            setText(prefs.getLong("auto_type_speed", 100L).toString())
        }

        val switchLoop = Switch(this).apply {
            text = "Loop Replay (Khatam hone par 1 se shuru)"
            isChecked = prefs.getBoolean("auto_type_loop", true)
        }

        val btnSaveSpeed = Button(this).apply {
            text = "Save Speed & Loop Settings"
            setOnClickListener {
                val speed = etSpeed.text.toString().toLongOrNull() ?: 100L
                prefs.edit()
                    .putLong("auto_type_speed", speed)
                    .putBoolean("auto_type_loop", switchLoop.isChecked)
                    .apply()
                Toast.makeText(this@MainActivity, "Saved!", Toast.LENGTH_SHORT).show()
            }
        }

        val btnAccessibility = Button(this).apply {
            text = "Enable Accessibility Service"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val btnStartPanel = Button(this).apply {
            text = "Start Floating Panel"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } else {
                    startService(Intent(this@MainActivity, FloatingPanelService::class.java))
                    Toast.makeText(this@MainActivity, "Panel Started!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnSettings = Button(this).apply {
            text = "Open Full Panel Settings"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }
        }

        layout.addView(tvFileStatus)
        layout.addView(btnPickFile)
        layout.addView(etSpeed)
        layout.addView(switchLoop)
        layout.addView(btnSaveSpeed)
        layout.addView(btnAccessibility)
        layout.addView(btnStartPanel)
        layout.addView(btnSettings)
        setContentView(layout)
    }

    private fun readTextFile(uri: Uri) {
        val linesList = mutableListOf<String>()
        contentResolver.openInputStream(uri)?.use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).useLines { seq ->
                seq.forEach { line ->
                    if (line.isNotBlank()) linesList.add(line.trim())
                }
            }
        }
        FloatingPanelService.loadedFileLines = linesList
        tvFileStatus.text = "File loaded: ${linesList.size} lines ready!"
        Toast.makeText(this, "${linesList.size} lines load ho gayi!", Toast.LENGTH_SHORT).show()
    }
}
