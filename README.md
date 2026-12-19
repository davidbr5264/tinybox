# TinyBox (Full Lightweight GBox-style Sandbox Starter)

Minimal Kotlin host app designed for Huawei Y6p (Android 10 / EMUI 10.1) using **plain Android Views** (no Compose) and a single-user `Bcore` virtualization backend.

## Included Features
- **Split APK Bundle Installer** (`.apk`, `.apks`, `.xapk`, `.apkm`, `.zip`) via `SplitApkExtractor`
- **Clone Existing Device Apps** picker
- **microG Quick Status Card** (checks `com.google.android.gms` and `com.android.vending` + quick Open button)
- **One-Tap Freeze All & Per-App Force Stop**
- **Auto-Freeze on Exit** with per-app whitelist (microG whitelisted by default)
- **Per-App Clear Cache & Clear Data**
- **Real App Icons + Search Filter** (`VirtualAppAdapter`)
- **Pin Home Screen Shortcuts** (`ShortcutManagerCompat`)
- **Share-In Bridge** (`ShareBridgeActivity` for `ACTION_SEND` / `ACTION_SEND_MULTIPLE`)
- **Per-App Device Spoofing** (manufacturer, model, Android ID saved in `SandboxPrefs`)
- **Virtual Location (Mock GPS)** configuration dialog
- **Diagnostic Log Viewer** (`LogViewerActivity` + `CrashLogger` with Copy & Clear Crash)

## Wiring in the `Bcore` Engine
1. Copy the `Bcore/` module directory from an open-source BlackBox fork into the repo root.
2. Uncomment `:Bcore` in `settings.gradle.kts`, `app/build.gradle.kts`, `App.kt`, and `SandboxBridge.kt` (and flip `BCORE_ACTIVE = true`).
