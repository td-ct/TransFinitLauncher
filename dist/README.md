# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.12-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.12-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
37531418619c31da3d99cecef491710f7665fbf404c32d82afa8a6587db1c7b9  Olauncher-Spinoff-6.11.12-debug.apk
6d546624d92ce92dff2aeeafe7121a560e9ffa452206e0efeb1299d87dc0dc0d  Olauncher-Spinoff-6.11.12-release.aab
```

Both have versionName `v6.11.12` and versionCode `124`.
`v6.11.6` dropped the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`. `v6.11.7` added the recursive home groups and the app drawer
scroll bar; `v6.11.8` added the wallpaper info dialog and intervals down to 5 minutes; `v6.11.9` added the
letter sections in the drawer scroll bar and leaving a group with a horizontal swipe; `v6.11.10`
moved the scroll lanes inwards, added leaving a group by tapping free space and stopped the keyboard
from popping up; `v6.11.11` restores the swipe apps inside groups, returns to level 1 after picking
an app, makes the scroll bands contiguous and bootstraps the wallpaper info; `v6.11.12` turns the
drawer scroll bar into a single continuous slider with a large section letter left of the finger and
keeps the Openverse / Met wallpaper info available even when Olauncher is not the default launcher.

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
  dist/Olauncher-Spinoff-6.11.12-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
