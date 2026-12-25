package com.example.tinybox

import android.content.Context
import android.os.Build
import java.io.File

/**
 * Writes the device-identity profile files the engine reads when a sandboxed app starts
 * (Bcore: DeviceIdentity.java). The folder lives in the host's private files directory.
 *
 * Two inputs are combined: the global choice from the Device Identity menu, and each app's own
 * "Device Spoofing" manufacturer/model, which is laid on top of it for that app.
 */
object DeviceIdentityStore {
    private const val DIR = "device_profiles"

    /**
     * Rewrites every file from the saved settings, then stops each sandboxed app the change
     * affects so it picks the new identity up on its next start (it is applied once per process).
     * Blocking disk and binder work: call from Dispatchers.IO. Returns a message for the person.
     */
    fun sync(ctx: Context): String {
        val dir = File(ctx.filesDir, DIR)
        dir.mkdirs()
        val oldNames = dir.listFiles()?.map { it.name }.orEmpty()
        oldNames.forEach { File(dir, it).delete() }

        val files = LinkedHashMap<String, Map<String, String>>() // file name -> fields
        var message = "Device identity: apps see your real phone."

        val profile = DeviceProfiles.byId(SandboxPrefs.getIdentityProfileId(ctx))
        val scope = SandboxPrefs.getIdentityScope(ctx)
        if (profile != null) {
            val fingerprint = DeviceProfiles.fingerprint(
                profile, Build.VERSION.RELEASE.orEmpty(), Build.ID.orEmpty(), Build.VERSION.INCREMENTAL.orEmpty()
            )
            val fields = DeviceProfiles.fields(profile, fingerprint)
            if (DeviceProfiles.toJson(fields) == null) {
                message = "Could not build a safe identity file; apps keep seeing your real phone."
            } else {
                DeviceProfiles.fileNames(scope).forEach { files[it] = fields }
                val who = if (scope == IdentityScope.GOOGLE) "Google services" else "all sandboxed apps"
                message = "Device identity: $who now see a ${profile.label}."
            }
        }

        // Per-app overrides (the app's own Device Spoofing dialog) go on top of the global identity.
        var overrides = 0
        for (pkg in SandboxBridge.getInstalledPackageNames()) {
            val own = SandboxPrefs.getSpoofProfile(ctx, pkg)
            if (!own.enabled) continue
            val base = files["$pkg.json"] ?: files[DeviceProfiles.ALL_FILE] ?: emptyMap()
            val merged = DeviceProfiles.applyOverride(base, own.manufacturer, own.model) ?: continue
            files["$pkg.json"] = merged
            overrides++
        }
        if (overrides > 0) message += " $overrides per-app override${if (overrides == 1) "" else "s"}."

        val written = ArrayList<String>()
        for ((name, fields) in files) {
            val json = DeviceProfiles.toJson(fields) ?: continue
            writeAtomically(File(dir, name), json)
            written += name
        }

        // Stop what was affected before OR is affected now (switching profiles, scope or off).
        val affected = (oldNames + written).toSet()
        val packages = if (DeviceProfiles.ALL_FILE in affected) {
            SandboxBridge.getInstalledPackageNames()
        } else {
            affected.map { it.removeSuffix(".json") }
        }
        packages.forEach { SandboxBridge.stopApp(it) }
        return message
    }

    private fun writeAtomically(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }
}
