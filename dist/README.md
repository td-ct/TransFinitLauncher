# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.21-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.21-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
b11c0c060518285e47827433d32ded6c973afe74a794fd43bc43e911daca16ab  Olauncher-Spinoff-6.11.21-debug.apk
bfdc61c0a96539f76e7ef2043dc520d5390c6f4b765562cc0751b74d76dbcdcc  Olauncher-Spinoff-6.11.21-release.aab
```

Both have versionName `v6.11.21` and versionCode `133`.
`v6.11.6` dropped the accessibility service and the unused `SET_ALARM` / `REQUEST_DELETE_PACKAGES`
permissions, so it is the first build that is not caught by the Play Protect block for sideloaded
apps that declare `ACCESSIBILITY`. `v6.11.7` added the recursive home groups and the app drawer
scroll bar; `v6.11.8` added the wallpaper info dialog and intervals down to 5 minutes; `v6.11.9` added the
letter sections in the drawer scroll bar and leaving a group with a horizontal swipe; `v6.11.10`
moved the scroll lanes inwards, added leaving a group by tapping free space and stopped the keyboard
from popping up; `v6.11.11` restores the swipe apps inside groups, returns to level 1 after picking
an app, makes the scroll bands contiguous and bootstraps the wallpaper info; `v6.11.12` turns the
drawer scroll bar into a single continuous slider with a large section letter left of the finger and
keeps the Openverse / Met wallpaper info available even when Olauncher is not the default launcher;
`v6.11.13` gives the slider back its fast rail with a slower band just left of it and returns to
level 1 after launching an app out of a group; `v6.11.14` doubles the width of both slider lanes to
120dp and adds dragging a tile to another position on its level; `v6.11.15` moves the wallpaper
info icon next to the clock, fits wallpapers to the screen and adds the frame colour;
`v6.11.16` adds a selectable text colour and a white or black text outline for the home screen;
`v6.11.17` adds light and dark green for text and outline, tints placeholders and the info button and
picks wallpaper images from a random Openverse page instead of always the first one;
`v6.11.18` aligns the group picker with the first level, adds moving tiles between levels, drops the
promoted apps and adds the Pixcaelium boxes with privacy policy, imprint and data safety;
`v6.11.19` adds a JSON backup of all settings and home groups through the system file picker
(no new permission) and a free colour picker for text and outline; `v6.11.20` adds the license
box between the two legal boxes, linking the GPL text and the readme of the upstream repository;
`v6.11.21` lets the picker rename the displayed name of an app tile, not only of a group.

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
  dist/Olauncher-Spinoff-6.11.21-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
