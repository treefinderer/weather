# QA 0025 Good days for hobbies

- Date: 2026-12-23
- Branch: feature/0025-good-days-hobbies (tested on top of b991590)
- Result: `RESULT: PASS 1916/1916`

Group "Good days" in `tests/tests.js` runs in headless Chrome with mocked Supabase and demo replies.

| # | Criterion | Result |
|---|-----------|--------|
| 1 | One local script, no request from `goodday.js`, activity, source and jump make no request | PASS |
| 2 | Placement, four radios, default, saved choice, unknown value, blocked storage | PASS |
| 3 | Rules table with inclusive boundaries and wet codes | PASS |
| 4 | Missing values, zero is data, "out of 7" | PASS |
| 5 | Source switch: Open-Meteo, MET Norway, Average | PASS |
| 6 | °F and °C note, counts and strip unchanged | PASS |
| 7 | Strip order, buttons, labels, one Tab stop, arrows, Home, End, jump to the row | PASS |
| 8 | Year in labels over two calendar years, unique; sentence and singular noun | PASS |
| 9 | Compare: same source, main dates only, loading, failure, no data | PASS |
| 10 | Demo mode, no Supabase call | PASS |
| 11 | Loading, error, empty, city gone, all no data, no Chart.js | PASS |
| 12 | 400px no sideways scroll, cell sizes, focus order, dark token, shape differences | PASS |

Limits: the suite cannot send trusted key presses. Tab order is checked as the document order of focusable elements, and the jump is triggered by a click on the native button (which Enter and Space also fire). No manual browser check was done; forced-colours mode and the focus ring's look were not checked.

No failures.
