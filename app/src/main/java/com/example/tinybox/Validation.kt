package com.example.tinybox

/**
 * Pure helpers with no Android dependencies, so they can be unit-tested on the JVM.
 */
object Validation {

    /**
     * Parses a coordinate typed by a person. Accepts a decimal comma ("1,35"), surrounding
     * whitespace, and rejects NaN/Infinity and anything outside [min, max].
     */
    fun parseCoordinate(text: String, min: Double, max: Double): Double? {
        val v = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (v.isNaN() || v.isInfinite() || v < min || v > max) return null
        return v
    }

    fun parseLatitude(text: String): Double? = parseCoordinate(text, -90.0, 90.0)
    fun parseLongitude(text: String): Double? = parseCoordinate(text, -180.0, 180.0)

    private val ANDROID_ID = Regex("^[0-9a-f]{16}$")

    /** Android ID is 64 bits as 16 hex chars. Empty means "not set" and is valid. */
    fun normalizeAndroidId(text: String): String? {
        val t = text.trim().lowercase()
        if (t.isEmpty()) return ""
        return if (ANDROID_ID.matches(t)) t else null
    }

    /**
     * Orders APK file names for installation: the base APK first, then splits alphabetically.
     * Installers expect the base package before its splits.
     */
    fun orderApkNames(names: List<String>): List<String> =
        names.sortedWith(
            compareBy<String> { !isBaseName(it) }.thenBy { it.lowercase() }
        )

    /** Only the real base APK; config splits like "base-arm64_v8a.apk" must come after it. */
    private fun isBaseName(name: String): Boolean {
        val n = name.substringAfterLast('/').lowercase()
        return n == "base.apk" || n == "base-master.apk"
    }

    /** Returns [name], or "name (2).ext" / "name (3).ext" ... if [taken] already contains it. */
    fun uniqueName(taken: Set<String>, name: String): String {
        if (name !in taken) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 2
        while (true) {
            val candidate = "$stem ($i)$ext"
            if (candidate !in taken) return candidate
            i++
        }
    }

    /** True when the display name denotes a bundle (zip-of-apks) rather than a single apk. */
    fun isSingleApkName(displayName: String): Boolean = displayName.lowercase().endsWith(".apk")

    /** Pre-lowercased key so filtering does not allocate per keystroke per row. */
    fun searchKey(label: String, packageName: String): String =
        (label + "\u0000" + packageName).lowercase()

    /** Normalise a typed query once per keystroke (not once per row). */
    fun normalizeQuery(query: String): String = query.trim().lowercase()

    /** [normalizedQuery] must come from [normalizeQuery]. Empty query matches everything. */
    fun matches(searchKey: String, normalizedQuery: String): Boolean =
        normalizedQuery.isEmpty() || searchKey.contains(normalizedQuery)

    // ------------------------------------------------------------------ split-bundle filtering

    private val ABI_TOKENS = setOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86", "x86_64", "mips", "mips64")
    private val LANG_TOKEN = Regex("^[a-z]{2,3}(_[a-z0-9]{2,3})?$")

    /**
     * The "what is this split for" part of a config split's file name, or null for a base or
     * feature APK. Handles `config.arm64_v8a.apk`, `split_config.en.apk` and the bundletool style
     * `base-xxhdpi.apk`. `base-master.apk` is the base, not a config split.
     */
    fun splitConfigToken(fileName: String): String? {
        val n = fileName.substringAfterLast('/').lowercase().removeSuffix(".apk")
        val i = n.lastIndexOf("config.")
        if (i >= 0) return n.substring(i + "config.".length).takeIf { it.isNotEmpty() }
        if (n.startsWith("base-") && n != "base-master") return n.removePrefix("base-").takeIf { it.isNotEmpty() }
        return null
    }

    /** "arm64-v8a" -> "arm64_v8a", the spelling used in split file names. */
    fun abiToken(abi: String): String = abi.lowercase().replace('-', '_')

    /**
     * Whether an APK from a bundle is worth extracting on this device. Only drops splits that
     * cannot help: native libraries for ABIs the device doesn't support, and languages the device
     * isn't set to (English is always kept). Anything it doesn't recognise is kept. Density splits
     * are deliberately never dropped: choosing among them needs the whole list up front.
     *
     * [deviceAbis] empty or [languages] empty means "don't filter that dimension".
     */
    fun shouldKeepSplit(entryName: String, deviceAbis: Set<String>, languages: Set<String>): Boolean {
        val token = splitConfigToken(entryName) ?: return true
        if (token in ABI_TOKENS) return deviceAbis.isEmpty() || token in deviceAbis
        if (LANG_TOKEN.matches(token)) {
            if (languages.isEmpty()) return true
            return token.substringBefore('_') in languages
        }
        return true
    }

    fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            sb.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0f])
        }
        return sb.toString()
    }
}
