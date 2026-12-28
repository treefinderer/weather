# QA 0023 Daily rain and snow totals

- Date: 2026-12-22
- Branch: `feature/0023-rain-snow-sunshine`, code at 58fb958
- Result: `RESULT: PASS 2122/2122` (`tests/run.sh`)
- Edge Functions: `deno check` clean; `deno test` collect 67/67, demo 37/37

| # | Criterion | Result |
|---|-----------|--------|
| 1 | Migration and RLS | Owner step. The suite checks the SQL text only; nothing was run |
| 2 | URL and parsing | PASS (Deno) |
| 3 | Collector | PASS (Deno) |
| 4 | Demo function | PASS (Deno) |
| 5 | Chart, including gaps, tooltips and Chart.js missing | PASS |
| 6 | Tiles: removed row, ties, one and two recorded days | PASS |
| 7 | Live °F switch; Source changes nothing | PASS |
| 8 | Compare: own time zone, 7d, 90d, 12m, failed, superseded, demo | PASS |
| 9 | Missing table, empty, failed, reopen, slow reply | PASS |
| 10 | Demo with a full list, `[]`, `null` and no key | PASS |
| 11 | Nothing extra | PASS |
| 12 | 400px, no new focus stop, dark tokens | PASS |

Manual (criterion 12, one headless render with real Chart.js 4.5.1 and mocked data): 7d, 30d, 90d and 12m, alone and with compare, drew with no errors and no sideways scroll at 400px; with the system dark and no `data-theme` the card took the dark colours; a gap's tooltip reads "Not recorded".

After release (owner step): migration, the RLS blocks, function deploys and live collection.

Not checked: real key presses (focus stops are compared in the DOM), forced-colours mode.

`tests/run.sh` virtual time budget raised from 200000 to 300000, as the longer suite no longer finished.

No failures.
