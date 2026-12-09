# QA 0018 Digest refresh

Date: 2026-12-09. Branch feature/0018-digest-refresh, tested at 1723b0c plus the QA commit.
`tests/run.sh`: RESULT: PASS 1348/1348.

Deno isn't installed here, so every `logic_test.ts` case below was read against the spec, not run. Run once by hand:
`deno test --allow-read supabase/functions/notify/logic_test.ts`.

| # | Result | Note |
|---|--------|------|
| 1 | PASS (read) | Text lines, HTML values and row order asserted. |
| 2 | PASS (read) | No night UV, pollen all 0, null, 0.4, and Alder+Birch Moderate. |
| 3 | PASS (read) | AQI null, both null, no row, UV 0, bad values. |
| 4 | PASS (read) | +3, +6 F, 0, -2, no earlier slot, HTML. |
| 5 | PASS (read) | Daily, no-readings city, weekly, and escaping with an odd APP_URL. |
| 6 | PASS (read) | Peak 64 and UV 6, ties, empty table. QA added window edges (D, D-7, D-8), unrun. |
| 7 | PASS (read) | No air, undefined or [] gives no new text and the exact subjects. |
| 8 | PASS | Browser: group "Digest refresh (0018)" fetches bands.json and runs all 40 cases against Wx.aqi, Wx.uv and Wx.pollen. It collects mismatches and fails on any, and on fewer than 30 cases. Deno: read, covered. |
| 9 | PASS (read) | `assertParts` checks order, tags stripped, entities decoded, hrefs. |
| 10 | PASS (read) | Missing column, missing table, other error, throw, and failed retry. |
| 11 | MANUAL | Owner sends the test digest (Backend step 3). |
| 12 | PASS with note | The diff also touches CHANGELOG.md and supabase/README.md, both docs. No migration, no secret, no img. |

Findings: none against the site. The only deviation is check 12's wording, which listed only `docs/`, `notify/` and `tests/tests.js`.
