package com.example.tinybox

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.zip.ZipInputStream

object SplitApkExtractor {

    fun getDisplayName(ctx: Context, uri: Uri): String {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx) ?: "import.apk"
                }
            }
        return uri.lastPathSegment ?: "import.apk"
    }

    /**
     * Copies a single .apk OR extracts all .apk entries from a .apks/.xapk/.apkm zip bundle
     * into a temporary folder. Caller should delete [tempDir] after installation.
     */
    fun extractToTemp(ctx: Context, uri: Uri): Pair<File, List<File>> {
        val name = getDisplayName(ctx, uri).lowercase()
        val tempDir = File(ctx.cacheDir, "import_${System.currentTimeMillis()}").apply { mkdirs() }
        val isBundle = name.endsWith(".apks") || name.endsWith(".xapk") ||
            name.endsWith(".apkm") || name.endsWith(".zip")

        val outputFiles = mutableListOf<File>()
        if (isBundle) {
            ctx.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw.buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val entryName = entry.name
                        if (!entry.isDirectory && entryName.lowercase().endsWith(".apk")) {
                            val safeName = File(entryName).name
                            val dest = File(tempDir, safeName)
                            dest.outputStream().use { out -> zis.copyTo(out) }
                            outputFiles.add(dest)
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }
        } else {
            val dest = File(tempDir, "base.apk")
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            if (dest.exists() && dest.length() > 0) outputFiles.add(dest)
        }
        return tempDir to outputFiles
    }
}
