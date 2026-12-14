# QA 0022 Sea temperature history

Date: 2026-12-14. Commit tested: 4729e6d plus QA test additions.
Result: `RESULT: PASS 1716/1716`. Deno: collect 51 passed, demo 32 passed; `deno check index.ts` clean in both.

| # | Check | Result |
|---|-------|--------|
| 1 | Migration text (unique, RLS, policy, view, revokes) | PASS (text); RLS blocks in Backend steps 2 and 9: MANUAL |
| 2 | marineUrl, parseMarine, null/far/hourly fixtures (Deno) | PASS |
| 3 | collectCity isolation incl. Marine failure keeps weather and air (Deno) | PASS |
| 4 | Demo allow-list, missing table cached, other error not cached (Deno) | PASS |
| 5 | Card line, units, no row, failed query, missing table; air and UV still show (added) | PASS |
| 6 | Caption, no-summary caption, new city | PASS |
| 7 | Chart placement after picture card, gaps, aria-label, dark mode (added) | PASS |
| 8 | Tile high/low and ties | PASS |
| 9 | Inland/null-only/empty/missing table hide everything; other error message; retry | PASS |
| 10 | Units, source radio, demo with and without sea | PASS |
| 11 | No Marine call from browser, no new token/secret/cron, footer credit | PASS |
| 12 | 400px no sideways scroll, no new focus stop | PASS (automated) |
| - | Live collection, deployed functions, real distances | MANUAL |

Findings: none.
