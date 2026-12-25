package com.example.tinybox

import android.app.ActivityManager
import android.content.Context
import android.os.Process

/** Reads how much memory TinyBox's processes (UI, engine, every running sandboxed app) use. */
object MemoryProbe {
    fun report(ctx: Context): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val uid = Process.myUid()
        val procs = am.runningAppProcesses.orEmpty().filter { it.uid == uid }
        val pss = if (procs.isEmpty()) emptyArray() else am.getProcessMemoryInfo(procs.map { it.pid }.toIntArray())
        val rows = procs.mapIndexed { i, p -> MemoryReport.Row(p.processName, pss.getOrNull(i)?.totalPss ?: 0) }
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return MemoryReport.format(rows, ctx.packageName, info.availMem / 1024, info.totalMem / 1024)
    }
}
