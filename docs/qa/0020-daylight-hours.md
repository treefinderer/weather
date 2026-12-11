# QA 0020 Daylight hours

- Date: 2026-12-11
- Commit tested: a09cb6e (branch feature/0020-daylight-hours)
- Result: `RESULT: PASS 1541/1541` (new group "Daylight hours (0020)")

| # | Criterion | Result |
|---|-----------|--------|
| 1 | Regression: all existing checks pass; no new script tag or URL | PASS (suite); no-new-request checked in 9 and 11 |
| 2 | Known values (Oslo, Sydney, equator) | PASS |
| 3 | Edges: polar 24/0, null/95 latitude, leap year, rounding | PASS |
| 4 | Card position, title, 7 and 30 points, y axis | PASS |
| 5 | Summary line and one-day range | PASS |
| 6 | Shortest and longest marks, summary, aria-label | PASS |
| 7 | Polar day and night | PASS |
| 8 | Compare (incl. failed compare readings, no lat, Sydney + Oslo) | PASS |
| 9 | Independent of Source and unit | PASS |
| 10 | Hidden states, null lat, no Chart.js | PASS |
| 11 | Demo mode, no Supabase call | PASS |
| 12 | 400px no sideways scroll, no new Tab stops, dark token | PASS |

Notes
- Not tested: "same output whatever the browser time zone" (the suite can't change the zone). The code uses only Date.UTC.
- A unit change still calls `profiles.upsert` (saves the preference, existing behaviour); no readings or cities request is made.
- No manual criteria; no failures.
