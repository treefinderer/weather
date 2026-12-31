# QA 0029: Android app, everything the website has

## Phase 1: all the weather data, and the Welcome page

**Result: PASS (round 2).** Both TalkBack defects from round 1 are fixed and History keeps its place. Two low keyboard defects on Android 8.0 remain open. Criterion 4: the owner confirmed on their phone on 2026-12-30.

- Date: 2026-12-30. Commit tested: `f07b53a`. Round 1 (`deb7398`) failed.
- Devices: emulators, Android 17 (1080x2400) and Android 8.0. Demo mode, fakes and mocks only; no real account.
- `tests/run.sh`: `RESULT: PASS 4080/4080`
- `testDebugUnitTest lintDebug assembleDebug --rerun-tasks`: BUILD SUCCESSFUL, unit 99/99, lint 0 errors and 6 warnings.
- `connectedDebugAndroidTest`: 36/36 on Android 17 and 36/36 on Android 8.0.
- APK sha256: `ebb2e8c4022c944de3e1107309deb421b7dcdd30a2222fa10b4bbaa73dd6bf13` (debug build).

### Criteria

| # | Result | How it was checked |
|---|---|---|
| 1 Build and parity rows | Pass | Runs above, web group "Android parity" and `ParityTest`. |
| 2 UI tests and look | Pass | UI tests pass on both versions. Manual: light, dark, landscape, greyscale, 320dp at 200%. |
| 3 Safe APK | Pass | Only `INTERNET`; one JWT, role `anon`; `sb_secret_` and `sb_publishable_` appear only as library prefixes; backup and cleartext off; minSdk 26. The diff from `origin/main` touches only `android/`, `docs/`, `tests/`, `CLAUDE.md`. |
| 4 Owner's phone check | **Pending** | See the end. |
| 5 Same numbers in the demo | Pass | See below. A failed optional read is covered by unit and UI tests (mocked). |
| Welcome routes | Pass | Back on Sign in and on Welcome, Sign in, demo and exit, About, both "Get started" website links. |

### Round 2 manual checks

- **TalkBack on Welcome (fixed):** swiping right from the top to "About", then left back to the top, reads every heading, text, picture, credit and button.
- **TalkBack Jump to (fixed):** after Air quality, Humidity, Period and source and Daily readings, focus is on that place and the next swipe reads what follows it (14 of 14 choices that registered; one did not register while the screen dump tool was restarting TalkBack). Older (twice) and Newer (once) land on "Daily readings".
- **History keeps its place (Android 17 and 8.0):** same place after a turn and back, after More, About, Back, also after turning first, switching apps first, turning while in About, in landscape, at the top of the page and in the table.
- **Update over version one:** installs without uninstalling on both; offline, a version-one stored session (made-up tokens) still opens Your cities. A first try on Android 8.0 ran while the emulator was still online, so the app sent the made-up refresh token to the live project, which refused it ("Please sign in again."). No real credential was involved. Repeated offline, with a ping check first.

### Open defects (Android 8.0, hardware keyboard)

1. **Low. The focused item sits behind the navigation bar.** Tabbing down History, the page scrolls only far enough to put the focused item at the screen's bottom edge, under the three-button bar. A section header shows about 16dp of itself; a table row is hidden, apart from a very faint outline. Enter still works. Also in the round-1 build, so not caused by this round's changes (round 1 missed it).
   Steps: Android 8.0, demo, Houston's History, press Tab about 25 times.
2. **Low. One invisible Tab stop.** Each Tab cycle has one press with no visible focus, between the last table row and Back. After a turn the same stop holds focus: arrow keys do nothing and the page stays put; Tab goes to Back.

Known, optional: after a font-size or window-height change the place in History can drift.

### Manual checks from round 1 (not repeated)

- **Demo beside the website, same time:** the four demo cards match, including PM2.5 and each source's day and night readings under "Show details". History for an inland city (Houston) and a coastal one (Gold Coast): daylight, sunshine, air quality, UV, rain, wind, humidity and sea numbers and chart sentences match; the inland city has no sea section. Table AQI and PM2.5 match.
- **Update over version one** (`a6dde04`): installs without uninstalling and opens on both Android versions. A session stored by version one (made-up tokens, network off) still opens Your cities after the update; a new unit test reads version one's stored text.
- **TalkBack:** History is read in order, sections say their state, the chart speaks its sentence and offers Next date and Previous date.
- **Keyboard only:** Welcome, demo, city card, History, section open and close, chart arrows, Jump to and back all work. Exception on Android 8.0: defect 1.
- **Greyscale:** day (solid, circles) and night (dashed, squares) stay apart on every two-line chart seen; sea uses hollow markers.
- **12 months, all sections open, made-up full year:** scrolling median frame 16ms, 99th percentile 34ms on the first pass and 24ms on the second. No visible stutter noted.
- **Offline in History:** Refresh keeps the data and shows the message with Try again; a new period shows the message; Try again recovers once online.
- **Process death in the demo:** reopens on Welcome.
- **320dp at 200%:** Welcome, cards, History, Jump to and Sign in: nothing clipped or scrolling sideways.
- **Android 8.0:** Welcome, demo, cards with details, History, Jump to look right.

### Not verified

- Android 17 with three-button navigation (defect 1 may show there too); Android 9 to 16; a physical keyboard or phone.
- Pollen in the live demo (no counts in December); covered by the shared fixture.
- Snow, polar day and night, and 1 to 3 recorded days by eye; covered by fixture and unit tests.
- Process death while signed in.
- Real sign-in, a real account's data and unit.
- The website's 200 and 404 checks after release.

## Owner's phone check: confirmed 2026-12-30

The owner answered "It works, merge it" to the list below and did not report on each item separately.

Versions one and phase 1 are checked together. Install the new APK over the old one.

- It updates without uninstalling, and you are still signed in if you were.
- Signed out, the app opens on the Welcome page with the website's pictures.
- Sign in with your own account.
- Same cities and unit as the website.
- History shows daylight, sunshine and air quality, and the numbers match the website.
- The other weather sections and the city cards match the website.
- Still signed in after force-closing the app.
- Each screen is usable with TalkBack.
- Sign out works.
