package com.example.tinybox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationTest {

    @Test fun coordinates_acceptDecimalCommaAndWhitespace() {
        assertEquals(1.35, Validation.parseLatitude(" 1,35 ")!!, 0.0)
        assertEquals(-33.86, Validation.parseLatitude("-33.86")!!, 0.0)
    }

    @Test fun coordinates_rejectOutOfRangeAndGarbage() {
        assertNull(Validation.parseLatitude("90.0001"))
        assertNull(Validation.parseLatitude("-91"))
        assertNull(Validation.parseLongitude("180.5"))
        assertNull(Validation.parseLongitude("abc"))
        assertNull(Validation.parseLongitude(""))
        assertNull(Validation.parseLatitude("NaN"))
        assertNull(Validation.parseLatitude("Infinity"))
    }

    @Test fun coordinates_boundariesAreInclusive() {
        assertEquals(90.0, Validation.parseLatitude("90")!!, 0.0)
        assertEquals(-180.0, Validation.parseLongitude("-180")!!, 0.0)
    }

    @Test fun androidId_validation() {
        assertEquals("", Validation.normalizeAndroidId("   "))
        assertEquals("0123456789abcdef", Validation.normalizeAndroidId(" 0123456789ABCDEF "))
        assertNull(Validation.normalizeAndroidId("123"))
        assertNull(Validation.normalizeAndroidId("zzzzzzzzzzzzzzzz"))
        assertNull(Validation.normalizeAndroidId("0123456789abcdef0"))
    }

    @Test fun apkOrdering_baseFirstThenSplits() {
        val ordered = Validation.orderApkNames(
            listOf("split_config.xxhdpi.apk", "base-arm64_v8a.apk", "base-master.apk", "split_a.apk")
        )
        assertEquals("base-master.apk", ordered.first())
        assertEquals(
            listOf("base-master.apk", "base-arm64_v8a.apk", "split_a.apk", "split_config.xxhdpi.apk"),
            ordered
        )
    }

    @Test fun apkOrdering_plainBaseApk() {
        assertEquals(
            listOf("base.apk", "config.arm64_v8a.apk"),
            Validation.orderApkNames(listOf("config.arm64_v8a.apk", "base.apk"))
        )
    }

    @Test fun uniqueName_addsCounterBeforeExtension() {
        assertEquals("a.apk", Validation.uniqueName(emptySet(), "a.apk"))
        assertEquals("a (2).apk", Validation.uniqueName(setOf("a.apk"), "a.apk"))
        assertEquals("a (3).apk", Validation.uniqueName(setOf("a.apk", "a (2).apk"), "a.apk"))
        assertEquals("noext (2)", Validation.uniqueName(setOf("noext"), "noext"))
    }

    @Test fun singleApkDetection() {
        assertTrue(Validation.isSingleApkName("App.APK"))
        assertFalse(Validation.isSingleApkName("bundle.xapk"))
        assertFalse(Validation.isSingleApkName("document:1234"))
    }

    @Test fun search_matchesLabelOrPackageCaseInsensitive() {
        val key = Validation.searchKey("YouTube", "com.google.android.youtube")
        assertTrue(Validation.matches(key, Validation.normalizeQuery("tube")))
        assertTrue(Validation.matches(key, Validation.normalizeQuery("  GOOGLE ")))
        assertTrue(Validation.matches(key, Validation.normalizeQuery("")))
        assertFalse(Validation.matches(key, Validation.normalizeQuery("maps")))
    }

    @Test fun search_doesNotMatchAcrossLabelPackageBoundary() {
        val key = Validation.searchKey("Foo", "bar.baz")
        assertFalse(Validation.matches(key, Validation.normalizeQuery("foobar")))
    }
}
