# Olauncher-Spinoff-by-Pixcaelium

Minimal, ad-free launcher fork of [Olauncher](https://github.com/tanujnotes/Olauncher).

## Permissions and what they are used for

| Permission | Used for |
| --- | --- |
| `SET_WALLPAPER` | "Daily wallpaper" and setting a wallpaper from the wallpaper picker |
| `EXPAND_STATUS_BAR` | Swipe down on the home screen opens the notification shade |
| `QUERY_ALL_PACKAGES` | Launchers must be able to list every installed app in the app drawer |
| `PACKAGE_USAGE_STATS` | Screen time on the home screen, granted by the user in system settings, read on device only |
| `ACCESS_HIDDEN_PROFILES` | Showing work profile / private space apps on Android 15+ |
| `INTERNET` | Downloading wallpapers, nothing else |
| `Device admin` (`force-lock`) | "Double tap to lock", enabled by the user in system settings |

`ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `WAKE_LOCK` and `RECEIVE_BOOT_COMPLETED` come from
WorkManager and are needed to keep the wallpaper worker scheduled.

The app does not declare an accessibility service.

## Network

The only outbound traffic is the wallpaper feature:

| Host | Purpose |
| --- | --- |
| `gist.githubusercontent.com` | Curated daily wallpaper list (original Olauncher gist) |
| `images.unsplash.com` | Fallback wallpapers |
| `api.openverse.org` | Public domain image search |
| `collectionapi.metmuseum.org` | Met Museum public domain image search |

Requests are plain `GET`s for images/JSON with a static `User-Agent`. No account, device or usage
data is sent, and no analytics, crash reporting or ad SDK is bundled.

## Installing without a Play Protect block

Play Protect blocks sideloaded APKs that declare `ACCESSIBILITY`, `RECEIVE_SMS`, `READ_SMS` or a
notification listener, see [Play Protect guidance](https://developers.google.com/android/play-protect/warning-dev-guidance).
Sign the APK with your own key (`keystore.properties`, see `dist/README.md`) instead of installing a
debug-signed build.
