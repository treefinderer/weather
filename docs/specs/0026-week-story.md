# 0026 Week in a story

## Request

> "Build: Week in a story" (GitHub issue #12, from the daily idea email, auto lane)
>
> "A "Week in a story" card at the top of History (and a one-line teaser on each city card) tells the last 7 days of the chosen city in three or four plain sentences, e.g. "A grey, mild week in Oslo. Tuesday night brought the season's first frost (-2°C), and Thursday's 9° swing was the biggest since November. The two sources agreed closely." Each highlighted fact is a link that jumps to that day in the table. Older weeks can be read with Previous / Next."
>
> Why: "People remember weather as stories (the frosty Tuesday, the windy weekend), not as columns; gardeners and phenology volunteers log 'firsts' such as first frost. The app already holds a personal record but only shows it as numbers and charts."
>
> How it fits: "Rule-based sentences in the browser (no AI call, no new library) from data already collected: readings (temperature, condition, wind, humidity), the Source switch, source agreement and the season's earlier readings for 'firsts' and 'biggest since'. Works with °C/°F, demo mode, keyboard and 400px. Frontend only: no new data source, table, column, Edge Function or key."
>
> Size: "Medium: one new IIFE file with a small sentence engine and one card."

## Goal

At the top of a city's History, a "Week in a story" card describes the newest week in three or four plain sentences, built by fixed rules from the readings History has already loaded. Each highlighted day is a button that shows that day's row in the table. Previous and Next step through the other weeks in the loaded period.

## Scope

In:
- **New file `story.js`**: an IIFE loaded after `history.js` (a local `<script src="story.js?v=…">`). It holds the sentence engine and renders the card. It shares only through `window.Wx`. The pure engine is published as `Wx.weekStory(input)` so the tests can call it (see *Engine*).
- **The `history.js` hooks that spec 0025 added for Good days**, reused here:
  - `Wx.historyView()` returns the city `{ id, name }`, the `range` `{ from, to }` and the `source` on show, or `null` when History shows no content. This spec adds `rows` to it: the raw readings rows as loaded (signed in or demo). `name` is the short name Good days uses, with the country or region added when two followed cities share a name.
  - `Wx.historyShowDay(date)` does what a Source agreement day button does today (spec 0021, `showAgreeDay`): it turns the table to the page that holds the date, puts `is-agree-target` on that row, scrolls to it and focuses its date cell. The highlight clears under the same rules as in spec 0021.
  - At the end of every `render()`, including the empty and hidden cases, `history.js` fires a `wx-history-render` event on `document`.
- **Markup** in `index.html`: `section.story-card#history-story` with `aria-labelledby="history-story-title"`, as the first child of `#history-content`, before `#history-stats`. It contains:
  - `h3#history-story-title` "Week in a story"
  - `div#history-story-live` with `aria-live="polite"`, holding:
    - `p#history-story-range`, for example "Oct 21 – Oct 27"
    - `p#history-story-text`
  - `button#history-story-prev` "Previous week" and `button#history-story-next` "Next week"
  - `p#history-story-hint`
  - a hidden `p#history-story-desc` "Shows this day in the table"
- **Styles** in `style.css`, using existing tokens only. The fact buttons look like inline links. The designer adds a short brief, `docs/design/0026-week-story.md`.
- **Tests:** a "Week in a story" group in `tests/tests.js`.

Out:
- **The city-card teaser** (auto-lane decision 1, the spec's recommendation). The cards load only `latest_readings` (the newest day and night per source). A teaser would need 7 days of readings for every followed city: one more Supabase query when signed in, and up to 10 extra demo function calls in demo mode. It is left to a later slice. The History card is useful on its own.
- **New requests** (auto-lane decision 2, the spec's recommendation). The card makes no Supabase or demo function call. It uses only the period History has loaded, so "firsts" and "biggest since" look back only as far as that period.
- Air quality, UV, pollen, sea temperature, daylight, pictures and the compare city. The story describes the main city only.
- Humidity and precipitation sentences. Humidity rarely makes a story, and the 12-hourly precipitation values don't give daily totals.
- Any Supabase change, Edge Function, key, library, hash change or AI call.

## Behavior

**Input**
- The card uses `Wx.historyView()` each time `wx-history-render` fires.
- When it returns `null`, nothing is rendered. The card is inside `#history-content`, so it is hidden while loading, on error, when the city is gone, and in the "No readings in this period" state.

**Values per date and slot** (the same rules as the History table)
- **Source:** the values follow the Source radios. For Average, temperature and wind are the mean of the sources that have a value. For conditions, Open-Meteo's code is used, or MET Norway's when Open-Meteo has none.
- **Labels:** a condition label comes from `Wx.condition(code)`. A label of "–" counts as no condition.
- **Units:** all rules are applied in metric, comparing values rounded to 1 decimal. The unit only changes how numbers are displayed. Switching °C/°F never changes which facts are chosen.

**Weeks**
- **Anchor:** the newest date in `rows` that has a temperature from any source.
- **Week 0:** the anchor date and the 6 dates before it. Week *k* is 7 × *k* days earlier.
- **Range label:** "Oct 21 – Oct 27", using `Wx.fmt.day` and an en dash.
- **Previous week:** disabled when the shown week's first date is on or before the period's `from`.
- **Next week:** disabled on week 0.
- **Hint:** when Previous is disabled and the period is shorter than 12 months, the hint reads "Choose a longer period to read older weeks." Otherwise the hint is empty.
- **Keeping the week:** a °C/°F switch (also through Settings), a Source change, a compare city change, a colour scheme change or a late air or picture load keeps the shown week. A change of city or period goes back to week 0.
- **Focus:** if a button becomes disabled while it has focus, focus moves to the other week button.

**Lookback**
- The *lookback* is every loaded date before the shown week's first date.
- It is *long* when it has at least 14 dates with a temperature for the chosen source.

**Sentences, in this order** (fixed thresholds: auto-lane decision 4, the spec's recommendation)

1. **Summary** (always, when the week has enough readings): "A {sky}, {temp} week in {city name}."
   - When no slot in the week has a condition, the sky word is left out: "A {temp} week in {city name}."
   - **{temp}** comes from the mean of all of the week's Day and Night temperatures, in °C:
     - below 0: "freezing"
     - below 5: "cold"
     - below 10: "cool"
     - below 18: "mild"
     - below 25: "warm"
     - otherwise: "hot"
   - **{sky}** comes from the week's slots that have a condition. The first rule that matches wins:
     - "snowy": at least 2 slots are Snow or Sleet
     - "wet": at least 30% are Rain, Drizzle or Thunderstorm
     - "grey": at least 50% are Cloudy or Fog
     - "clear": at least 50% are Clear or Mostly clear
     - "mixed": none of the above
2. **Highlights:** up to two. The candidates are tried in the order below, and any that don't apply are skipped. The first two that apply are used.
   - In each highlight, the day phrase is a `<button type="button" class="story-fact">`.
   - The button has `data-date`, `data-fact` (`frost`, `swing`, `wind` or `warmest`) and `aria-describedby="history-story-desc"`.

   The candidates:
   - **Frost:** applies when a week reading is below 0.0°C.
     - The fact is the earliest such date, at its lowest reading (Night if equal).
     - With a long lookback that has no reading below 0.0°C: "{Day phrase} brought the first frost since {lookback's oldest date} ({temp})."
     - With a short lookback: "{Day phrase} dropped below freezing ({temp})."
     - With a long lookback that already had frost, there is no frost highlight.
   - **Swing:** a date's swing is |Day − Night| on that date, and it needs both.
     - Applies when the week's largest swing is at least 5.0°C. On a tie, the oldest date wins.
     - Let X be the newest earlier loaded date whose swing is at least as large.
     - When X is at least 14 days before the swing's date: "{Weekday}'s {swing} swing was the biggest since {X}."
     - When the lookback is long and has no such X: "{Weekday}'s {swing} swing was the biggest since {lookback's oldest date}."
     - Otherwise: "{Weekday}'s {swing} swing was the week's biggest."
     - The button is "{Weekday}'s".
   - **Wind:** applies when a week reading is at least 10.8 m/s (Beaufort 6).
     - The fact is the highest reading. On a tie, the oldest date wins, and on the same date, Day wins.
     - Text: "{Day phrase} was the windiest, at {wind}."
   - **Warmest:** the last candidate. It always applies when the week has a temperature, so it fills the second place (or the only place) when fewer than two of the others apply.
     - The fact is the highest Day or Night reading. On a tie, the oldest date wins, and on the same date, Day wins.
     - Text: "The warmest reading was {day phrase} ({temp})."
3. **Sources** (only when the week has at least 4 pairs from `Wx.sourceGaps`, whatever the Source choice). Let *m* be the mean |gap| in °C:
   - m ≤ 1.0: "The two sources agreed closely."
   - m ≤ 2.0: "The two sources mostly agreed."
   - otherwise: "The two sources often disagreed, by {X} on average."
   - X uses the spec 0021 rounding: "3.0°C" or "5.4°F".

**Phrases and formatting** (all from the engine's own `unit` argument; see *Engine*)
- **Day phrase:** for a Day reading, "{Weekday} at noon". For a Night reading, "the night into {Weekday}" (auto-lane decision 3, the spec's recommendation: the 12am reading begins that date). At the start of a sentence, the first letter is capitalised.
- **Weekday:** the English weekday of the ISO date, worked out in UTC.
- **{temp}:** `String(Math.round(v))` followed by "°C". In °F, `v` is first converted with `c × 9/5 + 32` and "°F" is used. This is the same text `Wx.fmt.temp` gives, so −2°C reads "-2°C".
- **{wind}:** `String(Math.round(ms × 3.6))` followed by " km/h". In °F, `ms × 2.236936` and " mph" are used. This is the same text `Wx.fmt.wind` gives.
- **{swing}:** the °C swing, first rounded to 2 decimals to drop floating-point error (16.4 − 7.9 is 8.5, shown as 9), then rounded to a whole number, followed by "°C". In °F, the swing is × 9/5 rounded to a whole number, followed by "°F", with no +32 offset.
- **Dates:** `Wx.fmt.day`.

**Empty week**
- A week with fewer than 3 dates that have a temperature for the chosen source shows "Not enough readings to tell this week's story yet (N of 7 days recorded)."
- It has no fact buttons. Previous and Next still work.

**Engine**
- `Wx.weekStory({ rows, source, cityName, from, weekEnd, unit })` is pure. `unit` is `"C"` or `"F"`.
- It formats every number from its own `unit` argument, using the rules above. It never reads the global `Wx.unit`, and it doesn't call `Wx.fmt.temp` or `Wx.fmt.wind`, because those read `Wx.unit`. So a test gets the same text for the same input whatever the page's unit is.
- The card calls it with `unit: Wx.unit`.
- It returns:
  - `sentences`: an array of sentences. Each sentence is an array of parts, either a string or `{ text, date, fact }` for a button.
  - `empty`: a boolean.
- The card joins the sentences with spaces, so the text content reads as plain prose.

**Link to the table**
- Activating a fact button calls `Wx.historyShowDay(date)`.
- The table turns to the page that holds the date, only that `tr[data-date]` gets `is-agree-target`, and focus moves to its date cell. The hash, period, charts and viewer don't change.
- Paging, a period, city, Source or unit change, and choosing a compare city clear the highlight, as in spec 0021.

**Re-rendering and screen readers**
- The card re-renders on every `wx-history-render`. It rewrites `#history-story-range` and `#history-story-text` only when the range or the story changed.
- So Previous and Next announce the new range and story once through `#history-story-live`, and unrelated renders (an air load, for example) announce nothing.
- If a fact button had focus and the text was rewritten, focus returns to the button with the same `data-date` and `data-fact`. That pair is unique even when two facts fall on the same date, as in check 11's fixture, where frost and the biggest swing are both on Oct 21. When no such button remains, focus goes to `#history-story-title`, which has `tabindex="-1"`.

**Demo mode:** `rows` holds the demo rows already loaded. Nothing calls Supabase or the demo function, and the demo unit toggle updates the numbers.

**Network:** there are no new requests. Slow, failed or empty replies behave as History does today. A reply with one source only has no Sources sentence.

**Phone, keyboard, dark mode**
- **About 400px:** the card is full width, the text wraps, the week buttons wrap, and the page has no sideways scroll.
- **Keyboard:**
  - The only new Tab stops are the fact buttons (in reading order), then Previous week, then Next week.
  - Each shows the `--focus` ring, and Enter and Space activate it.
- **Dark mode:** the card uses only existing tokens that have both dark overrides. Fact buttons are underlined, so they don't rely on colour alone.

## Acceptance criteria

The fixture is city 5, named "Bergen", at `#history/5/30d/avg`, with today Oct 27, 2026 in the city's time zone. Unless stated otherwise:
- The unit is °C.
- Open-Meteo and MET Norway have equal values, the condition is Cloudy (code 3), and the wind is 4 m/s.
- Sep 28 to Oct 20: Day 12°C and Night 6°C, except Oct 2, which has Day 15 and Night 5.
- Oct 21 to Oct 27: Day 9 and Night 4, except Oct 21 (Wed), which has Day 6 and Night −2, and Oct 23 (Fri), which has Day 10 and Night 1.

1. **Regression:** every existing check passes and `tests/run.sh` prints `RESULT: PASS`. The only new `<script>` is the local `story.js`, and `index.html` adds no external URL. Opening History makes no request beyond today's, signed in or in demo mode.
2. **Card placement:**
   - `#history-story` is the first child of `#history-content`. It has `aria-labelledby="history-story-title"`, the title "Week in a story", and the range "Oct 21 – Oct 27" inside the `aria-live` `#history-story-live`.
   - The card is hidden while loading, on a readings error, when the city is gone, and in the "No readings in this period" state.
3. **Story (°C):** `#history-story-text` reads exactly:

   "A grey, cool week in Bergen. The night into Wednesday brought the first frost since Sep 28 (-2°C). Friday's 9°C swing was the biggest since Oct 2. The two sources agreed closely."
4. **Fact buttons:** there are exactly two `button.story-fact`:
   - "the night into Wednesday", with `data-date="2026-10-21"` and `data-fact="frost"`
   - "Friday's", with `data-date="2026-10-23"` and `data-fact="swing"`

   Both have `aria-describedby` pointing to text "Shows this day in the table".
5. **°F:**
   - Switching to °F, with no Supabase call, gives "(28°F)" and "16°F swing". The summary and the chosen facts are unchanged.
   - `Wx.weekStory` called with `unit: "F"` returns that same text while the page's `Wx.unit` is "C", and the reverse also holds.
6. **Previous and Next:**
   - Next week is disabled on the newest week.
   - Previous week shows "Oct 14 – Oct 20" and the text "A grey, cool week in Bergen. Wednesday's 6°C swing was the week's biggest. The warmest reading was Wednesday at noon (12°C). The two sources agreed closely."
   - Two more Previous presses reach "Sep 30 – Oct 6". One more reaches "Sep 23 – Sep 29", which shows "Not enough readings to tell this week's story yet (2 of 7 days recorded).", has Previous disabled, and has the hint "Choose a longer period to read older weeks."
   - Changing Source or unit keeps the shown week. Changing the period goes back to week 0.
7. **Frost rules:** only the frost sentence is checked here.
   - On `#history/5/7d/avg` (short lookback), the frost sentence reads "The night into Wednesday dropped below freezing (-2°C)."
   - With a −1°C Night added on Oct 10 (on 30d), the text contains no frost sentence (neither "frost" nor "freezing").
   - A reading of exactly 0.0°C is not frost.
8. **Wind, sky and empty sky:** these are each a separate `Wx.weekStory` fixture with `unit: "C"`, for the week Oct 21 to Oct 27, with no frost and no swing of 5.0°C or more.
   - One 12 m/s Day reading on Oct 25 gives "Sunday at noon was the windiest, at 43 km/h.", followed by the warmest sentence.
   - Changing that reading to 10.7 m/s removes the wind sentence.
   - 5 of 14 slots Rain and the rest Clear gives "wet". 2 Snow slots give "snowy".
   - No conditions at all, with a week mean of 7°C, gives a summary of "A cool week in Bergen."
9. **Sources sentence:**
   - With MET Norway 3.0°C lower than Open-Meteo on every slot of the week: "The two sources often disagreed, by 3.0°C on average." With `unit: "F"`, the same sentence says "5.4°F".
   - With Open-Meteo rows only, there is no Sources sentence.
   - Switching the Source radio to MET Norway doesn't change the Sources sentence.
10. **Link to the table:** the fixture is `#history/5/90d/avg`, where all 90 dates have readings with Day 12 and Night 6. The only reading below 0°C is a −3°C Night on the 40th newest date.
    - Pressing Previous week 5 times shows the week that holds that date.
    - Its frost fact button shows "Days 32–62 of 90", gives only that row `is-agree-target`, focuses its date cell and leaves the hash unchanged.
    - Pressing Older then clears the highlight.
11. **Re-render stability:**
    - A `wx-history-render` caused by an air quality load finishing leaves `#history-story-live` untouched (no mutation is observed) and keeps the shown week.
    - **Same-date focus:** use the base fixture with Oct 21 changed to Day 10 and Night −2.
      - Oct 21's swing is 12, larger than Oct 23's 9. No earlier loaded date has a swing of 12 or more (Oct 2 has 10), and the lookback is long.
      - The week mean is 84 / 14 = 6.0, so the week is still "cool".
      - The text reads "A grey, cool week in Bergen. The night into Wednesday brought the first frost since Sep 28 (-2°C). Wednesday's 12°C swing was the biggest since Sep 28. The two sources agreed closely."
      - Both buttons have `data-date="2026-10-21"`, with `data-fact` "frost" and "swing".
      - With the "Wednesday's" (swing) button focused, switching to °F rewrites the text, which then contains "(28°F)" and "Wednesday's 22°F swing" (12 × 9/5 = 21.6). Focus is on the `data-fact="swing"` button again.
    - In demo mode, the card renders from the demo rows with no extra demo function call.
12. **Phone, keyboard, dark mode:**
    - At 400px, `document.documentElement.scrollWidth` is at most the viewport width.
    - Tab reaches the fact buttons, then Previous week and Next week. Each shows a focus ring, and Enter activates it.
    - With `data-theme="dark"`, every colour the card uses is a token with both dark overrides.

## Open questions

None. All four were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane, issue #12)

The owner approved the idea and this lane through issue #12; these four answers are the spec's recommendations, taken by the auto lane, not choices the owner made.

What this means for the slice: it cuts the city-card teaser that the issue asked for, and the issue's "season's first frost" becomes "first frost since {date}".

1. **City-card teaser:** cut to a later slice. It needs 7 days of readings for every followed city (one extra Supabase query, or up to 10 demo function calls), and the History card stands on its own.
2. **Lookback:** "firsts" and "biggest since" look back only over the period History has loaded, so every sentence is true and nothing new is requested. The wording is "first frost since {date}", not "season's first frost". A season lookback may follow later.
3. **12am wording:** a Night reading is "the night into {Weekday}", which matches the row the button opens.
4. **Thresholds:** fixed values for this slice:
   - frost below 0.0°C
   - a swing of at least 5°C
   - wind of at least 10.8 m/s
   - sources agreeing closely at a mean gap of 1.0°C or less, and mostly agreeing at 2.0°C or less
   - fixed °C bands for the temperature words
