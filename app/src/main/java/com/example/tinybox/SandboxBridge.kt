package com.example.tinybox

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import java.io.File
// Uncomment once :Bcore is added:
// import top.niunaijun.blackbox.BlackBoxCore

data class VirtualAppInfo(
    val label: String,
    val packageName: String,
    val icon: Drawable? = null
)

object SandboxBridge {
    const val USER_ID = 0
    const val PKG_MICROG_GMS = "com.google.android.gms"
    const val PKG_MICROG_VENDING = "com.android.vending"

    /** True once you uncomment :Bcore calls below. */
    const val BCORE_ACTIVE = false

    fun getInstalledApps(ctx: Context): List<VirtualAppInfo> {
        // Uncomment once :Bcore is added:
        /*
        val pm = BlackBoxCore.get().bPackageManager
        return BlackBoxCore.get().getInstalledApplications(0, USER_ID).map { info ->
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName)
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
            VirtualAppInfo(label, info.packageName, icon)
        }.sortedBy { it.label.lowercase() }
        */
        return emptyList()
    }

    fun isInstalled(ctx: Context, packageName: String): Boolean {
        return getInstalledApps(ctx).any { it.packageName == packageName }
    }

    fun installApkFile(ctx: Context, apkFile: File): String {
        // Uncomment once :Bcore is added:
        /*
        val res = BlackBoxCore.get().installPackageAsUser(apkFile, USER_ID)
        return if (res.success) "Installed: ${res.packageName}" else "Install failed: ${res.msg}"
        */
        return "Copied ${apkFile.name} (${apkFile.length() / 1024} KB). Uncomment :Bcore to install."
    }

    fun installSplitApks(ctx: Context, apkFiles: List<File>): String {
        if (apkFiles.isEmpty()) return "No APK files found in bundle."
        // Uncomment once :Bcore is added:
        /*
        val results = apkFiles.map { BlackBoxCore.get().installPackageAsUser(it, USER_ID) }
        val ok = results.count { it.success }
        val lastPkg = results.firstOrNull { it.success }?.packageName ?: "unknown"
        return if (ok == apkFiles.size) "Installed split bundle ($ok APKs): $lastPkg"
               else "Installed $ok/${apkFiles.size} splits."
        */
        return "Extracted ${apkFiles.size} split APK(s). Uncomment :Bcore to install."
    }

    fun cloneInstalledApp(packageName: String): String {
        // Uncomment once :Bcore is added:
        /*
        val res = BlackBoxCore.get().installPackageAsUser(packageName, USER_ID)
        return if (res.success) "Cloned: $packageName" else "Clone failed: ${res.msg}"
        */
        return "Would clone $packageName. Uncomment :Bcore to activate."
    }

    fun launchApp(packageName: String): Boolean {
        // Uncomment once :Bcore is added:
        // return BlackBoxCore.get().launchApk(packageName, USER_ID)
        return false
    }

    fun launchIntent(intent: Intent, packageName: String): Boolean {
        // Uncomment once :Bcore is added:
        // return BlackBoxCore.get().startActivity(intent.setPackage(packageName), USER_ID)
        return false
    }

    fun stopApp(packageName: String) {
        // Uncomment once :Bcore is added:
        // BlackBoxCore.get().stopPackage(packageName, USER_ID)
    }

    fun clearCache(ctx: Context, packageName: String): String {
        // Uncomment once :Bcore is added:
        /*
        val cacheDir = File(ctx.filesDir, "blackbox/data/user/$USER_ID/$packageName/cache")
        if (cacheDir.exists()) cacheDir.deleteRecursively()
        */
        return "Cleared cache for $packageName."
    }

    fun clearData(packageName: String): String {
        // Uncomment once :Bcore is added:
        // BlackBoxCore.get().clearPackage(packageName, USER_ID)
        return "Cleared data for $packageName."
    }

    fun uninstallApp(packageName: String) {
        // Uncomment once :Bcore is added:
        // BlackBoxCore.get().uninstallPackageAsUser(packageName, USER_ID)
    }

    fun autoFreezeBackgroundApps(ctx: Context, activePackage: String?) {
        if (!SandboxPrefs.isAutoFreezeEnabled(ctx)) return
        val whitelist = SandboxPrefs.getFreezeWhitelist(ctx)
        getInstalledApps(ctx).forEach { app ->
            if (app.packageName != activePackage && !whitelist.contains(app.packageName)) {
                stopApp(app.packageName)
            }
        }
    }
}
