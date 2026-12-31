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
| 4 Owner's phone check | Confirmed 2026-12-30 | See the end. |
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

## Phase 2: ranges and comparing

**Result: PASS (round 2).** The TalkBack defect from round 1 is fixed. Only low and cosmetic points remain.

- Date: 2026-12-30. Commit tested: `ee84cf0`. Round 1 (`d2fd367`) failed.
- Devices: emulators, Android 17 (1080x2400) and Android 8.0. Live demo, fakes and mocks only; no account, nothing made up sent to the live project.
- `tests/run.sh`: `RESULT: PASS 4242/4242`
- `testDebugUnitTest lintDebug assembleDebug --rerun-tasks`: BUILD SUCCESSFUL, unit 133/133, lint 0 errors and 6 warnings.
- `connectedDebugAndroidTest`: 46/46 on Android 17 and 46/46 on Android 8.0.
- APK sha256: `c28abd670ba243ef66444f6d28a8a1012434bc0c8185f67418a8fae4875ba1de` (debug). Installs over phase 1's final build without uninstalling on both.

### Round 2 checks

- **Jump to a day with TalkBack (fixed):** live demo, 36 jumps to another table page, 12 each near its end, middle and top. All landed on the marked row, and all 36 "Back to" returned to the day's button. A swipe half a second after landing (5 rounds) stayed on "Back to"; with no swipe for 5 seconds (1 round) focus did not move. Twice TalkBack read a table line before settling on the day's button.
- **"Back to …":** with TalkBack it is under the marked row's date, one button only, and the next swipe reaches it; also after rotation, at 320dp with 200% font, and when TalkBack is switched on while it shows. With TalkBack off it is pinned at the bottom.
- **Keyboard, Android 8.0:** a full Tab cycle of History (90 days), the day buttons, the marked row, "Back to" and the button returned to: nothing focused is behind the navigation bar.
- **Diamonds:** light, dark and greyscale read well on demo data. 30 days of neighbouring large gaps are separate.
- **Phase 1 again:** Jump to with TalkBack (Air quality, Period and source, Daily readings, twice each); History keeps its place after About, app switch and rotation; landscape lays out and scrolls.

### Open points

1. **Low (known).** Welcome, Android 8.0 with a keyboard: focused links and buttons further down sit behind the navigation bar (confirmed). Steps: signed out, press Tab about 5 times.
2. **Low, as in phase 1.** One invisible Tab stop in History on Android 8.0.
3. **Cosmetic.** Eleven large-gap days in a row (made-up data) still look like arrowheads over 90 days, and like one diamond over 12 months. The buttons list each day.
4. **Known, not tested.** Two jumps within 300ms may pull focus back and forth; many diamonds may draw slowly over 12 months. History's place can drift after a font-size or screen-size change.

### Checked in round 1 (not repeated unless listed above)

- **Criterion 6, live demo beside the website** (Dallas compared with Gold Coast, Nov 1 to Dec 28): tiles, Difference, row key numbers, source agreement and its 9 days, daylight, and the Dec 28 and Nov 3 table rows match. Nov 3 opens and is marked on page 2; "Back to Source agreement" returns to the same place. The app's demo has no unit switch, so °F was checked with fake data ("Lisbon 5.1°F warmer").
- **UV and pollen while comparing:** both cities' UV lines, legend and chart sentence.
- **Rotation** with a custom range and comparison: both stay, and portrait shows the same place again.
- **Ending a comparison** ("None"): Difference and the second city go; TalkBack stays on "Compare with".
- **Offline while comparing:** Refresh keeps the data with the message and Try again; choosing another city says "Couldn't load Kyiv's readings." (the Difference tile reads "No shared readings in this period", as the website does); Refresh recovers once online.
- **TalkBack, Android 17:** the Difference tile and compared charts speak both cities; "Show all 12" leaves focus on the day that took its place; after OK in the date picker focus returns to the date field; "Back to Source agreement" returns focus to the day's button.
- **Keyboard, Android 8.0:** custom range (picker too), Apply, Compare with, a gap day, the marked row and "Back to" all work. TalkBack is not installed on that emulator.
- Welcome was read by TalkBack in the same 49 steps as in phase 1.

