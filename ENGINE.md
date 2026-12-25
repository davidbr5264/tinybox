# Sandbox engine

TinyBox vendors **NewBlackbox** (https://github.com/ALEX5402/NewBlackbox, Apache-2.0) as three Gradle
modules: `Bcore` (the engine), `black-reflection` and `compiler` (its annotation processor). Upstream
commit `89b59836c66f173756a4ae258cf379a957649820`'s tree as of December 2026. The licence is in
`third_party/NewBlackbox-LICENSE.txt`.

Every change made to the vendored code is in `engine-patches/tinybox-engine.patch`
(`patch -p1 < engine-patches/tinybox-engine.patch` on a pristine copy reproduces it). Apache-2.0 §4(b)
asks modified files to say so; each changed file carries a `TinyBox` comment.

## What was changed, and why

| Change | Why |
|---|---|
| `LogSender` network code removed; `getLogSenderChatId()` returns `null` | Upstream, on any crash, uploaded the device model/ABI/SDK and the process `logcat` to a third-party HTTP endpoint, using a hard-coded chat id as the default. |
| `closecode/Entry.java` removed | A placeholder that `System.load`s `inject.so` for a package named `com.whatever`. Not needed, and unused code-loading paths are best removed. |
| Split-APK install for apps cloned from the device | Ported from the CloneKu fork (Apache-2.0): upstream installed only the base APK, so apps delivered as App Bundles lost their native libraries and resources. |
| `FLAG_SIBLING_SPLITS` + `installPackageWithSplitsAsUser` | New. The CloneKu change only covers apps already installed on the phone; this extends it to imported `.apks` / `.xapk` / `.apkm` bundles (every other `.apk` next to the base is a split). |
| `FakeSignature` hook in `PackageManagerCompat` | microG signature spoofing. A package named `com.google.android.gms` / `com.android.vending` that requests `FAKE_PACKAGE_SIGNATURE` and declares `fake-signature` meta-data is reported to other apps with that certificate (read from the package's own string resource, so no certificate is hard-coded). Skipped if the real package exists on the device. |
| `DeviceIdentity` hook in `BActivityThread` | Lets the host present a different device model (`Build.MANUFACTURER/BRAND/MODEL/DEVICE/PRODUCT/FINGERPRINT`) to sandboxed apps, from profile files in the host's `files/device_profiles/`. Applied once per app process, before the app's code runs. Apps that read system properties natively still see the real phone. |
| Host package added to the native hidden-path list | Upstream only hides its own package name. |

## Things to know

* The engine's manifest merges in a very long list of permissions (camera, location, contacts, SMS,
  ...). That is inherent to this kind of engine: sandboxed apps use the **host's** grants.
* Sandboxed apps run in-process with the engine and its hooks. Treat anything you put in it as
  having the same trust level as TinyBox itself.
* Rebasing on a newer upstream: replace the three directories with the new tree, re-apply the patch,
  fix rejects, run the app on a device.
