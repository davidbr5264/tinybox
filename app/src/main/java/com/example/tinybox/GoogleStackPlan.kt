package com.example.tinybox

/** Which Google-services provider lives in the sandbox. */
enum class StackMode(val key: String) {
    NONE(""),
    MICROG("microg"),
    GOOGLE("google");

    companion object {
        fun fromKey(key: String?): StackMode = entries.firstOrNull { it.key == key } ?: NONE
    }
}

/**
 * Pure logic for the "real Google" mode, where the person supplies Google's own Play services,
 * Services Framework and Play Store APKs. (They are proprietary, so TinyBox cannot ship them.)
 */
object GoogleStackPlan {
    const val PKG_GSF = "com.google.android.gsf"

    /** Install order: the Store needs both of the others to be present first. */
    val INSTALL_ORDER: List<String> = listOf(PKG_GSF, MicroGPlan.PKG_GMS, MicroGPlan.PKG_VENDING)

    fun label(pkg: String): String = when (pkg) {
        MicroGPlan.PKG_GMS -> "Google Play services"
        PKG_GSF -> "Google Services Framework"
        MicroGPlan.PKG_VENDING -> "Google Play Store"
        else -> pkg
    }

    data class Selection(val missing: List<String>, val unexpected: List<String>, val duplicates: List<String>) {
        val complete: Boolean get() = missing.isEmpty() && unexpected.isEmpty() && duplicates.isEmpty()
    }

    /** Checks the package names of the chosen files: all three, once each, nothing else. */
    fun check(packages: List<String>): Selection = Selection(
        missing = INSTALL_ORDER.filter { it !in packages },
        unexpected = packages.filter { it !in INSTALL_ORDER }.distinct(),
        duplicates = packages.groupBy { it }.filter { it.value.size > 1 && it.key in INSTALL_ORDER }.keys.toList()
    )

    /** Human-readable problem list, or null when the selection is fine. */
    fun describe(sel: Selection): String? {
        if (sel.complete) return null
        val parts = ArrayList<String>()
        if (sel.missing.isNotEmpty()) parts += "Missing: " + sel.missing.joinToString(", ") { label(it) }
        if (sel.duplicates.isNotEmpty()) parts += "Chosen twice: " + sel.duplicates.joinToString(", ") { label(it) }
        if (sel.unexpected.isNotEmpty()) parts += "Not a Google services file: " + sel.unexpected.joinToString(", ")
        return parts.joinToString(". ") + "."
    }

    fun <T> inInstallOrder(items: List<T>, packageOf: (T) -> String): List<T> =
        items.sortedBy { INSTALL_ORDER.indexOf(packageOf(it)).let { i -> if (i < 0) Int.MAX_VALUE else i } }

    /** ABI folder names found in an APK's entries (`lib/<abi>/x.so`). */
    fun libAbis(entryNames: Collection<String>): Set<String> =
        entryNames.mapNotNull { n ->
            val parts = n.split('/')
            if (parts.size >= 3 && parts[0] == "lib") parts[1] else null
        }.toSet()

    /**
     * An APK without native code runs anywhere; otherwise it needs at least one library folder the
     * phone can run. [deviceAbis] uses the platform spelling ("armeabi-v7a").
     */
    fun abiCompatible(libAbis: Set<String>, deviceAbis: Collection<String>): Boolean =
        libAbis.isEmpty() || libAbis.any { it in deviceAbis }

    /** Whether switching [current] -> [target] removes something the person already has. */
    fun needsConfirmation(current: StackMode, target: StackMode): Boolean =
        current != StackMode.NONE && current != target
}
