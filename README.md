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

## Release signing (important for updates)
CI signs the release APK with your keystore if these repository secrets exist: `KEYSTORE_BASE64`
(base64 of the `.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Without them the APK is signed
with a throwaway debug key, and Android will refuse to install a later build over it (you'd have to
uninstall first, losing the sandbox data). The workflow prints a warning in that case.
CI also sets `versionCode` from the run number and `versionName` from the `v*` tag.

## Performance & robustness notes
- **No main-thread bridge calls.** Everything that will become binder/IPC work under Bcore runs on
  `Dispatchers.IO`; `SandboxBridge` documents this contract.
- **Lazy, cached icons.** The app list loads labels only. Icons load on demand into a small LRU bitmap
  cache (`VirtualAppAdapter`), instead of loading every icon on every refresh.
- **One load per refresh** (previously three, each loading all icons). Overlapping refreshes cancel.
- **Split-bundle import** de-duplicates same-named APKs, orders base before splits, handles URIs with no
  file extension, checks free space, caps entry count, and sweeps stale temp folders.
- **Validated input** for mock GPS (range-checked, decimal comma accepted) and Android ID (16 hex chars);
  the dialog stays open on bad input instead of silently discarding it. Clear Data asks for confirmation.
- **Crash logging** installs before Bcore attaches, keeps a capped history, and records device info.
- Release builds use **R8 + resource shrinking**; names of host code are kept so stack traces in the
  Log Viewer stay readable.

## Tests
`./gradlew testDebugUnitTest` runs JVM unit tests for the pure logic in `Validation.kt`.

