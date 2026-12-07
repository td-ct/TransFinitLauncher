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

## Home groups

Slots 1-8 stay plain app slots. To turn one into a group, long-press it as usual and tap
`Group` in the app list header, then type the name.

Inside a group the other tiles disappear, and every tile can be

- long-pressed: choose app, create group, add tile above, add tile below, delete tile
- tapped: launch the app, enter the nested group, or pick an app for an empty tile

Groups nest to any depth. System back or a tap on any free area leaves one level while a group is
open; the swipe left and swipe right gestures keep launching the configured apps on every level.
Picking an app for a tile returns to level 1 right away. Deleting a middle tile re-centres the
remaining tiles. Group trees are stored as JSON in the `HOME_GROUPS` preference.

## Wallpaper info

When the daily wallpaper comes from Openverse or The Met, a small `i` appears in the top-right
corner as soon as that source is active. Tapping it before the first rotation fetches the info. It shows the title, creator and license of the current image and links to the original
page, where the image can be downloaded. `Next image` rotates right away.

The interval can go down to 5 minutes. WorkManager only accepts periodic work of 15 minutes or
more, so shorter intervals are driven by the launcher while it is visible; the info panel is
updated together with the image.

## App drawer scroll bar

The 56dp strip on the right edge of the full app list has two bands:

- the outermost 28dp walk the list sections: dragging from top to bottom visits every letter A-Z,
  the digits and the special character bucket, and the current section is drawn next to the thumb,
- the inner 28dp scroll finely, and the further left the finger goes the finer the resolution, down
  to a few pixels per finger pixel, so a single app can be hit exactly.

Sliding from the section band into the inner band continues the same gesture without lifting the
finger. Releasing leaves the list where it is, there is no fling. The keyboard no longer pops up
when the drawer opens; tap the search field to type.

## Installing without a Play Protect block

Play Protect blocks sideloaded APKs that declare `ACCESSIBILITY`, `RECEIVE_SMS`, `READ_SMS` or a
notification listener, see [Play Protect guidance](https://developers.google.com/android/play-protect/warning-dev-guidance).
Sign the APK with your own key (`keystore.properties`, see `dist/README.md`) instead of installing a
debug-signed build.
