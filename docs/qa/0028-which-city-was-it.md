# QA 0028: Which city was it?

- Date: 2026-12-28
- Commit tested: af79a4a (plus the checks added here), branch `feature/0028-which-city-was-it`
- `tests/run.sh`: `RESULT: FAIL 2324/2326 (2 failed)`. Verdict: **FAIL** (one bug, criterion 9).

| # | Criterion | Result | Note |
|---|-----------|--------|------|
| 1 | No regression, no extras | PASS | One local `guess.js` tag; nothing under `supabase/` differs from `origin/main`; opening History asks for the city on show only. |
| 2 | Requests on Play | PASS | Signed in and demo. |
| 3 | Too few and left-out cities | PASS | |
| 4 | Failed city | PASS | A query error and a demo 404. The 20 s timeout was not exercised. |
| 5 | Card content | PASS | Also the year on a period spanning two years. |
| 6 | Rounds | PASS | |
| 7 | Answer, reveal, row link | PASS | Also Back after a link to another city. |
| 8 | Streak and best | PASS | Also blocked storage. |
| 9 | Source and unit | **FAIL** | Signed in, switching °C/°F ends the round. Source, demo unit toggle and Average pass. |
| 10 | Keyboard | PASS | Key and focus handlers; native Enter/Space activation is not simulated. |
| 11 | 400px with 10 cities | PASS | |
| 12 | Dark mode and states | PASS | |

Reviewer's regression cases: (a) late air, sea, rain and sunshine replies keep focus on the highlighted date cell: PASS. (b) demo, Compare set to None while the game waits on its load: PASS.

## Manual

None.

## Failures

**Signed in, changing the unit in Settings throws away the game** (criterion 9, "Switching to °F keeps the same card").

1. Signed in, 2 or more followed cities, open a city's History and press Play.
2. Answer a card and press Next (any card on show will do).
3. Open Settings, choose °F, press Back.

Expected: the same card (same date and slot), now in °F and mph, with the same "Card i of n".
Actual: the card is back to "Guess which of your cities a past reading came from." with a Play button.

Settings is the only unit control when signed in. Likely cause: `render()` in `guess.js` calls `toBefore()` whenever `#screen-history` is hidden, which includes Settings covering History. In a scratch copy, skipping the reset while `#screen-settings` is showing gave `RESULT: PASS 2326/2326` (not applied here).

Failing checks: "9 °F through Settings keeps the same card" and "9 °F and mph on the card, temperature converted".
