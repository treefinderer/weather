# QA 0028: Which city was it?

- Date: 2026-12-28
- Commit tested: 1472194 (plus the checks added here), branch `feature/0028-which-city-was-it`
- `tests/run.sh`: `RESULT: PASS 2336/2336`. Verdict: **PASS**.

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
| 9 | Source and unit | PASS | Signed in through Settings, demo unit toggle, source switch and Average. |
| 10 | Keyboard | PASS | Key and focus handlers; native Enter/Space activation is not simulated. |
| 11 | 400px with 10 cities | PASS | |
| 12 | Dark mode and states | PASS | |

Reviewer's regression cases: (a) late air, sea, rain and sunshine replies keep focus on the highlighted date cell: PASS. (b) demo, Compare set to None while the game waits on its load: PASS.

## Manual

None.

Leaving History (city list, Settings, Landing) and coming back keeps the round, also when a load ends meanwhile. Signing in as a different account starts before play.

## Failures

None open. Round 1 (af79a4a) failed criterion 9: switching °C/°F in Settings ended the round. Fixed in 1472194.
