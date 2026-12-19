package com.example.tinybox

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLogger {
    private const val CRASH_FILE = "last_crash.log"

    fun install(ctx: Context) {
        val appCtx = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val text = buildString {
                    appendLine("[$ts] Thread: ${thread.name}")
                    appendLine(throwable.stackTraceToString())
                }
                File(appCtx.filesDir, CRASH_FILE).writeText(text)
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
        return runCatching {
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "$maxLines", "*:W"))
            proc.inputStream.bufferedReader().use { it.readText() }
                .ifBlank { "(No warning/error logcat entries)" }
        }.getOrElse { "Failed to read logcat: ${it.message}" }
    }
}
