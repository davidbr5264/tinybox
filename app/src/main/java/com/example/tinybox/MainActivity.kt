package com.example.tinybox

import android.app.AlertDialog
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
// Uncomment once :Bcore is added:
// import top.niunaijun.blackbox.BlackBoxCore

data class VirtualAppItem(
    val label: String,
    val packageName: String
) {
    override fun toString(): String = "$label\n$packageName"
}

class MainActivity : AppCompatActivity() {

    private val virtualUserId = 0 // Single-user sandbox to save RAM
    private val apps = mutableListOf<VirtualAppItem>()
    private lateinit var adapter: ArrayAdapter<VirtualAppItem>
    private lateinit var statusText: TextView

    private val apkPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            installApkFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Plain Android Views (no Compose) to keep host launcher RAM usage minimal
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        statusText = TextView(this).apply {
            text = "TinyBox Sandbox (Attach :Bcore to activate)"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, 20)
        }

        val installBtn = Button(this).apply {
            text = "Import & Install APK"
            setOnClickListener {
                apkPicker.launch(arrayOf("application/vnd.android.package-archive", "*/*"))
            }
        }

        val emptyView = TextView(this).apply {
            text = "No virtual apps installed yet.\nTap 'Import & Install APK' to add microG or Google Maps."
            gravity = Gravity.CENTER
            setPadding(24, 64, 24, 64)
        }

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, apps)

        val listView = ListView(this).apply {
            this.adapter = this@MainActivity.adapter
            this.emptyView = emptyView
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setOnItemClickListener { _, _, position, _ ->
                launchVirtualApp(apps[position])
            }
            setOnItemLongClickListener { _, _, position, _ ->
                confirmUninstall(apps[position])
                true
            }
        }

        root.addView(statusText)
        root.addView(installBtn)
        root.addView(listView)
        root.addView(emptyView)
        setContentView(root)

        refreshInstalledApps()
    }

    private fun refreshInstalledApps() {
        apps.clear()
        // Uncomment once :Bcore is added:
        /*
        val installed = BlackBoxCore.get().getInstalledApplications(0, virtualUserId)
        val pm = BlackBoxCore.get().bPackageManager
        installed.forEach { info ->
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName)
            apps.add(VirtualAppItem(label, info.packageName))
        }
        statusText.text = "Installed in sandbox: ${apps.size}"
        */
        adapter.notifyDataSetChanged()
    }

    private fun installApkFromUri(uri: Uri) {
        statusText.text = "Copying APK..."
        lifecycleScope.launch {
            val resultMessage = withContext(Dispatchers.IO) {
                val tempApk = File(cacheDir, "import_${System.currentTimeMillis()}.apk")
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        tempApk.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@withContext "Failed to open selected file."

                    // Uncomment once :Bcore is added:
                    /*
                    val res = BlackBoxCore.get().installPackageAsUser(tempApk, virtualUserId)
                    if (res.success) {
                        "Installed: ${res.packageName}"
                    } else {
                        "Install failed: ${res.msg}"
                    }
                    */
                    "Copied APK (${tempApk.length() / 1024} KB). Uncomment :Bcore hooks to install."
                } catch (e: Exception) {
                    "Error: ${e.message}"
                } finally {
                    tempApk.delete()
                }
            }
            statusText.text = resultMessage
            Toast.makeText(this@MainActivity, resultMessage, Toast.LENGTH_SHORT).show()
            refreshInstalledApps()
        }
    }

    private fun launchVirtualApp(item: VirtualAppItem) {
        // Uncomment once :Bcore is added:
        /*
        val ok = BlackBoxCore.get().launchApk(item.packageName, virtualUserId)
        if (!ok) {
            Toast.makeText(this, "Failed to launch ${item.label}", Toast.LENGTH_SHORT).show()
        }
        */
        Toast.makeText(this, "Would launch ${item.packageName}", Toast.LENGTH_SHORT).show()
    }

    private fun confirmUninstall(item: VirtualAppItem) {
        AlertDialog.Builder(this)
            .setTitle("Uninstall ${item.label}?")
            .setMessage("Remove ${item.packageName} from TinyBox?")
            .setPositiveButton("Uninstall") { _, _ ->
                // Uncomment once :Bcore is added:
                /*
                BlackBoxCore.get().uninstallPackageAsUser(item.packageName, virtualUserId)
                refreshInstalledApps()
                */
                Toast.makeText(this, "Uninstalled ${item.label}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
