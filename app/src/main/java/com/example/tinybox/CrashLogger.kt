package com.example.tinybox

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object CrashLogger {
    private const val CRASH_FILE = "last_crash.log"

    /** Keep the file small: newest crashes win. */
    private const val MAX_BYTES = 32 * 1024

    @Volatile
    private var installed = false

    /**
     * Safe to call from Application.attachBaseContext: [Context.getApplicationContext] is still
     * null there, so we fall back to the context we were given.
     */
    @Synchronized
    fun install(ctx: Context) {
        if (installed) return
        installed = true
        val appCtx = ctx.applicationContext ?: ctx
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val entry = buildString {
                    appendLine("[$ts] Thread: ${thread.name}")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine(throwable.stackTraceToString())
                }
                val file = File(appCtx.filesDir, CRASH_FILE)
                // Append so one crash loop can't erase the first, most informative crash.
                val combined = (if (file.exists()) file.readText() else "") + entry + "\n"
                file.writeText(combined.takeLast(MAX_BYTES))
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLastCrash(ctx: Context): String {
        val f = File(ctx.filesDir, CRASH_FILE)
        return if (f.exists()) f.readText() else "(No crash recorded)"
    }

    fun clearLastCrash(ctx: Context) {
        File(ctx.filesDir, CRASH_FILE).delete()
    }

    fun readRecentLogcat(maxLines: Int = 150): String {
        var proc: Process? = null
        return runCatching {
            proc = ProcessBuilder("logcat", "-d", "-t", "$maxLines", "*:W")
                .redirectErrorStream(true) // an unread stderr pipe can block the child
                .start()
            val text = proc!!.inputStream.bufferedReader().use { it.readText() }
            if (!proc!!.waitFor(3, TimeUnit.SECONDS)) proc!!.destroyForcibly()
            text.ifBlank { "(No warning/error logcat entries)" }
        }.getOrElse { "Failed to read logcat: ${it.message}" }
            .also { proc?.destroy() }
    }
}
