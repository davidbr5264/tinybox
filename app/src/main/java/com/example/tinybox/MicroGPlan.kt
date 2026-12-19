package com.example.tinybox

/**
 * One APK shipped inside TinyBox's assets (app/src/main/assets/microg/).
 * The metadata comes from `manifest.txt`, written at build time by scripts/fetch-microg.sh, so the
 * app never has to unpack an APK just to learn its version.
 */
data class BundledApk(
    val role: String,
    val file: String,
    val sha256: String,
    val size: Long,
    val pkg: String,
    val versionCode: Long,
    val versionName: String
)

/**
 * Pure logic (no Android classes) so it can be unit-tested on the JVM.
 */
object MicroGPlan {
    const val PKG_GMS = "com.google.android.gms"
    const val PKG_VENDING = "com.android.vending"

    const val ROLE_GMS = "gms"
    const val ROLE_VENDING = "vending"

    enum class Action { NONE, INSTALL, UPDATE }

    data class Step(val apk: BundledApk, val action: Action)

    enum class State {
        /** No bundled copy, and no microG in the sandbox either. */
        NOT_BUNDLED,
        NOT_INSTALLED,
        /** Some of the bundled packages are installed, some are not. */
        PARTIAL,
        UPDATE_AVAILABLE,
        READY
    }

    private val SAFE_FILE = Regex("^[A-Za-z0-9._-]+\\.apk$")
    private val SHA256 = Regex("^[0-9a-fA-F]{64}$")

    /**
     * Manifest format, one APK per line, '|' separated (lines starting with '#' are comments):
     * `role|file|sha256|size|package|versionCode|versionName`
     * Malformed lines are skipped rather than failing the whole bundle. File names must be plain
     * names (no directories), so a tampered manifest cannot point outside the assets folder.
     */
    fun parseManifest(text: String): List<BundledApk> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val f = line.split('|', limit = 7)
                if (f.size < 7) return@mapNotNull null
                val role = f[0].trim()
                val file = f[1].trim()
                val sha = f[2].trim()
                val size = f[3].trim().toLongOrNull()
                val pkg = f[4].trim()
                val code = f[5].trim().toLongOrNull()
                if (role.isEmpty() || pkg.isEmpty() || size == null || size <= 0 || code == null) {
                    return@mapNotNull null
                }
                if (!SAFE_FILE.matches(file) || !SHA256.matches(sha)) return@mapNotNull null
                BundledApk(role, file, sha.lowercase(), size, pkg, code, f[6].trim())
            }
            .sortedWith(compareBy({ rolePriority(it.role) }, { it.file }))
            .toList()

    /** GmsCore must go in before the companion that depends on it. */
    private fun rolePriority(role: String): Int = when (role) {
        ROLE_GMS -> 0
        ROLE_VENDING -> 1
        else -> 2
    }

    /**
     * Decides what to do for each bundled APK. [installed] maps package name to versionCode for
     * what is currently in the sandbox. Never downgrades. With [force] everything is reinstalled
     * (the "repair" path).
     */
    fun plan(bundle: List<BundledApk>, installed: Map<String, Long>, force: Boolean = false): List<Step> =
        bundle.map { apk ->
            val have = installed[apk.pkg]
            val action = when {
                have == null -> Action.INSTALL
                force -> Action.UPDATE
                have < apk.versionCode -> Action.UPDATE
                else -> Action.NONE
            }
            Step(apk, action)
        }

    fun state(bundle: List<BundledApk>, installed: Map<String, Long>): State {
        if (bundle.isEmpty()) {
            // Nothing bundled: whatever the person imported by hand is theirs to manage.
            return if (PKG_GMS in installed) State.READY else State.NOT_BUNDLED
        }
        val steps = plan(bundle, installed)
        val missing = steps.count { it.action == Action.INSTALL }
        return when {
            missing == steps.size -> State.NOT_INSTALLED
            missing > 0 -> State.PARTIAL
            steps.any { it.action == Action.UPDATE } -> State.UPDATE_AVAILABLE
            else -> State.READY
        }
    }

    /** The version used to remember "already asked about this one". 0 when nothing is bundled. */
    fun promptKey(bundle: List<BundledApk>): Long =
        bundle.firstOrNull { it.role == ROLE_GMS }?.versionCode ?: bundle.firstOrNull()?.versionCode ?: 0L

    fun totalBytes(bundle: List<BundledApk>): Long = bundle.sumOf { it.size }
}
