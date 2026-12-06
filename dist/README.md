# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.7-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.7-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
e89d25090f79cf9402c12af9067d9fc64e59fe7f3dc81c0a239619284005d892  Olauncher-Spinoff-6.11.7-debug.apk
f7991308af1e4569cf6c6d5ce14af2728e678cd9c9cf12087e5812d1850fa010  Olauncher-Spinoff-6.11.7-release.aab
```

Both have versionName `v6.11.7` and versionCode `119`.
`v6.11.6` dropped the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`. `v6.11.7` adds the recursive home groups and the app drawer
scroll bar.

## Signing your own APK

The release build is signed with your own key as soon as a `keystore.properties`
exists next to `settings.gradle` (it is git-ignored, see `keystore.properties.sample`):

```properties
storeFile=/absolute/path/to/upload-keystore.jks
storePassword=…
keyAlias=upload
keyPassword=…
```

```bash
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

Without that file the release build stays unsigned, and the AAB has to be signed manually:

```bash
jarsigner -keystore upload-keystore.jks \
  dist/Olauncher-Spinoff-6.11.7-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
