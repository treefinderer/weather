# 0018 Compare cities

## Request

> "Build: Compare cities" (GitHub issue #3, from the daily idea email, auto lane)
>
> "In History, a "Compare with" picker lets you choose a second followed city. Its temperature line (and air quality or UV where shown) is drawn over the first city's on the same chart, and the summary tiles show the difference, e.g. "Oslo 3.1 C colder on average". Works by keyboard and at 400px."
>
> Why: "People following several cities want to see how they differ over time. A history-first comparison of your own recorded readings is missing."
>
> How it fits: "Frontend only: reuses the readings already stored per city, the existing Chart.js charts and the Source and Period controls. No new data source, no Supabase change. Distinct from "Compare with normal" (city vs its own climate); this is city vs city."

## Goal

On a city's History page, a visitor can pick a second city they follow. That city's temperatures, AQI and UV are drawn on the same charts for the same period and source, and a tile says how much warmer or colder it was on average.

## Scope

In:
- **Picker:** a `select#history-compare` labelled "Compare with", in the History controls card.
- **Followed list:** `cities.js` publishes the list it already loads. This adds no request.
  - `Wx.followed` is an array of `{ id, name, admin1, country, timezone }` in followed order, or `null` until a list has loaded.
  - `Wx.followedFailed` is `true` only after the list load has failed. It is `false` otherwise, including while loading. A later successful load sets it back to `false`.
  - `cities.js` fires a `wx-followed` event on `document` whenever either value changes: a load, a failed load (with `Wx.followed` still `null`), an add, a remove, or a sign-out.
  - In demo mode, `history.js` uses `Wx.demo.cities` instead.
- **Compare data:** the compare city's readings and air rows for the same `from`–`to` dates as the main city.
  - A signed-in user gets them with the existing `fetchRows` and air loader. RLS already limits them to followed cities.
  - Demo mode uses one `Wx.demo.history(compareId, from, to)` call.
  - Both use the existing caches, keyed by city and period.
- **Charts:** compare lines on the temperature chart, the "Air quality (European AQI)" chart, and the UV line of the "UV and pollen" chart.
- **Tile:** one "Difference" tile in `#history-stats`.
- **Hash:** an optional fifth part, `#history/<id>/<period>/<source>/<compareId>`.
- **Styles:** a new colour token `--chart-compare` on `:root` and in both dark blocks. A designer brief `docs/design/0018-compare-cities.md` covers the picker's place in the card, the compare line styles, the legend and the tile.
- **Tests:** a "Compare cities" group in `tests/tests.js`, with Supabase and the demo endpoint mocked.

Out:
- Any Supabase change: no migration, Edge Function, cron job, secret or RLS change. No new library, `<script>` tag or external URL.
- Comparing more than two cities.
- Compare columns in the table, compare lines on the Weekly/Monthly averages chart, compare pollen lines, and an AQI or UV difference tile.
- The picture viewer, which stays on the main city only.
- Comparing with a city the user doesn't follow, or with "normal" climate.
- Your cities, Settings and Landing. The only `cities.js` change is publishing `Wx.followed`, `Wx.followedFailed` and the `wx-followed` event.

## Behavior

**Picker**
- `select#history-compare` sits in its own field, `.history-field`, with `<label for="history-compare">Compare with</label>`. It comes after the Source fieldset and its hints and before the Custom range panel, in both DOM and Tab order.
- Its first option is "None" (value `""`). Then come the followed cities in followed order, leaving out the city on show. Each option's text is the full place name, as in the History title, and its value is the city id.
- **Hidden when there is nothing to compare:** the whole field is `hidden` (so it is out of the Tab order) when:
  - the followed list (or the demo list) has fewer than 2 cities
  - `Wx.followed` is `null`, while the list loads or after it failed
  - the view is in the "gone" state
- When `wx-followed` fires, the options are rebuilt. If the compare city is no longer followed, the comparison ends (see *Hash*).
- Changing the picker sets the hash with `go()`. "None" removes the fifth part.

**City names in labels**
- Chart labels, the legend, the `aria-label`, the messages and the tile use the city's short `name`, for example "Oslo".
- **Two cities with the same short name:** when another followed city has the same `name`, the label adds ", <country>". If the country is the same too, it adds ", <admin1>" instead.
- The picker options keep the full place name.

**Hash**
- `go()`, the Period select, the Source radios and Custom Apply all keep the compare part when they change the hash.
- **Dropping a bad part:** once a list is available, the hash is corrected with `replaceHash` (no new history entry) and the fifth part is dropped when:
  - the part isn't all digits
  - it equals the main city id
  - it names a city that isn't in the followed (or demo) list
- **Not loaded yet** (`Wx.followed` is `null` and `Wx.followedFailed` is `false`): a well-formed compare part is kept and nothing is drawn for it. When `wx-followed` brings the list, the part is checked as above.
- **Load failed** (`Wx.followedFailed` is `true`): the part is dropped with `replaceHash`, and the picker stays hidden. This is the only case where a part is dropped without a list to check it against.
- Browser Back and Forward move the picker along with the hash.
- A card's History button opens without a compare part, so the picker shows "None".

**Loading the compare city**
- **When it loads:** it starts when a compare city is set, or the period changes while one is set.
  - It runs in parallel with the main city's loads and never holds up the main city's table, tiles or charts.
  - The main city's period is already cached, so setting a compare city requests only the compare city's data.
- **Messages:** a polite status line `#history-compare-msg`, under the picker, shows:
  - "Loading Oslo…" while the load runs, and clears when it ends
  - "No readings for Oslo in this period." when the reply has no readings for the period
  - "Couldn't load Oslo's readings." when the request fails or times out
- **Failures** aren't cached. Choosing the city again, changing the period or reopening History tries again.
- **Stale replies:** a reply that arrives after the compare city, period or main city has changed is dropped (the existing `seq` pattern).
- **Air rows:** if the compare city's air load fails, or `air_quality` doesn't exist, no compare AQI or UV line is drawn, and no extra message shows.
- **Re-rendering from memory:** changing the source, °C/°F, the colour scheme or the table page re-renders the compare lines and tile without a request.

**Values**
- **Source:** compare values use the selected source with the same `value()` rule. Average is the mean of the sources that have a value.
- **Dates:** both cities are matched on `local_date` and slot, each in its own local time.
- **Main city's dates:** the chart's x-axis stays the main city's table dates. A compare date outside them isn't drawn.
- **Gaps:** a missing compare value is a gap (null), and no line crosses it.

**Charts**
- **Without a compare city:** every chart is exactly as today, with the same datasets, labels and legend.
- **Dataset labels with a compare city** (Main and Compare are the city labels above):

  | Chart | Main city's datasets | Compare city's datasets |
  |-------|----------------------|-------------------------|
  | Temperature | "Main · Day (12pm)", "Main · Night (12am)" | "Compare · Day (12pm)", "Compare · Night (12am)" |
  | AQI | "Main · Day (12pm)", "Main · Night (12am)" | "Compare · Day (12pm)", "Compare · Night (12am)" |
  | UV and pollen | "Main · UV (12pm)", then the pollen lines with their existing labels ("Alder", "Birch", "Grass") | "Compare · UV (12pm)" |

  The main city's datasets come first, in their existing order.
- **Line styles:** the main city's lines keep their current colours, dashes and markers. The compare lines use `--chart-compare`, and also differ by dash and marker, so colour is never the only signal.

  | Chart | Line | Dash | Marker |
  |-------|------|------|--------|
  | Temperature and AQI (both built by `lineConfig`) | Main Day | `[]` (solid) | `circle` |
  | | Main Night | `[6, 4]` | `rect` |
  | | Compare Day | `[2, 3]` | `triangle` |
  | | Compare Night | `[12, 4]` | `star` |
  | UV and pollen (`UVP_LINES`) | Main UV | `[]` (solid) | `circle` |
  | | Alder | `[3, 3]` | `rect` |
  | | Birch | `[8, 4]` | `triangle` |
  | | Grass | `[10, 3, 3, 3]` | `rectRot` |
  | | Compare UV | `[16, 4]` | `crossRot` |

  On every chart, every line has its own `borderDash` and its own `pointStyle`. The designer may change the compare patterns, but this rule must still hold.
- **Legend:** the HTML legend in each card head lists every drawn line with its dataset label. It stays `aria-hidden`.
- **Summary:** the temperature canvas `aria-label` adds a sentence such as "Oslo: day 10°C to 18°C, night 2°C to 9°C." The AQI and UV `aria-label`s add a similar sentence for the compare city when it has lines there.
- **Picture viewer:** pointing at, tapping or using the arrow keys on a compare point never changes the viewer's selection.
  - Only datasets 0 and 1 select.
  - The `--pick` ring and guide line stay on the main city.
- **When compare lines are drawn:**
  - **AQI chart:** compare Day and Night lines are drawn when both cities' air rows are ready and the compare city has at least one AQI value.
  - **UV and pollen chart:** the compare UV line is drawn on the left axis when the compare city has at least one UV value. The pollen lines stay the main city's only.
  - **No compare data:** when the compare city has no values for a chart, that chart shows no compare lines, and its labels stay as without a comparison.

**Difference tile**
- **Where:** shown only while a compare city is set. It comes after the four temperature tiles and before the air tiles.
- **Content:** the label "Difference", a value, and a caption.
- **The number:** `d` is the mean of (compare − main) over every date and slot (Day and Night) where both cities have a temperature for the selected source. These are the "shared readings", and `n` is their count.
  - `d` is computed in °C. In °F the difference is `d × 9/5`, with no +32 offset.
  - It is rounded to 1 decimal.
- **Value text:**
  - "Oslo 3.1°C colder" when `d < 0`
  - "Oslo 3.1°C warmer" when `d > 0`
  - "Oslo about the same" when the rounded number is 0.0
- **Caption:** "On average over N shared readings", or "1 shared reading" for one.
- **No shared readings** (including while loading, after a failure, or when there are no compare readings): the value is "–" and the caption is "No shared readings in this period".
- **Stays fixed:** the four existing tiles still describe the main city only, and paging the table doesn't change any tile.

**Demo mode (spec 0017)**
- The picker lists the other demo cities from `Wx.demo.cities`.
- Choosing one makes one `Wx.demo.history` call per city and period. Nothing calls Supabase.
- A 404 for the compare city ends the comparison with the "Couldn't load" message. The main city's view stays as it is.
- The demo unit toggle updates the compare lines and the tile.

**Phone, keyboard, dark mode**
- **About 400px:** the picker is full width under Source.
  - Long place names are cut off inside the select by the browser and never widen the page.
  - The tile value and the legends wrap.
  - The page has no sideways scroll.
- **Keyboard only:** the Tab order is Back, Period, Source, Compare with, then From, To and Apply when open, and the rest as today.
  - The select works with the native keys and shows the `--focus` ring.
  - The tile and the lines add no Tab stops.
- **Dark mode:** `--chart-compare` is defined in `:root` and in both dark blocks (`prefers-color-scheme` and `data-theme="dark"`).
  - It is at least 3:1 against `--surface` in both themes, and clearly different from `--chart-day` and `--chart-night`.
  - The charts read it when they are built, so they are rebuilt on a scheme change.

## Acceptance criteria

1. **No comparison:** with two or more followed cities and the hash `#history/5/7d/avg`:
   - `#history-compare` is labelled "Compare with" and shows "None".
   - Its options are "None", then the other followed cities in followed order. City 5 is not among them.
   - Every chart's datasets and labels are as before. The temperature chart has exactly 2 datasets, "Day (12pm)" and "Night (12am)".
   - Every existing check passes, and `tests/run.sh` prints `RESULT: PASS`.
2. **Picker hidden, and the followed list:**
   - With exactly one followed city, the compare field is `hidden`. The same holds, separately, with `Wx.followed` set to `null`. In both cases Tab goes from Source straight to the next control.
   - On `#history/5/7d/avg/7`, with `Wx.followed` `null` and `Wx.followedFailed` `false`, the hash stays the same.
   - Then, when `wx-followed` fires with `Wx.followedFailed` `true` and `Wx.followed` still `null`, the hash becomes `#history/5/7d/avg` and the picker stays hidden.
   - Separately, when `wx-followed` fires with a list that includes city 7, the hash stays and Oslo is selected.
   - When the mocked `user_cities` load fails, `cities.js` sets `Wx.followedFailed = true` and fires `wx-followed`.
3. **Choosing a city:** choosing Oslo (id 7) on `#history/5/7d/avg`, with city 5's period already cached:
   - sets the hash to `#history/5/7d/avg/7`
   - makes readings and `air_quality` requests for city 7 only, with the same from and to dates as city 5, and no other new Supabase request
   - gives the temperature chart 4 datasets with the labels and order given in *Behavior*, for example "Paris · Day (12pm)" first and "Oslo · Night (12am)" last
   - gives the canvas `aria-label` a sentence that starts with "Oslo:"
4. **Difference tile (°C and °F):**
   - City 5 has Day 20.0 and Night 10.0 on Oct 26 and Oct 27. City 7 has Day 17.0 and 16.8 and Night 7.0 and 6.8 on the same dates, from Open-Meteo only.
   - The "Difference" tile shows "Oslo 3.1°C colder" with "On average over 4 shared readings".
   - After switching to °F, it shows "Oslo 5.6°F colder".
5. **Warmer, same, none:**
   - Swapping the fixture so city 7 is higher shows "warmer".
   - A mean difference of 0.04 shows "Oslo about the same".
   - Compare readings only on dates when city 5 has none show "–" with "No shared readings in this period".
6. **Empty and failed compare data:**
   - When the compare reply is empty, no compare dataset is drawn, `#history-compare-msg` reads "No readings for Oslo in this period.", and the tile shows "–".
   - When the compare request fails, the message reads "Couldn't load Oslo's readings.", and city 5's table, tiles and charts render as without a comparison, with no uncaught error.
   - Choosing Oslo again makes a new request.
7. **From memory:**
   - With Oslo set, switching the Source radio or °C/°F re-renders the compare lines and the tile with no Supabase call.
   - Changing the period to 30d sets the hash to `#history/5/30d/avg/7` and loads city 7 for the new range.
8. **Hash checks:**
   - `#history/5/7d/avg/5`, `#history/5/7d/avg/999` (not followed) and `#history/5/7d/avg/abc` are each corrected to `#history/5/7d/avg`, with the picker on "None".
   - Back after choosing Oslo returns the picker to "None", and Forward sets it to Oslo again.
9. **Air, UV and unchanged parts:**
   - **With air rows for both cities,** the AQI chart's datasets are, in order:
     1. "Paris · Day (12pm)"
     2. "Paris · Night (12am)"
     3. "Oslo · Day (12pm)"
     4. "Oslo · Night (12am)"
   - **On the UV and pollen chart,** "Paris · UV (12pm)" and "Oslo · UV (12pm)" are drawn. Pollen keeps its existing labels and has no compare line.
   - When city 7's air load fails, those two charts show only city 5's datasets, with their usual labels, and no extra message.
   - The table, the averages chart and the picture viewer don't change.
   - Clicking a compare point leaves the viewer's selection as it was.
   - With two followed cities both named "Springfield", in different countries, the labels read "Springfield, <country>".
10. **Demo:**
    - In demo mode with two mocked cities, the picker lists the other city.
    - Choosing it makes exactly one `Wx.demo.history` call for that city and no Supabase call, and the tile shows.
    - With a one-city demo, the picker is hidden.
11. **Phone and keyboard:**
    - At 400px, with a long place name, Oslo chosen and Custom range open, `document.documentElement.scrollWidth` is at most the viewport width.
    - Tab order is Back, Period, Source, Compare with, From, To, Apply, and the select shows a visible focus ring.
12. **Not colour alone, and dark mode:**
    - With Oslo set, each chart's datasets have the `borderDash` and `pointStyle` in the *Line styles* table.
      - On the temperature and AQI charts, these are solid/circle, `[6, 4]`/rect, `[2, 3]`/triangle and `[12, 4]`/star.
      - On the UV and pollen chart, "Oslo · UV (12pm)" is `[16, 4]`/crossRot.
      - No two datasets on the same chart share a `borderDash` or a `pointStyle`.
    - `--chart-compare` is defined on `:root` and in both dark blocks.
    - With `data-theme="dark"`, the compare datasets' `borderColor` equals the computed dark `--chart-compare`.

## Open questions

None. All five were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane)

GitHub issue #3, "Build: Compare cities", was opened by the owner from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The five open questions were decided as the spec recommended:
1. **Hash:** yes, the comparison is an optional fifth hash part. Existing 4-part hashes are unchanged.
2. **Averages chart:** no compare lines for now. It may be a follow-up.
3. **Difference tile:** temperature only, with Day and Night together. No AQI, UV or per-slot differences.
4. **One followed city:** the picker is hidden, not shown disabled.
5. **Compare colour:** one token, `--chart-compare`. Day, Night and UV are told apart by dash and marker.
