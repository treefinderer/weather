# QA 0021 Source agreement

Date: 2026-12-14. Commit tested: 85d9a9e plus the added checks. Result: `RESULT: PASS 1648/1648`. Verdict: PASS.

Group "Source agreement (0021)" in `tests/tests.js`: Supabase mocked (city 5 readings per fixture, city 7 for compare), demo endpoint mocked, Chart.js stand-in. Chart clicks are driven by calling the chart's `onClick` with a stubbed `getElementsAtEventForMode`.

| AC | Test (check name prefix) | Result |
|---|---|---|
| 1 Regression, no new script or URL, no new request | "1 History makes only the existing requests", "1 one readings request", "1 index.html has only local scripts..." | PASS |
| 2 Pairs and skipping | "2 sourceGaps ...", "2 the chart's Oct 27 Night value is null..." | PASS |
| 3 Card and chart | "3 ..." (position, title, 7 labels, datasets, dash, point style, y ticks) | PASS |
| 4 Tiles | "4 Average gap / Largest gap / Warmer source", mark dataset, aria-label, tooltip filter and labels | PASS |
| 5 Neither, MET Norway | "5 ..." | PASS |
| 6 Threshold in °C | "6 ..." (3.0 and 13.1-10.1 not large, -3.2 large, "Oct 24 · 3.2°C") | PASS |
| 7 Threshold in °F | "7 ..." (5.8°F, "Days over 5.4°F", "Over 5.4°F", no °C in label, no-large message, no data request) | PASS |
| 8 Link to the table (90d) | "8 ..." (page 2, one target row, date cell focused, hash kept, point click, non-large click, no tooltip, Show all 14 focusing the 11th) | PASS |
| 9 Highlight clears and persists | "9 ..." (Older then Newer, period, Source, °C/°F, compare; air load keeps it) | PASS |
| 10 Empty, compare, demo | "10 ..." (Open-Meteo only, no large day, Source and Oslo leave values unchanged, demo with unit toggle, no Supabase call) | PASS |
| 11 States | "11 ..." (loading, error, no readings, city gone, no Chart.js with working buttons) | PASS |
| 12 Phone, keyboard, dark | "12 ..." (400px on 12m, Tab stops and DOM order, focus ring, `--chart-gap` in three blocks, dark mark colour) | PASS |

Not verified:
- A real Enter or Space key press on a day button. Synthetic key events don't activate buttons, so the test uses `click()` and checks the elements are real `<button type="button">`.
- Contrast of `--chart-gap` (3:1 against `--surface`) and its visual distinction from day and night; how the tiles, marks and highlighted row look in real dark mode; smooth scrolling of the row into view.

Findings: none.
