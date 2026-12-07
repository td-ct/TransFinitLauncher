# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.9-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.9-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
42c63732e98bda3683b912ab120fe93931566494e9a046ed1bcc5f9ffe08f65d  Olauncher-Spinoff-6.11.9-debug.apk
57ada34f7dcfacc357e32a8c9f1e0add6baa586c2bbdcf79ea776143074ef394  Olauncher-Spinoff-6.11.9-release.aab
```

Both have versionName `v6.11.9` and versionCode `121`.
`v6.11.6` dropped the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`. `v6.11.7` added the recursive home groups and the app drawer
scroll bar; `v6.11.8` added the wallpaper info dialog and intervals down to 5 minutes; `v6.11.9` adds the
letter sections in the drawer scroll bar and leaves a group with a horizontal swipe.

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
  dist/Olauncher-Spinoff-6.11.9-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
