package com.example.tinybox

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import java.io.File
// Uncomment once :Bcore is added:
// import androidx.core.content.pm.PackageInfoCompat
// import top.niunaijun.blackbox.BlackBoxCore

/**
 * Lightweight row model. Deliberately holds NO Drawable: loading every icon up-front is slow
 * and memory-heavy on low-RAM devices. Icons are loaded lazily via [SandboxBridge.loadIcon].
 */
data class VirtualAppInfo(
    val label: String,
    val packageName: String,
    /** Comes with the same query as the label, so microG status needs no extra IPC. */
    val versionCode: Long = 0L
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
    const val PKG_MICROG_GMS = MicroGPlan.PKG_GMS
    const val PKG_MICROG_VENDING = MicroGPlan.PKG_VENDING

    /** True once you uncomment :Bcore calls below. */
    const val BCORE_ACTIVE = false

    /**
     * microG's GmsCore needs the OS to let it present Google's package signature to apps that ask
     * (the FAKE_PACKAGE_SIGNATURE permission on a ROM). Inside a virtual-app engine that means the
     * engine's virtual PackageManager must answer getPackageInfo(GET_SIGNATURES) for
     * com.google.android.gms with Google's signature when the caller is a sandboxed app. Stock
     * BlackBox forks do not do this. Flip this to true only after adding that hook to :Bcore;
     * the microG card shows a warning while it is false.
     */
    const val SIGNATURE_SPOOFING = false

    /** Outcome of installing one APK into the sandbox. */
    data class InstallOutcome(val success: Boolean, val packageName: String?, val message: String)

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
        // Uncomment once :Bcore is added. One query returns label source + version together.
        // (Adjust to your fork: some expose getInstalledPackages(flags, userId), others only
        // getInstalledApplications.)
        /*
        val pm = BlackBoxCore.get().bPackageManager
        val pkgs = BlackBoxCore.get().getInstalledPackages(0, USER_ID)
        infoCache = pkgs.mapNotNull { it.applicationInfo }.associateBy { it.packageName }
        return pkgs.mapNotNull { p ->
            val ai = p.applicationInfo ?: return@mapNotNull null
            val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(p.packageName)
            VirtualAppInfo(label, p.packageName, PackageInfoCompat.getLongVersionCode(p))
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
        if (!BCORE_ACTIVE) {
            return "Copied ${apkFile.name} (${apkFile.length() / 1024} KB). Uncomment :Bcore to install."
        }
        return installApkFileResult(ctx, apkFile).message
    }

    /** Structured variant used by [MicroGManager], which needs to know whether each step worked. */
    fun installApkFileResult(ctx: Context, apkFile: File): InstallOutcome {
        // Uncomment once :Bcore is added:
        /*
        val res = BlackBoxCore.get().installPackageAsUser(apkFile, USER_ID)
        return if (res.success) InstallOutcome(true, res.packageName, "Installed: ${res.packageName}")
               else InstallOutcome(false, null, "Install failed: ${res.msg}")
        */
        return InstallOutcome(false, null, "Sandbox engine (:Bcore) is not active.")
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
