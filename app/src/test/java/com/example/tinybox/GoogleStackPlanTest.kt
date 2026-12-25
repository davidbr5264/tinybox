package com.example.tinybox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleStackPlanTest {
    private val all = listOf("com.android.vending", "com.google.android.gms", "com.google.android.gsf")

    @Test fun check_completeSelectionPasses() {
        val sel = GoogleStackPlan.check(all)
        assertTrue(sel.complete)
        assertNull(GoogleStackPlan.describe(sel))
    }

    @Test fun check_reportsMissingDuplicateAndUnexpected() {
        val sel = GoogleStackPlan.check(listOf("com.google.android.gms", "com.google.android.gms", "com.evil.app"))
        assertEquals(listOf("com.google.android.gsf", "com.android.vending"), sel.missing)
        assertEquals(listOf("com.google.android.gms"), sel.duplicates)
        assertEquals(listOf("com.evil.app"), sel.unexpected)
        val text = GoogleStackPlan.describe(sel)!!
        assertTrue(text.contains("Missing: Google Services Framework, Google Play Store"))
        assertTrue(text.contains("com.evil.app"))
    }

    @Test fun installOrder_isGsfGmsVending() {
        assertEquals(
            listOf("com.google.android.gsf", "com.google.android.gms", "com.android.vending"),
            GoogleStackPlan.inInstallOrder(all) { it }
        )
    }

    @Test fun libAbis_readsFolderNames() {
        val abis = GoogleStackPlan.libAbis(listOf("classes.dex", "lib/armeabi-v7a/a.so", "lib/x86/a.so", "lib/x86/b.so", "lib/readme"))
        assertEquals(setOf("armeabi-v7a", "x86"), abis)
    }

    @Test fun abiCompatible_rules() {
        val device = listOf("armeabi-v7a", "armeabi")
        assertTrue(GoogleStackPlan.abiCompatible(emptySet(), device))                 // pure java
        assertTrue(GoogleStackPlan.abiCompatible(setOf("arm64-v8a", "armeabi-v7a"), device))
        assertFalse(GoogleStackPlan.abiCompatible(setOf("arm64-v8a"), device))        // 64-bit only
    }

    @Test fun confirmation_onlyWhenSomethingIsReplaced() {
        assertFalse(GoogleStackPlan.needsConfirmation(StackMode.NONE, StackMode.GOOGLE))
        assertFalse(GoogleStackPlan.needsConfirmation(StackMode.GOOGLE, StackMode.GOOGLE))
        assertTrue(GoogleStackPlan.needsConfirmation(StackMode.MICROG, StackMode.GOOGLE))
        assertTrue(GoogleStackPlan.needsConfirmation(StackMode.GOOGLE, StackMode.MICROG))
    }

    @Test fun mode_fromKey() {
        assertEquals(StackMode.GOOGLE, StackMode.fromKey("google"))
        assertEquals(StackMode.NONE, StackMode.fromKey("???"))
        assertEquals(StackMode.NONE, StackMode.fromKey(null))
    }
}
