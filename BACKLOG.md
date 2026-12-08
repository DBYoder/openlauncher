# Fork backlog

Work for the `DBYoder/openlauncher` fork, ordered by **feasibility to value**: things that are cheap, safe and useful
come first. "Feasibility" here includes whether the change can be checked without a head unit: CI compiles everything
and runs the JVM unit tests, but nothing in CI exercises the UI or GPS on a device.

Status: `[x]` done, `[~]` in progress, `[ ]` not started, `[-]` dropped.

| # | Item | Value | Effort | Device test needed | Status |
|---|------|-------|--------|--------------------|--------|
| 1 | Fixed signing key for sideloaded CI builds | High: updates install over each other, settings and trips survive | XS | Install twice | [x] |
| 2 | Unit tests for the widget grid (move, resize, add, shrink-to-fit) | Medium: guards the logic v0.0.5 had to fix, and the refactor in #3 | S | No | [ ] |
| 3 | One widget registry (`WidgetType`) instead of IDs repeated in ~8 places and 9 `showX` flags | High: adding or changing a widget touches one place | M | Add / remove / move widgets | [ ] |
| 4 | Null-safe loading of saved JSON settings (Gson skips Kotlin defaults) | Medium: removes a crash class when fields are added later | S | No | [ ] |
| 5 | Cache the last weather forecast and show its age when offline | Medium: matches the offline-first goal | S | Airplane mode | [ ] |
| 6 | Trip widget: ask for the notification permission on Android 13+ when a trip starts | Medium: the "recording" notification is otherwise hidden | S | Yes | [ ] |
| 7 | Update the Compose BOM (2024.09) and related libraries | Low-medium: fixes and performance | S | Smoke test | [ ] |
| 8 | One shared location source (trip service feeds speedometer, compass, trip widget) | Medium: one GPS listener, consistent speed readouts | M | Drive | [ ] |
| 9 | Semantic colour roles (replace ~250 hard-coded colours, 123 day/night pairs) | High: prerequisite for #10 and #11 | L | Visual check, day and night | [ ] |
| 10 | Advanced Color Engine: per-role colour overrides in Settings (upstream roadmap) | Medium | M (after #9) | Visual | [ ] |
| 11 | Theming Engine: export / import themes as JSON (upstream roadmap) | Medium | M (after #9, #10) | Visual | [ ] |
| 12 | Configurable grid size (3x2 fixed today) for wide head units | Medium-high on 1920x720 screens | M | Several resolutions | [ ] |
| 13 | Split `LauncherViewModel` (radio, weather, apps) into repositories, incrementally | Low now, pays off over time | L | Smoke test | [ ] |
| - | Offline weather via FM RDS/TMC (upstream roadmap) | - | - | - | [-] |

## Notes

- **#1 signing:** CI reads the key from the `SIDELOAD_KEYSTORE_B64` repository secret; it is never committed (the
  repository's `.gitignore` forbids keys). Without the secret the build still works, and the release notes warn that
  the APK will not install over an earlier one. Each release's notes print the signing certificate's SHA-256.
- **Dropped: RDS weather.** Android has no public API for RDS data; vendor radio apps expose at most the station name
  and radio text; TMC is essentially gone in North America and paid or encrypted elsewhere; RDS does not carry weather
  forecasts. #5 (cached forecast) is the realistic offline improvement.
- **Upstream:** #2, #3, #4 and #9 are good candidates for pull requests to `dw2lam/openlauncher`, since the upstream
  roadmap needs them and keeping them only in the fork would make every upstream change conflict. Nothing is sent
  upstream without the owner's say-so.
