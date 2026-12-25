package com.example.tinybox

import android.content.Context

data class DeviceSpoofProfile(
    val enabled: Boolean,
    val manufacturer: String,
    val model: String,
    val androidId: String
)

data class MockLocationConfig(
    val enabled: Boolean,
    val latitude: Double,
    val longitude: Double
)

object SandboxPrefs {
    private const val PREFS = "tinybox_prefs"
    private const val KEY_AUTO_FREEZE = "auto_freeze_enabled"
    private const val KEY_WHITELIST = "auto_freeze_whitelist"
    private const val KEY_MOCK_GPS_ENABLED = "mock_gps_enabled"
    private const val KEY_MOCK_LAT = "mock_gps_lat"
    private const val KEY_MOCK_LNG = "mock_gps_lng"

    /** microG packages stay alive through auto-freeze unless the person removes them. */
    private val DEFAULT_WHITELIST = setOf(MicroGPlan.PKG_GMS, MicroGPlan.PKG_VENDING, GoogleStackPlan.PKG_GSF)

    private const val KEY_MICROG_PROMPTED = "microg_prompted_version"

    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Starts the (asynchronous) disk load of the preferences file. Call early from
     * Application.onCreate so the first read on the main thread doesn't block on disk.
     */
    fun warmUp(ctx: Context) {
        sp(ctx)
    }

    /** Which Google-services provider TinyBox installed (microG, real Google, or none). */
    fun getStackMode(ctx: Context): StackMode = StackMode.fromKey(sp(ctx).getString("stack_mode", null))
    fun setStackMode(ctx: Context, mode: StackMode) {
        sp(ctx).edit().putString("stack_mode", mode.key).apply()
    }

    /** Personal "does it work?" note per app: "ok", "bad" or "" (no note). */
    fun getCompatMark(ctx: Context, pkg: String): String = sp(ctx).getString("compat_$pkg", "") ?: ""
    fun setCompatMark(ctx: Context, pkg: String, mark: String) {
        val e = sp(ctx).edit()
        if (mark.isEmpty()) e.remove("compat_$pkg") else e.putString("compat_$pkg", mark)
        e.apply()
    }

    /** Device identity shown to sandboxed apps: preset id ("" = real phone) and who sees it. */
    fun getIdentityProfileId(ctx: Context): String = sp(ctx).getString("identity_profile", "") ?: ""
    fun getIdentityScope(ctx: Context): IdentityScope =
        IdentityScope.fromKey(sp(ctx).getString("identity_scope", null))
    fun setIdentity(ctx: Context, profileId: String, scope: IdentityScope) {
        sp(ctx).edit().putString("identity_profile", profileId).putString("identity_scope", scope.key).apply()
    }

    /** The bundled microG version the person was last asked about (0 = never asked). */
    fun getMicroGPromptedVersion(ctx: Context): Long = sp(ctx).getLong(KEY_MICROG_PROMPTED, 0L)
    fun setMicroGPromptedVersion(ctx: Context, version: Long) {
        sp(ctx).edit().putLong(KEY_MICROG_PROMPTED, version).apply()
    }

    fun isAutoFreezeEnabled(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_AUTO_FREEZE, false)
    fun setAutoFreezeEnabled(ctx: Context, enabled: Boolean) {
        sp(ctx).edit().putBoolean(KEY_AUTO_FREEZE, enabled).apply()
    }

    fun getFreezeWhitelist(ctx: Context): Set<String> =
        sp(ctx).getStringSet(KEY_WHITELIST, DEFAULT_WHITELIST) ?: emptySet()

    fun toggleFreezeWhitelist(ctx: Context, pkg: String): Boolean {
        val current = getFreezeWhitelist(ctx).toMutableSet()
        val added = if (current.contains(pkg)) {
            current.remove(pkg); false
        } else {
            current.add(pkg); true
        }
        sp(ctx).edit().putStringSet(KEY_WHITELIST, current).apply()
        return added
    }

    fun getSpoofProfile(ctx: Context, pkg: String): DeviceSpoofProfile {
        val p = sp(ctx)
        return DeviceSpoofProfile(
            enabled = p.getBoolean("spoof_en_$pkg", false),
            manufacturer = p.getString("spoof_mfg_$pkg", "") ?: "",
            model = p.getString("spoof_model_$pkg", "") ?: "",
            androidId = p.getString("spoof_aid_$pkg", "") ?: ""
        )
    }

    fun saveSpoofProfile(ctx: Context, pkg: String, profile: DeviceSpoofProfile) {
        sp(ctx).edit()
            .putBoolean("spoof_en_$pkg", profile.enabled)
            .putString("spoof_mfg_$pkg", profile.manufacturer)
            .putString("spoof_model_$pkg", profile.model)
            .putString("spoof_aid_$pkg", profile.androidId)
            .apply()
    }

    /**
     * Removes everything stored for an uninstalled app: its spoof profile and its whitelist
     * entry. The default microG whitelist entries are kept so a reinstall behaves as before.
     */
    fun clearAppPrefs(ctx: Context, pkg: String) {
        val p = sp(ctx)
        val editor = p.edit()
            .remove("spoof_en_$pkg")
            .remove("spoof_mfg_$pkg")
            .remove("spoof_model_$pkg")
            .remove("spoof_aid_$pkg")
            .remove("compat_$pkg")
        if (pkg !in DEFAULT_WHITELIST && p.contains(KEY_WHITELIST)) {
            val current = getFreezeWhitelist(ctx)
            if (pkg in current) editor.putStringSet(KEY_WHITELIST, current - pkg)
        }
        editor.apply()
    }

    fun getMockLocation(ctx: Context): MockLocationConfig {
        val p = sp(ctx)
        return MockLocationConfig(
            enabled = p.getBoolean(KEY_MOCK_GPS_ENABLED, false),
            latitude = java.lang.Double.longBitsToDouble(
                p.getLong(KEY_MOCK_LAT, java.lang.Double.doubleToRawLongBits(1.3521))
            ),
            longitude = java.lang.Double.longBitsToDouble(
                p.getLong(KEY_MOCK_LNG, java.lang.Double.doubleToRawLongBits(103.8198))
            )
        )
    }

    fun saveMockLocation(ctx: Context, config: MockLocationConfig) {
        sp(ctx).edit()
            .putBoolean(KEY_MOCK_GPS_ENABLED, config.enabled)
            .putLong(KEY_MOCK_LAT, java.lang.Double.doubleToRawLongBits(config.latitude))
            .putLong(KEY_MOCK_LNG, java.lang.Double.doubleToRawLongBits(config.longitude))
            .apply()
    }
}
