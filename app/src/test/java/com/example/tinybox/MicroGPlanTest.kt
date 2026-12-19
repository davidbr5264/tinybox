package com.example.tinybox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MicroGPlanTest {

    private val sha = "a".repeat(64)

    private fun line(role: String, file: String, pkg: String, code: Long, name: String = "1.0") =
        "$role|$file|$sha|1000|$pkg|$code|$name"

    private val gms = BundledApk("gms", "com.google.android.gms-100.apk", sha, 1000, MicroGPlan.PKG_GMS, 100, "0.3.1")
    private val vending = BundledApk("vending", "com.android.vending-100.apk", sha, 500, MicroGPlan.PKG_VENDING, 100, "0.3.1")

    @Test fun manifest_parsesAndOrdersGmsBeforeVending() {
        val text = listOf(
            "# generated",
            line("vending", "com.android.vending-100.apk", MicroGPlan.PKG_VENDING, 100),
            "",
            line("gms", "com.google.android.gms-100.apk", MicroGPlan.PKG_GMS, 100, "0.3.1.240913")
        ).joinToString("\n")
        val parsed = MicroGPlan.parseManifest(text)
        assertEquals(listOf("gms", "vending"), parsed.map { it.role })
        assertEquals("0.3.1.240913", parsed.first().versionName)
        assertEquals(100L, parsed.first().versionCode)
    }

    @Test fun manifest_skipsMalformedAndUnsafeLines() {
        val text = listOf(
            "gms|../evil.apk|$sha|1000|com.x|1|1",          // path traversal
            "gms|sub/dir.apk|$sha|1000|com.x|1|1",          // directory
            "gms|ok.apk|nothex|1000|com.x|1|1",             // bad checksum
            "gms|ok.apk|$sha|abc|com.x|1|1",                // bad size
            "gms|ok.apk|$sha|1000|com.x|notanumber|1",      // bad version
            "gms|ok.apk|$sha|1000",                         // too few fields
            "gms|good.apk|${sha.uppercase()}|1000|com.good|7|7.0"
        ).joinToString("\n")
        val parsed = MicroGPlan.parseManifest(text)
        assertEquals(1, parsed.size)
        assertEquals("good.apk", parsed[0].file)
        assertEquals(sha, parsed[0].sha256) // normalised to lowercase
    }

    @Test fun plan_installsMissingAndUpdatesOlderNeverDowngrades() {
        val steps = MicroGPlan.plan(listOf(gms, vending), mapOf(MicroGPlan.PKG_GMS to 90L, MicroGPlan.PKG_VENDING to 200L))
        assertEquals(MicroGPlan.Action.UPDATE, steps[0].action)
        assertEquals(MicroGPlan.Action.NONE, steps[1].action)
        val fresh = MicroGPlan.plan(listOf(gms, vending), emptyMap())
        assertTrue(fresh.all { it.action == MicroGPlan.Action.INSTALL })
    }

    @Test fun plan_forceReinstallsInstalledPackages() {
        val installed = mapOf(MicroGPlan.PKG_GMS to 100L, MicroGPlan.PKG_VENDING to 100L)
        assertTrue(MicroGPlan.plan(listOf(gms, vending), installed).all { it.action == MicroGPlan.Action.NONE })
        assertTrue(MicroGPlan.plan(listOf(gms, vending), installed, force = true).all { it.action == MicroGPlan.Action.UPDATE })
    }

    @Test fun state_coversEveryCase() {
        val b = listOf(gms, vending)
        assertEquals(MicroGPlan.State.NOT_INSTALLED, MicroGPlan.state(b, emptyMap()))
        assertEquals(MicroGPlan.State.PARTIAL, MicroGPlan.state(b, mapOf(MicroGPlan.PKG_GMS to 100L)))
        assertEquals(
            MicroGPlan.State.UPDATE_AVAILABLE,
            MicroGPlan.state(b, mapOf(MicroGPlan.PKG_GMS to 50L, MicroGPlan.PKG_VENDING to 100L))
        )
        assertEquals(
            MicroGPlan.State.READY,
            MicroGPlan.state(b, mapOf(MicroGPlan.PKG_GMS to 100L, MicroGPlan.PKG_VENDING to 100L))
        )
    }

    @Test fun state_withoutBundleDependsOnWhatIsInstalled() {
        assertEquals(MicroGPlan.State.NOT_BUNDLED, MicroGPlan.state(emptyList(), emptyMap()))
        assertEquals(MicroGPlan.State.READY, MicroGPlan.state(emptyList(), mapOf(MicroGPlan.PKG_GMS to 1L)))
    }

    @Test fun promptKey_usesGmsVersion() {
        assertEquals(100L, MicroGPlan.promptKey(listOf(vending.copy(versionCode = 5), gms)))
        assertEquals(0L, MicroGPlan.promptKey(emptyList()))
    }
}
