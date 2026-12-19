package com.example.tinybox

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LogViewerActivity : AppCompatActivity() {

    private lateinit var logText: TextView
    private var loadJob: Job? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "TinyBox Diagnostic Logs"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val rowParams = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        val refreshBtn = Button(this).apply {
            layoutParams = rowParams()
            text = "Refresh"
            setOnClickListener { loadLogs() }
        }
        val copyBtn = Button(this).apply {
            layoutParams = rowParams()
            text = "Copy"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("TinyBox Logs", logText.text))
                Toast.makeText(this@LogViewerActivity, "Logs copied", Toast.LENGTH_SHORT).show()
            }
        }
        val clearBtn = Button(this).apply {
            layoutParams = rowParams()
            text = "Clear Crash"
            setOnClickListener {
                CrashLogger.clearLastCrash(this@LogViewerActivity)
                loadLogs()
            }
        }

        btnRow.addView(refreshBtn)
        btnRow.addView(copyBtn)
        btnRow.addView(clearBtn)

        logText = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
            setPadding(0, dp(8), 0, dp(8))
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            addView(logText)
        }

        root.addView(btnRow)
        root.addView(scroll)
        setContentView(root)
        loadLogs()
    }

    private fun loadLogs() {
        logText.text = "Loading logs..."
        loadJob?.cancel() // rapid Refresh taps must not stack up logcat processes
        loadJob = lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                val crash = CrashLogger.readLastCrash(this@LogViewerActivity)
                val logcat = CrashLogger.readRecentLogcat(150)
                "=== CRASH HISTORY (newest last) ===\n$crash\n\n=== LOGCAT (*:W) ===\n$logcat"
            }
            logText.text = content
        }
    }
}
