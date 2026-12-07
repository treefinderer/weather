# QA 0016 UV and pollen history

Date: 2026-12-07. Commit tested: a81ea0b plus the new checks in tests/tests.js.
Result: RESULT: PASS 1235/1235 (group "UV and pollen (0016)").

| Check | Result |
|-------|--------|
| 1 Migration | Manual (owner). SQL text checked in the suite: PASS |
| 2, 3 Deno parsing and collector | Manual (Deno not run here). Test file text checked: PASS |
| 4 Bands, `any` | PASS |
| 5 Chip (incl. null vs 0 vs 0.4 hidden vs 0.6 shown) | PASS |
| 6 0015 fallback (no fields, 42703, PGRST204, no table, other error; retry remembered) | PASS |
| 7 Chart | PASS |
| 8 Tile | PASS |
| 9 Units and radios | PASS |
| 10 Text bands, dashes, tokens | PASS |
| 11 400px no sideways scroll, no new focus stops in DOM | PASS. Real keyboard tabbing: manual |
| 12 Nothing extra | PASS |

Added: PGRST204 fallback, chip at pollen 0.4 and 0.6, no focus stops on the card chip.

## Findings
- Minor: the chart tooltip for a pollen point under 0.5 (a 0 on a day in a type that has pollen elsewhere in the period) reads "Birch: 0 grains/m³ None". History.js line 985 uses `Wx.pollen.band`, which returns "None" below 1. Spec says "None" is never displayed. Not a test failure; no check asserts it. Reproduce: open History for a period with birch 0 on one date and 240 on another, then hover the 0 point.

Update: the tooltip finding was fixed in 21d49e0, with a check added (1236/1236).
