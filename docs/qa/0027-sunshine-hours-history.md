# QA 0027 Sunshine hours history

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
| 5 | Formatting, including 86400 s and null | PASS |
| 6 | Card line, including a newly added city and a slow query | PASS |
| 7 | Chart, gaps and zeros, Chart.js missing | PASS |
| 8 | Tiles: ties, "Every day", one and two recorded days | PASS |
| 9 | Compare: own time zone, failed, empty, missing, superseded, demo | PASS |
| 10 | Missing table, empty, failed, reopen, units and Source, demo | PASS |
| 11 | Nothing extra; `--chart-sunshine` contrast and dark blocks | PASS |
| 12 | 400px and keyboard | PASS |

Manual (one headless render with real Chart.js 4.5.1 and mocked data): 7d to 12m, alone and with compare, drew with no errors and no sideways scroll at 400px; with the system dark and no `data-theme` the card took the dark colours; a gap's tooltip reads "Not recorded".

After release (owner step): migration, the RLS blocks, function deploys and live collection.

Not checked: real key presses (focus stops are compared in the DOM), forced-colours mode.

No failures.
