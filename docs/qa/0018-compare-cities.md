# QA 0018 Compare cities

Date: 2026-12-09. Commit tested: da5434d plus the added checks. Result: `RESULT: PASS 1462/1462`. Verdict: PASS.

Group "Compare cities (0018)" in `tests/tests.js`: Supabase mocked per city id (readings, air rows, pictures), demo endpoint mocked, Chart.js stand-in.

| AC | Result |
|---|---|
| 1 No comparison: label, None, options and order, 2 datasets, charts as before | PASS |
| 2 Hidden picker (one city, `Wx.followed` null), hash kept while loading, dropped on a failed `user_cities` load, kept with a list holding city 7, `wx-followed` fired | PASS |
| 3 Choosing Oslo: hash, only city 7 readings/air requests with city 5's dates, 4 datasets, aria-label sentence | PASS |
| 4 Difference tile 3.1 colder over 4 readings, 5.6 in °F | PASS |
| 5 Warmer, about the same (0.04), no shared readings (plus singular "1 shared reading") | PASS |
| 6 Empty reply, failed request (page unaffected, no error), retry makes a new request | PASS |
| 7 Source and °C/°F re-render with no request; period 30d: hash and city 7 loaded for the new range | PASS |
| 8 Hash `/5`, `/999`, `/abc` corrected; Back and Forward move the picker | PASS |
| 9 AQI and UV datasets and labels, Oslo air failure, table and main tiles unchanged, compare clicks leave the viewer alone, duplicate names get country or region | PASS |
| 10 Demo: picker, one `Wx.demo.history` call, no Supabase call, tile, unit toggle, one-city demo hides picker | PASS |
| 11 400px with long name and Custom range open: no sideways scroll; Tab order; focus ring | PASS |
| 12 Dash and marker per line, no duplicates per chart, token in `:root` and both dark blocks, dark `borderColor` equals the dark token | PASS |

Notes:
- The unit toggle in History also saves the unit to the profile, so the AC7 °F check asserts no readings or air_quality request, not zero Supabase calls. The Source switch asserts zero calls.
- Not automated: how the compare colours and legend glyphs look (contrast 3:1 against `--surface`, distinctness from day and night) and text wrapping of the tile at 400px beyond the scroll check; a Tab key press by a real keyboard (order is computed from the DOM).

Findings: none.
