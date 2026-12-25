package com.example.tinybox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryReportTest {
    @Test fun names_areShortened() {
        assertEquals("TinyBox (UI)", MemoryReport.shortName("com.example.tinybox", "com.example.tinybox"))
        assertEquals(":p0", MemoryReport.shortName("com.example.tinybox:p0", "com.example.tinybox"))
        assertEquals("other", MemoryReport.shortName("other", "com.example.tinybox"))
    }

    @Test fun format_sortsBiggestFirstAndTotals() {
        val text = MemoryReport.format(
            listOf(MemoryReport.Row("com.example.tinybox", 51200), MemoryReport.Row("com.example.tinybox:p0", 204800)),
            "com.example.tinybox", 512 * 1024L, 2048 * 1024L
        )
        val lines = text.lines()
        assertEquals(":p0: 200 MB", lines[0])
        assertEquals("TinyBox (UI): 50 MB", lines[1])
        assertTrue(text.contains("TinyBox total: 250 MB"))
        assertTrue(text.endsWith("Phone free: 512 MB of 2048 MB"))
    }

    @Test fun format_handlesNoProcesses() {
        assertTrue(MemoryReport.format(emptyList(), "x", 1024, 2048).startsWith("No TinyBox processes found."))
    }
}
