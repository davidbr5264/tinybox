package com.example.tinybox

/** Formats the memory readout. Pure, so the rounding and ordering are unit-tested. */
object MemoryReport {
    data class Row(val process: String, val pssKb: Int)

    fun mb(kb: Long): String = "%.0f MB".format(java.util.Locale.US, kb / 1024.0)

    /** "com.example.tinybox:p0" -> ":p0", the host itself -> "TinyBox (UI)". */
    fun shortName(process: String, hostPackage: String): String = when {
        process == hostPackage -> "TinyBox (UI)"
        process.startsWith("$hostPackage:") -> process.removePrefix(hostPackage)
        else -> process
    }

    fun format(rows: List<Row>, hostPackage: String, availKb: Long, totalKb: Long): String {
        val sorted = rows.sortedByDescending { it.pssKb }
        val sb = StringBuilder()
        if (sorted.isEmpty()) {
            sb.append("No TinyBox processes found.\n")
        } else {
            for (r in sorted) sb.append(shortName(r.process, hostPackage)).append(": ").append(mb(r.pssKb.toLong())).append('\n')
            sb.append("\nTinyBox total: ").append(mb(sorted.sumOf { it.pssKb.toLong() })).append('\n')
        }
        sb.append("Phone free: ").append(mb(availKb)).append(" of ").append(mb(totalKb))
        return sb.toString()
    }
}
