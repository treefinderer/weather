# QA 0024 Wind and humidity charts

- Date: 2026-12-17
- Branch: feature/0024-wind-humidity-charts (tested on top of 6dc5c42)
- Result: `RESULT: PASS 1783/1783`

Group "Wind and humidity" in `tests/tests.js` runs in headless Chrome with mocked Supabase and demo replies.

| # | Criterion | Result |
|---|-----------|--------|
| 1 | No extras: no colour token, no script or URL in the new cards, suite passes | PASS |
| 2 | Placement after Sea and before Air, no tabindex, tile order Sea, Wind, Humidity, Difference | PASS (order check added by QA) |
| 3 | Chart data, null gaps, humidity axis 0 to 100, zero is data | PASS |
| 4 | Units: km/h to mph without reload or request, axis ticks | PASS |
| 5 | Wind tile and tie-breaks | PASS |
| 6 | Humidity tile, ties, single value | PASS |
| 7 | Source switch, no request, aria-label pattern | PASS |
| 8 | Missing data for wind and for humidity, source switch recovers | PASS |
| 9 | Loading, error, empty, no Chart.js states | PASS |
| 10 | Compare lines, dropped dates, Oslo failure | PASS |
| 11 | Demo mode, no Supabase call | PASS |
| 12 | 400px no sideways scroll, no new focus stops, dark Day colour | PASS |

Manual: none needed. 400px and dark mode are checked in the suite (real headless Chrome, computed styles and `scrollWidth`).

Test fixes: renamed the spec 0015 check "8 the four temperature tiles come first" to "8 the air tile is last (four temperature tiles, Wind, Humidity, then air)", since the count of 7 now includes the new tiles.

No failures.
