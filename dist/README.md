# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.10-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.10-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
651dc2e20f6b4451587d9d6e7c25e36662d17417fcb32ea4df8def473e14e898  Olauncher-Spinoff-6.11.10-debug.apk
a0a6c979c7f53fc3e75f0254d2e272491cfa061119150be00992f727d2914d1d  Olauncher-Spinoff-6.11.10-release.aab
```

Both have versionName `v6.11.10` and versionCode `122`.
`v6.11.6` dropped the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`. `v6.11.7` added the recursive home groups and the app drawer
scroll bar; `v6.11.8` added the wallpaper info dialog and intervals down to 5 minutes; `v6.11.9` added the
letter sections in the drawer scroll bar and leaving a group with a horizontal swipe; `v6.11.10`
moves the scroll lanes inwards, adds leaving a group by tapping free space and stops the keyboard
from popping up when the drawer opens.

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
  dist/Olauncher-Spinoff-6.11.10-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
