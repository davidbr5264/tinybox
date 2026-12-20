package top.niunaijun.blackbox.core.system.pm;

import android.content.pm.ApplicationInfo;
import android.content.pm.Signature;
import android.content.res.Resources;
import android.os.Bundle;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.utils.Slog;

/**
 * TinyBox: signature spoofing for microG, the same contract custom ROMs implement.
 *
 * A package that requests android.permission.FAKE_PACKAGE_SIGNATURE and declares a
 * <meta-data android:name="fake-signature"> (a hex certificate, usually behind a string resource)
 * is reported to other apps with that certificate instead of its real one. Without this, Google's
 * client libraries reject microG's "com.google.android.gms" because it is not signed by Google.
 *
 * Only the microG package names below qualify, so an arbitrary sandboxed app cannot use the
 * mechanism to impersonate something else to its neighbours. The hook is skipped when the real
 * package is installed on the device (its genuine signature is reported then).
 */
public final class FakeSignature {
    private static final String TAG = "FakeSignature";
    private static final String PERMISSION = "android.permission.FAKE_PACKAGE_SIGNATURE";
    private static final String META_KEY = "fake-signature";
    private static final Set<String> ALLOWED = new HashSet<>(Arrays.asList(
            "com.google.android.gms",
            "com.android.vending"));
    private static final ConcurrentHashMap<String, Signature[]> CACHE = new ConcurrentHashMap<>();

    private FakeSignature() {
    }

    /** The certificate to report for [p], or null when [p] is not eligible (or it can't be read). */
    public static Signature[] resolve(BPackage p) {
        if (p == null || p.packageName == null || !ALLOWED.contains(p.packageName)) return null;
        if (p.requestedPermissions == null || !p.requestedPermissions.contains(PERMISSION)) return null;
        Bundle meta = p.mAppMetaData;
        if (meta == null || !meta.containsKey(META_KEY)) return null;

        String key = p.packageName + ":" + p.mVersionCode + ":" + p.baseCodePath;
        Signature[] cached = CACHE.get(key);
        if (cached != null) return cached;
        Signature[] loaded = load(p, meta);
        if (loaded != null) CACHE.put(key, loaded);
        return loaded;
    }

    private static Signature[] load(BPackage p, Bundle meta) {
        try {
            Object value = meta.get(META_KEY);
            String hex = null;
            if (value instanceof String) {
                hex = (String) value;
            } else if (value instanceof Integer && ((Integer) value) != 0) {
                // A string-resource reference (what microG ships): resolve it from the APK itself.
                ApplicationInfo ai = new ApplicationInfo();
                ai.packageName = p.packageName;
                ai.sourceDir = p.baseCodePath;
                ai.publicSourceDir = p.baseCodePath;
                Resources res = BlackBoxCore.getPackageManager().getResourcesForApplication(ai);
                hex = res.getString((Integer) value);
            }
            if (hex == null) return null;
            hex = hex.trim();
            if (hex.length() < 64 || (hex.length() & 1) != 0 || !hex.matches("[0-9a-fA-F]+")) {
                Slog.w(TAG, "fake-signature of " + p.packageName + " is not a hex certificate");
                return null;
            }
            return new Signature[]{new Signature(hex)};
        } catch (Throwable t) {
            Slog.w(TAG, "could not read fake-signature of " + p.packageName + ": " + t);
            return null;
        }
    }
}
