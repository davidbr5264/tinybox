package com.example.tinybox

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.core.env.BEnvironment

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

    /** The vendored engine (:Bcore, see ENGINE.md) is always present in this build. */
    const val BCORE_ACTIVE = true

    /**
     * microG's GmsCore needs the OS to let it present Google's package signature to apps that ask
     * (the FAKE_PACKAGE_SIGNATURE permission on a ROM). The vendored engine implements that for the
     * microG packages in Bcore's FakeSignature, hooked into its virtual PackageManager.
     */
    const val SIGNATURE_SPOOFING = true

    /** Outcome of installing one APK into the sandbox. */
    data class InstallOutcome(val success: Boolean, val packageName: String?, val message: String)

    /**
     * ApplicationInfo cache filled by [getInstalledApps], so [loadIcon] doesn't have to re-query
     * the whole package list for every row. Replaced atomically on each refresh.
     */
    @Volatile
    private var infoCache: Map<String, ApplicationInfo> = emptyMap()

    private val core: BlackBoxCore get() = BlackBoxCore.get()

    /** Cheap: package names only, no label/icon loading. */
    fun getInstalledPackageNames(): Set<String> =
        runCatching { core.getInstalledApplications(0, USER_ID).mapTo(HashSet()) { it.packageName } }
            .getOrDefault(emptySet())

    /** Labels + versions (sorted). Icons are fetched lazily with [loadIcon]. */
    fun getInstalledApps(ctx: Context): List<VirtualAppInfo> {
        val pkgs = runCatching { core.getInstalledPackages(0, USER_ID) }.getOrNull().orEmpty()
        val entries = pkgs.mapNotNull { p -> p.applicationInfo?.let { ai -> p to ai } }
        infoCache = entries.associate { (p, ai) -> p.packageName to ai }
        val pm = BlackBoxCore.getPackageManager()
        return entries.map { (p, ai) ->
            val label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(p.packageName)
            VirtualAppInfo(label, p.packageName, PackageInfoCompat.getLongVersionCode(p))
        }.sortedBy { it.label.lowercase() }
    }

    /** Loads one app's icon on demand. Safe to call from any background thread. */
    fun loadIcon(ctx: Context, packageName: String): Drawable? {
        val info = infoCache[packageName] ?: return null
        return runCatching { info.loadIcon(BlackBoxCore.getPackageManager()) }.getOrNull()
    }

    fun installApkFile(ctx: Context, apkFile: File): String = installApkFileResult(ctx, apkFile).message

    /** Structured variant used by [MicroGManager], which needs to know whether each step worked. */
    fun installApkFileResult(ctx: Context, apkFile: File): InstallOutcome = try {
        val res = core.installPackageAsUser(apkFile, USER_ID)
        if (res.success) InstallOutcome(true, res.packageName, "Installed: ${res.packageName}")
        else InstallOutcome(false, null, "Install failed: ${res.msg}")
    } catch (e: Exception) {
        InstallOutcome(false, null, "Install error: ${e.message ?: e.javaClass.simpleName}")
    }

    fun installSplitApks(ctx: Context, apkFiles: List<File>): String = installSplitApksResult(ctx, apkFiles).message

    /**
     * [apkFiles] must be ordered base-first and all live in one directory (see [SplitApkExtractor]):
     * the engine treats every other .apk next to the base as one of its splits.
     */
    fun installSplitApksResult(ctx: Context, apkFiles: List<File>): InstallOutcome {
        if (apkFiles.isEmpty()) return InstallOutcome(false, null, "No APK files found in bundle.")
        if (apkFiles.size == 1) return installApkFileResult(ctx, apkFiles[0])
        val base = apkFiles[0]
        if (apkFiles.any { it.parentFile != base.parentFile }) {
            return InstallOutcome(false, null, "Install failed: bundle files are not in one folder.")
        }
        return try {
            val res = core.installPackageWithSplitsAsUser(base, USER_ID)
            if (res.success) InstallOutcome(true, res.packageName, "Installed split bundle (${apkFiles.size} APKs): ${res.packageName}")
            else InstallOutcome(false, null, "Install failed: ${res.msg}")
        } catch (e: Exception) {
            InstallOutcome(false, null, "Install error: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun cloneInstalledApp(packageName: String): String = try {
        val res = core.installPackageAsUser(packageName, USER_ID)
        if (res.success) "Cloned: $packageName" else "Clone failed: ${res.msg}"
    } catch (e: Exception) {
        "Clone error: ${e.message ?: e.javaClass.simpleName}"
    }

    fun launchApp(packageName: String): Boolean =
        runCatching { core.launchApk(packageName, USER_ID) }.getOrDefault(false)

    fun launchIntent(intent: Intent, packageName: String): Boolean =
        runCatching { core.startActivity(Intent(intent).setPackage(packageName), USER_ID) }.isSuccess

    fun stopApp(packageName: String) {
        runCatching { core.stopPackage(packageName, USER_ID) }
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
        runCatching {
            BEnvironment.getDataCacheDir(packageName, USER_ID).deleteRecursively()
            BEnvironment.getExternalDataCacheDir(packageName, USER_ID).deleteRecursively()
        }
        return "Cleared cache for $packageName."
    }

    fun clearData(packageName: String): String {
        runCatching { core.clearPackage(packageName, USER_ID) }
        return "Cleared data for $packageName."
    }

    fun uninstallApp(ctx: Context, packageName: String) {
        runCatching { core.uninstallPackageAsUser(packageName, USER_ID) }
        // Don't leave orphaned spoof profiles / whitelist entries behind.
        SandboxPrefs.clearAppPrefs(ctx, packageName)
    }

    fun autoFreezeBackgroundApps(ctx: Context, activePackage: String?) {
        if (!SandboxPrefs.isAutoFreezeEnabled(ctx)) return
        stopAll(getInstalledPackageNames(), SandboxPrefs.getFreezeWhitelist(ctx), activePackage)
    }
}
