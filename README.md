# Google Hub Lite

A lightweight multi-tab Google web hub (Maps, Gmail, Drive, Calendar) in Kotlin & Jetpack Compose for Huawei devices without GMS (e.g. Y6p).

## GitHub Actions Signing Secrets
Go to **Settings → Secrets and variables → Actions → New repository secret** and add:
- `KEYSTORE_BASE64`: Single-line Base64-encoded `release.jks`
- `KEYSTORE_PASSWORD`: Keystore password
- `KEY_ALIAS`: Key alias inside `release.jks`
- `KEY_PASSWORD`: Key password

(If `KEYSTORE_BASE64` is not set, the workflow falls back to debug signing so test builds still succeed.)

## Creating a Release Tag
Push a `v*` tag to trigger a signed build and automatically publish a GitHub Release with the APK attached:

```bash
git tag v1.0.0
git push origin v1.0.0
```
