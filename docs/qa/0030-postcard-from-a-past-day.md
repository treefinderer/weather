# QA 0030: Postcard from a past day

- Date: 2026-12-31
- Commit tested: b4ef1e5 (plus the checks added here), branch `feature/0030-postcard-from-a-past-day`
- `tests/run.sh`: `RESULT: PASS 4166/4166`. Verdict: **PASS**.

| # | Criterion | Result | Note |
|---|-----------|--------|------|
| 1 | No regression, no extras | PASS | One local tag after `guess.js`; nothing under `supabase/` differs from `origin/main`; no new fetch or Supabase call. |
| 2 | Selected day | PASS | |
| 3 | Card text | PASS | |
| 4 | Source and unit | PASS | |
| 5 | Missing readings | PASS | |
| 6 | Picture drawn | PASS | Same-origin JPEG. |
| 7 | Fallback | PASS | Also a row with no signed URL. The 10 s timeout was not exercised. |
| 8 | Your line | PASS | A paste is simulated by setting the value and firing `input`. |
| 9 | Download | PASS | The anchor click is intercepted; no real file is saved. |
| 10 | Share | PASS | `canShare` and `share` are stubbed. |
| 11 | Keyboard and demo | PASS | Synthetic `cancel` and `close()`; Tab order from the DOM. Native Esc, Tab trapping and focus rings were not tried. |
| 12 | Phone, dark mode, states | PASS | 400 x 640, `data-theme="dark"`, no `window.Chart`. |

The suite's virtual-time budget in `tests/run.sh` went from 300 s to 600 s: with these checks the suite's waits add up to just over 300 s, and it stopped before finishing.

## Not verified

- **CORS on signed Storage picture URLs: UNVERIFIED.** The sandbox can't reach the Supabase host. A missing header, or a cached non-CORS picture response (the viewer loads the same URL without `crossOrigin`), could make the live card fall back to "The satellite picture couldn't be added." Check once on the live site in a real browser: view a day's picture in History, then make its postcard.
- The share sheet and a real download were not tried by hand.

## Manual

None.

## Failures

None.
