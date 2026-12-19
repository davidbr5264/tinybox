package com.example.tinybox

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private var allApps: List<VirtualAppInfo> = emptyList()
    private lateinit var adapter: VirtualAppAdapter
    private lateinit var statusText: TextView
    private lateinit var microgCardText: TextView
    private lateinit var searchBox: EditText

    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importApkOrBundle(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShortcutIntent(intent)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // microG quick status card
        val microgCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        microgCardText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val microgBtn = Button(this).apply {
            text = "Open"
            textSize = 12f
            setOnClickListener {
                if (!SandboxBridge.launchApp(SandboxBridge.PKG_MICROG_GMS)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Install microG GmsCore APK into TinyBox first.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
        microgCard.addView(microgCardText)
        microgCard.addView(microgBtn)

        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(0, 0, 0, 10)
        }

        // Action row: Import APK/Bundle + Clone Device App + Freeze All
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val importBtn = Button(this).apply {
            text = "Import APK"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { apkPicker.launch(arrayOf("*/*")) }
        }
        val cloneBtn = Button(this).apply {
            text = "Clone App"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showCloneDialog() }
        }
        val freezeAllBtn = Button(this).apply {
            text = "Freeze All"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { freezeAllApps() }
        }
        actionRow.addView(importBtn)
        actionRow.addView(cloneBtn)
        actionRow.addView(freezeAllBtn)

        // Search filter
        searchBox = EditText(this).apply {
            hint = "Search sandboxed apps..."
            setSingleLine(true)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    applyFilter(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }

        val emptyView = TextView(this).apply {
            text = "No sandboxed apps installed yet.\nTap 'Import APK' for .apk / .apks / .xapk / .apkm bundles\nor 'Clone App' to copy an existing device app."
            gravity = Gravity.CENTER
            setPadding(24, 64, 24, 64)
        }

        adapter = VirtualAppAdapter(this)
        val listView = ListView(this).apply {
            this.adapter = this@MainActivity.adapter
            this.emptyView = emptyView
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setOnItemClickListener { _, _, position, _ ->
                launchVirtualApp(this@MainActivity.adapter.getItem(position))
            }
            setOnItemLongClickListener { _, _, position, _ ->
                showAppOptionsDialog(this@MainActivity.adapter.getItem(position))
                true
            }
        }

        root.addView(microgCard)
        root.addView(statusText)
        root.addView(actionRow)
        root.addView(searchBox)
        root.addView(listView)
        root.addView(emptyView)
        setContentView(root)

        refreshInstalledApps()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShortcutIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        SandboxBridge.autoFreezeBackgroundApps(this, null)
        refreshInstalledApps()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Auto-Freeze Settings")
        menu.add(0, 2, 1, "Virtual Location (Mock GPS)")
        menu.add(0, 3, 2, "Diagnostic Logs")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            1 -> { showAutoFreezeDialog(); true }
            2 -> { showMockGpsDialog(); true }
            3 -> { startActivity(Intent(this, LogViewerActivity::class.java)); true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun handleShortcutIntent(intent: Intent?) {
        val pkg = intent?.getStringExtra("launch_pkg") ?: return
        SandboxBridge.launchApp(pkg)
    }

    private fun refreshInstalledApps() {
        allApps = SandboxBridge.getInstalledApps(this)
        val gmsOk = SandboxBridge.isInstalled(this, SandboxBridge.PKG_MICROG_GMS)
        val vendingOk = SandboxBridge.isInstalled(this, SandboxBridge.PKG_MICROG_VENDING)
        microgCardText.text = "microG: GmsCore ${if (gmsOk) "✓" else "✗"}  •  Companion ${if (vendingOk) "✓" else "✗"}"

        val modeLabel = if (SandboxBridge.BCORE_ACTIVE) "Active" else "Starter (:Bcore commented)"
        statusText.text = "Sandbox: $modeLabel  •  Apps: ${allApps.size}  •  Auto-Freeze: ${
            if (SandboxPrefs.isAutoFreezeEnabled(this)) "ON" else "OFF"
        }"
        applyFilter(searchBox.text?.toString().orEmpty())
    }

    private fun applyFilter(query: String) {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) allApps else allApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
        adapter.submitList(filtered)
    }

    private fun importApkOrBundle(uri: Uri) {
        statusText.text = "Processing APK / split bundle..."
        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                var tempDir: java.io.File? = null
                try {
                    val (dir, apks) = SplitApkExtractor.extractToTemp(this@MainActivity, uri)
                    tempDir = dir
                    if (apks.size == 1) {
                        SandboxBridge.installApkFile(this@MainActivity, apks.first())
                    } else {
                        SandboxBridge.installSplitApks(this@MainActivity, apks)
                    }
                } catch (e: Exception) {
                    "Import error: ${e.message}"
                } finally {
                    tempDir?.deleteRecursively()
                }
            }
            statusText.text = message
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            refreshInstalledApps()
        }
    }

    private fun showCloneDialog() {
        val pm = packageManager
        val userApps = pm.getInstalledApplications(0)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        if (userApps.isEmpty()) {
            Toast.makeText(this, "No user-installed apps found to clone.", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = userApps.map { "${it.loadLabel(pm)}\n${it.packageName}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Clone Existing Device App")
            .setItems(labels) { _, which ->
                val pkg = userApps[which].packageName
                val msg = SandboxBridge.cloneInstalledApp(pkg)
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                refreshInstalledApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun freezeAllApps() {
        val whitelist = SandboxPrefs.getFreezeWhitelist(this)
        var count = 0
        allApps.forEach { app ->
            if (!whitelist.contains(app.packageName)) {
                SandboxBridge.stopApp(app.packageName)
                count++
            }
        }
        Toast.makeText(this, "Froze $count app(s) (whitelist preserved).", Toast.LENGTH_SHORT).show()
    }

    private fun launchVirtualApp(item: VirtualAppInfo) {
        if (!SandboxBridge.launchApp(item.packageName)) {
            Toast.makeText(this, "Would launch ${item.packageName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppOptionsDialog(item: VirtualAppInfo) {
        val whitelisted = SandboxPrefs.getFreezeWhitelist(this).contains(item.packageName)
        val options = arrayOf(
            "Freeze / Force Stop",
            "Clear Cache",
            "Clear Data",
            "Pin Home Screen Shortcut",
            "Device Spoofing",
            if (whitelisted) "Remove from Auto-Freeze Whitelist" else "Add to Auto-Freeze Whitelist",
            "Uninstall"
        )
        AlertDialog.Builder(this)
            .setTitle(item.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        SandboxBridge.stopApp(item.packageName)
                        Toast.makeText(this, "Froze ${item.label}", Toast.LENGTH_SHORT).show()
                    }
                    1 -> Toast.makeText(
                        this,
                        SandboxBridge.clearCache(this, item.packageName),
                        Toast.LENGTH_SHORT
                    ).show()
                    2 -> Toast.makeText(
                        this,
                        SandboxBridge.clearData(item.packageName),
                        Toast.LENGTH_SHORT
                    ).show()
                    3 -> pinShortcut(item)
                    4 -> showSpoofDialog(item)
                    5 -> {
                        val added = SandboxPrefs.toggleFreezeWhitelist(this, item.packageName)
                        Toast.makeText(
                            this,
                            if (added) "Whitelisted ${item.label}" else "Removed ${item.label} from whitelist",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    6 -> confirmUninstall(item)
                }
            }
            .show()
    }

    private fun pinShortcut(item: VirtualAppInfo) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(this)) {
            Toast.makeText(this, "Launcher does not support pinned shortcuts.", Toast.LENGTH_SHORT).show()
            return
        }
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra("launch_pkg", item.packageName)
        }
        val shortcut = ShortcutInfoCompat.Builder(this, "tinybox_${item.packageName}")
            .setShortLabel(item.label)
            .setLongLabel(item.label)
            .setIcon(IconCompat.createWithResource(this, android.R.drawable.sym_def_app_icon))
            .setIntent(launchIntent)
            .build()
        ShortcutManagerCompat.requestPinShortcut(this, shortcut, null)
    }

    private fun showSpoofDialog(item: VirtualAppInfo) {
        val current = SandboxPrefs.getSpoofProfile(this, item.packageName)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 8)
        }
        val enableBox = CheckBox(this).apply {
            text = "Enable per-app spoofing"
            isChecked = current.enabled
        }
        val mfgInput = EditText(this).apply {
            hint = "Manufacturer (e.g., Google)"
            setText(current.manufacturer)
        }
        val modelInput = EditText(this).apply {
            hint = "Model (e.g., Pixel 6)"
            setText(current.model)
        }
        val aidInput = EditText(this).apply {
            hint = "Custom Android ID (optional)"
            setText(current.androidId)
        }
        layout.addView(enableBox)
        layout.addView(mfgInput)
        layout.addView(modelInput)
        layout.addView(aidInput)

        AlertDialog.Builder(this)
            .setTitle("Device Spoof: ${item.label}")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                SandboxPrefs.saveSpoofProfile(
                    this,
                    item.packageName,
                    DeviceSpoofProfile(
                        enabled = enableBox.isChecked,
                        manufacturer = mfgInput.text.toString().trim(),
                        model = modelInput.text.toString().trim(),
                        androidId = aidInput.text.toString().trim()
                    )
                )
                Toast.makeText(this, "Spoof profile saved for ${item.label}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAutoFreezeDialog() {
        val box = CheckBox(this).apply {
            text = "Auto-freeze background sandbox apps on exit"
            isChecked = SandboxPrefs.isAutoFreezeEnabled(this@MainActivity)
            setPadding(40, 32, 40, 16)
        }
        AlertDialog.Builder(this)
            .setTitle("Auto-Freeze Settings")
            .setView(box)
            .setMessage("Whitelisted apps (default: microG GmsCore & Companion) stay alive. Long-press any app to toggle its whitelist status.")
            .setPositiveButton("Save") { _, _ ->
                SandboxPrefs.setAutoFreezeEnabled(this, box.isChecked)
                refreshInstalledApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMockGpsDialog() {
        val current = SandboxPrefs.getMockLocation(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 8)
        }
        val enableBox = CheckBox(this).apply {
            text = "Enable Virtual Location (Mock GPS)"
            isChecked = current.enabled
        }
        val latInput = EditText(this).apply {
            hint = "Latitude"
            setText(current.latitude.toString())
        }
        val lngInput = EditText(this).apply {
            hint = "Longitude"
            setText(current.longitude.toString())
        }
        layout.addView(enableBox)
        layout.addView(latInput)
        layout.addView(lngInput)

        AlertDialog.Builder(this)
            .setTitle("Virtual Location")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val lat = latInput.text.toString().toDoubleOrNull() ?: current.latitude
                val lng = lngInput.text.toString().toDoubleOrNull() ?: current.longitude
                SandboxPrefs.saveMockLocation(this, MockLocationConfig(enableBox.isChecked, lat, lng))
                Toast.makeText(this, "Mock GPS saved ($lat, $lng)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmUninstall(item: VirtualAppInfo) {
        AlertDialog.Builder(this)
            .setTitle("Uninstall ${item.label}?")
            .setMessage("Remove ${item.packageName} from TinyBox?")
            .setPositiveButton("Uninstall") { _, _ ->
                SandboxBridge.uninstallApp(item.packageName)
                refreshInstalledApps()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
