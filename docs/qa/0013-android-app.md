# QA 0013: Android app, first slice

**Result: PASS** for criteria 1 to 11. Criterion 12: the owner confirmed on their phone on 2026-12-30.

- Date: 2026-12-30. Commit tested: `2a688ca`, plus the two test-only changes committed with this report.
- Device: emulator, Android 17 (API 37), 1080x2400. Demo mode, fake data and mocks only; no real account.
- `tests/run.sh`: `RESULT: PASS 2508/2508`
- `./gradlew testDebugUnitTest lintDebug assembleDebug connectedDebugAndroidTest --rerun-tasks`: BUILD SUCCESSFUL. Unit 64/64, UI 16/16, lint 0 errors and 5 warnings (newer library versions available).

## Criteria

| # | Result | How it was checked |
|---|---|---|
| 1 Build | Pass | Gradle run above; `app-debug.apk` produced. |
| 2 Website unchanged | Pass before release | Diff against `origin/main` touches only `android/`, `docs/`, `tests/`, `CLAUDE.md`; `tests/run.sh` passes. The live 200 and 404 checks belong to the release. |
| 3 Same numbers | Pass | Web group "Android parity (0013)" and `ParityTest` against the shared fixture. |
| 4 Safe contents | Pass | `SafeContentsTest`; on the APK: only `INTERNET`, one JWT (role `anon`), `allowBackup` and cleartext false, minSdk 26, no secret-key pattern found (the string `service_role` appears once, from a library; no key). |
| 5 Sign-in | Pass | Unit and UI tests, mocked. |
| 6 Session | Pass | Unit and UI tests, mocked. |
| 7 Queries | Pass | `SupabaseBackendTest`, mocked HTTP. |
| 8 Demo | Pass | Live demo, app beside website at the same time: four cities; for Houston the headline, 30-day tiles, chart summary and first five table dates match. `DemoRepositoryTest` shows only `demo` GETs. |
| 9 States | Pass | UI and ViewModel tests, fake data. |
| 10 Look | Pass | Manual, see below. |
| 11 Access and credits | Pass | UI tests; TalkBack sample below. |
| 12 Owner's phone check | **Pending** | See the last section. |

## Manual checks

- Dark at 360dp / 100%, and light and dark at 320dp / 200%: Sign in, Your cities, About, History. Stacked layout, nothing clipped or scrolling sideways; the top bar drops the wordmark at 200%, as the brief says. Landscape checked on the History table only.
- Greyscale copy of the chart at 30 and 90 days: day (solid, circles) and night (dashed, squares) can be told apart.
- 12 months with fake data: draws, gaps stay gaps, both lines distinct. Added as a UI test.
- System animations off: demo, History, menu, About and Back all work.
- TalkBack on: speaks Refresh, the period list, the sources ("Selected. Average. Radio button. 1 of 3"), the chart summary, the "Daily readings" heading, a row ("Expanded. Dec 30. Day (12pm) 13°C. Night (12am) 8°C. Button") and the demo error. Tiles and other rows were checked through the UI hierarchy.
- Rotation on History: city, 90 days, MET Norway, open rows and scroll position kept.
- Offline: Refresh keeps the data and shows the error with Try again; a new period shows the error; Try again recovers once online. Offline demo from Sign in shows its message.
- Force-stop and reopen in demo mode: opens on Sign in.
- Launcher icon: circle and rounded square uncropped; themed version shows the sun, line and dot.

## Observations (low, none blocking)

1. TalkBack reads the Period control, when it has keyboard focus, as "Editing. Last 30 days. Edit box. Period. Drop down list, read only". This is the stock Material read-only dropdown.
2. The launcher label shows as "Weather Insi..." under the icon on this emulator.
3. With TalkBack on and moving by the Tab key, its highlight once jumped to Back when the table scrolled, while keyboard focus stayed on the row. Not reproduced with swipes, which couldn't be injected; worth a look during the phone check.

## Not verified

- Android 8 to 16 (only API 37 was run).
- Real sign-in, a real account's session and unit, and real refresh-token rejection.
- TalkBack swipe navigation and touch exploration; a physical keyboard.
- The website's post-release 200 and 404 checks.

## Owner's phone check (criterion 12): confirmed 2026-12-30

Checked together with phase 1 of spec 0029. The owner answered "It works, merge it" to the list below and did not report on each item separately.

- Sign in with your own account.
- Same cities and unit as the website.
- History numbers match the website.
- Still signed in after force-closing the app.
- Each screen usable with TalkBack.
- Sign out works.
