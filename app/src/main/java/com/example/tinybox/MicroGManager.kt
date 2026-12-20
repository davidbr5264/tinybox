package com.example.tinybox

import android.content.Context
import android.content.res.AssetManager
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Installs the microG APKs that were bundled into TinyBox at build time
 * (see scripts/fetch-microg.sh and app/src/main/assets/microg/).
 *
 * Threading: everything here does disk and binder work. Call from Dispatchers.IO.
 */
object MicroGManager {

    private const val ASSET_DIR = "microg"
    private const val MANIFEST = "$ASSET_DIR/manifest.txt"
    private const val BUFFER_SIZE = 64 * 1024
    private const val FREE_SPACE_HEADROOM = 16L * 1024 * 1024
    private const val TEMP_PREFIX = "microg_"

    @Volatile
    private var cachedBundle: List<BundledApk>? = null

    data class Report(val ok: Boolean, val message: String, val installedPackages: List<String>)

    /**
     * The bundled APK list. Empty when this build shipped without microG (the CI fetch step is
     * optional). The manifest is a few hundred bytes and cannot change at runtime, so it is read once.
     */
    fun bundle(ctx: Context): List<BundledApk> {
        cachedBundle?.let { return it }
        val parsed = try {
            ctx.assets.open(MANIFEST).bufferedReader().use { MicroGPlan.parseManifest(it.readText()) }
        } catch (e: IOException) {
            emptyList() // no manifest asset: nothing bundled
        }
        cachedBundle = parsed
        return parsed
    }

    /** Package name -> versionCode of what is in the sandbox right now (one bridge query). */
    private fun installedVersions(ctx: Context): Map<String, Long> =
        SandboxBridge.getInstalledApps(ctx).associate { it.packageName to it.versionCode }

    /**
     * Installs whatever is missing or older than the bundled copy, GmsCore first. With [force]
     * everything bundled is reinstalled (repair); app data is not touched by this call.
     */
    fun installOrRepair(ctx: Context, force: Boolean = false): Report {
        val bundle = bundle(ctx)
        if (bundle.isEmpty()) {
            return Report(false, "This build of TinyBox does not include microG. Import the microG APKs manually.", emptyList())
        }
        // Don't copy ~100 MB of APKs around just to find out the engine can't take them.
        if (!SandboxBridge.BCORE_ACTIVE) {
            return Report(false, "microG is bundled, but the sandbox engine (:Bcore) is not active yet.", emptyList())
        }

        val steps = MicroGPlan.plan(bundle, installedVersions(ctx), force)
            .filter { it.action != MicroGPlan.Action.NONE }
        if (steps.isEmpty()) return Report(true, "microG is up to date.", emptyList())

        val tmp = File(ctx.cacheDir, TEMP_PREFIX + UUID.randomUUID()).apply { mkdirs() }
        val done = ArrayList<String>()
        try {
            for (step in steps) {
                val apk = step.apk
                val staged = try {
                    stage(ctx, apk, tmp)
                } catch (e: IOException) {
                    return Report(false, "${apk.pkg}: ${e.message ?: "could not read bundled APK"}", done)
                }
                val outcome = SandboxBridge.installApkFileResult(ctx, staged)
                staged.delete() // free the space before staging the next one
                if (!outcome.success) {
                    return Report(false, "${apk.pkg}: ${outcome.message}", done)
                }
                done += apk.pkg
            }
        } finally {
            tmp.deleteRecursively()
        }
        val names = steps.joinToString(", ") { it.apk.versionName.ifBlank { it.apk.pkg } }
        return Report(true, "microG installed ($names).", done)
    }

    /**
     * Streams one bundled APK out of the assets into [dir] in a single pass, hashing as it goes,
     * then checks the bytes against the manifest and the package identity against what the
     * manifest promised. A mismatch means a damaged or swapped asset: nothing is installed.
     */
    @Throws(IOException::class)
    private fun stage(ctx: Context, apk: BundledApk, dir: File): File {
        val needed = apk.size * 2 + FREE_SPACE_HEADROOM // staged copy + the engine's own copy
        if (dir.usableSpace < needed) {
            throw IOException("Not enough free space (need ~${needed / (1024 * 1024)} MB).")
        }

        val dest = File(dir, apk.file)
        val digest = MessageDigest.getInstance("SHA-256")
        ctx.assets.open("$ASSET_DIR/${apk.file}", AssetManager.ACCESS_STREAMING).use { raw ->
            DigestInputStream(raw, digest).use { input ->
                dest.outputStream().use { out -> input.copyTo(out, BUFFER_SIZE) }
            }
        }

        if (Validation.toHex(digest.digest()) != apk.sha256) {
            dest.delete()
            throw IOException("Checksum mismatch for ${apk.file}; the bundled copy is damaged.")
        }

        val info = ctx.packageManager.getPackageArchiveInfo(dest.path, 0)
        if (info == null || info.packageName != apk.pkg ||
            PackageInfoCompat.getLongVersionCode(info) != apk.versionCode
        ) {
            dest.delete()
            throw IOException("${apk.file} is not the package the manifest describes.")
        }
        return dest
    }
}
