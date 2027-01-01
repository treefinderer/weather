# QA 0031: Android app, postcard from a past day

**Result: PASS (round 2).** The TalkBack defect from round 1 is fixed. Criterion 12 (the owner's phone) was confirmed on 2027-01-01.

- Date: 2026-12-31. Commit tested: `c5a51a8`. Round 1 (`07541db`, app code `bd88872`) failed.
- Devices: emulators, Android 17, 12 and 8.0 (round 2: 17 and 8.0). Demo mode and fakes only; no account, no write to the live project.
- `tests/run.sh`: `RESULT: PASS 4698/4698`
- `testDebugUnitTest lintDebug assembleDebug --rerun-tasks`: BUILD SUCCESSFUL, unit 285/285, lint 0 errors and 8 warnings.
- APK `weather-insights-postcards.apk` (sha256 `21eedbe691901657c099ab4c35d7465a9a8c01d6e25a1d473c26eb9a6b470692`): same 187 entries as a fresh build; certificate SHA-256 `37ff0d67...2ea915`; only `INTERNET`; installs over the stage 6 APK on Android 17 and keeps the chosen sections.

| Connected tests | Round 2 (`c5a51a8`) | Round 1 (`07541db`) |
|---|---|---|
| Android 17 | 167 of 167 passed | 166 of 166 passed |
| Android 12 | not rerun | 165 passed, 1 failed (`anAlertIsAdded`) |
| Android 8.0 | `WeatherAppTest` and `PostcardAppTest`: 92 passed, 7 skipped | 159 passed, 7 skipped (full suite) |

The developer also ran the full suite (167) on `c5a51a8`: Android 17 and 12 passed; on 8.0 two known `EmailChatAppTest` flakes, then 6 clean reruns of that class.

## Round 2: TalkBack on Android 17

Real TalkBack, final APK, driven by touches from the emulator console and judged by the focus outline.

| Step | Focus ended where it should |
|---|---|
| Back from the postcard, system Back | 5 of 5, on "Make a postcard" |
| Back from the postcard, on-screen Back | 5 of 5 |
| Cancel in the file screen | 4 of 4, on "Save image" (and once after a real save) |
| Close the share sheet | 4 of 4, on "Share…" |
| Back from another city's table | 48 of 48, on the button that opened it |
| Into another city's table | 44 of 44 on the marked row in the last three runs; see below |
| Story line to the marked table row, and back | 4 of 4 and 4 of 4 |
| Swipe on 0 to 0.7 s after Back | 4 of 4 end on "Make a postcard" |
| Swipe on 1.0 to 2.2 s after Back | 4 of 4 move on and stay there |

Without TalkBack, Back returned to the same place with the button focused, 4 of 4 (3 system, 1 on-screen).

**The fix also covers the return from another city's table.** On the pre-fix app (`bd88872`) that return lost TalkBack focus in 10 of 44 tries.

**Unexplained, low.** Early in round 2, going into another city's table left TalkBack on the Back arrow in 10 of 16 tries (one long session, a Dec 29 card). It did not recur in 44 later tries on the same APK, including late-December cards. The pre-fix app did it once in 44 tries. The cause is not known.

## Review of `c5a51a8`

No blocking finding. The wait ends after 2 s at most. With no screen reader there is one move, as before.

- **Low, by reading only.** "Any key or touch ends it" does not cover TalkBack's own gestures, which the app gets as neither. For the postcard button nothing watches the reader once the move has started, so a swipe in the 300 ms after it could be taken back. Not seen in the swipe tries.

## Criteria

| # | Result | How it was checked |
|---|---|---|
| 1 Builds and rules | Pass | Runs above. The diff from `origin/main` touches only `android/`, `docs/`, `tests/`, `CLAUDE.md`; no new library. |
| 2 Same text | Pass | `ParityTest.postcards` and the web suite, on the fixture's `postcard` part. |
| 3 Right day | Pass | UI test (step, date, picture) and `HistoryViewModelTest` (a later refresh and unit change). |
| 4 The image | Pass | `PostcardArtist` tests, the colour test against `style.css`, and a saved card on 17, 12 and 8.0 (1200 x 1600). The Android 17 card's text matched the live website demo's. |
| 5 Fallback | Pass | UI tests: no picture, no address, failed load, 10 s wait, and (new) a corrupt file through the real picture store. |
| 6 Your line | Pass | UI test (limit, turns, saved state, files); new: light/dark change, and no request holds the line. |
| 7 Save | Pass | UI and `PostcardFiles` tests. By hand on Android 17: real file screen, overwrite with "Replace", cancel leaves nothing. |
| 8 Share | Pass | Tests with a second app; by hand the share sheet opens with the picture. Nothing was sent. |
| 9 Clean-up | Pass | Tests (sign-out included). By hand on 17: kept after the sheet and Home; gone after Exit demo and a fresh open. |
| 10 Interruptions | Pass | Tests, including (new) a file chosen after Android closed the app. By hand on 17, demo: the process was killed under the file screen; after SAVE the app opened on Welcome (the demo is not restored) and no file was left. |
| 11 Access | Pass | Made, saved and shared on 17, 12 and 8.0. 320dp at 200% (upright, turned, keyboard open): nothing cut off. TalkBack on 17: reading order, and focus after Back, the file screen and the share sheet. Keyboard: UI test. |
| 12 Owner's phone check | Confirmed 2027-01-01 | The owner installed the APK on their phone and answered "It works, merge it". They did not report on the items one by one. |

The demo's other screens (cities, History, pictures, Live view, story, game) still work on Android 17.

## Fixed defect

**Medium, found in round 1, fixed in `c5a51a8`. TalkBack focus was lost on the way back from a postcard**, landing on History's Back arrow (4 of 4 on `bd88872` and on `ab183f5`). The postcard's screen hid the button from TalkBack while it faded out, for longer than the app retried. Now 10 of 10 return to the button.

## Flaky tests (`EmailChatAppTest`, Android 8.0, whole class)

| Test | This branch | `5f62145` (before postcards) |
|---|---|---|
| `unsavedValuesSurviveTurningAndTheScreensOnTop` | 6 of 30 | 5 of 40 |
| `anAlertIsAdded` | 0 of 30, but see below | 2 of 40 |
| `aQuestionIsAskedAndAnswered` | 1 of 30 (0 of 30 alone) | 1 of 40 (0 of 30 alone) |

**The 0 of 30 is not the whole picture.** `anAlertIsAdded` has also failed on this branch outside these runs: on Android 12 (round 1's full suite) and on Android 8.0 (the developer's full run on `c5a51a8`), with the same empty Max field as on `5f62145`.

All three happen on the old code too, so the branch did not introduce them. 20 of the branch's 30 runs and 30 of the old code's 40 had one extra check before the turn in `anAlertIsAdded` (scratch copy, not committed).

**`anAlertIsAdded`: test timing or lost text is not settled.** The failures on both branches read `(4,5, )`: the Max field was empty after turning. It did not recur once the extra check was added, and two probes that typed and then turned, at once and after 1.5 s, kept the text in 25 runs each. No sign that a user would meet it, but that is not proven.

## Not verified

- The owner's phone (criterion 12), and a signed-in real account.
- TalkBack on Android 12 and 8.0, on a phone, and what TalkBack says aloud.
- A jump from a story line to the chart: the app's story lines go to the table.
- Android 9 to 11 and 13 to 16.
- By hand: a hardware keyboard, sign-out, the failure messages, dark screens, and the PNG with the longest city names and wide system fonts.
- A kept signed-in session across the update from the stage 6 APK.
