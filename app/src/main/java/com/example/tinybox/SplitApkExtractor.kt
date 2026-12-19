package com.example.tinybox

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipInputStream

/** Result of [SplitApkExtractor.extractToTemp]. Caller must delete [tempDir] when done. */
data class ExtractResult(val tempDir: File, val apks: List<File>)

object SplitApkExtractor {

    private const val TEMP_PREFIX = "import_"
    private const val BUFFER_SIZE = 64 * 1024
    private const val MIN_FREE_BYTES = 32L * 1024 * 1024
    private const val MAX_ENTRIES = 512
    private const val STALE_AFTER_MS = 60L * 60 * 1000

    private data class Meta(val name: String, val size: Long)

    /** ABIs the device supports, in the spelling split file names use ("arm64_v8a"). */
    private fun deviceAbiTokens(): Set<String> =
        Build.SUPPORTED_ABIS.mapTo(HashSet()) { Validation.abiToken(it) }

    /**
     * Languages the device is set to, plus English. Java still reports a few legacy codes
     * (in/iw/ji) where bundletool uses the current ones (id/he/yi), so both are included.
     */
    private fun deviceLanguages(): Set<String> {
        val out = HashSet<String>()
        out.add("en")
        val locales = Resources.getSystem().configuration.locales
        for (i in 0 until locales.size()) {
            val lang = locales[i].language
            out.add(lang)
            when (lang) {
                "in" -> out.add("id")
                "iw" -> out.add("he")
                "ji" -> out.add("yi")
            }
        }
        return out
    }

    private fun queryMeta(ctx: Context, uri: Uri): Meta {
        var name: String? = null
        var size = -1L
        ctx.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (n >= 0) name = c.getString(n)
                if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
            }
        }
        return Meta(name ?: uri.lastPathSegment ?: "import.apk", size)
    }

    fun getDisplayName(ctx: Context, uri: Uri): String = queryMeta(ctx, uri).name

    /**
     * Removes leftover import folders from earlier runs that were killed mid-import
     * (the per-import cleanup in a `finally` can't run if the process dies). Call off the main thread.
     */
    fun cleanupStale(ctx: Context) {
        val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
        ctx.cacheDir.listFiles { f -> f.isDirectory && f.name.startsWith(TEMP_PREFIX) }
            ?.filter { it.lastModified() < cutoff }
            ?.forEach { it.deleteRecursively() }
    }

    /**
     * Copies a single .apk OR extracts all .apk entries from a .apks/.xapk/.apkm/.zip bundle into
     * a temporary folder, returned base-APK-first. Caller should delete [ExtractResult.tempDir].
     *
     * Content URIs often have no useful extension, so anything not named ".apk" is opened as a
     * zip; if it holds no nested .apk files but does have a root AndroidManifest.xml it is a
     * plain APK (an APK is itself a zip) and is copied as one.
     */
    @Throws(IOException::class)
    fun extractToTemp(ctx: Context, uri: Uri): ExtractResult {
        val meta = queryMeta(ctx, uri)
        val tempDir = File(ctx.cacheDir, TEMP_PREFIX + UUID.randomUUID()).apply { mkdirs() }

        try {
            if (meta.size > 0) {
                // Bundles are stored compressed; allow headroom for the expanded copy.
                val needed = meta.size + meta.size / 4 + MIN_FREE_BYTES
                if (tempDir.usableSpace < needed) {
                    throw IOException(
                        "Not enough free space (need ~${needed / (1024 * 1024)} MB)."
                    )
                }
            }

            val files = if (Validation.isSingleApkName(meta.name)) {
                listOfNotNull(copySingle(ctx, uri, tempDir))
            } else {
                val extracted = extractBundle(ctx, uri, tempDir)
                extracted.ifEmpty { listOfNotNull(copySingleIfApk(ctx, uri, tempDir)) }
            }

            val order = Validation.orderApkNames(files.map { it.name })
            val byName = files.associateBy { it.name }
            return ExtractResult(tempDir, order.mapNotNull { byName[it] })
        } catch (t: Throwable) {
            tempDir.deleteRecursively()
            throw t
        }
    }

    private fun copySingle(ctx: Context, uri: Uri, tempDir: File): File? {
        val dest = File(tempDir, "base.apk")
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open the selected file.")
        input.use { i -> dest.outputStream().use { o -> i.copyTo(o, BUFFER_SIZE) } }
        return dest.takeIf { it.length() > 0 }
    }

    /** Only copies when the file really is an APK (root AndroidManifest.xml), else null. */
    private fun copySingleIfApk(ctx: Context, uri: Uri, tempDir: File): File? {
        var hasManifest = false
        ctx.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered(BUFFER_SIZE)).use { zis ->
                var e = zis.nextEntry
                while (e != null && !hasManifest) {
                    if (e.name == "AndroidManifest.xml") hasManifest = true
                    e = if (hasManifest) null else zis.nextEntry
                }
            }
        }
        return if (hasManifest) copySingle(ctx, uri, tempDir) else null
    }

    private fun extractBundle(ctx: Context, uri: Uri, tempDir: File): List<File> {
        val out = mutableListOf<File>()
        val taken = HashSet<String>()
        // Splits for other CPUs / languages can't be used here; skipping them while streaming costs
        // nothing and saves writing (and later installing) tens of MB on a small-storage phone.
        val abis = deviceAbiTokens()
        val languages = deviceLanguages()
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open the selected file.")
        input.use { raw ->
            ZipInputStream(raw.buffered(BUFFER_SIZE)).use { zis ->
                var seen = 0
                var entry = zis.nextEntry
                while (entry != null) {
                    if (++seen > MAX_ENTRIES) throw IOException("Bundle has too many entries.")
                    val entryName = entry.name
                    if (!entry.isDirectory && entryName.lowercase().endsWith(".apk") &&
                        Validation.shouldKeepSplit(entryName, abis, languages)
                    ) {
                        // File(...).name strips any directories ("../" included): no zip-slip.
                        // Different folders may hold same-named APKs, so de-duplicate rather than overwrite.
                        val safeName = Validation.uniqueName(taken, File(entryName).name)
                        taken.add(safeName)
                        val dest = File(tempDir, safeName)
                        dest.outputStream().use { o -> zis.copyTo(o, BUFFER_SIZE) }
                        out.add(dest)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return out
    }
}
