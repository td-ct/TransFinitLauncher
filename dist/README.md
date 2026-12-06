# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `Olauncher-Spinoff-6.11.5-debug.apk` | `app.olauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `Olauncher-Spinoff-6.11.5-release.aab` | `app.olauncher` | unsigned | Play upload, needs your own upload key |

```text
880b7f5d6760a73240c79858fefe4d1bd6191ef0e442c9170704a13278099968  Olauncher-Spinoff-6.11.5-debug.apk
36be6a3117a25e8026b13289e176f790537fa4ea02624d557d8c06e64bdeb1cc  Olauncher-Spinoff-6.11.5-release.aab
```

Both have versionName `v6.11.5` and versionCode `117`.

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
  dist/Olauncher-Spinoff-6.11.5-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
