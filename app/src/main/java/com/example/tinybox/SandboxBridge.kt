package com.example.tinybox

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import java.io.File
// Uncomment once :Bcore is added:
// import top.niunaijun.blackbox.BlackBoxCore

/**
 * Lightweight row model. Deliberately holds NO Drawable: loading every icon up-front is slow
 * and memory-heavy on low-RAM devices. Icons are loaded lazily via [SandboxBridge.loadIcon].
 */
data class VirtualAppInfo(
    val label: String,
    val packageName: String
) {
    /** Pre-lowercased so list filtering doesn't allocate per row per keystroke. */
    val searchKey: String = Validation.searchKey(label, packageName)
}

/**
 * Single seam between the host UI and the Bcore engine.
 *
 * Threading: every method here may do binder/IPC or disk work once :Bcore is active.
 * Call them from a background dispatcher, never from the main thread.
 */
object SandboxBridge {
    const val USER_ID = 0
    const val PKG_MICROG_GMS = "com.google.android.gms"
    const val PKG_MICROG_VENDING = "com.android.vending"

    /** True once you uncomment :Bcore calls below. */
    const val BCORE_ACTIVE = false

    /**
     * ApplicationInfo cache filled by [getInstalledApps], so [loadIcon] doesn't have to re-query
     * the whole package list for every row. Replaced atomically on each refresh.
     */
    @Volatile
    private var infoCache: Map<String, ApplicationInfo> = emptyMap()

    /** Cheap: package names only, no label/icon loading. */
    fun getInstalledPackageNames(): Set<String> {
        // Uncomment once :Bcore is added:
        // return BlackBoxCore.get().getInstalledApplications(0, USER_ID).map { it.packageName }.toSet()
        return emptySet()
    }

    /** Labels only (sorted). Icons are fetched lazily with [loadIcon]. */
    fun getInstalledApps(ctx: Context): List<VirtualAppInfo> {
        // Uncomment once :Bcore is added:
        /*
        val pm = BlackBoxCore.get().bPackageManager
        val infos = BlackBoxCore.get().getInstalledApplications(0, USER_ID)
        infoCache = infos.associateBy { it.packageName }
        return infos.map { info ->
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName)
            VirtualAppInfo(label, info.packageName)
        }.sortedBy { it.label.lowercase() }
        */
        infoCache = emptyMap()
        return emptyList()
    }

    /** Loads one app's icon on demand. Safe to call from any background thread. */
    fun loadIcon(ctx: Context, packageName: String): Drawable? {
        val info = infoCache[packageName] ?: return null
        // Uncomment once :Bcore is added:
        // return runCatching { info.loadIcon(BlackBoxCore.get().bPackageManager) }.getOrNull()
        return null
    }

    fun installApkFile(ctx: Context, apkFile: File): String {
        // Uncomment once :Bcore is added:
        /*
        val res = BlackBoxCore.get().installPackageAsUser(apkFile, USER_ID)
        return if (res.success) "Installed: ${res.packageName}" else "Install failed: ${res.msg}"
        */
        return "Copied ${apkFile.name} (${apkFile.length() / 1024} KB). Uncomment :Bcore to install."
    }

    /** [apkFiles] must be ordered base-first (see [SplitApkExtractor]). */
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

    /** Stops every package in [packages] that isn't whitelisted. Returns how many were stopped. */
    fun stopAll(packages: Collection<String>, whitelist: Set<String>, except: String? = null): Int {
        var count = 0
        for (pkg in packages) {
            if (pkg == except || pkg in whitelist) continue
            stopApp(pkg)
            count++
        }
        return count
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

    fun uninstallApp(ctx: Context, packageName: String) {
        // Uncomment once :Bcore is added:
        // BlackBoxCore.get().uninstallPackageAsUser(packageName, USER_ID)
        // Don't leave orphaned spoof profiles / whitelist entries behind.
        SandboxPrefs.clearAppPrefs(ctx, packageName)
    }

    fun autoFreezeBackgroundApps(ctx: Context, activePackage: String?) {
        if (!SandboxPrefs.isAutoFreezeEnabled(ctx)) return
        stopAll(getInstalledPackageNames(), SandboxPrefs.getFreezeWhitelist(ctx), activePackage)
    }
}
