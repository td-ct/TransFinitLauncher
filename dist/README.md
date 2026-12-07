# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.8-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.8-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
bfd3c191f3d4b40f23ef887a7c49f8b98cf0705d07ed1e6cb507db43242462e2  Olauncher-Spinoff-6.11.8-debug.apk
17a42266c9e3218f316259a155b95e2059610974d91a55254519bda7c2a000d4  Olauncher-Spinoff-6.11.8-release.aab
```

Both have versionName `v6.11.8` and versionCode `120`.
`v6.11.6` dropped the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`. `v6.11.7` added the recursive home groups and the app drawer
scroll bar; `v6.11.8` adds the wallpaper info dialog and intervals down to 5 minutes.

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
  dist/Olauncher-Spinoff-6.11.8-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
