# 0025 Good days for hobbies

## Request

> "Build: Good days for hobbies" (GitHub issue #13, opened by the owner from the daily idea email, auto lane)
>
> Idea: "A "Good days" card in History turns the saved readings into days you could have enjoyed your hobby. Pick an activity chip (Run, Cycle, Washing line, Starry night) and it says e.g. "Oslo gave you 9 good running days this month, Lisbon 22", with a strip of marked days that jump to their table row. Works with Compare, so you see which of your cities suits your hobby."
>
> Why: "People judge weather by what they can do in it: pleasant-day maps, runners' temperature and dew-point rules and Japan's long-running laundry drying index all reframe raw numbers as good or bad days."
>
> How it fits: "Frontend only: a new IIFE file using readings already collected (temperature, feels-like, humidity, wind, precipitation, weather code; Day slot for Run, Cycle and Washing line, Night slot for Starry night), the Source switch, Compare and demo mode. Fixed, documented rules per activity, shown in a "How we count" note. No new data source, table or function."
>
> Size: "Medium: one card, four fixed rules, strip and Compare. First slice has no custom thresholds."

## Goal

On a city's History page, a "Good days" card lets the visitor pick one of four activities. It counts how many days in the chosen period met that activity's fixed weather rule, for the chosen source, and gives the compare city's count too. A strip of the period's days marks the good ones, and each good day jumps to its row in the table.

## Scope

In:
- **Data already in the browser (checked 2026-12-23):**
  - `readings` has `temperature_c`, `feels_like_c`, `humidity_pct`, `wind_speed_ms`, `precipitation_mm` (all `real`, metric) and `weather_code` (`text`) per city, source, local date and slot (`supabase/migrations/0002_cities_readings.sql`).
  - `history.js` selects all of them in `COLS` for the main city and the compare city. The `demo` function returns all of them in `READING_COLS` (`supabase/functions/demo/logic.ts`).
  - **Feels-like is not used.** MET Norway never gives it (`parseMet` stores `null`), so a rule built on it would have no data for the MET Norway source. The runners' rule uses a dew point worked out in the browser from temperature and humidity instead.
  - **No cloud cover is stored.** Starry night uses the weather code. Open-Meteo stores a WMO number and MET Norway a symbol code (`clearsky_night`, `fair_night`, and so on), and `Wx.condition` (`common.js`) already maps both to one label.
  - `precipitation_mm` is the source's amount around the reading time: Open-Meteo's `current.precipitation` and MET Norway's `next_1_hours` amount. It is not a daily total, and the rules treat it as "wet at the time of the reading".
- **Card** in `index.html`, inside `.history-charts`, directly after `#history-humidity-card` and before `#history-air-card`:
  - `section.chart-card#history-good-card` with `h3#history-good-title` "Good days".
  - `fieldset#history-good-activity` with the legend "Activity" and four radio inputs (`name="history-good-activity"`, values `run`, `cycle`, `laundry`, `stars`) labelled "Run", "Cycle", "Washing line" and "Starry night", styled as chips (the existing `.segmented` pattern may be reused).
  - `p#history-good-summary` (`aria-live="polite"`) for the count sentence.
  - `div#history-good-strip`, the day strip.
  - `p.chart-empty#history-good-empty` (hidden by default).
  - `details#history-good-how` with the summary "How we count", listing the four rules.
- **Code:**
  - A new IIFE file `goodday.js`, loaded with a local `<script>` tag after `history.js`. It holds the four rules, the dew point and the card's rendering, and shares only through `window.Wx`.
  - Its pure rule function is published as `Wx.goodDay(activity, rec, source)` for the tests. It returns `"good"`, `"bad"` or `"none"` (no data) for one date's readings.
  - A small hook in `history.js`. History doesn't publish its rows today, so it adds:
    - `Wx.historyView()`, which returns `null` when History shows no content. Otherwise it returns `{ city, range, source, g, compare }`, where `compare` is `{ name, status, g }` or `null`.
    - A `wx-history-render` event on `document` at the end of every `render()`.
    - `Wx.historyShowDay(date)`, which does what `showAgreeDay` does today: it turns the table to the date's page, highlights the row and focuses its date cell.
  - Styles go in `style.css`.
- **Tests:** a "Good days" group in `tests/tests.js`.
- **Design:** the card changes how History looks. Under stage 1b, the orchestrator decides whether a short design brief is needed for the chips and the strip.

Out:
- Any Supabase change: no migration, Edge Function change or deploy, secret, RLS change or new request. No new library, external URL or CDN script.
- Custom or user-set thresholds, more activities, and per-user saved hobbies.
- Feels-like, cloud cover, gusts, moon phase, darkness or sunset checks (see *Stop conditions*).
- Strips for the compare city. The compare city gets a count only.
- Changes to the tiles, the other charts, Your cities cards, notifications, digest, chat, Landing and the Android app.

## Behavior

**Rules** (fixed; every value is taken with `value(rec, slot, field, source)`, the same as the table)
- Each activity looks at **one slot per date**: **Day (12pm)** for Run, Cycle and Washing line, and **Night (12am)** for Starry night. A date is a good day when that slot passes.
- All comparisons use the metric values before any rounding, and every bound is inclusive. Wind in km/h is `wind_speed_ms × 3.6`.
- **Dry** means `precipitation_mm < 0.1`.
- **Wet code** means `Wx.condition(weather_code)` is one of `"Drizzle"`, `"Rain"`, `"Sleet"`, `"Snow"` or `"Thunderstorm"`.
- **Dew point** uses Magnus with `a = 17.62` and `b = 243.12`: `γ = ln(RH/100) + a·T/(b+T)`, then `Td = b·γ/(a−γ)`, with `T` in °C. A humidity below 1% is treated as 1%.

| Activity | Slot | Good when (all of) | Required fields |
|---|---|---|---|
| Run | Day | temperature 5 to 20 °C; dew point ≤ 15 °C; wind ≤ 25 km/h; dry; no wet code | temperature, humidity, wind, precipitation |
| Cycle | Day | temperature 10 to 25 °C; wind ≤ 20 km/h; dry; no wet code | temperature, wind, precipitation |
| Washing line | Day | temperature ≥ 12 °C; humidity ≤ 65%; wind 4 to 35 km/h; dry; no wet code and not `"Fog"` | temperature, humidity, wind, precipitation |
| Starry night | Night | condition `"Clear"` or `"Mostly clear"`; dry | weather code, precipitation |

**Note for the developer (condition labels, checked in `common.js` on 2026-12-23).** The rules compare the exact strings `Wx.condition` returns. Use these strings and don't copy the WMO or MET Norway tables into `goodday.js`.
- The full set is `"Clear"`, `"Mostly clear"`, `"Partly cloudy"`, `"Cloudy"`, `"Fog"`, `"Drizzle"`, `"Rain"`, `"Sleet"`, `"Snow"`, `"Thunderstorm"`, and `"–"` (en dash) for a null or unknown code.
- Open-Meteo WMO codes map like this:
  - 0 is Clear, 1 is Mostly clear, 2 is Partly cloudy and 3 is Cloudy.
  - 45 and 48 are Fog, and 51–57 are Drizzle.
  - 61–67 and 80–82 are Rain, 71–77 and 85–86 are Snow, and 95–99 are Thunderstorm.
- MET Norway symbol codes lose their `_day`, `_night` or `_polartwilight` suffix first. Then:
  - Any code containing "thunder" is Thunderstorm, "sleet" is Sleet, "snow" is Snow and "rain" is Rain, checked in that order.
  - Five codes map exactly: `fog` is Fog, `partlycloudy` is Partly cloudy, `cloudy` is Cloudy, `fair` is Mostly clear and `clearsky` is Clear.
- Only MET Norway produces "Sleet".

**Missing values**
- If any **required** field of the slot is `null` (or the date has no reading for the chosen source), the date is **no data** (`"none"`). It is neither good nor bad, and it doesn't count in "out of N".
- For Run, Cycle and Washing line, the weather code is **not required**. A missing or unknown code (`"–"`) doesn't block a good day, but a wet code (or Fog for Washing line) makes the day bad.
- **Zero is real data.** A wind of 0 (calm), a humidity of 0% or a precipitation of 0 are values, not missing ones. The code checks `== null` and never uses a falsy check. A calm day fails Washing line (it needs at least 4 km/h) and passes the wind check for Run.

**Source switch**
- The rules use the chosen source, **for the main city and the compare city alike**. Under **Average**, each number is the mean of the sources that have one, the dew point comes from the averaged temperature and humidity, and the code is Open-Meteo's (or MET Norway's when Open-Meteo has none), as `value()` already does.
- Switching the source recounts both cities from memory with no request.

