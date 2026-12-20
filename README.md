# TinyBox (Full Lightweight GBox-style Sandbox Starter)

Minimal Kotlin host app designed for Huawei Y6p (Android 10 / EMUI 10.1) using **plain Android Views** (no Compose) and a single-user `Bcore` virtualization backend.

## Included Features
- **Split APK Bundle Installer** (`.apk`, `.apks`, `.xapk`, `.apkm`, `.zip`) via `SplitApkExtractor`
- **Clone Existing Device Apps** picker
- **Bundled microG** — GmsCore + companion ship inside the APK and install into the sandbox from the
  app itself (first-run offer, one-tap Set up / Update / Repair on the status card). See below.
- **One-Tap Freeze All & Per-App Force Stop**
- **Auto-Freeze on Exit** with per-app whitelist (microG whitelisted by default)
- **Per-App Clear Cache & Clear Data**
- **Real App Icons + Search Filter** (`VirtualAppAdapter`)
- **Pin Home Screen Shortcuts** (`ShortcutManagerCompat`)
- **Share-In Bridge** (`ShareBridgeActivity` for `ACTION_SEND` / `ACTION_SEND_MULTIPLE`)
- **Per-App Device Spoofing** (manufacturer, model, Android ID saved in `SandboxPrefs`)
- **Virtual Location (Mock GPS)** configuration dialog
- **Diagnostic Log Viewer** (`LogViewerActivity` + `CrashLogger` with Copy & Clear Crash)

## The sandbox engine
The engine is **vendored and already wired in**: `Bcore`, `black-reflection` and `compiler` are Gradle
modules of this repo, `App.kt` boots them, and `SandboxBridge` calls them. See `ENGINE.md` for what
was patched and why (notably: upstream's crash-log upload was removed). The build needs **JDK 21** and
**NDK 29.0.13846066** (CI installs both); use `./gradlew` (the wrapper is vendored).

## microG built into the app
CI downloads the microG APKs at build time (`scripts/fetch-microg.sh`) into
`app/src/main/assets/microg/` together with a `manifest.txt` (SHA-256, size, package, versionCode).
Nothing binary is committed; the folder is git-ignored.

At runtime `MicroGManager` streams each APK out of the assets in one pass while hashing it, checks the
hash and the package identity against the manifest, and hands it to `SandboxBridge`. GmsCore goes in
before the companion; it never downgrades; "Repair" (long-press the card) reinstalls without touching
app data. The status card has five states: not bundled / not set up / partial / update available / ready,
and TinyBox offers setup once per bundled microG version, not on every launch.

Repository **variables** for the CI step: `MICROG_GMS_TAG` (pin a release; default latest),
`MICROG_CERT_SHA256` (fail the build unless every APK is signed by microG's certificate; strongly
recommended), `MICROG_REQUIRED=true` (fail instead of building without microG). Locally, run
`GH_TOKEN=… scripts/fetch-microg.sh` with `gh` and the Android SDK build-tools installed.

**Signature spoofing** (needed for Google's client libraries to accept microG) is implemented in the
engine: `Bcore/.../FakeSignature.java`. It only applies to `com.google.android.gms` and
`com.android.vending`, and reads the certificate from microG's own `fake-signature` resource.

**Variant:** microG ships a standard build and a `-hw` build for Huawei phones on the stock OS. The
standard build is bundled by default; set the repo variable `MICROG_VARIANT=hw` to switch. The
signing certificate is pinned by default (NOGAPPS Project key); override with `MICROG_CERT_SHA256`.

**Not verified on a device.** None of this has been run on hardware, and Google sign-in inside any
virtual-app engine is hit-and-miss. Test on the phone before depending on it.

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
- **Device-aware bundle import.** While streaming a bundle, splits for ABIs the device can't run (x86,
  mips) and languages it isn't set to are skipped, not written. Density splits are never dropped.
- **No redundant refresh.** After the first load, returning to the screen only runs the (off-thread)
  auto-freeze; the list is reloaded when something actually changed. The prefs file starts loading in
  `Application.onCreate`, so the first main-thread read doesn't wait on disk.
- **Bounded icon loading** (two at a time) so a fling can't start dozens of IPC calls at once.
- **Rotation no longer recreates `MainActivity`**, so it can't cancel an import or microG install.
- **Build:** APK assets stored uncompressed (they're already compressed), English-only resources, and
  CI runs tests + release build in one Gradle invocation.
- **Crash logging** installs before Bcore attaches, keeps a capped history, and records device info.
- Release builds use **R8 + resource shrinking**; names of host code are kept so stack traces in the
  Log Viewer stay readable.

## CPU / ABI
The APK contains both `armeabi-v7a` and `arm64-v8a` libraries. A Huawei Y6p refused an arm64-only
build, so it evidently runs a 32-bit userspace. Sandboxed apps must then also ship 32-bit libraries
(an app that only ships arm64 code cannot run on such a phone), and microG's 32-bit libraries are
used. Check what your phone supports with `adb shell getprop ro.product.cpu.abilist`.

## Tests
`gradle testDebugUnitTest` runs JVM unit tests for the pure logic in `Validation.kt` (including the
split filter) and `MicroGPlan.kt` (manifest parsing, install planning, state).

