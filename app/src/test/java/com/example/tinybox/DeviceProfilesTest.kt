package com.example.tinybox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfilesTest {

    private val pixel = DeviceProfiles.byId("pixel4a")!!

    @Test fun presets_haveUniqueIdsAndSafeValues() {
        assertEquals(DeviceProfiles.PRESETS.size, DeviceProfiles.PRESETS.map { it.id }.toSet().size)
        for (p in DeviceProfiles.PRESETS) {
            for (v in listOf(p.manufacturer, p.brand, p.model, p.device, p.product)) {
                assertTrue("unsafe value '$v' in ${p.id}", DeviceProfiles.isSafe(v))
            }
        }
    }

    @Test fun fingerprint_usesTheRealPhonesVersionFields() {
        assertEquals(
            "google/sunfish/sunfish:10/HUAWEIMED/10.1.0.200:user/release-keys",
            DeviceProfiles.fingerprint(pixel, "10", "HUAWEIMED", "10.1.0.200")
        )
    }

    @Test fun fingerprint_sanitizesOddBuildStrings() {
        val fp = DeviceProfiles.fingerprint(pixel, "10", "HUAWEI MED/LX9\"x", "")
        assertEquals("google/sunfish/sunfish:10/HUAWEI.MED.LX9.x/0:user/release-keys", fp)
        assertTrue(DeviceProfiles.isSafe(fp))
    }

    @Test fun json_containsEveryFieldInOrder() {
        val json = DeviceProfiles.toJson(pixel, "a/b/c:10/X/1:user/release-keys")!!
        assertEquals(
            "{\"manufacturer\":\"Google\",\"brand\":\"google\",\"model\":\"Pixel 4a\"," +
                "\"device\":\"sunfish\",\"product\":\"sunfish\",\"fingerprint\":\"a/b/c:10/X/1:user/release-keys\"}",
            json
        )
    }

    @Test fun json_refusesAnythingNeedingEscaping() {
        assertNull(DeviceProfiles.toJson(pixel.copy(model = "Pixel \"4a\""), "a/b/c:10/X/1:user/release-keys"))
        assertNull(DeviceProfiles.toJson(pixel.copy(brand = "bad\nbrand"), "a/b/c:10/X/1:user/release-keys"))
        assertNull(DeviceProfiles.toJson(pixel, ""))
        assertNull(DeviceProfiles.toJson(pixel, "x".repeat(200)))
    }

    @Test fun isSafe_ruleMatchesTheEngine() {
        assertTrue(DeviceProfiles.isSafe("Pixel 4a"))
        assertTrue(DeviceProfiles.isSafe("google/sunfish/sunfish:10/QD4A.200805.003/1:user/release-keys"))
        assertFalse(DeviceProfiles.isSafe(""))
        assertFalse(DeviceProfiles.isSafe("a{b}"))
        assertFalse(DeviceProfiles.isSafe("quote\""))
    }

    @Test fun files_followTheScope() {
        assertEquals(
            listOf("com.google.android.gms.json", "com.google.android.gsf.json", "com.android.vending.json"),
            DeviceProfiles.fileNames(IdentityScope.GOOGLE)
        )
        assertEquals(listOf("_all.json"), DeviceProfiles.fileNames(IdentityScope.ALL))
    }

    @Test fun scope_fromKeyDefaultsToGoogle() {
        assertEquals(IdentityScope.ALL, IdentityScope.fromKey("all"))
        assertEquals(IdentityScope.GOOGLE, IdentityScope.fromKey("nonsense"))
        assertEquals(IdentityScope.GOOGLE, IdentityScope.fromKey(null))
    }

    @Test fun override_laysManufacturerAndModelOnTopOfTheGlobalIdentity() {
        val base = DeviceProfiles.fields(pixel, "fp/x:10/A/1:user/release-keys")
        val merged = DeviceProfiles.applyOverride(base, "Samsung", "SM-A536B")!!
        assertEquals("Samsung", merged["manufacturer"])
        assertEquals("samsung", merged["brand"])
        assertEquals("SM-A536B", merged["model"])
        assertEquals("sunfish", merged["device"])            // untouched fields stay
    }

    @Test fun override_withNoGlobalIdentityOnlySetsWhatWasGiven() {
        val m = DeviceProfiles.applyOverride(emptyMap(), "", "Pixel 6")!!
        assertEquals(mapOf("model" to "Pixel 6"), m)
        assertNull(DeviceProfiles.applyOverride(emptyMap(), "  ", ""))
        assertNull(DeviceProfiles.applyOverride(emptyMap(), "bad{value}", "also\"bad"))
    }
}
