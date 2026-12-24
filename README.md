# TransFinitLauncher

**TransFinitLauncher by Pixcaelium** - a minimal, ad-free Android launcher.

It builds on [Olauncher](https://github.com/tanujnotes/Olauncher) by Tanuj M, and is released under the
same license, the GNU General Public License v3.

The complete commit history is available in [CHANGELOG.md](CHANGELOG.md); detailed release notes are in
[dist/README.md](dist/README.md).

## Credits

**Olauncher** - the original, and the reason this app exists at all.

| | |
| --- | --- |
| Author | Tanuj M - [`@tanujnotes`](https://x.com/tanujnotes) |
| Original project | <https://github.com/tanujnotes/Olauncher> |
| GitHub profile | <https://github.com/tanujnotes> |
| Website | <https://tanujnotes.github.io> |
| Support the author | <https://buymeacoffee.com/tanujnote> |
| Play Store | <https://play.google.com/store/apps/dev?id=7198807840081074933> |

The appeal of the original is its **clean approach**: no icons, no widgets, no advertising, eight slots,
your apps as text on a wallpaper, and nothing else in the way. That foundation is untouched here - this
fork only extends a few things on top of it, and none of the credit for the design, the code base or the
idea belongs to me.

**What this fork adds on top of that clean base:**

- **Grouping with nesting of arbitrary depth.** Any slot or tile can become a group, groups can contain
  groups without a depth limit, and tiles can be moved or swapped between all levels - including back to
  the first one - with eight visible entries per level and paging for additional entries.
- **Images from public domain repositories.** Wallpapers come from Openverse and The Metropolitan Museum
  of Art, with a category and an optional keyword, each image with its title, the artist, the license, a
  link to the original page and an interval down to five minutes. The wallpaper list of the original app
  is no longer used.
- **Stylistic adjustments.** Any text colour plus a white, black or green **outer outline** so labels stay
  legible on bright and dark wallpaper without a background box, a selectable frame colour for fitted
  wallpapers, the menus and dialogs following that colour on a translucent panel, a continuous precision
  scroll bar for the app list, a settings and home screen backup, and a ranked, fully local app search.

Everything else - the minimal home screen, the app list, the gestures, the wallpaper rotation, the hidden
apps, the app rename, the fonts and the overall restraint - comes from Olauncher.

The ancestry, the license text and the complete source stay part of this repository.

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
| `api.openverse.org` | Public domain image search |
| `collectionapi.metmuseum.org` | Met Museum public domain image search |
| `kvg-internetservice-proxy.p.networkteam.com` | Departure alarm: stop search and departure queries (only while an alarm is active) |
| `pixcaelium.timo-damm.de` | Departure alarm: realtime board proxy (nah.sh DELFI-Pool / gtfs.de) |

Requests are plain `GET`s for images/JSON with a static `User-Agent`. No account, device or usage
data is sent, and no analytics, crash reporting or ad SDK is bundled.

## Offline alarm-search priority

An optional five-digit postal code prioritizes nearby station results without filtering them out.
Only `app/src/main/assets/geonames/postal-codes.tsv` is packaged: 10,815 postal codes with one
arithmetic-mean coordinate each, rounded to five decimal places. The postal code is resolved entirely
on the device and is never added to a station-search request, URL or routing log.

The unchanged full GeoNames catalog remains in `docs/geonames/DE.txt` as a reserve for a possible
future city-and-postal-code resolver; it is not packaged. `docs/geonames/README.md` documents the
derivation and regeneration. Source: [GeoNames](https://www.geonames.org/), data licensed under
[Creative Commons Attribution 4.0](https://creativecommons.org/licenses/by/4.0/).

## Home groups

Slots 1-8 stay plain app slots. To turn one into a group, long-press it as usual and tap
`Group` in the app list header, then type the name.

A filled slot and a tile inside a group share the same long-press menu: `Choose app or group`,
`Rename app`, `Reset name` (only while a renamed app shows a name of its own), `Rename group` for a
group tile, `Move` and `Delete tile`; a group adds `Add tile`. The first level leaves out `Add tile`
only; it always shows eight slots and pages additional entries with `(x/y)`. `Rename app` opens the same small
dialog as `Group`, and `Reset name` puts the installed app name back.

Inside a group the other tiles disappear, and every tile can be

- long-pressed: the menu above
- tapped: launch the app, enter the nested group, or pick an app for an empty tile

Choosing an app opens the same picker as on the first level, including the header action that turns
the tile into a group - or renames it when the tile already is one, and wraps the existing app into
the new group. For a tile that holds an app the header shows `Rename` next to `Group`, which changes
the name shown on the home screen while package, activity and shortcut stay untouched.

`Move` first explains what happens, then asks for a level - level 1 and every group of the tree,
nested ones included - and finally for a place inside that level: an existing tile is swapped with
the moved one, an empty slot or the end of the level takes it over. So a tile can travel from a
group up to level 1, from level 1 into a group, and between two nested groups in one go. Swapping
never duplicates a tile and never loses one, and the eight visible entries per level are used for
paging - a full level offers swaps only. Long-press on a slot of the first level reaches the same flow.

Long-pressing an app in the full app list opens its existing menu location, including the correct
page. If the app is not placed yet, a popup offers `App info`, `Uninstall` and `Select`; `Select`
marks it for `Paste` into a slot or group.

Groups nest to any depth. System back or a tap on any free area leaves one level while a group is
open; the swipe left and swipe right gestures keep launching the configured apps on every level.
Picking an app for a tile, launching an app and starting a swipe app all return to level 1 right
away. Deleting a middle tile re-centres the remaining tiles.

Holding a tile and then moving the finger up or down drags it to another position on that level;
dropping it between two tiles inserts it there and the tiles below move down and the tiles above
move up. Releasing a long-press without moving still opens the tile menu. Group trees are stored as
JSON in the `HOME_GROUPS` preference.

## Wallpaper info

When the wallpaper comes from Openverse or The Met, a small `i` sits just left of the clock as soon
as that source is selected, whether or not daily wallpaper is switched on and whether or not
Olauncher is the default launcher. Tapping it before the first rotation fetches the info. It shows
the title, creator and license of the current image and links to the original page, where the image
can be downloaded. `Next image` rotates right away.

The interval can go down to 5 minutes. WorkManager only accepts periodic work of 15 minutes or
more, so shorter intervals are driven by the launcher while it is visible; the info panel is
updated together with the image.

### How the next image is picked

Openverse is paged. A request returns `page_count` and the app then asks for a random page between 1
and that count, so the whole result set is used instead of only the first page: a query currently has
12 pages of 20 images, which is 240 pictures, and only 6 of them are offered per rotation. Pages that
fail (a page beyond the result set answers with 401, and transient errors happen) fall back to page 1
and the cached page count is dropped. The last 40 applied images are remembered in memory and skipped,
and the current image is always skipped, so a rotation never repeats a recent picture. A keyword
narrows the same pool; without a keyword the full pool of the selected category is used.

Downloaded wallpapers are scaled to fit the screen instead of being cropped, so the whole image
stays visible. The remaining area is filled with a frame colour that can be picked under
`Frame colour` next to the wallpaper source; `Automatic` follows the theme, the other entries are
black, white, dark grey and light grey. Changing the colour re-renders the current image right away.

## Text on the wallpaper

Home screen text can get its own colour plus a thin outline, so it stays readable on light and dark
parts of a picture without any background box behind it:

- `Text colour` offers Automatic (keeps the theme colour), white, black, light grey, dark grey,
  yellow, red, green, light green, dark green and blue, plus `Custom colour` with red, green and blue
  sliders and a live preview,
- `Text outline` draws a white, black, light green or dark green line around the glyphs, thin or
  thick, or turns it off; `Custom colour` picks any outline colour and keeps the current width.

The outline is drawn below the fill, so half of the line width sits outside the glyphs. It covers the
home screen text that lies on the wallpaper - app labels, group tiles, clock, date, screen time and
the tips - and it is followed by the menus: the settings screen, the app list, its search field and
section letters, the dialogs and the popup menus all take the chosen colour and outline. The chosen
colour also tints the empty-tile placeholders, at half opacity, and the `i` button, so they stay
readable on the same picture.

Menus and dialogs get a translucent panel instead of a solid background: it is tinted with the chosen
text colour and flips to the dark or light side that keeps that colour readable, so the wallpaper
stays visible behind it. The app list panel and the popup menus are translucent as well.

## App drawer scroll bar

The 120dp strip on the right edge of the full app list is a single continuous slider, there are no
modes to switch between and the finger never has to be lifted. The strip is taken out of the list
width, so no app name or row action ends up underneath it:

- on the rail at the very right, one drag from top to bottom walks the list three times over, so
  every letter A-Z, the digits and the special characters are passed quickly; the fast lane is about
  29dp wide,
- about 29dp left of the rail the slider drops into a slower band of roughly 79dp that still covers
  ground fast, and moving right again switches back to the fast rail without lifting the finger,
- the further the finger moves left, the slower the list follows, down to a tenth of a pixel per
  finger pixel at the left edge of the strip, which is fine enough to land on a single app,
- moving back to the right speeds up again, and the direction of the list never reverses as long as
  the finger keeps moving one way,
- while dragging, the current section letter is drawn large left of the thumb, so it stays readable
  under the finger.

Releasing leaves the list where it is, there is no fling. The keyboard no longer pops up when the
drawer opens; tap the search field to type.

The search only filters the installed apps and never sends anything anywhere - a query without a
match simply leaves an empty list, nothing is handed to a browser or another app, and no app is
started automatically, not even when a single result is left. Results are ranked: an exact label
first, then labels starting with the query, then a word inside the label starting with it, then
labels containing the query, and last tolerant matches, so a typo like `gogole` or `watsapp` still
finds Google or WhatsApp. Only a query that starts with `!` opens the browser, because that is an
explicit web search.

## Backing up settings

`Export settings and home screen` and `Import settings and home screen` sit near the top of the
settings. Both use the system file picker (Storage Access Framework), so the app needs no storage or
media permission at all: the user picks where the file goes and which file is read.

The export is a single JSON file with every preference: home groups and the tiles inside them, the
eight visible slots and paged first-level entries, hidden apps, wallpaper source, category, keyword, interval, frame colour, text colour and
outline, theme, alignment, text size and so on. The JSON is versioned and typed per entry (string,
int, long, float, boolean, string set), and an import replaces everything after a confirmation, then
restarts the activity so the theme and text scale apply. The wallpaper bitmap itself is not part of
the backup because it lives in the system wallpaper service - the backup references the image URL.

## About and legal links

The settings footer no longer rotates through apps of the original author. It reads
`TransFinitLauncher by Pixcaelium` and opens pixcaelium.de. The link block has three boxes:
`Original Olauncher by tanujnotes` keeps the original links (privacy, share, rate, GitHub, X),
`TransFinitLauncher by Pixcaelium` starts with where the app comes from - `Builds on Olauncher by
tanujnotes` plus the links of the original developer (the GitHub repository, `@tanujnotes`,
tanujnotes.github.io, Buy me a coffee and the Play developer page) - followed by pixcaelium.de and the
Google Play data safety statement. The two former legal entries of this app, the
privacy policy and the legal notice (Impressum), are struck through and lead nowhere anymore. Between
the two attribution boxes a third one names the license - `License: GNU GPLv3` opens the GPL text,
`Original README on GitHub` opens the readme of the upstream repository. The data safety text states
that everything stays on the device, that the app search runs entirely on the device and sends nothing
anywhere - also not when a search finds no app - that only wallpapers are downloaded, and that no app is
ever started automatically.

## Upgrading from the old build

The application id changed from `app.olauncher` to `de.pixcaelium.transfinitlauncher`, so Android treats
this build as a new app: it installs next to the old one instead of replacing it, and it starts with
empty settings. Use `Export settings and home screen` in the old build and `Import settings and home
screen` in the new one to carry everything over as a JSON file, then uninstall the old build.

## Versionierung

Dieses Projekt folgt einem verbindlichen Versionsschema auf SemVar-Basis (kurz: **SemVar-Variante**):

| Ebene | Wer vergibt? | Regel |
|---|---|---|
| MAJOR | Nur der Projektinhaber (Mensch) | Sprünge nur auf Kommando, auch bei Breaking Changes |
| MINOR | Nur der Projektinhaber (Mensch) | Sprünge nur auf Kommando (z. B. v0.3.132 auf v0.4.0) |
| PATCH | AI-Agent / Automatisierung | Darf frei hochgezählt werden, beliebig groß (v0.2.91894123 ist gültig) |

**Kernregeln:**

1. Format: `vMAJOR.MINOR.PATCH`, z. B. `v0.1.0`.
2. Neue Projekte starten bei **v0.1.0**.
3. **Alles mit MAJOR = 0 (`v0.x.x`) gilt als Pre-Release** (Alpha/Beta-Phase), nicht als stabil.
4. Alpha-/Beta-Phasen werden **nur textuell** dokumentiert (Changelog, Kommentar, Release-Notiz), nie als Versionssuffix (`-alpha.1` etc. entfällt).
5. Der Phasenwechsel (alpha → beta → stabil) entscheidet der Projektinhaber.
6. Ab **v1.0.0** gilt klassisches SemVer: Breaking Change = Major, Erweiterung = Minor, Fix = Patch (Major/Minor weiterhin nur per Kommando).
7. Bei Unsicherheit über die nächste Version: **nachfragen, niemals raten.**

**Branch-Workflow:**

- Entwicklung läuft auf dem Entwicklungszweig; dort werden Versionsnummern hochgezählt.
- Der Branch `production` erhält Releases **ausschließlich auf Kommando des Projektinhabers** (Merge/Tag mit gesetzter Versionsnummer).
- AI-Agenten fragen nach, ob released wird, statt stillschweigend auf `production` zu mergen.

## License and attribution

TransFinitLauncher is a modified version of Olauncher and stays under the GNU General Public License
version 3. The full license text is in [LICENSE](LICENSE) and is not altered in any way.

- **Original work:** Olauncher, Copyright (C) Tanuj M (tanujnotes),
  <https://github.com/tanujnotes/Olauncher>, GPLv3. The full list of his profiles is in the credits
  above and in the settings of the app.
- **This fork:** TransFinitLauncher by Pixcaelium, Copyright (C) 2026 Pixcaelium, GPLv3.
- **What changed:** recursive home groups, the precision scroll bar, the wallpaper info with sources
  other than the original list, the text colour and outline, the settings backup, the reworked tile
  and move menus, the ranked local app search and the menus that follow the chosen text style. The
  version history in `dist/README.md` and in this file names every step with its version number.
- **Source:** this repository contains the complete corresponding source of every published build.
  The APKs and the app bundle in `dist/` are built from it.
- **No extra terms:** no additional conditions are added to the GPLv3; the app can be used, studied,
  changed and redistributed under the same terms.

`Olauncher` is the name of the original project and is used here only in that descriptive sense; the
name of this fork is `TransFinitLauncher`. The app icon is this fork's own artwork - a white monogram on
black, built from simple rectangles rather than a font - and replaces the icon of the original app, as do
the Play Store icon and the feature graphic. The screenshots of the original app have been removed from
`fastlane/`; add your own from your device before uploading to Google Play.

## Installing without a Play Protect block

Play Protect blocks sideloaded APKs that declare `ACCESSIBILITY`, `RECEIVE_SMS`, `READ_SMS` or a
notification listener, see [Play Protect guidance](https://developers.google.com/android/play-protect/warning-dev-guidance).
Sign the APK with your own key (`keystore.properties`, see `dist/README.md`) instead of installing a
debug-signed build.
