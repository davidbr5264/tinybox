package com.example.tinybox

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ShareBridgeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val apps = SandboxBridge.getInstalledApps(this)
        if (apps.isEmpty()) {
            Toast.makeText(
                this,
                "No sandboxed apps installed yet (or :Bcore not activated).",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        val labels = apps.map { "${it.label} (${it.packageName})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Send to TinyBox App")
            .setItems(labels) { _, which ->
                val target = apps[which]
                val forward = Intent(intent).apply {
                    component = null
                    setPackage(target.packageName)
                }
                val ok = SandboxBridge.launchIntent(forward, target.packageName)
                if (!ok) {
                    Toast.makeText(
                        this,
                        "Could not forward share to ${target.label}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
