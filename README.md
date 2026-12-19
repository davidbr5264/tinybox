# TinyBox (Lightweight GBox-style Sandbox Starter)

Minimal Kotlin host app designed for Huawei Y6p (Android 10 / EMUI 10.1) using **plain Android Views** (no Compose) and a single-user `Bcore` virtualization backend.

## Wiring in the `Bcore` Engine
1. Copy the `Bcore/` module directory from an open-source BlackBox fork (e.g. `BlackBox` / `VirtualBox` supporting Android 10) into the root of this repo.
2. Uncomment the `:Bcore` lines in:
   - `settings.gradle.kts`
   - `app/build.gradle.kts`
   - `app/src/main/java/com/example/tinybox/App.kt`
   - `app/src/main/java/com/example/tinybox/MainActivity.kt`
3. If your `Bcore` fork uses a different package name or Gradle version, adjust the imports in `App.kt` / `MainActivity.kt` to match.

## Build & Release (GitHub Actions)
This repo includes `.github/workflows/build-apk.yml` with:
- JDK 17 + Android NDK `r25c` (for `Bcore`'s native C++ hooks)
- `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD` signing (falls back to debug signing if unset)
- Automatic GitHub Release publishing when pushing a `v*` tag:

```bash
git tag v0.1.0
git push origin v0.1.0
```