### Not verified

- TalkBack on Android 8.0; Android 9 to 16; Android 17 with three-button navigation; a physical phone or keyboard.
- Signed in with a real account, including comparing its cities.
- "Show all" and °F against real data (the demo has at most 10 large-gap days).
- Pollen while comparing (no counts in December).

## Owner's phone check, phase 2: confirmed 2026-12-30

The owner answered "It works, merge it" to the list below and did not report on each item separately.

After phase 1's check. Install the new APK over the old one.

- It updates without uninstalling, and you are still signed in.
- A custom range shows the same numbers as the website.
- Comparing two of your cities shows the same Difference as the website.
- Tapping a day under "Days over 3°C" (or 5.4°F) opens that row, and "Back to …" returns.
- Turning the phone keeps the range and the comparison.
- With TalkBack, the new controls can be used.

## Phase 3: story, good days and the game

**Result: PASS**, and the owner's phone check is confirmed.

- Date: 2026-12-30. App code tested: `eb8f0fe` (the later `f40c06f` changes only `CLAUDE.md`). Emulators, Android 17 and 8.0; live demo, fakes and mocks only.
- `tests/run.sh`: `RESULT: PASS 4367/4367`. Unit 165/165, lint 0 errors and 6 warnings, connected 55/55 on each Android version.
- APK sha256 `0dbdf4197a8df2eb46256a7c820b305fbeadf84faab11021c3ebe663655304af`; installs over phase 2's final build without uninstalling on both.
- Criterion 7, live demo (Gold Coast, 90 days, MET Norway) beside the website: the three weekly stories and the "not enough readings" week match; good days match date for date (washing line 7, starry night 12, run 0). A full 10-card round ends in "Round over: 4 of 10 right"; activity and best score are still there after a force stop.
- Game: a double tap on an answer and on Next counts once. The round survives Refresh, app switch, rotation and a change of compared city; a new source deals again; a new period goes back to Play. Offline, Play says why and works once back online. Another city's table opened twice, then system Back, returns to the round each time and then to the cities. Leaving the demo drops the round and keeps the best score.
- Good days: tap and drag on the strip pick the nearest good day; a vertical swipe from the strip scrolls the page; Left, Right, Home, End and Enter work on the arrows. With no good day there are no arrows; with no readings, only the message.
- Story and the 365-day strip lay out correctly in landscape.
- Android 8.0: keyboard reaches story, activities, arrows, game and Welcome with nothing focused under the navigation bar; Back from another city's table returns focus to its button; the three sections are readable at 2x text.
- Phase 2 again: TalkBack jump from Source agreement (6 gap days, land, "Back to Source agreement", Back), Jump to with TalkBack, and the place is kept after About, rotation and app switch.
- No new tests added: no gap found that the suites should cover.
- No new phase 3 defects. Low, cosmetic, known: the game row is spoken "Which city was it?. Guess ...".
- Low, not phase 3: on Android 8.0 the Welcome page has one Tab stop with no visible focus (the whole window) between "About" and the top "Sign in".
- Not verified: TalkBack on the three new sections (the developer's pass), a 365-day strip with good days in it, a real phone.

### Owner's phone check, phase 3: confirmed 2026-12-31

The owner checked the build that has phases 3 and 4 together, answered "Both work, merge", and did not report on each item separately.

1. Demo, any city: read "Week in a story" and step back a week; "Show ... in the table" opens that day.
2. Good days: drag along the squares while the page scrolls; pick an activity.
3. Play a whole round; open a city's table from a card and press Back.
4. Close the app fully and open it: activity and best score are the same.

## Phase 4: cities and account

**Result: PASS**, and the owner's phone check is confirmed.

- Date: 2026-12-30. App code tested: `5e32a19`. Emulators, Android 17 and 8.0. Writes and account forms ran only against fakes and the mock engine, or offline with made-up values; nothing was sent to the live project.
- `tests/run.sh`: `RESULT: PASS 4411/4411`. Unit 220/220 (222 with the two tests added here), lint 0 errors and 6 warnings, connected 81/81 on each Android version.
- APK sha256 `86f10b58ff6d1dbe2b1b9c464203508be44efb02fcd23322f01942875c7eae6c`; installs over phase 3's build without uninstalling on both.
- Criteria 8 and 9: the tests prove them. Request methods, addresses, bodies and the redirect match `auth.js` and `cities.js` (without supabase-js's empty PKCE fields); a double call sends one; Remove asks first; a lost reply is checked before anything is sent again; a wrong current password keeps the session.
- Added to `AccountTasksTest`: add, remove and unit on their way together; a check that finds nothing changed frees the next try.
- Bad luck (fakes): an added city arrives after leaving the screen, rotation and app switch; a city removed while its History opens says it is no longer in the list; sign-out during a unit save shows no late message and the next sign-in starts clean.
- Demo (live, read-only): only °C/°F; no search, Remove, Settings or passwords, also after rotation and Back; °F is gone after leaving and entering again.
- Passwords: masked by default; none in logcat during sign-in and sign-up offline; not restored after the process was killed.
- City search: two live requests; all results have the fields both apps need, and the parsing rules match the website's.
- TalkBack: search, adding and Remove are spoken, with focus going to the next card. Welcome's new buttons, both "Sign in" buttons and, briefly, phases 1 to 3 in the demo work.
- Low: a password shown with "Show password" stays visible in the recent-apps preview.
- Known, as before: the hidden Tab stop on Android 8.0; TalkBack says "Password changed." twice.
- Not verified: anything against the live project (that is the phone check), real emails and their links, killing the app during a write on a device, a real phone.

### Owner's phone check, phase 4: confirmed 2026-12-31

The owner checked the build that has phases 3 and 4 together, answered "Both work, merge", and did not report on each item separately, including the optional ones.

Do these in order. Stop if anything looks wrong.

1. Search for a city you don't need and add it. Check that it appears on the website.
2. Remove that same city (the app asks first). Check the website again. Removing a city also deletes its range alerts, so don't use one of your own.
3. Settings: change °C/°F, check the website after a reload, and change it back.
4. Sign out and sign in again.
5. Optional: "Forgot password?" sends the reset email; its link opens the website.
6. Optional and last: change the password. Other browsers are signed out; sign in there with the new one.

## Phase 5: pictures and webcam

**Result: PASS** on the final build (round 2, at the end of this section). Round 1 failed.

### Round 1: FAIL

One Medium defect (a tap couldn't pick a night point while comparing) and two Low items.

- Date: 2026-12-31. App commit: `3a640f8` (8c03948, on top of it, changes only `CLAUDE.md`).
- APK tested: `weather-insights-stage5.apk`, sha256 `44a7e2c55d1da25c92628c1e26e0d2b63f18ce8f5bd08d8e1774047bef837f1e`. A build of `3a640f8` has the same contents (all 185 entries; only the signature differs).
- `tests/run.sh`: `RESULT: PASS 4567/4567`.
- `testDebugUnitTest lintDebug assembleDebug`: 243 unit tests, 0 failures, 0 skipped; lint 0 errors, 8 warnings.
- Connected tests:

| Device | WebView | Result |
|---|---|---|
| Android 17 | 145 | 99/99, 0 skipped. The new night-tap test, run afterwards, fails |
| Android 12 (API 31) | 91.0.4472.114 | 99/99, 0 skipped, so the player tests run. Run before the night-tap test was added |
| Android 8.0 (API 26) | none | 100 run: 94 passed, 5 player tests skipped, 1 failed (night tap) |

Tests added to `WeatherAppTest.kt`:

- `aPageThatPostsItselfAwayHasFailed` now also checks that `history.pushState` and a `#hash` change keep the player playing (passes on Android 12 and 17).
- `aNightPointIsPickedWhileComparing` **fails on this commit, on purpose**: it reproduces the defect below.

#### Defects (round 1)

**Medium: while comparing, night points can't be picked by touch** (criterion 10; design section 8, "a tap picks the nearest point, day or night").

1. Explore the demo, open Houston's History and compare with Dallas.
2. Tap any point in the "Night (12am)" plot.
3. A Day step is selected (tapping Night Dec 31 selects Day Dec 30).

Older, Newer and the keyboard still reach nights, and the ring then shows in the night plot. Cause: `pointAt` in `ui/WeatherChart.kt` searches only `places.first()`, the Day plot.

**Low: a shown password can be read in recent apps on Android 12 and 17** when Recents is opened straight from the password screen: the live tile shows it. Opened from the home screen, the tile is blank. Android 8.0 is blank both ways. `FLAG_SECURE` is set, and screenshots work again after leaving the screen. Seen on sign-up.

**Note:** after "Exit demo" the satellite pictures are deleted, but the WebView's own HTTP cache still holds files of the Windy player.

#### Checked (round 1)

- Criteria 1-3: only the INTERNET permission; the only key is the anon key; against `origin/main`, only `android/`, `docs/`, `tests/` and `CLAUDE.md` differ.
- Criterion 10, live demo: default step, caption, spoken description and end states match the live website (Houston and Gold Coast, several periods). Older/Newer, table row, "Show picture" and its way back, and single-city chart taps keep chart, table and picture together. Source, unit and compared city keep the step; a new period returns to the default. A quick city switch showed only the new city's picture. A date with only a picture isn't in the demo: UI test only.
- Picture cache: empty after sign-out (made-up session, offline) and after leaving the demo, read from the app's files. A demo process killed and reopened had no pictures.
- Criterion 11: no windy.com traffic before "Live view" (captured on Android 17). Real cameras played on Android 12; the player also loaded on Android 17. The player's fullscreen button does nothing. One player at a time; it stayed open through Home, rotation and a visit to the browser. The windy.com link opens the browser. Kyiv shows "No webcam nearby". Android 8.0 shows "Picture unavailable" and keeps the links. Hide, card collapse, sign-out and failed pages: UI tests.
- Offline: a picture not yet cached shows "Picture unavailable" and loads after stepping away and back once online, as on the website. An offline Refresh keeps picture and data. Rotating the viewer keeps the step. Old signed addresses, refresh and late replies: unit tests with fakes.
- TalkBack, Android 17: picture description, caption, Older/Newer announcements, focus at the ends, the selected row, "Show picture" and back, "Live view" and the player all read correctly.
- Screenshots in light, dark, and 320dp at 200% font, including the selected row in the 200% table: no clipping or sideways scroll seen.
- Installs over the phase 4 APK and opens on Android 8.0, 12 and 17.
- Phases 1-4: covered by the suites above and by browsing the demo.

**One slip while testing:** on Android 8.0, the first install-over-phase-4 run held the made-up session while the emulator was still online (turning Wi-Fi off had been refused). The app ended on the Welcome page, so it had probably sent the made-up token to the live project and had it rejected. No real credential was involved. The app data was cleared and the run repeated offline, confirmed by ping.

#### Not verified (round 1)

- Signed-in pictures from the live project (signing, Storage rules).
- A real phone. TalkBack on Android 8.0 and 12, and its wording for an open live view's button.
- Android 9-11 and 13-16.
- By hand: going offline in the middle of a picture load, Refresh during a load, and whether the player pauses in the background.

### Round 2: PASS

- Date: 2026-12-31. Commit: `46aefdb`.
- APK: `weather-insights-stage5.apk`, sha256 `f3929de304f9e97d92cdc4c32715d29b95b3961f1d6f40e4bbad53115964e174`. A build of `46aefdb` has the same contents (185 entries).
- Run again here: `tests/run.sh` `RESULT: PASS 4567/4567`; unit tests 244, 0 failures, 0 skipped.
- Connected tests, run by the developer and not repeated: 103/103 on Android 17 and 12; on Android 8.0, 97 passed and 6 skipped.

Round 1 defects:

| Defect | Now |
|---|---|
| Medium: night points while comparing | Fixed |
| Low: shown password in recent apps | Fixed on Android 17 and 12 |
| Note: the player's files stay | Fixed. On Android 17, three index files keep the player's address until the next start, as the spec now says |

Checked by hand:

- Night points, Houston with Dallas (Android 17): taps in both plots, on the "Night (12am)" label, either side of the gap between plots and at the edges. Readout, ring, section header, picture and table row agree. The same without comparing. The wind and air quality charts pick the right date.
- Shown password (Android 17 and 12, offline, made-up values), both fields on Create account and Change password: hidden in recent apps opened by button and by gesture, and after Home, another app and the notification shade. The keyboard doesn't hide it, what was typed stays, and screenshots work again. Opened from the home screen, the tile is blank.
- Player's files: Android 12 has none naming Windy right after leaving the demo. Android 17 has the three index files, gone after a restart. A kill with the player open is cleared at the next start. Live view plays after a restart and, on Android 12, again in the same process after the files were cleared; pictures load on a second visit. Sign-out (made-up session, offline, planted files) empties the WebView folders and the picture cache.
- Live view in the background (Android 17): the player's timers and clock stop, and resume on return.
- Offline in the middle of a picture load: "Picture unavailable"; it loads after stepping away and back once online.
- Refresh during a load, on a throttled link: the step stays. A load that times out shows "Picture unavailable" with or without Refresh, and an online Refresh brings the picture back.
- Installs over the phase 4 APK on Android 17 and 12. Rotation keeps the viewer's step and an open live view. No crash.

Not verified:

- Signed-in pictures on the live project, including sign-out after using the player: offline, sign-out could only be tried with planted files.
- A real phone. The password and file fixes on Android 8.0 by hand (developer's suite only). Android 9-11 and 13-16.
- TalkBack on the final build.

### Owner's phone check, phase 5: confirmed 2026-12-31

The owner checked the final build, answered "It works, merge it", and did not report on each item separately.

1. Install the APK over the one on the phone and sign in.
2. Open a city card's details: the satellite picture shows.
3. Open History and compare two cities. Tap a point in the Night plot: the ring, the picture and the table row show that night.
4. Older, Newer, a table row and "Show picture" keep the same date.
5. Tap "Live view": the camera plays. Switch to another app and back, then "Hide live view".
6. Optional: under Change password, show a new password with the eye and open recent apps: it shows as dots. Leave without saving.
7. Sign out: the Welcome page shows. Sign in again: the pictures load and "Live view" plays.

## Phase 6: email settings and chat

**Result: PASS**, 2026-12-31. Commit tested: `0a727b8` (app code `7818509`). APK `weather-insights-stage6.apk`, sha256 `62ff304b1bb76df04b2b2b4436e666e0211e856e26b02aa12581c3aedfee9875`; a build of the tip is byte-identical. No blocking or medium defects. Criterion 4 (owner's phone) is pending.

Email settings, alerts and chat were tested with fakes and mocks only, or with the emulator offline (ping checked). Live: the read-only demo, with chat never opened while online.

### Criteria

| Check | Result |
|---|---|
| 1 | PASS. `testDebugUnitTest` 279/279 (run again), `lintDebug` 0 errors, 8 warnings, `assembleDebug` exit 0. `tests/run.sh`: `RESULT: PASS 4668/4668`, both checking the `phase6` fixture rows |
| 2, Android 17 | PASS. Full connected suite 123/123; then `EmailChatAppTest` 21/21 with the two new tests |
| 2, Android 12 and 8.0 | `EmailChatAppTest` 21/21 on each. Full suite not repeated: the developer's 123/123 (12) and 117 passed, 6 player tests skipped (8.0) are on the same app code |
| 3 | PASS. `INTERNET` only; the only key in the APK is the anon key; no website, `supabase/` or workflow file differs from `origin/main` |
| 12 [mocked] | PASS. The fixture holds the website's own calls for saving, adding (°C, km/h, mm and °F, mph, in) and deleting, and the app's method, address, headers and body are checked against it. `unsub_id` is never read or sent. Delete asks first, a double tap sends one, lost replies are checked and never resent (also a rounded reply), 20 limit, anything but `true` from `notify_allowed` |
| Chat [mocked] | PASS. Signed in and out, thinking, reply, limit, busy, unavailable, 30 s, 500 characters, last 10 turns, one request per question, cleared at sign-in, sign-out and session end, late reply dropped. After a question in the real app (offline) its words were not in logcat (except the test's own typing command), app files or recents, and were gone after the process was killed |

Added to `EmailChatAppTest`: an account with no cities, and a demo entered from Sign in that stays without Settings and chat after turning and Back.

### Manual checks (Android 17)

- **TalkBack:** email settings read in order; Delete asks, says "Deleting…" and moves to the next alert's button; alert errors are spoken with their field; chat announces "Thinking…" and the reply, with "You:" and "Assistant:". Sign-up's errors still read.
- **Back and app switch:** unsaved values stay after switching apps; both edge gestures ask "Leave without saving?"; Stay and Leave work.
- **Timezones:** US/Pacific, Asia/Kolkata and Etc/GMT-5 phones; Europe/Oslo stays selected.
- **Layout:** dark at 320dp / 200% (settings, alert form with errors, chat with keyboard), dark at 360dp, light landscape (settings, alert form and chat with keyboard). Matches the brief.
- **Welcome:** text above its picture on a phone, side by side when wide; the Email badge is the website's; no "On the website for now".
- **Demo:** no Settings or chat in the More menu, also turned.
- **Over phase 5's APK:** installs (same signing certificate) and open History sections are kept. Kept sign-in was not tried (no account); session storage did not change in this phase.

### Open points (none blocking)

- **Low: alert fields on a turned phone.** With the keyboard up only the focused field shows, its label half cut off. It can be used: the typed value shows, Next goes to Max, Done adds, and errors show when the keyboard closes.
- **Low: chat on a turned phone.** With the keyboard up only the last line or two of a reply shows. Hiding the keyboard shows all of it.
- **Low: TalkBack from "Save notifications".** The developer saw the next swipe go to "Back" when Range alerts was off screen. Not reproduced: 6 tries by touch (3 at 360dp, 3 at 320dp / 200%) and 3 swipe walks all reached "Range alerts". If it happens, swiping on still reaches the alerts, as do touch and two-finger scrolling.
- **Cosmetic:** TalkBack reads a field error as "Enter a number.." and can say the message twice.
- **Cosmetic:** a phone on a zone without an offered name, with another zone saved, shows no "isn't this device's timezone" line; the website does. Noted in the spec.

### Not verified

- A real account, server, email or chat reply; a physical phone.
- TalkBack and screenshots on Android 12 and 8.0; a hardware keyboard.

## Owner's phone check, phase 6: confirmed 2026-12-31

The owner was sent a shorter version of this list, answered "It works, merge it", and did not report on each item separately.

The first time this phase touches the live account. In this order:

1. Install over phase 5: you are still signed in.
2. Welcome (signed out, or compare later): each picture is under its text.
3. Settings, then Email notifications: the switch, send time, timezone, digests, cities and alerts match the website. Change nothing yet. If it says notifications aren't available for your account, compare with the website and skip to step 7.
4. Change one thing (for example the send time), Save, see it on the website, then put it back and Save again. Write down the old value first.
5. Add a test alert that can never fire: Temperature, outside the range, Min -90, Max 60 (°C) or -130 and 140 (°F). See it on the website. (If emails are switched off, switch on for this step, and off again afterwards.)
6. Delete that alert: the app asks first, and the website no longer shows it after a reload.
7. More, then Ask Weather Insights: the number of questions left matches the website. Asking one question uses 1 of the day's 5, shared with the website.
8. Demo (after signing out, or skip): no Settings and no chat.
