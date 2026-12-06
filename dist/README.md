# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.6-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.6-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
7ca2ffea6c6b14b13969e22860f14a1753159b6544623117125c6bbfdce23952  Olauncher-Spinoff-6.11.6-debug.apk
4c03fbc7f179f9c0f67cea32f05ad1fe483e979bb5fce894944fe94c0a307424  Olauncher-Spinoff-6.11.6-release.aab
```

Both have versionName `v6.11.6` and versionCode `118`.
`v6.11.6` drops the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`.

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
  dist/Olauncher-Spinoff-6.11.6-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
