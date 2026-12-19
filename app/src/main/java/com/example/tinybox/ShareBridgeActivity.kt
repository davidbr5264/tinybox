package com.example.tinybox

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ShareBridgeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Binder/IPC work belongs off the main thread (this activity is a transparent dialog,
        // so a blocked main thread would freeze the sender's share sheet).
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) { SandboxBridge.getInstalledApps(this@ShareBridgeActivity) }
            if (apps.isEmpty()) {
                Toast.makeText(
                    this@ShareBridgeActivity,
                    "No sandboxed apps installed yet (or :Bcore not activated).",
                    Toast.LENGTH_LONG
                ).show()
                finish()
                return@launch
            }
            showTargetPicker(apps)
        }
    }

    private fun showTargetPicker(apps: List<VirtualAppInfo>) {
        val labels = apps.map { "${it.label} (${it.packageName})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Send to TinyBox App")
            .setItems(labels) { _, which -> forwardTo(apps[which]) }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun forwardTo(target: VirtualAppInfo) {
        val forward = Intent(intent).apply {
            component = null
            setPackage(target.packageName)
            // Shared content:// URIs were granted to TinyBox; pass the grant along.
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { SandboxBridge.launchIntent(forward, target.packageName) }
            if (!ok) {
                Toast.makeText(
                    this@ShareBridgeActivity,
                    "Could not forward share to ${target.label}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            finish()
        }
    }
}
