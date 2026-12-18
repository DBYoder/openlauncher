# Fork backlog

Work for the `DBYoder/openlauncher` fork, ordered by **feasibility to value**: things that are cheap, safe and useful
come first. "Feasibility" here includes whether the change can be checked without a head unit: CI compiles everything
and runs the JVM unit tests, but nothing in CI exercises the UI or GPS on a device.

Status: `[x]` done, `[~]` in progress, `[ ]` not started, `[-]` dropped.

| # | Item | Value | Effort | Device test needed | Status |
|---|------|-------|--------|--------------------|--------|
| 1 | Fixed signing key for sideloaded CI builds | High: updates install over each other, settings and trips survive | XS | Install twice | [x] |
| 2 | Unit tests for the widget grid (move, resize, add, shrink-to-fit) | Medium: guards the logic v0.0.5 had to fix, and the refactor in #3 | S | No | [x] |
| 3 | One widget registry (`WidgetType`) instead of IDs repeated in ~8 places and 9 `showX` flags | High: adding or changing a widget touches one place | M | Add / remove / move widgets | [x] |
| 4 | Null-safe loading of saved JSON settings (Gson skips Kotlin defaults) | Medium: removes a crash class when fields are added later | S | No | [x] |
| 5 | Cache the last weather forecast and show its age when offline | Medium: matches the offline-first goal | S | Airplane mode | [x] |
| 6 | Trip widget: ask for the notification permission on Android 13+ when a trip starts | Medium: the "recording" notification is otherwise hidden | S | Yes | [x] |
| 7 | Update the Compose BOM (2024.09) and related libraries | Low-medium: fixes and performance | S | Smoke test | [ ] deferred |
| 8 | Launcher location: GPS every second, network fixes only as a fallback (re-scoped) | High: speedometer no longer stuck at the last speed when stopped; no drops to 0 mph / 0 m | S | Drive | [x] |
| 9a | Screenshot previews in CI (Robolectric + Roborazzi), attached to the release | High: the only way to check visual changes without the head unit; prerequisite for #9 | M | No | [x] |
| 9 | Semantic colour roles (replace ~250 hard-coded colours, 123 day/night pairs) | High: prerequisite for #10 and #11 | L | Visual check, day and night | [x] |
| 10 | Advanced Color Engine: per-role colour overrides in Settings (upstream roadmap) | Medium | M (after #9) | Visual | [x] |
| 11 | Theming Engine: export / import themes as JSON (upstream roadmap) | Medium | M (after #9, #10) | Visual | [x] |
| 12 | Configurable grid size (3x2 fixed today) for wide head units | Medium-high on 1920x720 screens | M | Several resolutions | [x] |
| 13 | Split `LauncherViewModel` (radio, weather, apps) into repositories, incrementally | Low now, pays off over time | L | Smoke test | [x] |
| 14 | Colour roles for the leftovers and the onboarding screen, so the Color Engine reaches everything | Medium | S | Visual | [x] |
| 15 | Version numbers from CI (build number + commit shown in Settings) | Medium: know which build is installed | XS | No | [x] |
| 16 | On-device crash log (Settings > Maintenance) | High while builds change often | S | Force a crash | [x] |
| 17 | R8-optimised release APK, same key, published next to the debug APK | High: smoother on a head unit | S | Install, use every screen | [x] |
| 18 | Export the current trip as GPX | Medium | S | Export after a drive | [x] |
| 19 | Full settings backup and restore | Medium: survives factory resets | S | Back up, reset, restore | [x] |
| 20 | ~~Lock editing while driving~~ (removed after the car test: it got in the way of media) | - | S | - | [-] |
| 21 | Stable release to roll back to (promote / rollback workflow) | High: a safe fallback in the car | S | Run it once | [~] |
| 22 | Emulator smoke test of every build in CI | High: catches R8 and start-up crashes | S | No | [x] |
| 23 | Simulated drive (developer option) | Medium: test trip and speedometer parked | S | Try it in the driveway | [x] |
| 24 | Measure trip reload; compact the log if slow | Low | XS | No | [x] |
| 25 | CI actions on current major versions | Low: avoids deprecation breakage | XS | No | [x] |
| 26 | Check upstream drift, offer fixes upstream | Medium | XS | No | [x] |
| 27 | Larger text on a 9-inch screen: Text Scale reaches all text, default 1.3x, range up to 2x | High: from the car test | S | Read it while driving | [x] |
| 28 | Weather offline: save a 7-day hourly forecast and show the hour it covers | High: from the car test | S | Drive without internet | [x] |
| 29 | Clocks follow the time zone GPS says the car is in (offline map) | High: from the car test | S | Check the clock | [x] |
| 30 | App shortcut tile in the weather tile's place: one tap back to Zlink (or any app); weather off by default | High: asked for after the car test | S | Tap it with the phone connected | [x] |
| 31 | Larger sidebar: Sidebar Size setting, 1.5x by default (78 dp buttons), bigger icons | High: asked for after the car test | XS | Tap the radio and music buttons | [x] |
| 32 | Default sidebar buttons find the unit's Radio, Music, Phone, Camera and Navigation apps; empty slots open the picker | High: buttons did nothing until assigned | S | Tap each button | [x] |
| 33 | Larger Now Playing and radio controls (64-68 dp media buttons, 48 dp radio buttons) | High: small targets while driving | XS | Skip a song, seek a station | [x] |
| 34 | Sunrise / sunset day-night switching by default | Medium: readable in daylight, dim at night | XS | Watch it switch at dusk | [x] |
| 35 | Head Unit Clock button: opens Android's Date & time, says whether automatic time zone is on | Medium: #29 fixes only the launcher's clocks | XS | Tap it | [x] |
| 36 | Trips skip the time the head unit is off for over 30 minutes (setting, on by default) | Medium: overnight parking no longer inflates trip time or lowers the average | S | Leave a trip running overnight | [x] |
| 37 | Now Playing says "Tap to allow music info" when notification access is missing | Medium: the tile otherwise stays empty with no reason given | XS | Turn access off, check the tile | [x] |
| 38 | EQ tile: opens the head unit's equalizer app (found automatically, or picked), else Android's equalizer | Medium: asked for | S | Tap it, then the corner button | [x] |
| - | Offline weather via FM RDS/TMC (upstream roadmap) | - | - | - | [-] |

## Notes

- **#1 signing:** CI reads the key from the `SIDELOAD_KEYSTORE_B64` repository secret; it is never committed (the
  repository's `.gitignore` forbids keys). Without the secret the build still works, and the release notes warn that
  the APK will not install over an earlier one. Each release's notes print the signing certificate's SHA-256.
- **#2 found two overlap bugs** in the existing grid code, now fixed and covered by tests: dragging a widget onto a
  multi-cell neighbour in a full grid (e.g. Clock onto Now Playing's row in the default layout) left the pushed widget
  where it was, on top of the dragged one; and enlarging a widget with no room left for its neighbours drew it over
  them. A pushed widget that no longer fits now shrinks to one cell; if even that is impossible the move or resize is
  refused. A seeded random test applies 15,000 add / hide / move / resize steps and checks for overlaps after each.
- **#3 registry:** `WidgetType` (in `data/WidgetGrid.kt`) lists every widget once. Visibility is one
  `Set<WidgetType>` in `AppSettings`, still saved under the old `show_*` keys, so no migration is needed and settings
  carry over in both directions. Adding a widget: a `WidgetType` entry, then the compiler asks for its library icon
  and its composable in `HomeScreen.kt`.
- **#4 settings JSON:** `data/SettingsJson.kt` gives Gson objects that already hold the Kotlin defaults, then cleans
  explicit nulls and unknown enum names (a null shortcut icon crashed the sidebar; a null sound-pad URI crashed the
  soundboard). Widget entries are clamped to the grid, and `WidgetGrid.repair` moves apart widgets that an older
  version saved on top of each other (now `WidgetGrid.fit`, see #12).
- **#5 weather cache:** the last reading is saved (`data/WeatherCache.kt`) and shown after a reboot without a
  connection, with "50 MIN AGO" / "3 H AGO" once it is 45 minutes old. It is dropped after 6 hours or 100 km. A failed
  fetch now retries after 2 minutes instead of waiting the full 30, so a short hotspot session is enough.
- **#6 permissions:** starting or resuming a trip asks for location (without it nothing is recorded) and, on
  Android 13+, notifications, if either is missing. The trip starts whatever the answer.
- **#7 deferred:** Google's Maven repository is not reachable from the environment this work was done in, so newer
  Compose versions could not be checked; guessing would mean fixing the build by trial and error in CI. Do it from a
  machine with Android Studio, or let Dependabot propose it.
- **#8 re-scoped.** Merging the launcher's and the trip service's GPS listeners saves almost nothing (Android shares
  one GPS receiver between listeners). Looking at the launcher's own listener found two real bugs instead: GPS was
  requested only after 5 m of movement, so a stopped car got no fixes and the speedometer, compass and altimeter kept
  the last moving values; and network (cell / Wi-Fi) fixes, which have no speed or altitude, went into the same
  stream, so the speedometer dropped to 0 and the altimeter to 0 m whenever one arrived. GPS is now requested every
  second with no distance filter, and network fixes are used only after 10 s without GPS (`util/FixSelection.kt`).
- **#12 grid size:** Settings → Appearance → Home Grid sets columns (2–6) and rows (1–3); saved as `grid_cols` /
  `grid_rows`. `WidgetGrid` is now a class built for a `GridSize`. Changing the size runs `fit`: every widget is
  clamped to the new grid, overlaps are moved into free space, and widgets left with no room are switched off (their
  position is kept; they come back from the widget library). The old "2×2 layout" migration now only applies to
  settings saved before the grid size existed, since a 2-column layout is normal now. A random test runs add / hide /
  move / resize / resize-the-grid sequences on all 15 grid sizes.
- **#9a, added:** the colours are too inconsistent for a no-visual-change refactor (about 45 different day/night grey
  pairs, mostly used once or twice), so #9 will shift some greys slightly. Screenshots make that checkable. They run
  only with `-Pscreenshots`, in a CI step that cannot fail the build, and are attached to the release as
  `screenshot-*.png` (every widget, night and day, plus Settings).
- **#9 colour roles:** `ui/theme/LauncherColors.kt` defines eleven roles (content, contentSecondary, label, icon, border, divider,
  track, surface, surfaceVariant, disabled, danger), provided by `OpenLauncherTheme` and read with
  `LauncherTheme.colors`. Night roles are the user's text colour at fixed strengths — what the widgets already did;
  day roles are the most-used day greys. Step 1 converted 45 colour pairs in the nine widgets; deliberate one-offs (the
  trip widget's LCD ghost digits and hardware-style buttons, album-art overlays) stay local. Step 2 converted 35
  pairs in the Home screen, Settings, sidebar and app library. Those used fixed greys in night mode and now follow the
  text colour setting. About 40 pairs that matched no role closely (widget-library greys, the full-grid warning,
  sidebar overlays) stay local; the Color Engine can absorb them if they turn out to matter.
- **#10 Color Engine:** Settings → Colour Roles lists the roles with their current colour. Tapping one opens the
  colour picker; overrides are kept separately for night and day (`color_roles_night` / `color_roles_day`, saved as
  `role=AARRGGBB` pairs), apply on top of the theme, and can be reset one at a time or all at once.
- **#11 Theming Engine:** Settings → Export Theme / Import Theme save and load a `.json` file through the system file
  picker. A theme holds the accent, text colour, background (colour, gradient), font and both role-override sets, and
  nothing about layout or shortcuts. Loading applies only the keys present, ignores bad values, and refuses files that
  are not themes or are from a newer version. Example:
  `{"format": "openlauncher-theme", "version": 1, "accent": "#FFFFB000", "nightRoles": {"divider": "#33FFB000"}}`.
- **#13 Split the ViewModel:** the radio (MCU and MediaSession backends) moved to `RadioController` and the weather
  fetch / cache / expiry loop to `WeatherController`; `LauncherViewModel` went from 606 to 357 lines and keeps the same
  public members, so the screens did not change. The radio's text parsing and MCU tune frame are now a pure
  `RadioText` object with tests. Settings, shortcuts, apps and navigation stay in the ViewModel: they are small and
  share the settings flow.
- **#14 leftover colours:** a new Icons role (text at 40% by night, #666666 by day) covers the status, control and
  inactive icon tints that matched no role. About 35 more pairs now use roles, and the onboarding screen (22 fixed
  colours, dark only) follows the text colour and overrides. Still fixed on purpose: accent highlights at night, black or
  white text on accent buttons, album-art overlays, the trip widget's LCD skin, the Vitals amber/red warning levels,
  the compass cardinal letters, the sidebar's translucent panel over the wallpaper, the full-grid warning and the green
  "granted" state in onboarding.
- **#15–#20 (not on the upstream roadmap):** CI names builds `0.0.5-trip.<run> (<commit>)` and numbers them by minutes since 2026-01-01, so a rebuilt older commit can still be installed over a newer one. Crashes
  are saved by an uncaught-exception handler (last five, readable and shareable in Settings). The release APK is
  shrunk and optimised by R8 but keeps names (`-dontobfuscate`) so crash traces stay readable; CI publishes it as
  `openlauncher-trip.apk` and keeps the debug APK as a fallback. GPX export writes one track segment per stretch of
  driving. Backups store every preference with its type and are checked by loading them inside the restore
  transaction; the wallpaper is not included.
- **#20 driving lock, removed (2026-12-13):** it locked edit mode, widget long-press, shortcut edits and Settings above
  10 km/h. After testing in the car it was taken out: it got in the way of playing and changing media while driving.
- **#21 stable release:** the `trip-dashboard-stable` workflow (Actions > Run workflow, once it is on `main`) either
  promotes the current `trip-dashboard-latest` build to the `trip-dashboard-stable` release, or rebuilds the stable
  commit with a new version number so it installs over a broken newer build.
- **#22 smoke test:** after each build an Android 13 emulator installs the release APK, goes through onboarding, Home,
  Apps and Settings, runs Simulated Drive and updates to the debug APK. The result goes into the
  release notes; a failure is flagged at the top.
- **#23 simulated drive:** tap the version line in Settings 7 times; Developer > Simulated Drive plays a 9-minute drive
  (town, red light, highway) through the speedometer and a running trip, with a banner to stop it.
- **#24 trip reload:** a week-long trip (250,000 fixes, 15 MB) reloads in ~0.3 s on a desktop JVM after a faster
  parser, ~1-2 s on a head unit. It now loads off the main thread with the trip buttons disabled meanwhile, so no
  compaction. `ReplayCostTest` guards it.
- **#26 upstream:** as of 2026-12-08 `dw2lam/openlauncher` has not moved since the fork, so nothing to merge.
  Decision (2026-12-08): everything stays in this fork for now; no pull requests to `dw2lam/openlauncher`. The GPS
  fix (b26b7ae) applies to upstream cleanly if that changes.
- **#27 text:** Text Scale now multiplies every text size (through the font scale), not only the theme's styles; the
  smallest fixed sizes went up 2 sp. Screenshots at 1024x600 (`home_9in`, `home_9in_text160`, `settings_9in`) check it.
- **#28 weather offline:** each fetch saves Open-Meteo's 7-day hourly forecast. Offline, the widget shows the forecast
  for the current hour (labelled FORECAST) while the car is within 150 km of where it was fetched; a live reading under
  an hour old wins.
- **#29 time zone:** `assets/tz_grid.bin` (see `tools/tzdata/`) maps a position to its zone with no internet. An app
  can't set the head unit's own zone (that needs a system permission), so the launcher sets the zone for itself:
  clock, day/night switching and trip times follow it. It changes only after three lookups in a row agree. The head
  unit's own clock and other apps still use the system zone; set that in Android Settings > Date & time.
- **#30 app shortcut:** the APP tile opens the app chosen with its corner button; until one is chosen, Zlink if it
  is installed (found by package or name), else the Android Auto app. Settings saved before it existed get it in
  the weather tile's place once, with weather switched off. Weather is no longer fetched while its widget is off; it
  can still be added from the widget library.
- **#32 default buttons:** `data/DefaultApps.kt` ranks installed apps for each button: known head unit packages
  first (szchoiceway, syu, microntek...), then apps whose package or name matches, the unit's built-in apps ahead of
  downloads. Music skips streaming, Bluetooth and video apps so it opens the USB / local player; Radio skips internet
  radio. It is worked out on each tap, not saved, so a long-press assignment always wins.
- **#34 day/night:** Display Mode defaults to Sunrise / sunset (light theme by day, dark at night) from the GPS position
  and the GPS time zone, checked every minute. Settings saved while Always dark was the default are moved to it once
  (marker key `day_night_auto_default`); choosing Always dark afterwards sticks. `SunriseSunsetTest` checks the times.
- **Dropped: RDS weather.** Android has no public API for RDS data; vendor radio apps expose at most the station name
  and radio text; TMC is essentially gone in North America and paid or encrypted elsewhere; RDS does not carry weather
  forecasts. #5 (cached forecast) is the realistic offline improvement.
- **Upstream:** #2, #3, #4 and #9 are good candidates for pull requests to `dw2lam/openlauncher`, since the upstream
  roadmap needs them and keeping them only in the fork would make every upstream change conflict. Nothing is sent
  upstream without the owner's say-so.
- **#35–#37 (rollout review):** the launcher cannot set Android's time zone, so Settings > GPS & Calibration now has
  a Head Unit Clock button that opens Date & time (the status bar and other apps follow that setting, not #29).
  A running trip now leaves out time the unit was switched off or asleep: `TripStore` notes once a minute that it is
  running (kept in its own preferences so a full power-off is covered too), and when it finds a gap of over 30 minutes
  it records a pause at the start of the gap and a resume at its end (`trip/PowerGap.kt`). A clock that jumps
  backwards at start-up is ignored until it catches up. Shorter gaps, such as a fuel stop with the engine off, still
  count as a stop. Settings > Trip > Skip Time Parked With Power Off turns it off. The Now Playing tile shows a
  "Tap to allow music info" prompt, which opens Notification access, whenever access is missing and nothing is
  playing; it checks again each time the launcher returns to the front.
- **#38 EQ tile:** `WidgetType.EQUALIZER`. A tap opens the app picked with the corner button, else the unit's EQ app
  found by `DefaultApps.equalizer` (known packages, then apps named EQ / Equalizer / DSP / Sound, built-in apps
  first; music players, recorders and streaming apps are skipped), else Android's standard equalizer screen
  (`AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL`), else the app picker. It is in the default layout: the
  compass is now one cell, with the EQ tile below it. Settings from earlier versions get the tile once
  (`placeEqualizer`): in a free cell if there is one, else in the lower cell of a two-cell compass, else switched off
  (add it from the widget library).
