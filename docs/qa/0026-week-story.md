# QA 0026: Week in a story

- Date: 2026-12-22
- Commit tested: 992a949 (plus the checks added here), branch `feature/0026-week-story`
- `tests/run.sh`: `RESULT: FAIL 2007/2010 (3 failed)`. All three are the known "12 the dark token differs from the light one" checks of 0018, 0020 and 0021 (this Mac is in dark mode; fixed on another branch). Every 0026 check passes.

| # | Criterion | Result | Note |
|---|-----------|--------|------|
| 1 | No regression, no new request or external URL | PASS | Apart from the three known checks. One local `story.js` tag; no request code in it; card actions and demo mode add no calls. |
| 2 | Placement and hidden states | PASS | Loading, error, city gone, no readings, no temperature. |
| 3 | Story in °C | PASS | |
| 4 | Fact buttons | PASS | The first button reads "The night into Wednesday": it starts a sentence, so it is capitalised as criterion 3 and *Engine* require. Criterion 4 quotes it in lower case. |
| 5 | °F | PASS | |
| 6 | Previous and Next | PASS | Also focus moving off a disabled button and the hint. |
| 7 | Frost rules | PASS | |
| 8 | Wind and sky | PASS | |
| 9 | Sources sentence | PASS | |
| 10 | Link to the table | PASS | |
| 11 | Re-render, focus, demo mode | PASS | |
| 12 | 400px, keyboard, dark mode | PASS | |

## Manual

- Criterion 12, real key presses (scratch copy of the page, Supabase stubbed, about 1200px wide, dark system theme): Tab reaches the first fact button with a visible ring; Enter opens its day; Space on Previous and Enter on Next work, and focus moves to Previous when Next disables.

## Failures

None in 0026.
