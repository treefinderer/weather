# 0021 Source agreement

## Request

> "Build: Where the sources disagree" (GitHub issue #8, from the daily idea email, auto lane)
>
> "A "Source agreement" chart in History shows, for each day and night reading, how far Open-Meteo and MET Norway differ for the chosen city and period. Summary tiles give the average and largest gap and say which source ran warmer. Days with a gap above 3 degrees are marked and link to the table row."
>
> Why: "People distrust weather apps because they disagree, and the app already stores every reading per source."
>
> How it fits: "Frontend only: reuses the per-source readings, the History chart cards, the period picker and Chart.js. No new data, table or key. Works at 400px and by keyboard."
>
> Size: "Small, frontend only."

## Goal

On a city's History page, a "Source agreement" card shows how far Open-Meteo and MET Norway differed on temperature at each day and night reading in the period. Three tiles sum it up, and days with a large gap are marked and take the visitor to that day's row in the table.

## Scope

In:
- **Card:** a new `section.chart-card#history-agree-card`, placed right before `#history-avg-card`. It contains:
  - `h3#history-agree-title` "Source agreement" and an `aria-hidden` legend `#history-agree-legend`
  - a tile list `ul#history-agree-stats`
  - `canvas#history-agree-chart` (`role="img"`) in a `.chart-box`
  - an empty message `p.chart-empty#history-agree-empty`
  - the large-day list `#history-agree-days`, with an `h4` heading
- **Computation:** a pure function `Wx.sourceGaps(rows)` (in `history.js`, published on `Wx` for tests) that turns the already loaded readings into paired gaps. See *Pairs*.
- **Styles:** a new colour token `--chart-gap` for the large-gap marks, on `:root` and in both dark blocks. A short designer brief, `docs/design/0021-source-agreement.md`, covers the card, the tiles, the marks, the day list and the table-row highlight.
- **Tests:** a "Source agreement" group in `tests/tests.js`.

Out:
- Any Supabase change: no migration, Edge Function, cron, secret, RLS change or new request. No new library, `<script>` tag or external URL.
- Fields other than temperature.
- Agreement for the compare city (spec 0018), and agreement on the Weekly/Monthly averages chart.
- Hash changes. The existing 4- and 5-part hashes are unchanged.
- Your cities, Settings, Landing and the picture viewer.

## Behavior

**Pairs**
- A *pair* is a date and slot (Day 12pm or Night 12am) where both Open-Meteo and MET Norway have a non-null `temperature_c`.
- A slot with only one source's reading, or with a null temperature in either one, is skipped. It isn't drawn, counted or marked.
- For each pair, `gap = open-meteo − met-norway` in °C, on the stored values. A positive gap means Open-Meteo ran warmer.
- The Source radios don't apply, because the card always compares both sources. A hint under the title reads "Open-Meteo minus MET Norway, for every reading both recorded. Ignores the Source choice."

**Units and rounding**
- Every figure (mean, largest, mean of signed gaps) is computed in °C from the unrounded gaps.
- In °F, a figure is converted as a difference: `× 9/5` with no +32 offset.
- A displayed value is rounded in two steps on its absolute value, then the sign is put back:
  1. Round to 2 decimals, `Math.round(|v| × 100) / 100`. This removes floating-point noise.
  2. Round that to 1 decimal, half away from zero.

  For example, 1.15 shows as 1.2, and 1.875 shows as 1.9.
- Chart values are the same converted figures, rounded the same way.

**Large gap** (fixed 3°C, owner decision 1)
- A pair is *large* when `Math.round(Math.abs(gap) * 100) / 100 > 3`, with the gap in °C. So exactly 3.0 isn't large, and neither is 13.1 − 10.1 (3.0000000000000004).
- In °F the same pairs are large. Every text that names the threshold switches unit: "3°C" becomes "5.4°F". This covers the mark dataset label, the list heading, the "no large day" message and the canvas `aria-label`.
- A *large day* is a date with at least one large pair.

**Chart**
- **Dates:** the same dates as the temperature chart (the table's span, oldest first), labelled with `Wx.fmt.day`. There is one point per date for every period, including 12 months (owner decision 2). The x ticks auto-skip, and the averages chart doesn't change.
- **Datasets**, in this order:
  1. "Day (12pm)": the Day gap per date, `null` when the Day slot isn't a pair. It uses `--chart-day`, a solid line and `circle` points.
  2. "Night (12am)": the Night gap per date, the same way. It uses `--chart-night`, `[6, 4]` and `rect` points.
  3. "Over 3°C" ("Over 5.4°F"): for each large day, a point at that day's largest `|gap|`, keeping its sign. Other dates are `null`. It uses `--chart-gap`, no line, `pointStyle` `rectRot` and a radius of about 6. This dataset is left out when there are no large days.
- **Y-axis:** signed (owner decision 4), with a zero line, in the user's unit. Ticks read like "+2°", "0°" and "−2°" (U+2212). Missing values leave gaps (`spanGaps: false`).
- **Tooltips:**
  - Day and Night show, for example, "Oct 24 · Day: Open-Meteo 1.4°C warmer", or "MET Norway … warmer", or "Same" when the rounded value is 0.0.
  - Mark points have no tooltip of their own: a tooltip filter drops dataset 3.
- **No pick line:** this chart has no hover guide line, no `--pick` ring, and no picture viewer selection.
- **Clicking or tapping:**
  - A point on a large day, on any dataset, does the same as that day's button (see *Link to the table*).
  - A point on a day that isn't large does nothing: the table, its page and focus all stay as they were.
- **Canvas label:** for example "Source agreement, Sep 28 to Oct 27. 52 paired readings. Average gap 0.9°C, largest 3.6°C on Oct 24 at night. Open-Meteo ran warmer. 2 days over 3°C." In °F, every figure and the threshold use °F.

**Tiles** (`ul#history-agree-stats`, inside the card, not in `#history-stats`)
- **Average gap:** the mean of `|gap|` over all pairs. The caption is "Over N paired readings", or "1 paired reading" for one.
- **Largest gap:** the largest `|gap|`, with a caption like "Oct 24, Night".
  - On a tie, the newest date wins.
  - On the same date, Day wins over Night.
- **Warmer source:** based on `m`, the mean of the signed gaps.
  - When `m > 0`: "Open-Meteo", with the caption "by X°C on average".
  - When `m < 0`: "MET Norway", with the same caption.
  - When `m` rounds to 0.0 in the user's unit: "Neither", with the caption "They balanced out on average".

**Link to the table**
- **The list:** under the chart, `#history-agree-days` has the `h4` "Days over 3°C" ("Days over 5.4°F" in °F). It holds one `<button>` per large day, newest first, for example "Oct 24 · 3.6°C".
  - Every button has `aria-describedby` pointing to one shared hidden text, "Shows this day in the table".
  - When there are more than 10 large days, only the 10 newest show, followed by a "Show all N" button (owner decision 3). Activating it shows every button and moves focus to the 11th, so every large day can be reached by keyboard. The list collapses again on the next render.
- **Activating a day button** (or clicking a large day's chart point):
  1. stores the date as the target date in the History state
  2. sets the table page to the page that holds that date (31 rows per page, as today) and re-renders the table, which updates "Days … of …"
  3. puts `is-agree-target` on that row (`tr[data-date="<date>"]`) only
  4. scrolls the row into view and moves focus to its date cell (the `th`, given `tabindex="-1"`)

  The focus move is the announcement. No new live region is added.
- **What doesn't change:** the hash, the period, the picture viewer selection and the other charts.
- **Keeping the highlight:** every table render puts `is-agree-target` back on the target date's row when that row is on the page. So the highlight survives re-renders that don't clear it, such as an air quality or picture load finishing.
- **When the highlight clears:** a change of period, city, source, table page (Newer or Older), °C/°F or compare city clears the target date and removes `is-agree-target`.

**Empty and other states**
- **No pairs:** this is when the period has readings but never from both sources for the same slot.
  - The chart, the tiles and the day list are hidden.
  - `#history-agree-empty` reads "No reading in this period has both Open-Meteo and MET Norway."
  - No chart is created for this card.
- **No large days:** the list shows the heading and "No day over 3°C in this period." ("No day over 5.4°F in this period." in °F), with no buttons. Dataset 3 is left out.
- **Shown with the rest:** the card is inside `#history-content`. It is hidden while loading, on error, when the city is gone, and in the "No readings in this period" state.
- **No Chart.js:** the card's chart box is hidden and "Charts are unavailable right now." shows as today. The tiles and the day list still show, and the buttons still work.
- **Network:** no new requests, so slow, failed or empty replies behave as today. A reply with only one source gives the No pairs state.
- **Re-rendering from memory:** switching °C/°F, the Source radio, the compare city or the colour scheme re-renders the card with no Supabase call. Which days are large never depends on the unit.

**Compare picker (spec 0018)**
- The card describes the main city only (owner decision 5). Choosing a compare city adds nothing to the card and changes none of its values. It only clears the row highlight.

**Demo mode (spec 0017)**
- The card is the same, built from the per-source rows `Wx.demo.history` already returns. Nothing calls Supabase.
- The demo unit toggle updates the card.

**Phone, keyboard, dark mode**
- **About 400px:** the card is full width, with the usual chart-box height. The tiles and day buttons wrap, and the page has no sideways scroll.
- **Keyboard:**
  - The canvas, tiles and legend add no Tab stops.
  - The day buttons and "Show all N" are the only new Tab stops, in DOM order. Each shows the `--focus` ring, and Enter and Space activate it.
- **Dark mode:**
  - `--chart-gap` is defined on `:root` and in both dark blocks (`prefers-color-scheme` and `data-theme="dark"`).
  - It is at least 3:1 against `--surface` and clearly different from `--chart-day` and `--chart-night`.
  - The `is-agree-target` highlight uses tokens that have both dark overrides.
  - The chart is rebuilt when the colour scheme changes.
- **Not colour alone:** Day and Night differ by dash and marker, and the large-gap marks have their own `rectRot` shape.

## Acceptance criteria

Fixture unless stated otherwise: city 5, `#history/5/7d/avg`, with Open-Meteo and MET Norway rows for Oct 21 to Oct 27.

1. **Regression:** every existing check passes and `tests/run.sh` prints `RESULT: PASS`. `index.html` adds no `<script>` tag or external URL. Opening History makes no new Supabase request, signed in or in demo mode.
2. **Pairs and skipping:** `Wx.sourceGaps` returns exactly one pair, Oct 27 Day with gap 1.5, from these rows:
   - Oct 27 Day: Open-Meteo 20.0, MET 18.5
   - Oct 27 Night: Open-Meteo 10.0, MET missing
   - Oct 26 Day: Open-Meteo 12.0, MET `temperature_c` null

   The chart's Oct 27 Night value and Oct 26 Day value are both `null`.
3. **Card and chart:** `#history-agree-card` comes right before `#history-avg-card`, with the title "Source agreement". Its chart has 7 labels, oldest first, and the datasets "Day (12pm)" and "Night (12am)" in that order. They have `borderDash` `[]` and `[6, 4]`, and `pointStyle` `circle` and `rect`.
4. **Tiles:** this fixture's pairs are (Open-Meteo, then MET):
   - Oct 27 Day: 20.0 and 19.0 (+1.0)
   - Oct 26 Day: 20.5 and 18.0 (+2.5)
   - Oct 25 Night: 10.0 and 10.5 (−0.5)
   - Oct 24 Night: 13.5 and 10.0 (+3.5)

   Oct 21 to Oct 23 have Open-Meteo rows only, so they are not pairs. The tiles read:
   - "Average gap" 1.9°C (from 1.875), with "Over 4 paired readings"
   - "Largest gap" 3.5°C, with "Oct 24, Night"
   - "Warmer source" Open-Meteo, with "by 1.6°C on average" (from 1.625)

   Oct 24 is the only large day.
5. **Balanced and MET warmer:** gaps of +1.0 and −1.0 show "Neither". Gaps of −1.0 and −2.0 show "MET Norway", with "by 1.5°C on average".
6. **Threshold (°C):** the fixture has three pairs:
   - Oct 26 Day: Open-Meteo 13.1, MET 10.1 (gap 3.0000000000000004)
   - Oct 25 Day: Open-Meteo 13.0, MET 10.0 (gap 3.0)
   - Oct 24 Night: Open-Meteo 10.0, MET 13.2 (gap −3.2)

   Only Oct 24 is large:
   - the "Over 3°C" dataset has one non-null point, on Oct 24, with the value −3.2 and `pointStyle` `rectRot`
   - the heading reads "Days over 3°C"
   - there is one button, "Oct 24 · 3.2°C"
7. **Threshold (°F):** with check 6's fixture (gaps 3.0000000000000004, 3.0 and −3.2), switching to °F shows:
   - the heading "Days over 5.4°F" and the mark dataset label "Over 5.4°F"
   - the button "Oct 24 · 5.8°F" (3.2 × 9/5 = 5.76), with the same single large day
   - a canvas `aria-label` that contains "°F" and no "°C"

   No Supabase call is made. With a fixture that has no large day, the list reads "No day over 5.4°F in this period."
8. **Link to the table:** on `#history/5/90d/avg`, where every one of the 90 dates has rows and the 40th newest date has a large gap:
   - Its day button shows table page 2 ("Days 32–62 of 90"), gives only that `tr[data-date]` the class `is-agree-target`, and focuses its date cell. The button has `aria-describedby` text "Shows this day in the table". The hash doesn't change.
   - Clicking that date's chart point does the same.
   - Clicking a point on a day that isn't large leaves the table page, the highlight and focus unchanged.
   - Mark points produce no tooltip.
   - With 14 large days, 10 buttons and "Show all 14" show. Activating "Show all 14" shows 14 buttons, with focus on the 11th.
9. **Highlight clears and persists:**
   - After a day button is used, each of these, checked separately, removes `is-agree-target` from every row: Older, a period change, a Source change, °C/°F, and choosing a compare city.
   - A table re-render from an air quality load finishing keeps the class on the target row.
10. **Empty, compare, demo:**
    - With Open-Meteo rows only, `#history-agree-empty` reads "No reading in this period has both Open-Meteo and MET Norway.", no `Chart` is built for this card, and the tiles are hidden.
    - With pairs but no large gap, the list reads "No day over 3°C in this period.", and the chart has 2 datasets.
    - Switching Source to MET Norway, or choosing Oslo (id 7) as the compare city, leaves every value in the card unchanged and adds no dataset.
    - In demo mode, the card renders with no Supabase call.
11. **States:** the card is hidden while loading, on a readings error, in the "No readings in this period" state and when the city is gone. With `window.Chart` undefined, "Charts are unavailable right now." shows, and the tiles and day buttons still show and work.
12. **Phone, keyboard, dark mode:**
    - At 400px on `12m` with large days, `document.documentElement.scrollWidth` is at most the viewport width.
    - Tab reaches every day button, each shows a focus ring, and Enter activates it.
    - `--chart-gap` is defined on `:root` and in both dark blocks. With `data-theme="dark"`, the mark dataset's colour equals the computed dark `--chart-gap`.

## Open questions

None. All five were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane, issue #8)

GitHub issue #8, "Build: Where the sources disagree", was opened by the owner from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The five open questions were decided as the spec recommended:
1. **Threshold:** a fixed 3°C, shown as 5.4°F in °F, so switching units never changes which days are marked.
2. **Long periods:** one point per date for every period, like the temperature chart. No weekly or monthly gap chart.
3. **Many large days:** the list shows the 10 newest, then a "Show all N" button, so every large day can be reached by keyboard.
4. **Chart:** signed (Open-Meteo minus MET Norway). The tiles use the size of the gap for "Average" and "Largest".
5. **Compare city:** the card shows the main city only. Showing the compare city may be a follow-up.
