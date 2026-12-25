package com.example.tinybox

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.util.zip.ZipFile

/**
 * "Real Google" mode: installs Google's own Play services, Services Framework and Play Store that
 * the person supplies. They are proprietary, so TinyBox ships none of them and downloads none.
 * Everything here is blocking disk/binder work: call from Dispatchers.IO.
 */
object GoogleStackManager {

    class Group(val result: ExtractResult, val pkg: String, val name: String)

    /** [problem] is null when [groups] form a valid set. Always pass this to [discard] when done. */
    class Staged(val groups: List<Group>, val problem: String?)

    fun stage(ctx: Context, uris: List<Uri>): Staged {
        val groups = ArrayList<Group>()
        try {
            for (uri in uris) {
                val name = SplitApkExtractor.getDisplayName(ctx, uri)
                val result = SplitApkExtractor.extractToTemp(ctx, uri)
                val base = result.apks.firstOrNull()
                val info = base?.let { ctx.packageManager.getPackageArchiveInfo(it.path, 0) }
                if (info == null) {
                    result.tempDir.deleteRecursively()
                    return Staged(groups, "$name is not a valid APK or bundle.")
                }
                groups += Group(result, info.packageName, name)
            }
        } catch (e: Exception) {
            return Staged(groups, "Could not read the files: ${e.message ?: e.javaClass.simpleName}")
        }

        GoogleStackPlan.describe(GoogleStackPlan.check(groups.map { it.pkg }))?.let { return Staged(groups, it) }

        // A single APK that only carries 64-bit libraries cannot run on a 32-bit phone.
        // (Bundles are already filtered to the phone's ABIs when they are extracted.)
        val deviceAbis = Build.SUPPORTED_ABIS.toList()
        for (g in groups) {
            val apk = g.result.apks.singleOrNull() ?: continue
            val abis = try {
                ZipFile(apk).use { z -> GoogleStackPlan.libAbis(z.entries().asSequence().map { it.name }.toList()) }
            } catch (e: Exception) {
                emptySet()
            }
            if (!GoogleStackPlan.abiCompatible(abis, deviceAbis)) {
                return Staged(
                    groups,
                    "${GoogleStackPlan.label(g.pkg)} (${g.name}) only has ${abis.joinToString()} libraries; " +
                        "this phone runs ${deviceAbis.joinToString()}. Download the matching build."
                )
            }
        }
        return Staged(groups, null)
    }

    fun discard(staged: Staged) {
        staged.groups.forEach { it.result.tempDir.deleteRecursively() }
    }

    /** Removes whatever Google-services provider is installed (microG or Google). Data is deleted. */
    fun removeAll(ctx: Context) {
        val installed = SandboxBridge.getInstalledPackageNames()
        for (pkg in GoogleStackPlan.INSTALL_ORDER.reversed()) {
            if (pkg in installed) SandboxBridge.uninstallApp(ctx, pkg)
        }
        SandboxPrefs.setStackMode(ctx, StackMode.NONE)
    }

    /** Replaces any existing provider with the staged Google APKs, in the order the Store needs. */
    fun install(ctx: Context, staged: Staged): MicroGManager.Report {
        if (staged.problem != null) return MicroGManager.Report(false, staged.problem, emptyList())
        removeAll(ctx)
        val done = ArrayList<String>()
        for (g in GoogleStackPlan.inInstallOrder(staged.groups) { it.pkg }) {
            val outcome = SandboxBridge.installSplitApksResult(ctx, g.result.apks)
            if (!outcome.success) {
                return MicroGManager.Report(false, "${GoogleStackPlan.label(g.pkg)}: ${outcome.message}", done)
            }
            done += g.pkg
        }
        SandboxPrefs.setStackMode(ctx, StackMode.GOOGLE)
        return MicroGManager.Report(true, "Google Play services, Services Framework and Play Store installed.", done)
    }
}
