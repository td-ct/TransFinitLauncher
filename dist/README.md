# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.5-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.5-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
8338058e2d89811faaa0888d66d54a7d01bacef9cf73f19794521ae58b4e7e8f  Olauncher-Spinoff-6.11.5-debug.apk
5d7d89b835007f15a7fe3c78cd92d2afbd88bab3200c82f16ab271d35cb10ddc  Olauncher-Spinoff-6.11.5-release.aab
```

Both have versionName `v6.11.5` and versionCode `117`.

The AAB is unsigned because the repository has no signing config, so it cannot be uploaded to Play as is:

```bash
jarsigner -keystore upload-keystore.jks \
  dist/Olauncher-Spinoff-6.11.5-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
