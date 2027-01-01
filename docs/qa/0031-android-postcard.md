# QA 0031: Android app, postcard from a past day

**Result: FAIL.** One defect: with TalkBack, Back from the Postcard screen leaves the reader on History's Back arrow, not on "Make a postcard". Everything else that was checked passes. Criterion 12 (the owner's phone) is pending.

- Date: 2026-12-31. Commit tested: `07541db` (app code `bd88872`; `07541db` adds tests only).
- Devices: emulators, Android 17, 12 and 8.0. Demo mode and fakes only; no account, no write to the live project.
- `tests/run.sh`: `RESULT: PASS 4698/4698`
- `testDebugUnitTest lintDebug assembleDebug --rerun-tasks`: BUILD SUCCESSFUL, unit 285/285, lint 0 errors and 8 warnings.
- Connected suite, 166 tests: Android 17: 166 passed. Android 12: 165 passed, 1 failed (`anAlertIsAdded`, see Flaky tests; the class passed 21/21 on a rerun). Android 8.0: 159 passed, 7 skipped (6 Live view, 1 light/dark change, which needs Android 10).
- APK `weather-insights-postcards.apk` (sha256 `484a9a8e813a72197fa384d3d169ff6deee41babf053f16acefe67dab41f262f`): same 187 entries as a fresh build; certificate SHA-256 `37ff0d67...2ea915`; only `INTERNET`; installs over the stage 6 APK on Android 17 and keeps the chosen sections.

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
| 11 Access | **Fail** | Made, saved and shared on 17, 12 and 8.0. 320dp at 200% (upright, turned, keyboard open): nothing cut off. TalkBack on 17: reading order and focus after the file screen and share sheet are right; Back fails (below). Keyboard: UI test. |
| 12 Owner's phone check | Pending | |

The demo's other screens (cities, History, pictures, Live view, story, game) still work on Android 17.

## Defect

**Medium. TalkBack focus is lost on the way back from a postcard.** The spec says Back returns "with focus on the button". TalkBack's focus lands on History's top-bar Back arrow. Input focus and the scroll place are right, so the automated tests pass.

Steps: Android 17, TalkBack on, demo, Houston's History, Satellite pictures, double-tap "Make a postcard", then press Back (system or on-screen).

4 of 4 on this build and 4 of 4 on `ab183f5`, so the last two commits did not cause it. A likely cause, not proven: TalkBack sets its own first focus after the 300 ms in which `moveReaderTo` moves it again. Not tried on a phone or on Android 12 or 8.0.

## Flaky tests (`EmailChatAppTest`, Android 8.0, whole class)

| Test | This branch | `5f62145` (before postcards) |
|---|---|---|
| `unsavedValuesSurviveTurningAndTheScreensOnTop` | 6 of 30 | 5 of 40 |
| `anAlertIsAdded` | 0 of 30 | 2 of 40 |
| `aQuestionIsAskedAndAnswered` | 1 of 30 (0 of 30 alone) | 1 of 40 (0 of 30 alone) |

All three happen on the old code too, so the branch did not introduce them. 20 of the branch's 30 runs and 30 of the old code's 40 had one extra check before the turn in `anAlertIsAdded` (scratch copy, not committed).

**`anAlertIsAdded`: test timing or lost text is not settled.** Both old-code failures and the Android 12 one read `(4,5, )`: the Max field was empty after turning. It did not recur once the extra check was added, and two probes that typed and then turned, at once and after 1.5 s, kept the text in 25 runs each. No sign that a user would meet it, but that is not proven.

## Not verified

- The owner's phone (criterion 12), and a signed-in real account.
- TalkBack on Android 12 and 8.0, and what TalkBack says aloud.
- Android 9 to 11 and 13 to 16.
- By hand: a hardware keyboard, sign-out, the failure messages, dark screens, and the PNG with the longest city names and wide system fonts.
- A kept signed-in session across the update from the stage 6 APK.