**Count sentence** (`#history-good-summary`, over the main city's table dates, `g.dates`)
- The noun per activity is "running days", "cycling days", "drying days" or "starry nights". A count of 1 uses the singular ("running day", "drying day", "starry night").
- Without a compare city: "<City> gave you <n> good <noun> in this period, out of <m> with readings." For example: "Oslo gave you 9 good running days in this period, out of 27 with readings." `<City>` is the short name used elsewhere in History.
- With a compare city whose readings are loaded: "<City> gave you <n> good <noun> in this period, <Other> <k>." Then a second sentence: "Out of <m> and <j> days with readings." Example: "Oslo gave you 9 good running days in this period, Lisbon 22. Out of 27 and 30 days with readings."
- The compare city is counted with the **same activity and the same chosen source** (including Average), on the **main city's dates only**, as in spec 0024. A compare reading on a date the main city has no row for is ignored.
- While the compare city is loading, or after its request fails, only the main city's sentence shows.
- When the compare city's readings are loaded but every date is no data for the activity, this follows the main sentence: "<City> gave you <n> good <noun> in this period, out of <m> with readings. <Other> has no readings for this." For example: "Oslo gave you 9 good running days in this period, out of 27 with readings. Lisbon has no readings for this."
- "In this period" stands for the chosen History period (7 days, 30 days, 90 days, 12 months or custom). See *Owner decisions*, item 1.

**Activity choice**
- The default is Run. The choice is kept in `localStorage` (`Wx.save`/`Wx.load`, key `wx-good-activity`) and used for every city and in demo mode. It isn't in the hash.
- A saved value that is not one of `run`, `cycle`, `laundry` or `stars` (or blocked storage) falls back to Run.
- Changing the activity recounts at once with no request and updates the sentence and strip.

**Strip** (`#history-good-strip`)
- It has one cell per date in `g.dates`, oldest on the left, and wraps onto more lines as needed.
- Each cell has one of three looks that differ by **shape as well as colour**: good is a filled cell with a mark, bad is an outlined empty cell, and no data is a dashed, faded cell.
- Each **good** cell is a `<button>` with `aria-label` "<date>, good <noun singular>", for example "Oct 3, good running day". Bad and no-data cells are not focusable and are `aria-hidden`. The count sentence carries the totals.
- **Unique labels:** when the strip's dates span two calendar years (for example a 12-month period from Dec 24 to Dec 23), every good cell's date includes the year, for example "Dec 24, 2025, good running day". Otherwise the date is `Wx.fmt.day` alone. So no two good buttons share an `aria-label`.
- **Keyboard:** the strip is a single Tab stop with a roving `tabindex` over the good buttons. Left and Right move to the previous or next good day, and Home and End go to the first or last. Enter or Space (or a click or tap) calls `Wx.historyShowDay(date)`: the table turns to that date's page, the row is highlighted as in spec 0021 and focus moves to its date cell. The hash, period, source and charts stay as they are.
- With 0 good days, the strip shows only bad and no-data cells and has no Tab stop.

**"How we count"** (`details#history-good-how`, closed by default)
- It lists the four rules in plain words.
- Temperatures appear in the user's unit, rounded to a whole degree. For °C: "5 to 20°C", "dew point 15°C or lower". For °F: "41 to 68°F", "dew point 59°F or lower".
- Wind uses km/h for °C users and mph for °F users (`× 0.621371`, whole numbers). For example, 25 km/h shows as 16 mph.
- Precipitation is always "below 0.1 mm".
- It ends with: "Each check uses the 12pm reading (12am for Starry night) for the chosen source. Days with a missing value are not counted."
- It also says: "Starry night looks at the sky at 12am only: it ignores the moon, and in summer far north or south midnight may not be dark."
- **Units:** switching °C/°F changes only this note's numbers. Counts never change, because the rules always run in metric.

**Empty and missing data**
- The card is part of `#history-content`, so it is hidden while loading, on a readings error, in the empty state ("No readings in this period") and when the city is gone, like the other cards. No city on screen means no card.
- When every date is no data for the chosen activity and source:
  - The sentence and strip are hidden.
  - `#history-good-empty` shows "Not enough readings to count <noun> for this source in this period." For example: "Not enough readings to count starry nights for this source in this period."
  - Switching the source or activity may bring them back.
- **Chart.js missing or failing:** the card doesn't use Chart.js, so it stays visible when "Charts are unavailable right now." shows.
- **Network:** nothing new is requested, so slow, failed or empty replies change nothing beyond today's History states.

**Demo mode (spec 0017)**
- The same card, counts, strip and compare count, built from the demo function's history and compare replies. Nothing new calls Supabase or the demo function.

**Phone, keyboard, dark mode**
- **About 400px:**
  - The card is full width, and the chips wrap.
  - The strip wraps, so a 12-month period (up to 366 cells) never scrolls sideways.
  - Good cells are the only touch targets and are at least 24 by 24 px.
  - Bad and no-data cells are smaller (about 10 by 10 px with a small gap) to keep the 12-month strip short.
- **Keyboard only:**
  - The Tab order through the card is activity radios (arrow keys between them, as native radios), strip (one stop), then "How we count".
  - The focus ring is visible on every stop.
  - Everything else in the History Tab order is unchanged. The focusable element just before the card is the satellite viewer's last enabled button, `#history-pic-newer`, or `#history-pic-older` when Newer is disabled. When both are disabled (a period with a single step), it is the temperature chart `#history-temp-chart`. The Sea temperature, Wind and Humidity cards between them have no focusable element.
  - The one just after the card is the first `#history-agree-days` button when Source agreement lists large days. Otherwise it is the table region `.table-wrap`.
- **Dark mode:**
  - Only existing tokens are used, each with both dark overrides already in place (for example `--chart-day` for good cells and the text or border tokens for the outlines).
  - No new colour token is added unless the design brief adds one with both dark overrides.

## Acceptance criteria

1. **Regression and no extras:** `tests/run.sh` prints `RESULT: PASS`. `index.html` adds only one `<script src="goodday.js">`, after `history.js`, and no external URL. Nothing under `supabase/` changes. Opening History (signed in or demo) makes the same Supabase and demo requests as before this spec.
2. **Placement and activity choice:**
   - `#history-good-card` ("Good days") sits directly after `#history-humidity-card` and before `#history-air-card`.
   - It has four radios labelled Run, Cycle, Washing line and Starry night, and Run is checked on first visit.
   - After choosing Starry night and reloading, Starry night is still checked.
   - With `wx-good-activity` set to `"swim"` in storage, Run is checked and counted.
3. **Rules (table-driven):** `Wx.goodDay(activity, rec, source)` returns these for single-source records. The slot is Day unless marked otherwise, and every value not listed passes the rule.

   | Activity | Reading | Result |
   |---|---|---|
   | Run | 20.0 °C, 60%, 6.9 m/s, 0 mm, code "1" (dew point about 12.0 °C) | good |
   | Run | 20.1 °C | bad |
   | Run | 20 °C at 80% (dew point about 16.4 °C) | bad |
   | Run | 7.0 m/s (25.2 km/h) | bad |
   | Run | 0.1 mm | bad |
   | Run | code "61" | bad |
   | Run | wind 0 | good |
   | Cycle | 25 °C, 5.5 m/s (19.8 km/h), 0 mm | good |
   | Cycle | 5.6 m/s (20.2 km/h) | bad |
   | Washing line | 18 °C, 65%, 3 m/s, 0 mm | good |
   | Washing line | 66%, or wind 0, or 10 m/s (36 km/h), or code "45" | bad |
   | Starry night | Night, 0 mm, with codes "0", "1", "clearsky_night", "fair_night" | good |
   | Starry night | Night, 0 mm, with codes "2", "3", "partlycloudy_night" | bad |
   | Starry night | a clear Day reading and no Night reading | none |
4. **Missing values:**
   - Run with `humidity_pct: null` is `"none"`.
   - Cycle with a null humidity but every required field present is judged normally.
   - Run with `weather_code: null` and passing numbers is `"good"`.
   - Starry night with a null code is `"none"`.
   - A period of 10 dates with 3 good, 4 bad and 3 none reads "… gave you 3 good … in this period, out of 7 with readings."
5. **Source switch:** take one Day reading where Open-Meteo has 21 °C and MET Norway has 19 °C (other values passing Run). It is bad under Open-Meteo and good under MET Norway and Average (20 °C). The sentence and strip update without a request.
6. **Units:** after switching to °F, the counts and strip are unchanged and no request is made. "How we count" shows "41 to 68°F" and "16 mph" for Run. Back in °C it shows "5 to 20°C" and "25 km/h". The note includes the 12am sentence about the moon and light summer midnights.
7. **Strip and jump:**
   - For a 7-day period the strip has 7 cells, oldest first. Only the good ones are buttons, labelled like "Oct 3, good running day".
   - Tab lands once on the strip. Right moves focus to the next good button, and End moves it to the last one.
   - Pressing Enter on a good day 40 days back in a 90-day period turns the table to the page holding that date and highlights its row. Focus moves to its date cell, and the hash is unchanged.
8. **Unique labels over a year:** take a 12-month period whose dates run from 2025-12-24 to 2026-12-23, with good days on both 2025-12-24 and 2026-12-23.
   - Those buttons are labelled "Dec 24, 2025, good running day" and "Dec 23, 2026, good running day".
   - All good buttons' `aria-label`s are unique.
   - In a 7-day period within one year, the labels have no year.
9. **Compare (same source):** set Lisbon as the compare city with its readings loaded.
   - The sentence starts "Oslo gave you 9 good running days in this period, Lisbon 22." when Lisbon has 22 good days on the main city's dates under the chosen source.
   - On a date where Lisbon's Open-Meteo reading fails Run and its MET Norway reading passes, switching the source from Open-Meteo to MET Norway raises Lisbon's count by 1 without a request. Average uses Lisbon's averaged values.
   - While Lisbon loads, or when its request fails, only the Oslo sentence shows.
   - When Lisbon is loaded but has no data for the activity, the text reads "Oslo gave you 9 good running days in this period, out of 27 with readings. Lisbon has no readings for this."
10. **Demo:** in demo mode with mocked demo history and compare replies, the same sentence and strip render, and no Supabase call is made.
11. **States:**
    - The card is hidden while loading, on a readings error, in the empty state and when the city is gone.
    - When every date is no data for the activity, `#history-good-empty` shows "Not enough readings to count starry nights for this source in this period." and the strip is hidden.
    - With `window.Chart` undefined, the card still shows its sentence and strip.
12. **Phone, keyboard, dark mode:**
    - At 400px on a 12-month period with a compare city, `document.documentElement.scrollWidth` is at most the viewport width. Good cells measure at least 24×24 px, and bad and no-data cells are smaller.
    - With Source agreement listing large days, Tab from `#history-pic-newer` (or `#history-pic-older` when Newer is disabled, or `#history-temp-chart` when both are) reaches the checked activity radio (Run by default), and Tab from "How we count" reaches the first `#history-agree-days` button. With none listed, Tab from "How we count" reaches `.table-wrap`.
    - With `data-theme="dark"`, a good cell's computed background equals the computed dark value of its token.
    - Good, bad and no-data cells also differ by border style or mark, not by colour alone.

## Stop conditions

None apply. Every field the rules need is in `readings` (migration 0002), `history.js` already loads it for the main and compare cities, and the `demo` function already returns it. The work is frontend only (`goodday.js`, a small hook in `history.js`, `index.html`, `style.css`, tests), so the auto lane can continue to stage 2.

Backend work would be needed, and the auto lane must stop, if the owner later wants any of these:
- feels-like for MET Norway (not provided by that source)
- cloud cover, gusts or visibility (not collected)
- moon phase or real darkness for Starry night
- daily precipitation totals instead of the amount at the reading time

If the developer finds a field missing, they stop and report it rather than change anything under `supabase/`.

## Open questions

None. All six were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane, issue #13)

The owner opened GitHub issue #13, "Build: Good days for hobbies", from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The six open questions were decided as the spec recommended:
1. **Period:** count over the chosen History period and say "in this period", not over a calendar month. A month view could be a later slice.
2. **Thresholds:** the four rules as written in *Behavior*. They can be tuned later with a fast-lane change.
3. **Feels-like:** not used, because MET Norway has none. Run uses a dew point from temperature and humidity instead.
4. **Starry night at 12am:** accepted for the first slice. "How we count" says that the moon is ignored and that summer midnights far north or south may not be dark.
5. **Card position:** directly after Humidity and before Air quality.
6. **Remembering the activity:** in `localStorage` (`wx-good-activity`) for all cities, not in the URL hash. An unknown saved value falls back to Run.
