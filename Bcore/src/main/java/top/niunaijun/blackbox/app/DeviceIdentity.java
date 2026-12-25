package top.niunaijun.blackbox.app;

import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.utils.Slog;

/**
 * TinyBox: lets the host app present a different device model to sandboxed apps.
 *
 * The host writes small JSON files into its own files/device_profiles/ directory:
 * <pre>
 *   &lt;package&gt;.json   profile for that one package (checked first)
 *   _all.json        profile for every sandboxed package that has no file of its own
 * </pre>
 * Right before a sandboxed app's code starts (see BActivityThread.handleBindApplication) the
 * matching profile, if any, is written into the android.os.Build fields of THAT process only. The
 * host process is never touched.
 *
 * Limits, so nobody expects more than this does: apps (or native libraries) that read the real
 * values from system properties instead of android.os.Build still see the real device, and this
 * does not make the phone pass Play Integrity.
 */
final class DeviceIdentity {
    private static final String TAG = "DeviceIdentity";
    private static final String DIR = "device_profiles";
    private static final String ALL = "_all.json";
    private static final long MAX_FILE_BYTES = 4096;
    // Same rule the host applies when it writes the file; anything else is ignored.
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9 ._:/+()-]{1,128}");

    private DeviceIdentity() {
    }

    static void apply(String packageName) {
        try {
            File dir = new File(BlackBoxCore.getContext().getFilesDir(), DIR);
            File file = new File(dir, packageName + ".json");
            if (!file.isFile()) file = new File(dir, ALL);
            if (!file.isFile() || file.length() > MAX_FILE_BYTES) return;

            JSONObject json = new JSONObject(read(file));
            set("MANUFACTURER", json.optString("manufacturer", null));
            set("BRAND", json.optString("brand", null));
            set("MODEL", json.optString("model", null));
            set("DEVICE", json.optString("device", null));
            set("PRODUCT", json.optString("product", null));
            set("FINGERPRINT", json.optString("fingerprint", null));
            Slog.d(TAG, "device identity applied for " + packageName + ": " + Build.BRAND + " " + Build.MODEL);
        } catch (Throwable t) {
            // A broken profile must never stop an app from starting.
            Slog.w(TAG, "could not apply device identity for " + packageName + ": " + t);
        }
    }

    private static void set(String fieldName, String value) {
        if (value == null || !SAFE.matcher(value).matches()) return;
        try {
            Field field = Build.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(null, value);
        } catch (Throwable t) {
            Slog.w(TAG, "could not set Build." + fieldName + ": " + t);
        }
    }

    private static String read(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[(int) file.length()];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        }
    }
}
