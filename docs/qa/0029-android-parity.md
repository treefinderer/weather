# QA 0029: Android app, everything the website has

## Phase 1: all the weather data, and the Welcome page

**Result: PASS (round 2).** Both TalkBack defects from round 1 are fixed and History keeps its place. Two low keyboard defects on Android 8.0 remain open. Criterion 4 (owner's phone check) is pending.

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

## Owner's phone check: PENDING

Versions one and phase 1 are checked together. Install the new APK over the old one.

- [ ] It updates without uninstalling, and you are still signed in if you were.
- [ ] Signed out, the app opens on the Welcome page with the website's pictures.
- [ ] Sign in with your own account.
- [ ] Same cities and unit as the website.
- [ ] History shows daylight, sunshine and air quality, and the numbers match the website.
- [ ] The other weather sections and the city cards match the website.
- [ ] Still signed in after force-closing the app.
- [ ] Each screen is usable with TalkBack.
- [ ] Sign out works.

## Phase 2: ranges and comparing

**Result: FAIL.** One TalkBack defect: a large-gap day on another table page can leave TalkBack on the wrong row (spec, "Jump to a date"). Everything else checked passes.

- Date: 2026-12-30. Commit tested: `d2fd367`, plus the UI test committed with this section.
- Devices: emulators, Android 17 (1080x2400) and Android 8.0. Live demo, fakes and mocks only; no account, nothing made up sent to the live project.
- `tests/run.sh`: `RESULT: PASS 4242/4242` (17s, within its budget).
- `testDebugUnitTest lintDebug assembleDebug --rerun-tasks`: BUILD SUCCESSFUL, unit 133/133, lint 0 errors and 6 warnings.
- `connectedDebugAndroidTest`: 43/43 on each, and 44/44 on each with the added test (criterion 6 in demo mode, in °F). A first Android 8.0 run ran 0 tests because an older install was in the way, and Gradle still said BUILD SUCCESSFUL: check the counts.
- APK sha256: `5cd3ebcacc5de44de2cac56575375762c0792dcffe318dc3ffa14a53ed379403` (debug). Installs over phase 1's final build without uninstalling on both.

### Checked

- **Criterion 6, live demo beside the website** (Dallas compared with Gold Coast, Nov 1 to Dec 28): tiles, Difference, row key numbers, source agreement and its 9 days, daylight, and the Dec 28 and Nov 3 table rows match. Nov 3 opens and is marked on page 2; "Back to Source agreement" returns to the same place. The app's demo has no unit switch, so °F was checked with fake data ("Lisbon 5.1°F warmer").
- **UV and pollen while comparing:** both cities' UV lines, legend and chart sentence.
- **Rotation** with a custom range and comparison: both stay, and portrait shows the same place again.
- **Ending a comparison** ("None"): Difference and the second city go; TalkBack stays on "Compare with".
- **Offline while comparing:** Refresh keeps the data with the message and Try again; choosing another city says "Couldn't load Kyiv's readings." (the Difference tile reads "No shared readings in this period", as the website does); Refresh recovers once online.
- **TalkBack, Android 17:** the Difference tile and compared charts speak both cities; "Show all 12" leaves focus on the day that took its place; after OK in the date picker focus returns to the date field; "Back to Source agreement" returns focus to the day's button.
- **Keyboard, Android 8.0:** custom range (picker too), Apply, Compare with, a gap day, the marked row and "Back to" all work. TalkBack is not installed on that emulator.
- **Phase 1 again:** Welcome read in the same 49 steps; Jump to lands on Air quality, Period and source and Daily readings; History keeps its place after About and rotation.

### Defects

1. **Medium. TalkBack lands on the wrong row.** With the table on page 1, activating a large-gap day that is near the end of page 2 (so it can't scroll to the top) turns the page, opens and marks the row, but TalkBack focus goes to the first visible row. 5 of 5 tries (Nov 3, four times, and Nov 1: "Nov 9" was read instead). With the table already on page 2, or a row that can reach the top (Nov 13), it lands correctly. The UI test passes because it runs without TalkBack.
   Steps: Android 17, TalkBack on, demo, Dallas, Custom range from Nov 1, open Source agreement, double-tap "Nov 3, 3.8°C".
2. **Low. "Back to …" is last in TalkBack's order.** From the marked row it takes a swipe through the rest of the page (14 from Nov 3, about 27 Tab presses on a 28-day page). Touching the button at the bottom of the screen, or system Back, is quick.
3. **Low, as in phase 1.** Android 8.0 with a keyboard: a focused gap button at the bottom of the screen sits behind the navigation bar, also after "Back to Source agreement".

Cosmetic: large-gap diamonds on neighbouring dates overlap and look like a row of arrowheads.

### Not verified

- TalkBack on Android 8.0; Android 9 to 16; Android 17 with three-button navigation; a physical phone or keyboard.
- Signed in with a real account, including comparing its cities.
- "Show all" and °F against real data (the demo has at most 10 large-gap days).
- Pollen while comparing (no counts in December).

## Owner's phone check, phase 2: PENDING

After phase 1's check. Install the new APK over the old one.

- [ ] It updates without uninstalling, and you are still signed in.
- [ ] A custom range shows the same numbers as the website.
- [ ] Comparing two of your cities shows the same Difference as the website.
- [ ] Tapping a day under "Days over 3°C" (or 5.4°F) opens that row, and "Back to …" returns.
- [ ] Turning the phone keeps the range and the comparison.
- [ ] With TalkBack, the new controls can be used.
