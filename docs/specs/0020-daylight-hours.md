# 0020 Daylight hours

## Request

> "Build: Daylight hours" (GitHub issue #6, from the daily idea email, auto lane)
>
> "A Daylight chart in History: hours of daylight per day for the chosen period, with the change since yesterday and the shortest and longest day marked. Works with the Compare picker. Computed in the browser from the city latitude."
>
> Why: "Daylight apps show demand; for northern cities daylight is the biggest seasonal swing."
>
> How it fits: "Uses stored city latitude, the History period controls, Chart.js and Compare. No new source, key, library or Supabase change."
>
> Size: "Small, frontend only."

## Goal

On a city's History page, a "Daylight" chart shows how many hours of daylight each day of the chosen period had. A line under the title gives the latest day's daylight and its change since the day before. The shortest and longest days are marked. With a compare city set, its daylight is drawn on the same chart.

## Scope

In:
- **Card:** a new `section.chart-card#history-daylight-card`, with `h3#history-daylight-title` "Daylight", an `aria-hidden` legend `#history-daylight-legend`, a summary line `p#history-daylight-summary`, and `canvas#history-daylight-chart` (`role="img"`) in a `.chart-box`. It is the last card inside `.history-charts`, after `#history-avg-card`.
- **Computation:** three pure functions, published on `Wx` so tests can call them. They live in `history.js`, or in `common.js` if the developer prefers. See *Method*.
  - `Wx.dayOfYear(isoDate)` returns the day of year.
  - `Wx.daylight(lat, isoDate)` returns hours as a number from 0 to 24, or `null`.
  - `Wx.fmtDaylight(hours)` returns the "Hh MMm" text.
- **Latitude in the browser:** this is already available, so this spec doesn't need to stop.
  - **Main city:** `history.js` already loads `lat` for the city on show, for signed-in users (`cities` select) and in demo mode (`Wx.demo.cities`).
  - **Compare city:** `Wx.followed` (spec 0018) leaves `lat` out today, although `cities.js` holds it.
    - This spec adds `lat` to the objects `publish()` builds in `cities.js`, and keeps it in `followedList()` in `history.js`.
    - Demo cities already carry `lat`.
    - Nothing adds a request.
- **Styles:** a new colour token `--chart-daylight` on `:root` and in both dark blocks. A short designer brief, `docs/design/0020-daylight-hours.md`, covers the card, the line, the markers and the summary line.
- **Tests:** a "Daylight" group in `tests/tests.js`.

Out:
- Any Supabase change: no migration, Edge Function, secret, RLS change or new request. No new library, `<script>` tag or external URL.
- Sunrise and sunset clock times, twilight (civil, nautical or astronomical), elevation and refraction corrections beyond the fixed −0.833°.
- A daylight column in the table, a daylight stat tile in `#history-stats`, and daylight on the Weekly/Monthly averages chart.
- Marking the compare city's shortest and longest days.
- Showing the Daylight chart when the period has no readings.
- Your cities cards, Landing, Settings and the picture viewer.
- Hash changes. The existing 4- and 5-part hashes are unchanged.

## Behavior

**Method** (deterministic, so tests can check known values)
- **Day of year:** `n = Wx.dayOfYear(isoDate)`, from 1 to 365, or 366 in a leap year.
  - It is computed from the date's parts with `Date.UTC`, for example `(Date.UTC(y, m − 1, d) − Date.UTC(y, 0, 1)) / 864e5 + 1`. Local-time getters are never used.
  - Dates are the History period's city-local dates, so no timezone or clock is involved.
  - For example, `2026-01-01` gives 1, `2026-12-31` gives 365, and `2028-12-31` gives 366.
- **Fractional year:** `γ = 2π / Y × (n − 1)`, where `Y` is 365, or 366 in a leap year. This is the value at local noon.
- **Declination** (Spencer, 1971), in radians:
  `δ = 0.006918 − 0.399912 cos γ + 0.070257 sin γ − 0.006758 cos 2γ + 0.000907 sin 2γ − 0.002697 cos 3γ + 0.00148 sin 3γ`
- **Hour angle:** `x = (sin(−0.833°) − sin φ · sin δ) / (cos φ · cos δ)`, where `φ` is the latitude.
  - `x ≥ 1`: polar night, so the day has exactly 0 hours.
  - `x ≤ −1`: polar day, so the day has exactly 24 hours.
  - Otherwise, daylight is `24 × acos(x) / π` hours.
- **Bad latitude:** a latitude that isn't a finite number from −90 to 90 gives `null`.
- **Formatting:**
  - **Duration:** `Wx.fmtDaylight(hours)` rounds to whole minutes and shows "Hh MMm", for example "18h 50m", "6h 05m", "0h 00m" or "24h 00m".
    - When the minutes round to 60, they carry into the hour, so 23h 59.6m shows as "24h 00m".
    - Every duration on the card, in tooltips and in the `aria-label` uses this function.
  - **Change:** the difference in seconds, rounded, with a sign: "+2 min 13 s", "−48 s" (U+2212 minus) or "No change".

**Daylight chart**
- **Dates:** one point per date from `range.from` to `range.to`, oldest first. These are every date in the period, not only dates with readings. The x labels use `Wx.fmt.day`.
- **Values:** each date's value comes from `Wx.daylight(city.lat, date)`. They don't depend on Source, °C/°F or readings, so changing those re-renders the chart without any change to the values.
- **Datasets**, in this order:
  1. "Daylight": the main city, in `--chart-daylight`, solid, `pointRadius` 0.
  2. "Shortest day": a single point on the shortest date (nulls elsewhere), `pointStyle` `rectRot`, radius about 6.
  3. "Longest day": a single point on the longest date, `pointStyle` `triangle`, radius about 6.
  4. "<Compare> · Daylight": only when a compare city is set (see *Compare*).
- **Shortest and longest:** these are the computed lowest and highest values, using the exact (unrounded) numbers. On a tie, the newest date is marked, as with the 0007 tiles.
- **No marks when every day is the same:** when the shortest equals the longest (for example, a whole period of polar day or polar night), datasets 2 and 3 are left out.
- **Axes:**
  - The y-axis runs from 0 to 24, with ticks every 6 hours, labelled "0h", "6h", "12h", "18h" and "24h".
  - Tooltips show the date and the duration, for example "Jun 21: 18h 50m".
- **Canvas label:** the canvas `aria-label` gives the range. For example, for Dec 1–22 at 59.91° it reads "Daylight: shortest 5h 54m on Dec 22, longest 6h 32m on Dec 1." When every day is the same, it reads "Daylight: 24h 00m every day."

**Summary line** (`#history-daylight-summary`, plain text, not a live region)
- **Days compared:** it compares the latest day in the period (`range.to`) with the day before it. The day before is computed even when it falls outside the period, for example on a one-day custom range.
- **Text:** "<Latest date>: <duration>, <change> since <day-before date>". For example, at 59.91° it reads "Dec 11: 6h 05m, −2 min 3 s since Dec 10". With no change, it reads "…, no change since Dec 10".
- **Polar day or night:**
  - When the latest day is exactly 24 h (polar day), " (sun doesn't set)" follows the duration.
  - When it is exactly 0 h (polar night), " (sun doesn't rise)" follows it.
  - A value that only rounds to "24h 00m" or "0h 00m" gets no note.
- **Then:** "Shortest: <date>, <duration> · Longest: <date>, <duration>". This part is left out when every day is the same.
- **Compare city:** with a compare city, a second sentence covers it the same way, starting with its short name, for example "Oslo: 6h 05m, −2 min 3 s since Dec 10."

**Compare (spec 0018)**
- **When:** when a compare city with a valid latitude is set, dataset 4 is drawn in `--chart-compare`, with `borderDash` `[2, 3]`, `pointRadius` 0, and the label "<short name> · Daylight". The main line's label becomes "<main short name> · Daylight".
- **Not tied to readings:** the compare line uses only the compare city's latitude. It doesn't wait for the compare readings load, and it still shows when that load is empty or fails.
- **Marks:** shortest and longest are marked for the main city only.
- **Legend:** the legend lists every drawn dataset label.
- **No compare city,** or one whose latitude is missing or invalid: the chart is as described above, with no compare dataset, and the plain label "Daylight".

**States**
- **Shown with the rest:** the card is part of `#history-content`, so it is hidden while loading, on error, when the city is gone, and in the empty state ("No readings in this period"), exactly like the other charts.
- **Invalid latitude:** when `window.Chart` is available but `city.lat` isn't valid, only this card is hidden. "Charts are unavailable right now." stays hidden, and the other charts show as usual.
- **No Chart.js:** when `window.Chart` is unavailable, this card is hidden along with the others, and the existing "Charts are unavailable right now." shows.
- **Errors:** an exception while building the chart is handled by the existing `renderCharts` catch, which also hides this card.
- **Network:** no new requests, so slow, failed or empty replies change nothing beyond today's states.
- **Demo mode:** the same chart and summary, from the demo cities' `lat`. Nothing calls Supabase.

**Phone, keyboard, dark mode**
- **About 400px:** the card is full width, with the same chart-box height as the other cards. The summary line and legend wrap, and the page has no sideways scroll.
- **Keyboard:** the card, canvas, legend and summary add no Tab stops. The Tab order is unchanged.
- **Dark mode:** `--chart-daylight` is defined on `:root` and in both dark blocks.
  - It is at least 3:1 against `--surface` in both themes, and clearly different from `--chart-compare`.
  - The chart reads the token when it is built, and is rebuilt on a colour-scheme or `data-theme` change.
- **Not colour alone:** the markers differ by shape (`rectRot` and `triangle`), and the compare line differs by dash.

## Acceptance criteria

1. **Regression:** every existing check passes, and `tests/run.sh` prints `RESULT: PASS`. `index.html` adds no `<script>` tag or external URL, and History makes no new Supabase request, signed in or in demo mode.
2. **Known values:** `Wx.daylight` gives these values, within ±3 minutes:
   - latitude 59.91273 on `2026-06-21`: 18h 50m
   - latitude 59.91273 on `2026-12-21`: 5h 54m
   - latitude −33.87 on `2026-06-21`: 9h 54m
   - latitude 0 on every date of 2026: from 12h 06m to 12h 08m

   The same inputs always give the same output, whatever the browser's time zone.
3. **Edges:**
   - **Polar values:** `Wx.daylight(69.65, "2026-06-21")` is exactly 24, and `Wx.daylight(69.65, "2026-12-21")` is exactly 0.
   - **Bad latitude:** `Wx.daylight(null, "2026-06-21")` and `Wx.daylight(95, "2026-06-21")` are `null`.
   - **Leap year:**
     - `Wx.dayOfYear("2028-12-31") === 366` and `Wx.dayOfYear("2026-12-31") === 365`.
     - At latitude 59.91, `Wx.daylight` for `2028-12-30` and for `2028-12-31` are both numbers (not NaN), and they differ.
   - **Rounding:** `Wx.fmtDaylight(23 + 59.6 / 60)` returns "24h 00m", and `Wx.fmtDaylight(6 + 5 / 60)` returns "6h 05m".
4. **Card and dates:**
   - With `#history/5/7d/avg` and readings present, `#history-daylight-card` is the last chart card, after `#history-avg-card`, with the title "Daylight".
   - Its chart has 7 points labelled with the period's dates, oldest first.
   - With `30d`, it has 30 points, including dates that have no readings.
5. **Summary line:** for city 5 at latitude 59.91 with the custom range `2026-12-01..2026-12-11`:
   - `#history-daylight-summary` starts "Dec 11: 6h 05m, −2 min 3 s since Dec 10".
   - The change equals the rounded difference in seconds between `Wx.daylight` for those two dates.
   - On the one-day range `2026-12-11..2026-12-11`, the change is still shown.
6. **Shortest and longest:**
   - At latitude 59.91 on `2026-12-01..2026-12-31`, "Shortest day" has exactly one non-null point, on the date with the computed lowest value (the newest on a tie). "Longest day" has exactly one, on the computed highest. They use `pointStyle` `rectRot` and `triangle`.
   - The summary names both dates and durations.
   - For `2026-12-01..2026-12-22`, the `aria-label` reads "Daylight: shortest 5h 54m on Dec 22, longest 6h 32m on Dec 1."
7. **Polar periods:**
   - **Polar day:** for a city at latitude 78.2 on `2026-06-20..2026-06-26`, every point is 24, and neither the "Shortest day" nor the "Longest day" dataset exists. The summary includes "(sun doesn't set)" and "no change", and the `aria-label` reads "Daylight: 24h 00m every day."
   - **Polar night:** for a city at latitude 78.2 on `2026-12-20..2026-12-26`, every point is 0, and the summary includes "(sun doesn't rise)".
8. **Compare:** with Oslo (id 7, lat 59.91) set as the compare city for city 5:
   - The chart has a dataset "Oslo · Daylight" with `borderColor` equal to the computed `--chart-compare` and `borderDash` `[2, 3]`.
   - The main line is labelled "<main> · Daylight".
   - The summary has a sentence starting "Oslo:".
   - All of this holds even when Oslo's readings request fails.
   - With no compare city, there is no compare dataset and the label is "Daylight". `Wx.followed` entries include `lat`.
   - **Southern hemisphere:** with Sydney (lat −33.87) as the main city, Oslo as the compare city and the range `2026-01-01..2026-12-31`:
     - the "Shortest day" mark is on Jun 22 (9h 54m)
     - the "Longest day" mark is on Dec 22 (14h 24m)
     - no mark is drawn for Oslo
9. **Independent of Source and unit:** switching the Source radio or °C/°F leaves every daylight value unchanged and makes no Supabase call.
10. **States:**
    - `#history-daylight-card` is hidden while loading, on a readings error, in the empty state, and when the city is gone.
    - With `window.Chart` present and `city.lat` set to `null`, the card is hidden, `#history-charts-msg` stays hidden, and the temperature chart shows.
    - With `window.Chart` undefined, the card is hidden and "Charts are unavailable right now." shows.
11. **Demo:** in demo mode, with two mocked cities that have `lat`, the Daylight chart and its compare line render with no Supabase call.
12. **Phone, keyboard, dark mode:**
    - At 400px on a 12-month period with a compare city, `document.documentElement.scrollWidth` is at most the viewport width.
    - The History Tab order is the same as before this spec.
    - `--chart-daylight` is defined on `:root` and in both dark blocks. With `data-theme="dark"`, the main dataset's `borderColor` equals the computed dark `--chart-daylight`.

## Open questions

None. All five were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane, issue #6)

GitHub issue #6, "Build: Daylight hours", was opened by the owner from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The five open questions were decided as the spec recommended:
1. **Change format:** minutes and seconds ("+2 min 13 s", "−48 s", "No change"), not whole minutes.
2. **Empty periods:** the Daylight chart is hidden with the other charts when the period has no readings. Showing it alone may be a follow-up.
3. **Card position:** the last chart card, after Weekly/Monthly averages.
4. **Compare marks:** none. Shortest and longest are marked for the main city only. The compare city's latest value and change are in the summary.
5. **Colour:** a new token, `--chart-daylight`, on `:root` and in both dark blocks. `--chart-day` is not reused.
