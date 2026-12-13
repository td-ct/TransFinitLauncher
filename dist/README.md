# Build artifacts

Built from this repository with the Android SDK 36 / build-tools 35.0.0 toolchain.

| File | Package | Signing | Use |
| --- | --- | --- | --- |
| `TransFinitLauncher-0.5.0-debug.apk` | `de.pixcaelium.transfinitlauncher.debug` | Android Debug key | Install on a device (`adb install`), runs next to the original Olauncher |
| `TransFinitLauncher-0.5.0-release.aab` | `de.pixcaelium.transfinitlauncher` | unsigned | Play upload, needs your own upload key |

```text
87954cfef988d997cc4e35fe60fb6d474eed6296ebe92b538a7acf2da208a57d  TransFinitLauncher-0.5.0-debug.apk
5c037020721a6a1bc3feca6baf55500c138b9a17f067f5b2439838a78b4c520c  TransFinitLauncher-0.5.0-release.aab
```

Both have versionName `v0.5.0` and versionCode `5`; the application id is
`de.pixcaelium.transfinitlauncher` (debug builds add `.debug`).
`v0.5.0` is the **first public release** of TransFinitLauncher, so the version numbering restarts here;
the history below describes the development that led to it, still numbered with the versions it was
built and tested under.

`v0.5.1` lets a level-1 app move into any group of any slot's tree (the move menu now lists the
groups of every slot, nested ones included) and gives the popup menus the same translucent panel
tinted with the chosen text colour as the dialogs. `v0.5.2` scrolls the app drawer back to the top
while the search query changes and draws a thin divider between the exact matches and the remaining
ranked matches, both sections sorted alphabetically. `v0.5.3` replaces the search field's
placeholder line and hint text with a single magnifier icon in every app-search context (portrait
and landscape use the same SearchView prototype; only the group create/rename action differs).
`v0.5.4` removes all in-app prompts: the review/rate/share dialogs and the New Year "Hey" messages
are gone, and the donate link (buy-me-a-coffee) is removed from the settings' origin box, so the
app stays free and ad-free with no support asks. `v0.5.5` caps the popup-menu height to the
available screen space so long-press menus always open fully visible, and lists the move-target
levels directly inside the move dialog under the explanation text. `v0.5.6` adds a minimal
departure alarm (stripped down from CitySurfers LIVE): a warning lamp next to the wallpaper info
icon shows green/orange/red for watched connections (sources: nah.sh DELFI-Pool or gtfs.de free,
checked weekly, configurable horizon, per-weekday selection with confirmation dialog). `v0.5.7`
swaps the alarm lamp and info icon order, tints the search icon with the chosen menu colour
(including outline), opens popup menus on the screen side with more room and caps dialog height
at 85% so long content scrolls, and turns the connection picker into cascading lists fed by the
timetable (schedule-source picker, stop list, then line and departure time from the live board).
`v0.5.8` makes the stop field a real search input: the KVG stop catalog (the stop list CitySurfers
uses) is fetched once and cached for 24 h, filtered live while typing (from 1 character), and the
pick fills lat/lon so the line and departure-time lists load from the timetable board. `v0.5.9` reworks the picker to fully online lookups (no cached stop catalog): stop search via the EFA stopfinder per keystroke, then line, direction and departure time cascading from the stop's online departures, and the weekdays on which this line/direction/time actually runs are pre-activated by querying the next 7 days. `v0.5.10` fixes the picker to the real KVG endpoints (GET stopinfo/stops with regional bbox + client-side filter for the stop search, POST stopPassages/stop with stop=<shortName> for line/direction/time) and updates the data-safety text and README network table: while an alarm is active, the watched stop and departure are queried online from the external transit services. `v0.5.11` widens the search icon tap zone to the whole search row, merges stops and stopPoints in the online stop search (train stations included, full-network bbox like CitySurfers), and queries departures with time=00:00 so line, direction and time lists cover the whole day. `v0.5.12` replaces the stop-search popup with a fixed scrollable result list directly below the input (collapsible via its header) and merges the bundled DB station list (assets/db_stops.json, from CitySurfers) into the online search, so DB stations like Kiel-Hassee CITTI-PARK show up next to bus stops. `v0.5.13` merges split platforms (stopPoint suffixes like (156401) are grouped into the parent stop), keeps the selected stop marked with a check in the result list, and queries stopPassages with duration=1440 so all departure times of the day are listed. `v0.5.14` strips platform suffixes (e.g. (156401)) from both stop lists so split stations merge into one entry, and reads actual + oldActual from stopPassages so the whole day's times show up. `v0.5.15` also strips platform suffixes after a non-breaking space (U+00A0, which \s does not match) so split stations really merge, sends limit=500 with stopPassages, and falls back to all times of the line when the direction filter matches nothing. `v0.5.16` shows the version number under the app name in settings, strips any parenthetical suffix and groups stations by letters-only key (guaranteed merge of split stops), and deep-scans the stopPassages response for all departure boards. `v0.5.17` switches the picker from the live board to the planned timetable: line/direction/time lists come from delfirouting.php?dep=lat,lon&t=00:00&dur=1440&limit=200 (full day) and the weekday pre-activation queries day=YYYYMMDD for each of the next 7 days; live data is only used for the green/orange/red status check. `v0.5.18` drops the first-open welcome dialog in settings and normalizes stop coordinates defensively (scaled vs. plain degrees) so the timetable board always gets valid lat/lon and lines are found for merged stations. `v0.5.19` makes the line/direction/time lists failsafe: delfirouting board first (with swapped-coordinate retry), KVG stopPassages as fallback, both merged; empty line lists should no longer occur. `v0.5.20` reworks the add dialog like CitySurfers' squirrel alarm: day-first flow starting at today, per-day planned times with ◀/▶ to move to the earlier/later same-day departure, and activating a day adopts the currently shown time; each activated day is saved as its own watched departure and listed in the confirmation dialog. `v0.5.21` removes the KVG live-board fallback from the picker: line/direction/time lists come exclusively from the planned timetable board (whole day, all lines at the stop), so no realtime-only trips (e.g. night buses) appear anymore. `v0.5.22` loads each day's planned board asynchronously with a per-day cache (no network on the main thread), shows a loading indicator and surfaces the server error message when a board comes back empty. `v0.5.23` fixes the proxy base URL to /apps/citysurfers/ (as CitySurfers uses) - this was why boards came back empty - and shows a loading label on the line/direction rows while the board loads. `v0.5.24`: wallpaper picker now draws a random index from the TOTAL result count (Openverse result_count / Met objectIDs) and downloads exactly that image, with the total shown in settings under category/keyword; alarm dialog preselects the time closest to the previously chosen time when activating another day. `v0.5.25` queries the timetable board in two 12h windows (server caps at 200 entries per request, which cut off night/late lines like N22 and reduced directions) and merges them; day toggles now always show the tapped day's time, preselected closest to the last chosen time once loaded. `v0.5.26` always sends day=YYYYMMDD to the delfirouting board (as CitySurfers does) - without it the server returns only a reduced set, which hid lines like N22 and most directions; every day is queried with its own date, so shifted times per weekday are covered. `v0.5.27` sorts the alarm list as a rolling list (weekday + time first, then stop, arrow, direction, line) with the next departure on top that stays listed 30 minutes after it has left; every weekday is queried at its NEXT occurrence (day=YYYYMMDD like CitySurfers - dates in the past were rejected by the server with dayrange, which hid lines like N22 and most directions), line/direction matching is normalized like CitySurfers (case/whitespace-insensitive line, substring direction match with line-only fallback), and deactivating a day clears its displayed time again. `v0.5.28` makes the stop search two-phase (bundled DB stations render instantly, the KVG geoservice stop/stopPoint lists are queried in parallel afterwards and merged in), and loads the two 12h timetable board windows in parallel with shorter timeouts (10s connect / 12s read), so stop results and line/direction lists appear even when the online services are slow. `v0.5.29` adds a live progress row under the line/direction pickers (lines found, directions of the chosen line, days loaded x/7) that updates while the boards load, debounces the stop search (300 ms, previous request cancelled) so the geoservice is not flooded per keystroke, and caches the current day's board in the per-day cache so it is not requested twice. The picker uses delfirouting only; the geoservice bbox is worldwide and the DELFI index is deutschlandweit, so long-distance bus stops (e.g. ZOB) show up and FLX lines appear on their board. `v0.5.30` opens the line and direction pickers as a standard scrollable dialog (createDialog) instead of a popup menu, and never caches an empty board result anymore - a failed/empty fetch shows the empty label plus the server error toast and can be retried, instead of locking in zero lines/directions. `v0.5.31` reworks the add dialog as a cascading multi-stage search: the stop field is a combined text+dropdown (picked station is written into the field with a check mark, the list collapses), all 7 days are prefetched in parallel after the stop is chosen and each field shows the rising day counter (x/7); lines come from the union of all loaded days, directions for the chosen line from the same union (so directions that only run on some weekdays are found too), times per day as before. The combined progress row was removed. `v0.5.32` fixes the missing directions (e.g. only one direction of line 22 at An der Au): the delfirouting board locks to the single nearest stop point, and the two directions of a line often stop at different points of the same station. The stop search now keeps all stop-point coordinates of a merged station (StopInfo.points, max 3 nearest) and the board fetch merges the departures of all these points in parallel, so all directions of a line are found. `v0.5.33` removes the cap of 3 stop points: ALL bus/rail platforms of a merged station are collected (e.g. 16 at Kiel Hbf) and queried, one full-day board window (t=00:00&dur=1440, as CitySurfers) per platform, so no direction is missed even at large stations. `v0.5.34` closes the 00:00-05:00 gap (night buses): besides the requested day, the previous day is queried with t=24:00 and its post-midnight departures (depMin>=1440) are mapped back onto the requested day; the day counter moved to the days header, shows a check at 7/7, keeps retrying failed days (max 2) so the search runs through to 7/7, and the picked station is marked with a check and written into the search field before the list collapses. `v0.5.35`: after picking a station the header shows exactly the station name; failed day boards are retried up to 3 times (2 s apart) and times fall back to the union of all loaded days when a day's board is still missing, so e.g. Monday no longer stays empty for daily lines. `v0.5.36` refreshes the time row whenever any day board finishes loading (previously a day whose board arrived late stayed empty until re-tapped) and extends the times fallback chain to the union of all loaded days (day+line+direction -> day+line -> all days+line+direction -> all days+line). `v0.5.37` adds a clear (x) button at the end of the stop search that resets the whole search (query, picked station, line, direction, days, caches), locks the line/direction fields with a rotating spinner until the first board results arrive, and normalizes stop coordinates robustly (scaled x3600000 value in either field) plus filters implausible coordinates before querying - so stations like An der Au now query all their stop points correctly and show both directions of a line like at Schneiderkamp. `v0.5.38` makes the add dialog strictly top-to-bottom: changing station, line or direction resets everything below (direction, days, times), only the last picked time is remembered as preselect reference; clicking the time label opens a scrollable dialog with all times of the day (alternative to the arrows); dialogs now really shrink to the 85% cap with a working scrollbar (root forced to the capped height), and popups keep flipping above the anchor when there is more room above. `v0.5.39` adds a nationwide stop search: besides the KVG geoservice (Schleswig-Holstein only), the NAH.SH HAFAS gate LocMatch (stations, type S, as CitySurfers rsSearch for Fern-Stationen) is queried in parallel for queries with >= 3 chars, so stops outside SH (e.g. U Kottbusser Tor, Berlin) are found; the delfirouting timetable board is deutschlandweit and works for them. `v0.5.40` uses the new delfirouting interfaces (v0.2.23): stop search via ?stopsearch= (nationwide folded matching, station objects with platforms; legacy KVG/HAFAS chain only as fallback) and the whole 7-day timetable via ONE ?stopcatalog/?stopnr&days=8 request (post-midnight departures depMin>=1440 mapped onto the next calendar day) instead of up to 14 board requests per station. `v0.5.41`: post-midnight departures (depMin>=1440, e.g. N22 at 25/26/27 Uhr) are only mapped onto the next calendar day, no longer shown as 25:xx on the service day; split station entries ("Kiel Schneiderkamp" + "Schneiderkamp") are merged by name-suffix + 300 m distance; the stopcatalog is queried per platform nr (all platforms, max 16, parallel) so every direction of a line is found; source picker moved below the time row with gtfs.de bundesweit as default; line/direction rows show the loaded counts as optical confirmation; day counter counts only the 7 weekday keys (no more 8/7). `v0.5.42`: stopcatalog is queried with days=7 (the 8th day was only needed to map the last day's post-midnight trips, whose target weekday is already covered by day 1), and the platform-nr cap of 16 is removed - ALL platforms of a station are queried, no limit. `v0.5.43`: new collapsible Routing-Log in settings (last 200 requests to all routing providers with response summaries: deps/days/stations counts, HTTP errors); stops without platform list (e.g. bundled DB stations) resolve ALL their platform nrs via ?stopnear=600m before the stopcatalog, so bus/train stations show every direction too; split stations merge also on a shared >=7-char name fragment within 300 m (e.g. "Kiel Suchsdorf Bahnhof (DB)" + "Bahnhof Suchsdorf"). `v0.5.44`: platform resolution now ALWAYS queries ?stopnear=600m around the picked station and merges every platform/station nr of ALL stations in that radius (opposite-side stops are <=100 m away), plus the picked station's own ids and one coordinate-based ?stopcatalog= query - previously only the platforms known from the search entry were queried, which is why bus stops showed only one direction. `v0.5.45`: every catalog departure is tagged with its platform (Bussteig/Bahnsteig name like C2, D1, 6a from the stopnear/stopsearch platform list) and the add dialog shows it as "Steig <name>" directly under the currently selected departure time. `v0.5.46`: routing-log header in settings is now clickable; Openverse/Met queries omit the empty q param without keyword so the real total counts are shown (not 240); the alarm day counter is monotonic (retries no longer decrement it); the stopcatalog call is wrapped in try/catch and always falls back to per-day board requests when it fails. `v0.5.47`: Met wallpaper categories completed to all 17 departments (corrected department ids: european paintings=10, drawings=8, egyptian=9, greek/roman=12, islamic=13, medieval=15, musical instruments=16) and added european sculpture/decorative arts, ancient near eastern, costume institute, arts of Africa/Oceania/Americas; Openverse keeps its 3 API categories (photograph, illustration, digitized_artwork) plus any. `v0.5.48`: Met search always sends q (blank keyword -> random fallback query, the API needs it); stop search keeps exact stopsearch hits first (similar hits after, no alphabetical shuffle - avoids picking a same-named stop from another city); alarm day buttons are two-step - first tap activates with check + frame and shows time+platform, tapping the framed day again deactivates it. `v0.5.49`: platform resolution radius reduced from 600 m to 150 m (opposite-side stops are <=100 m apart, so unrelated nearby stations no longer leak into the catalog); the picked station itself keeps the exact coordinates from its own stopsearch result. `v0.5.50`: platform resolution radius set to 250 m so that at Kiel Hbf the outer bus platforms (A1-D4) are covered too. `v0.5.51` (verified live against delfirouting v0.2.23): stopcatalog is queried per platform COORDINATE (stopcatalog=lat,lon; the stopnr= form is rejected server-side), so every platform of a station contributes its directions (e.g. all 4 Kiel Schneiderkamp platforms -> 22 Klausdorf + Rungholtplatz, 81 Hbf/Botanischer Garten + Rungholtplatz); stopsearch similar hits are ranked endsWith(query) first, then shorter name, so "Kiel An der Au" outranks "... An der Autobahn". Note: in the DELFI index Kiel An der Au itself only has the Rungholtplatz direction - the opposite direction lives at a neighboring stop.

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
`v6.12.2` drops the wallpaper list of the original app, so wallpapers only come from Openverse and
The Met and an existing "default" choice migrates to Openverse, keeps the name Olauncher visible
only in the credits, translates that rename into all 31 locale files, adds a credit line about the
clean original to the settings and gives the network user agent the fork name.
`v6.12.1` gives the app its own icon set - a white monogram on black, in every mipmap bucket plus the
adaptive layers - replaces the Play Store icon and the feature graphic, drops the screenshots of
the original app and points the ancestry block at the real links of the original developer
(GitHub, @tanujnotes, tanujnotes.github.io, Buy me a coffee, Play developer page) instead of a
Facebook profile; the history of the original project is now part of this repository too.
`v6.12.0` renames the app to `TransFinitLauncher by Pixcaelium` with the new application id
`de.pixcaelium.transfinitlauncher`, puts the ancestry - builds on Olauncher by tanujnotes, with the
GitHub repository and the Facebook profile of the original developer - first in its settings box, and
withdraws the app's own privacy policy and imprint entries, which are now struck through and dead;
`v6.11.22` gives the first level the same long-press menu as a group tile (rename an app, reset that
name again, rename the group, delete, move), reworks `Move` into picking a target level and then a
place, so tiles travel between level 1 and every nested group, turns the app search into a ranked
local search that never leaves the device and never launches an app by itself, and lets the menus,
dialogs and the app list follow the chosen text colour and outline on a translucent panel.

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
  dist/TransFinitLauncher-0.5.0-release.aab upload
```

Rebuild locally:

```bash
./gradlew assembleDebug bundleRelease
```
