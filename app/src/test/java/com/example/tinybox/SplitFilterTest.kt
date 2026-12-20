package com.example.tinybox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitFilterTest {

    private val abis = setOf("arm64_v8a", "armeabi_v7a", "armeabi")
    private val langs = setOf("en", "id")

    private fun keep(name: String) = Validation.shouldKeepSplit(name, abis, langs)

    @Test fun token_parsing() {
        assertEquals("arm64_v8a", Validation.splitConfigToken("split_config.arm64_v8a.apk"))
        assertEquals("arm64_v8a", Validation.splitConfigToken("config.arm64_v8a.apk"))
        assertEquals("xxhdpi", Validation.splitConfigToken("splits/base-xxhdpi.apk"))
        assertEquals("en", Validation.splitConfigToken("base-en.apk"))
        assertNull(Validation.splitConfigToken("base.apk"))
        assertNull(Validation.splitConfigToken("base-master.apk"))
        assertNull(Validation.splitConfigToken("feature_video.apk"))
    }

    @Test fun abiSplits_dropOnlyUnsupportedAbis() {
        assertTrue(keep("split_config.arm64_v8a.apk"))
        assertTrue(keep("split_config.armeabi_v7a.apk"))
        assertFalse(keep("split_config.x86.apk"))
        assertFalse(keep("split_config.x86_64.apk"))
        assertFalse(keep("base-mips.apk"))
    }

    @Test fun languageSplits_keepDeviceLanguagesOnly() {
        assertTrue(keep("split_config.en.apk"))
        assertTrue(keep("split_config.id.apk"))
        assertFalse(keep("split_config.fr.apk"))
        assertFalse(keep("base-de.apk"))
        assertTrue(Validation.shouldKeepSplit("split_config.pt_br.apk", abis, setOf("pt")))
        assertFalse(keep("split_config.pt_br.apk"))
    }

    @Test fun baseFeatureAndDensitySplits_areAlwaysKept() {
        assertTrue(keep("base.apk"))
        assertTrue(keep("base-master.apk"))
        assertTrue(keep("feature_video.apk"))
        assertTrue(keep("split_config.xxhdpi.apk"))
        assertTrue(keep("split_config.ldpi.apk"))
        assertTrue(keep("split_config.nodpi.apk"))
    }

    @Test fun emptyDeviceInfo_filtersNothing() {
        assertTrue(Validation.shouldKeepSplit("split_config.x86.apk", emptySet(), emptySet()))
        assertTrue(Validation.shouldKeepSplit("split_config.fr.apk", emptySet(), emptySet()))
    }

    @Test fun abiToken_matchesFileNameSpelling() {
        assertEquals("arm64_v8a", Validation.abiToken("arm64-v8a"))
        assertEquals("armeabi_v7a", Validation.abiToken("armeabi-v7a"))
    }

    @Test fun toHex_isLowercaseAndZeroPadded() {
        assertEquals("000fff10", Validation.toHex(byteArrayOf(0, 15, -1, 16)))
    }
}
