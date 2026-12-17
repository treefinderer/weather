# 0024 Wind and humidity charts

## Request

> "Build: Wind and humidity charts" (GitHub issue #10, opened by the owner from the daily idea email, auto lane)
>
> "In History, add a Wind chart (day and night averages, in m/s or mph by the unit setting) and a Humidity chart for the chosen period, plus tiles for the windiest reading and the most humid and driest reading. It also works with Compare."
>
> Why: "People want to see past weather, not only temperature. Wind and humidity are already collected twice a day but only appear in the table."
>
> How it fits: "Frontend only. Reuses readings.wind_speed_ms and humidity_pct, the Source switch, Chart.js cards, Compare and demo mode. No new source, table or function."
>
> Size: "Small: one chart pattern repeated twice."

## Goal

On a city's History page, two new chart cards, "Wind" and "Humidity", show the day (12pm) and night (12am) values for each date of the chosen period and source. Two new tiles give the windiest reading and the most humid and driest readings. With a compare city set, its lines are drawn on both charts.

## Scope

In:
- **Data already in the browser (checked 2026-12-17):**
  - `readings.humidity_pct` and `readings.wind_speed_ms` exist (`supabase/migrations/0002_cities_readings.sql`, both `real`, metric).
  - `history.js` already selects both in `COLS` for the main city and for the compare city.
  - The `demo` function already returns both in its `READING_COLS` (`supabase/functions/demo/logic.ts`).
  - So nothing adds a request: the charts and tiles are drawn from the rows History already holds (`value(rec, slot, field, source)`).
- **Cards** in `index.html`, inside `.history-charts`, directly after `#history-sea-card` and before `#history-air-card`, each built like the sea card:
  - `section.chart-card#history-wind-card` with `h3#history-wind-title` "Wind", an `aria-hidden` legend `#history-wind-legend`, `div.chart-box#history-wind-box` holding `canvas#history-wind-chart` (`role="img"`, not focusable), and `p.chart-empty#history-wind-empty` (hidden by default).
  - `section.chart-card#history-humidity-card`, the same with `humidity` in each id and the title "Humidity".
- **Tiles** in `#history-stats`: "Wind" (`li.stat.stat-wind`) and "Humidity" (`li.stat.stat-humidity`). The order is the four temperature tiles, Sea temperature (when shown), Wind, Humidity, then Difference (when shown), then the existing air and UV/pollen tiles.
- **Code:** in `history.js` only (a `windChart`, a `humidityChart` and two tile builders, reusing `lineConfig`, `compareDataset`, `slotLegend`, `compareSentence` and `draw`). Styles, if any, in `style.css`.
- **Tests:** a "Wind and humidity" group in `tests/tests.js`.

Out:
- Any Supabase change: no migration, Edge Function change, secret, RLS change or new request. No new library, `<script>` tag, external URL or colour token.
- Weekly or monthly wind and humidity averages (the "Weekly/Monthly averages" card stays temperature only).
- Wind direction and gusts (not collected), dew point, and a Beaufort scale.
- A Difference tile for wind or humidity, and compare values in the new tiles.
- Changes to the History table, Your cities cards, notifications, chat, digest, Landing and the Android app.
- A new unit setting. Wind follows the existing °C/°F setting (see *Units*).

## Behavior

**Units** (as the app does today, `Wx.fmt.wind` in `common.js`)
- °C users see wind in **km/h** (`m/s × 3.6`), °F users in **mph** (`m/s × 2.236936`). The issue says "m/s", but the app's table, cards and emails already use km/h for °C. This spec follows the app (Owner decision 1).
- Humidity is always "%".
- Chart values are in the chosen unit to 1 decimal. Tooltips and tiles use `Wx.fmt.wind` and `Wx.fmt.pct` (whole numbers).
- Switching °C/°F rebuilds the Wind chart and tile at once, without a reload or a request. Humidity doesn't change.

**Values per date**
- One point per table date (the dates `g.dates` already uses, oldest first) and slot: Day (12pm) and Night (12am).
- Each value is `value(g.by[date], slot, field, route.source)`: the chosen source's value, or with **Average** the mean of the sources that have one (as for temperature). That is the "day and night averages" of the issue (Owner decision 2).
- A missing value (`null`) is a gap (`spanGaps: false`).
- **Zero is real data.** A wind of 0 m/s (calm) or a humidity of 0% is plotted, counts towards the tiles and the ranges, and can be the windiest or driest reading. Only `null` (or a missing field) means "no value". The code uses `== null` checks, never a falsy check.

**Range text in `aria-label`s** (one pattern for both charts)
- Each slot reads "<Slot> <min> to <max><unit>", with the numbers rounded as `Wx.fmt.wind` / `Wx.fmt.pct` round them and the unit written **once, at the end**: "Day 4 to 31 km/h", "night 2 to 18 mph", "Day 41 to 88%". When min and max round to the same number, a single number: "Day 4 km/h". A slot with no value reads "night not recorded".
- The label is "<Title>, <from> to <to>, <Source>. <Day range>, <night range>." For example: "Wind, Sep 28 to Oct 27, Average. Day 4 to 31 km/h, night 2 to 18 km/h." and "Humidity, Sep 28 to Oct 27, Average. Day 41 to 88%, night 60 to 97%."
- The compare sentence uses the same pattern: " Oslo: day 3 to 22 km/h, night 1 to 12 km/h."

**Wind chart** (`#history-wind-card`)
- Day and Night lines in `--chart-day` and `--chart-night` with the temperature chart's dashes and markers (`lineConfig` with no pick).
- The y-axis starts at 0, with tick labels in the unit ("10 km/h" or "6 mph").

**Humidity chart** (`#history-humidity-card`)
- The same lines. The y-axis runs from 0 to 100, ticks every 20, labelled "0%" … "100%".

**Tiles** (compared in metric before rounding, over the table's dates and the chosen source)
- **Wind:** label "Wind", value "Windiest 31 km/h", caption with its date and slot, for example "Oct 3, Day (12pm)".
- **Humidity:** label "Humidity", two lines like the sea tile: "Most humid 97%" with its date and slot, and "Driest 41%" with its date and slot.
- **Ties:** on the same date, Day wins. Otherwise the newest date wins. This applies to the windiest, the most humid and the driest.
- **One reading only:** when the period has a single humidity value, "Most humid" and "Driest" both show that reading, with the same date and slot.

**Empty and missing data**
- The new cards are part of `#history-content`, so they are hidden while loading, on a readings error, in the empty state ("No readings in this period") and when the city is gone, exactly like the temperature chart.
- **No value for the field in the period for the chosen source** (every value is `null`): the card stays, the canvas box and legend are hidden, and `#history-wind-empty` shows "No wind readings for this source in this period." (Humidity: "No humidity readings for this source in this period."). The matching tile is absent. Switching the Source radio may bring them back (Owner decision 4). A period whose values are all 0 is not empty.
- **No Chart.js:** both cards are hidden with the others and "Charts are unavailable right now." shows. An exception while drawing is handled by the existing `renderCharts` catch, which also hides both new cards. The tiles don't depend on Chart.js.
- **Network:** no new request, so slow, failed or empty replies change nothing beyond today's History states.

**Source switch**
- Switching Open-Meteo, MET Norway or Average redraws both charts and both tiles from memory with no request. The `aria-label` names the source.

**Compare (spec 0018)**
- When the compare city's readings are loaded and it has at least one value for the field, both charts get its Day and Night lines (`compareDataset`, `--chart-compare`, the same dashes and markers as on the temperature chart). The legend uses `slotLegend`, and the labels start with the city short names.
- The compare lines use the **main city's dates only**. A compare value on a date the main city has no row for is dropped (not plotted and not in the compare sentence). A main date the compare city lacks is a gap in its line.
- The `aria-label` ends with the compare sentence (see *Range text*).
- While the compare city loads, its load fails, or it has no value for the field, the chart shows the main city only. The tiles are for the main city only (Owner decision 5).

**Demo mode (spec 0017)**
- The same cards, tiles and compare lines, from the readings in the demo function's history reply. Nothing new calls Supabase or the demo function.

**Phone, keyboard, dark mode**
- **About 400px:** both cards are full width with the same chart-box height as the other cards. Legends, empty text and tiles wrap. The page has no sideways scroll.
- **Keyboard only:** nothing new is focusable, and the History Tab order is unchanged. Every value range is also in text, in the `aria-label` and the tiles.
- **Dark mode:** only existing tokens (`--chart-day`, `--chart-night`, `--chart-compare`, `--chart-grid`, `--chart-text`), each with both dark overrides. The charts read them when built and are rebuilt on a colour-scheme or `data-theme` change, like the other charts.
- **Not colour alone:** Day, Night and the compare lines differ by dash and marker shape.

## Acceptance criteria

1. **Regression and no extras:** `tests/run.sh` prints `RESULT: PASS`. `index.html` adds no `<script>` tag or external URL, `style.css` adds no colour token, and opening History (signed in or demo) makes the same Supabase and demo requests as before this spec.
2. **Placement and order:** with readings that have wind and humidity, `#history-wind-card` ("Wind") and then `#history-humidity-card` ("Humidity") come directly after `#history-sea-card` and before `#history-air-card`. Neither canvas has a `tabindex`. With sea data and a compare city, the tiles after the four temperature tiles are, in order, Sea temperature, Wind, Humidity, Difference.
3. **Chart data and zero:** for a 7-day period, the Wind chart has 7 labels oldest first, Day and Night datasets equal to each date's `wind_speed_ms` in the chosen unit (1 decimal), and `null` where a value is missing. The Humidity chart likewise for `humidity_pct`, with a y-axis of 0 to 100. When every wind value is 0, the points are plotted as 0 (not `null`), `#history-wind-empty` stays hidden, and the tile shows "Windiest 0 km/h".
4. **Units:** a mocked day reading of 5 m/s shows 18 km/h in the Wind tile and tooltip for a °C user. After switching to °F, without a reload or a request, it shows 11 mph and the chart axis ticks end in "mph".
5. **Wind tile:** given day 8.1 m/s on Oct 3, night 8.1 m/s on Oct 3 and day 8.1 m/s on Oct 1 (all others lower), the tile shows "Windiest 29 km/h" with "Oct 3, Day (12pm)".
6. **Humidity tile:** given values 97 (night, Oct 20), 97 (day, Oct 12) and 41 (day, Oct 5) as the extremes, it shows "Most humid 97%" with "Oct 20, Night (12am)" and "Driest 41%" with "Oct 5, Day (12pm)". With a single humidity value of 63 (day, Oct 9) in the period, both lines show 63% with "Oct 9, Day (12pm)".
7. **Source switch and label:** with Open-Meteo wind 4 m/s and MET Norway 6 m/s on one reading, the chart point is 14.4 (Open-Meteo), 21.6 (MET Norway) and 18 (Average) km/h, with no request. The Wind `aria-label` names the source and gives each range with the unit once at the end, matching `/Day \d+( to \d+)? km\/h, night (\d+( to \d+)? km\/h|not recorded)\./`.
8. **Missing data:** when every `wind_speed_ms` in the period is null for the chosen source, `#history-wind-empty` shows "No wind readings for this source in this period.", `#history-wind-box` is hidden, the Wind tile is absent, and the temperature chart and Humidity card still render. The same holds for humidity.
9. **States:** both cards are hidden while loading, on a readings error, in the empty state and when the city is gone. With `window.Chart` undefined, both are hidden and "Charts are unavailable right now." shows, while both tiles still show.
10. **Compare:** with Oslo set as the compare city and its readings loaded, each new chart has "Oslo · Day (12pm)" and "Oslo · Night (12am)" datasets in the computed `--chart-compare`, with the same length as the main labels, and the `aria-label` contains " Oslo: day". An Oslo value on a date the main city has no row for appears in no dataset and doesn't change the Oslo sentence. When Oslo's readings request fails, each chart has only the two main datasets and the tiles are unchanged.
11. **Demo:** in demo mode with mocked demo history and compare replies that include wind and humidity, both charts, both tiles and the compare lines render with no Supabase call.
12. **Phone, keyboard, dark mode:** at 400px on a 12-month period with a compare city, `document.documentElement.scrollWidth` is at most the viewport width. The History Tab order is the same as before. With `data-theme="dark"`, the Wind chart's Day `borderColor` equals the computed dark `--chart-day`.

## Stop conditions

None apply. The columns exist in `readings` (migration 0002), `history.js` already selects them for the main and compare cities, and the `demo` function already returns them. No Supabase migration, Edge Function change or deploy, new key or new library is needed. This is frontend only, so the auto lane can continue to stage 2. If the developer finds otherwise, they stop and report it rather than change anything under `supabase/`.

## Open questions

None. All five were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane, issue #10)

GitHub issue #10, "Build: Wind and humidity charts", was opened by the owner from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The five open questions were decided as the spec recommended:
1. **Wind unit:** °C users see km/h and °F users see mph, matching the rest of the app (`Wx.fmt.wind`), not m/s. Switching the whole app to m/s would be a separate fast-lane change.
2. **"Day and night averages":** each date's 12pm and 12am values (the mean of the sources under Average), not weekly or monthly averages. Adding wind and humidity to the averages card may be a follow-up.
3. **Card position:** directly after the Sea temperature card and before Air quality.
4. **Empty field in a period:** the card stays with a short message, because switching the source can bring values back.
5. **Compare in the tiles:** no. The tiles are for the main city only, and the compare city's ranges are in each chart's `aria-label`.
