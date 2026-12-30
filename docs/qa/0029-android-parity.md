# QA 0029: Android app, everything the website has

## Phase 1: all the weather data, and the Welcome page

**Result: FAIL.** Criteria 1, 3 and 5 pass. The TalkBack pass (design brief, section 11) found two accessibility defects. Criterion 4 (owner's phone check) is pending.

- Date: 2026-12-30. Commit tested: `deb7398` app code (`bb34d7b` after it changes only `CLAUDE.md` and spec 0013), plus the unit test committed with this report.
- Devices: emulators, Android 17 (1080x2400) and Android 8.0. Demo mode, fakes and mocks only; no real account, no sign-in sent to the live project.
- `tests/run.sh`: `RESULT: PASS 4080/4080`
- `testDebugUnitTest lintDebug assembleDebug --rerun-tasks`: BUILD SUCCESSFUL, unit 99/99, lint 0 errors and 6 warnings.
- `connectedDebugAndroidTest`: 31/31 on Android 17 and 31/31 on Android 8.0.

### Criteria

| # | Result | How it was checked |
|---|---|---|
| 1 Build and parity rows | Pass | Runs above, web group "Android parity" and `ParityTest`. |
| 2 UI tests and look | Fail (TalkBack) | UI tests pass on both versions. Manual: light, dark, landscape, greyscale, 320dp at 200%. |
| 3 Safe APK | Pass | Only `INTERNET`; one JWT, role `anon`; `sb_secret_` and `sb_publishable_` appear only as library prefixes; backup and cleartext off; minSdk 26. The diff from `origin/main` touches only `android/`, `docs/`, `tests/`, `CLAUDE.md`. |
| 4 Owner's phone check | **Pending** | See the end. |
| 5 Same numbers in the demo | Pass | See below. A failed optional read is covered by unit and UI tests (mocked). |
| Welcome routes | Pass | Back on Sign in and on Welcome, Sign in, demo and exit, About, both "Get started" website links. |

### Manual checks

- **Demo beside the website, same time:** the four demo cards match, including PM2.5 and each source's day and night readings under "Show details". History for an inland city (Houston) and a coastal one (Gold Coast): daylight, sunshine, air quality, UV, rain, wind, humidity and sea numbers and chart sentences match; the inland city has no sea section. Table AQI and PM2.5 match.
- **Update over version one** (`a6dde04`): installs without uninstalling and opens on both Android versions. A session stored by version one (made-up tokens, network off) still opens Your cities after the update; a new unit test reads version one's stored text.
- **TalkBack:** History is read in order, sections say their state, the chart speaks its sentence and offers Next date and Previous date. Welcome and Jump to have the defects below.
- **Keyboard only:** Welcome, demo, city card, History, section open and close, chart arrows, Jump to and back all work with a visible focus ring.
- **Greyscale:** day (solid, circles) and night (dashed, squares) stay apart on every two-line chart seen; sea uses hollow markers.
- **12 months, all sections open, made-up full year:** scrolling median frame 16ms, 99th percentile 34ms on the first pass and 24ms on the second. No visible stutter noted.
- **Offline in History:** Refresh keeps the data and shows the message with Try again; a new period shows the message; Try again recovers once online.
- **Rotation:** sections stay open and returning to portrait restores the place. **Process death in the demo:** reopens on Welcome.
- **320dp at 200%:** Welcome, cards, History, Jump to and Sign in: nothing clipped or scrolling sideways.
- **Android 8.0:** Welcome, demo, cards with details, History, Jump to look right.

### Defects

1. **Medium. TalkBack skips Welcome text.** Swiping right, after the badge "On the website for now" of "Your cities", TalkBack goes from picture to picture: the label, heading, text and credit of "Twice a day", "History" and "From above" are not read. Right after opening, one swipe from the first picture also skips the hero title and its buttons. Exploring by touch and swiping left reach them.
   Steps: turn TalkBack on, open the app signed out, touch "Weather Insights" in the top bar, swipe right repeatedly.
   A trial in a scratch copy, not on this branch: `semantics(mergeDescendants = true)` on the picture's box in `WelcomeScreen.kt` made the next 15 swipes stop on every item in order.
2. **Medium. Jump to leaves TalkBack on Back.** The page scrolls to the chosen section, but TalkBack focus lands on the Back button, not the section's header (design brief, section 3). Keyboard focus does land on the header, which is what the UI test checks. 4 of 4 tries.
   Steps: TalkBack on, demo, a city's History, activate "Jump to", activate "Air quality".

Low, not blocking: rotating History keeps the scroll offset in pixels, so landscape shows a different section until rotated back.

### Not verified

- Pollen in the live demo (no counts in December); covered by the shared fixture.
- Snow, polar day and night, and 1 to 3 recorded days by eye; covered by fixture and unit tests.
- Process death while signed in; a physical keyboard or phone; Android 9 to 16.
- Real sign-in, a real account's data and unit, real refresh-token rejection.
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
