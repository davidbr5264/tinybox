package com.example.tinybox

/** A device model the sandbox can present to apps instead of the real phone. */
data class DeviceProfile(
    val id: String,
    val label: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String
)

/** Which sandboxed apps see the chosen identity. */
enum class IdentityScope(val key: String) {
    /** Google Play services, Services Framework and the Play Store only. */
    GOOGLE("google"),
    /** Every sandboxed app. */
    ALL("all");

    companion object {
        fun fromKey(key: String?): IdentityScope = entries.firstOrNull { it.key == key } ?: GOOGLE
    }
}

/**
 * Pure logic (no Android classes), so it is unit-tested on the JVM.
 *
 * The engine writes these values into android.os.Build inside each sandboxed app's process
 * (Bcore: DeviceIdentity.java). Only the model-name fields are replaced; the Android version stays
 * the real one, so the identity never claims to be an OS the phone isn't running.
 */
object DeviceProfiles {

    /** Devices that shipped with Android 10 or close to it, so they fit this phone's OS. */
    val PRESETS: List<DeviceProfile> = listOf(
        DeviceProfile("pixel4a", "Google Pixel 4a", "Google", "google", "Pixel 4a", "sunfish", "sunfish"),
        DeviceProfile("pixel5", "Google Pixel 5", "Google", "google", "Pixel 5", "redfin", "redfin"),
        DeviceProfile("pixel6a", "Google Pixel 6a", "Google", "google", "Pixel 6a", "bluejay", "bluejay")
    )

    val GOOGLE_PACKAGES: List<String> = listOf(
        MicroGPlan.PKG_GMS,
        "com.google.android.gsf",
        MicroGPlan.PKG_VENDING
    )

    /** File the engine reads for "every package without its own file". */
    const val ALL_FILE = "_all.json"

    fun byId(id: String?): DeviceProfile? = PRESETS.firstOrNull { it.id == id }

    /** Same character rule the engine enforces: letters, digits, space and . _ : / + ( ) - */
    private val SAFE = Regex("^[A-Za-z0-9 ._:/+()-]{1,128}$")

    fun isSafe(value: String): Boolean = SAFE.matches(value)

    /**
     * "brand/product/device:release/buildId/incremental:user/release-keys". The release, build id
     * and incremental come from the REAL phone, so the string is internally consistent with the
     * Android version the apps actually see. It is generated, not a certified Google build.
     */
    fun fingerprint(p: DeviceProfile, release: String, buildId: String, incremental: String): String =
        "${p.brand}/${p.product}/${p.device}:${sanitize(release)}/${sanitize(buildId)}/${sanitize(incremental)}:user/release-keys"

    /** Real build strings can hold characters the file format forbids; swap those for '.'. */
    fun sanitize(part: String): String =
        part.replace(Regex("[^A-Za-z0-9._()+-]"), ".").take(40).ifEmpty { "0" }

    fun fields(p: DeviceProfile, fingerprint: String): Map<String, String> = linkedMapOf(
        "manufacturer" to p.manufacturer,
        "brand" to p.brand,
        "model" to p.model,
        "device" to p.device,
        "product" to p.product,
        "fingerprint" to fingerprint
    )

    /**
     * The JSON file the engine reads. Returns null when there is nothing to write or any value is
     * not safe: better no spoof than a malformed one. Every value is restricted to characters that
     * need no JSON escaping.
     */
    fun toJson(fields: Map<String, String>): String? {
        if (fields.isEmpty() || fields.values.any { !isSafe(it) }) return null
        return fields.entries.joinToString(",", "{", "}") { (k, v) -> "\"$k\":\"$v\"" }
    }

    fun toJson(p: DeviceProfile, fingerprint: String): String? = toJson(fields(p, fingerprint))

    /**
     * Lays a per-app manufacturer/model override (from the app's own spoof dialog) on top of
     * [base] (the global identity that applies to that app, possibly empty). Blank or unsafe
     * entries are ignored. The brand follows the manufacturer. Returns null if the result is empty.
     */
    fun applyOverride(base: Map<String, String>, manufacturer: String, model: String): Map<String, String>? {
        val out = LinkedHashMap(base)
        val mfg = manufacturer.trim()
        val mdl = model.trim()
        if (mfg.isNotEmpty() && isSafe(mfg)) {
            out["manufacturer"] = mfg
            if (isSafe(mfg.lowercase())) out["brand"] = mfg.lowercase()
        }
        if (mdl.isNotEmpty() && isSafe(mdl)) out["model"] = mdl
        return out.takeIf { it.isNotEmpty() }
    }

    /** File name -> where this profile applies, for the chosen scope. */
    fun fileNames(scope: IdentityScope): List<String> = when (scope) {
        IdentityScope.GOOGLE -> GOOGLE_PACKAGES.map { "$it.json" }
        IdentityScope.ALL -> listOf(ALL_FILE)
    }
}
