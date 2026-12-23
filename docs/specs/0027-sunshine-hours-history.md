# 0027 Sunshine hours history

Status: Approved by the owner on 2026-12-22 with the default decisions below. Built together with spec 0023 on `feature/0023-rain-snow-sunshine`. Renumbered from 0024, which the wind and humidity charts already use.

## Request

> "Build: Sunshine hours history" (GitHub issue #11, opened by the owner from the daily idea email, auto lane)
>
> "A Sunshine chart in History shows hours of sun per day for the chosen period, with a tile for the sunniest and greyest day and the total. City cards show yesterday's sunshine. Works with Compare."
>
> Why: "Followers of Nordic cities in winter want to know how grey the weeks really were; weather-history apps benchmark past conditions. Open-Meteo data is CC BY 4.0."
>
> How it fits: "Same keyless Open-Meteo call used by collect: add daily sunshine duration as a nullable column on existing rows (or a small table), shown like the UV and pollen chart. Needs one migration and a redeployed collect and demo function."
>
> Size: "Medium."

This needs a Supabase migration and two Edge Function redeploys (`collect` and `demo`). That is the auto lane's stop condition, so the build stops after this spec. The spec goes to the owner on the branch `spec/0027-sunshine-hours-history`.

It follows pending spec 0023 (daily rain and snow totals, branch `spec/0023-daily-rain-snow-totals`) wherever the two overlap: the shape of a daily value, when it is fetched, the request form, which days count, and the empty, Chart.js-missing and compare rules.

## Goal

Each city card shows how many hours of sunshine the city had yesterday, for example "Sunshine yesterday: 3.4 h". History adds a "Sunshine" chart showing hours of sun per day for the chosen period, including the compare city when one is set. It also adds "Sunshine" tiles with the sunniest day, the greyest day and the period total.

**Sunshine is not daylight.** Daylight (spec 0020) is the time the sun is above the horizon, computed in the browser. Sunshine is the time with bright direct sun: Open-Meteo's `sunshine_duration`, which counts time when direct normal irradiance is above 120 W/m². It is a modelled value, and clouds reduce it. A day can have 7 h of daylight and 0 h of sunshine.

## Scope

In:
- **Its own table, as in 0023.** Sunshine has one value per city and local date, from one source. `readings` rows are per source and slot, and `air_quality` and `sea_temperature` rows are per slot and come from other APIs, so none of them fits. 0023's `daily_precip` belongs to that spec and isn't approved yet. `readings`, `air_quality`, `sea_temperature` and `daily_precip` are untouched.
- **Migration `supabase/migrations/0011_daily_sunshine.sql`**, following `0009_sea_temperature.sql` and 0023's `0010_daily_precip.sql`:
  - Table `public.daily_sunshine`:
    - `id` identity, `city_id` (references `cities`), `local_date date` (a calendar day in the city's own time zone), `fetched_at timestamptz default now()`
    - `sunshine_s real not null`, check `between 0 and 90000`. The value is in seconds. The 90000 limit allows for a 25-hour DST day.
    - `raw jsonb`: that day's `time` and `sunshine_duration` from the reply's `daily` block, plus `daily_units` and `timezone`
    - `unique (city_id, local_date)`. There is no slot.
  - View `public.latest_sunshine` (`security_invoker = true`): the newest row per city by `local_date`, for the city card. 0023 has no view because it adds no card line.
  - RLS is enabled, with one select policy `daily_sunshine_select_followed` for `authenticated`: `exists (select 1 from public.user_cities uc where uc.city_id = daily_sunshine.city_id and uc.user_id = (select auth.uid()))`.
  - `revoke all on public.daily_sunshine, public.latest_sunshine from anon`. Insert, update, delete and truncate are revoked from `authenticated`. Only the collector writes, with the service role.
  - **Numbering:** `0010` belongs to 0023. 0011 creates only its own objects and reads nothing that 0010 adds, so the two migrations can run in either order, and either can ship without the other. If 0023 is dropped, the file keeps the name `0011`, because a gap in the numbering is harmless.
- **Collector** (`supabase/functions/collect/`):
  - `logic.ts` gains:
    - `sunshineDate(due)`: the day before `due.localDate` for a `night` slot, and `null` for a `day` slot. This is the same rule as 0023's `precipDate`, and it uses date arithmetic with `Date.UTC`.
    - `sunshineUrl(lat, lon, timezone, date)`: `https://api.open-meteo.com/v1/forecast?latitude=..&longitude=..&daily=sunshine_duration&timezone=<URL-encoded IANA zone>&start_date=<date>&end_date=<date>`.
      - The developer checks against the live docs that the forecast endpoint accepts a past `start_date`/`end_date`. If it doesn't, the URL uses `past_days=1&forecast_days=1` instead. The developer reports which form is used. If 0023 has already settled this, the same form is used.
      - This is a separate request, not part of `openMeteoUrl`. A daily value needs the city's time zone, while `openMeteoUrl` uses `timezone=UTC`, and `parseOpenMeteo` depends on that.
      - **If both 0023 and 0027 ship:** the developer may send one `daily=` request per city and night that asks for `precipitation_sum,rain_sum,showers_sum,snowfall_sum,sunshine_duration`. Each parser then reads its own variables from the shared reply. Neither table changes, and each step keeps its own state, counts, failure source and try/catch.
    - `parseSunshine(body, date)` returns `{ sunshine_s, raw }` from the `daily` entry whose `time` equals `date`.
      - It **throws** when there is no `daily` block, no entry for `date`, or a `sunshine_duration` that is missing, null, not finite, or outside 0 to 90000. A catch-up hour then retries. A null row is never stored.
      - `0` is a valid value and is returned as `0`.
  - `collectCity` gets a `sunshine` state and an injected `insertSunshine(row)`:
    - The state takes the values `present`, `absent`, `unknown` and `no-table`, with the same meanings as `air`.
    - `insertSunshine` has the same contract as `insertAir`.
    - It returns `sun_due`, `sun_inserted` and `sun_skipped`.
    - The step runs only when `sunshineDate(due)` isn't null. It has its own try/catch, so a failure never blocks or undoes a reading, an air row, a sea row or a precip row.
  - `Failure.source` widens to include `"sunshine"`. This names the step, like `"precip"` in 0023, so it isn't confused with an `"open-meteo"` weather reading failure.
  - `index.ts` changes only its wiring:
    - one existence read on `daily_sunshine` (`city_id, local_date`) for the night-due cities and their previous dates. A missing-table error from `isMissingTable` gives `no-table`.
    - an upsert on `city_id,local_date` with `ignoreDuplicates`
    - the three counts in the reply
  - New fixtures:
    - `fixtures/open-meteo-sunshine.json`: a positive value for the asked date
    - `fixtures/open-meteo-sunshine-zero.json`: 0, a polar-night city
    - `fixtures/open-meteo-sunshine-null.json`: `sunshine_duration` null
- **Demo function** (`supabase/functions/demo/`, spec 0017):
  - `logic.ts`: `SUN_COLS = ["local_date", "sunshine_s"]`, plus `latestSunshine(ids)` and `sunshine(id, from, to, start)` in `Deps`.
  - **Summary:** each city gets `sunshine`. It is the allow-listed `latest_sunshine` row, `null` when the city has none, or left out when the read failed.
  - **History body:** gets `sunshine`, the allow-listed rows in range, or `null` when the read failed.
  - **Errors** follow the sea and precip rules:
    - A missing table gives `null` (summary) or `[]` (history), and the reply can still be cached.
    - Any other error leaves the field out (summary) or sets it to `null` (history) and logs the message. The reply is then not cached.
  - `index.ts`: the two queries name their columns, never `*`.
- **Frontend:**
  - `common.js`:
    - `Wx.sunshine.hours(s)`: seconds to hours, unrounded, `null` for null
    - `Wx.sunshine.fmt(s)`: hours with one decimal and " h", for example "3.4 h" or "0.0 h"; `null` for null
    - `Wx.sunshine.daysCounted(from, to, tz)`: the number of dates from `from` to `to` that are no later than yesterday in `tz` (`todayIn(tz)` minus 1). It uses the same helper as 0023 when that has shipped.
  - `cities.js`:
    - reads `latest_sunshine` in `load()`, next to `latest_sea_temperature`
    - adds a `loadSunshine(id)` that `add()` calls next to `loadSea(id)`
    - in demo mode, the card uses `Wx.demo.cities[i].sunshine`
  - `history.js`:
    - reads `daily_sunshine` for the city and period in parallel with the other loads, paged and cached like `sea_temperature`. Failures are not cached.
    - loads the compare city's rows (see Compare)
    - in demo mode, uses the `sunshine` list from `Wx.demo.history` instead
    - draws the chart card and the tiles
  - `index.html`:
    - a `section.chart-card#history-sun-card`, placed directly after `#history-daylight-card`. It holds the title "Sunshine", a legend, a hint, a `.chart-box` with `canvas#history-sun-chart role="img"`, and a `p.chart-empty#history-sun-msg`.
    - a `p.hint#history-sun-hint` reading "Sunshine is from Open-Meteo for every source.", under the Source fieldset and added to its `aria-describedby`
  - `style.css`: one new colour token, `--chart-sunshine`, on `:root` and in both dark blocks.
- **Design brief (stage 1b):** a short `docs/design/0027-sunshine-hours-history.md` covering the card line, the chart colour and point style, and the tiles. No new SVG.
- **Docs:**
  - `supabase/README.md` gets a "Spec 0027: sunshine" owner checklist that matches "Backend steps for the owner", with the SQL written in full.
  - On owner approval, CLAUDE.md Architecture gets this bullet: "**Sunshine (spec 0027):** Open-Meteo daily `sunshine_duration` (keyless, CC BY 4.0, already credited), fetched only by the `collect` Edge Function at the 12am run for the city's finished previous day. Stored in `daily_sunshine`, one row per city and local date. The `demo` function returns it too. The browser never calls the API."
- **Tests:**
  - Deno tests in `collect/logic_test.ts` and `demo/logic_test.ts`, run by hand.
  - A "Sunshine" group in `tests/tests.js`, with Supabase and the demo function mocked.
  - No test calls Open-Meteo.

Out:
- Sunshine in any of these:
  - the History table or the Weekly/Monthly averages chart
  - notifications (0004), chat (0012) or the digest (0019)
  - the Landing page or the Android app (0013)
- Sunshine as a percentage of daylight, hourly sunshine, today's partial total and forecasts.
- Backfilling any date other than the previous day, and refetching a stored day.
- Any browser request to Open-Meteo, and any new library, secret, cron job or footer text.
- Any change to the Daylight chart (0020) or to anything 0023 adds.

## Behavior

**What a "day" is**
- A day is a calendar day in the city's own time zone, the same `local_date` as the readings. Open-Meteo sums it in that zone because the request passes the city's IANA `timezone`. DST days (23 or 25 hours) are summed by Open-Meteo as they are.
- The values are Open-Meteo's model estimates, not station measurements. The chart's hint says so.

**Collection** (same timing as 0023)
- Collection runs only at the 12am (night) run, for the previous local date. The 12pm run fetches no sunshine.
- A missing row is retried in the night window's catch-up hours (local 1am and 2am). After that the day stays missing, and nothing backfills it.
- A broken reply, an HTTP error or a timeout is a `"sunshine"` failure, retried in the same way.
- **Data cost:** one extra Open-Meteo request per followed city per day, or none if it is merged with 0023's request. It runs in parallel with the city's other requests, inside the existing batches and with the same timeout.
- **Before the migration:** the existence read fails with a missing-table error. The step is skipped: no request, no count and no `failed` entry.

**Values**
- Shown in hours with one decimal, using `Math.round(s / 360) / 10`. For example, 12345 s shows as "3.4 h".
- **0 is a real value, not missing.** Polar night and fully overcast days are 0.0 h. They appear as a point at 0 on the chart, in the tiles and on the card. Only a date with no row is missing.
- Sums and comparisons use the stored seconds. Values are rounded only for display.
- °C/°F and the Source radio change no sunshine value.

**Days counted** (0023's rule)
- The days counted are the dates of the period up to and including yesterday in the city's time zone (`todayIn(tz)` minus 1). Today never has a total yet.
- A compare city's days counted run up to yesterday in its own time zone, taken from its `timezone` in `Wx.followed` or `Wx.demo.cities`.

**City card**
- A line sits under the sea line (spec 0022) and above the air quality line.
  - When the `latest_sunshine` row's date is the city's local yesterday, it reads "Sunshine yesterday: 3.4 h".
  - Otherwise it reads "Sunshine Dec 14: 3.4 h", with the date from `Wx.fmt.day`. A stale value is still shown, with its date.
- **No row, a failed query or a missing table:** the card has no sunshine line at all, no message and no uncaught error. The query runs alongside the others and never blocks the list.
- **A newly added city:** `loadSunshine(id)` follows the `loadSea` rules. It ignores a stale reply, re-renders the cards on success, and leaves no line on failure. A new city usually has no row until after its next 12am run.
- The line is plain text and not focusable. 0023 adds no card line, so the two can't clash.

**History chart "Sunshine"**
- Placed directly after the Daylight card, so the two can be read together.
- A hint under the title: "Hours of bright sun each day, estimated by Open-Meteo. Not the same as daylight. A day's total is added just after midnight in the city."
- **Dates:** one point per calendar date from the period's start to its end, oldest first, with x labels from `Wx.fmt.day`. A date with no row is `null`, a gap (`spanGaps: false`). Today is always a gap.
- **Main line:**
  - Its label is "Sunshine", or "<main short name> · Sunshine" when a compare city is set.
  - Colour `--chart-sunshine`, with small round points so a single day between gaps is still visible.
- **Y-axis:**
  - It starts at 0, in hours, with ticks labelled like "0h" and "4h".
  - There is no fixed maximum below 24 h. Chart.js sets the maximum from the data, so midnight-sun days near 24 h are never cut off.
- **Tooltip:** for example "Dec 3: 5.2 h". A date with no row shows "Not recorded".
- **`aria-label`:** for example "Sunshine, Dec 15 to Dec 21. Total 11.4 h, 4 of 6 days recorded. Sunniest Dec 18, 5.2 h. Greyest Dec 16, 0.0 h." With a compare city, a second sentence follows, for example "Oslo: total 12.0 h, 5 of 6 days recorded."
- The canvas is not focusable. The chart is rebuilt on a colour-scheme change.
- **Chart.js missing:** the same rule as 0023. Only the canvas and its legend are hidden. The card with its title and hint, the empty and error messages, and the tiles still show.

**Tiles** (main city, except the compare line)
- **Where they go:** after 0023's precipitation tiles when 0023 has shipped, otherwise directly after the Sea temperature tile.
- **"Sunshine total":** the sum over the period's rows, for example "11.4 h", with the caption "4 of 6 days recorded" (rows / days counted).
  - With a compare city that has rows, one more line, for example "Oslo 12.0 h · 5 of 6 days". Its days counted use Oslo's time zone.
- **"Sunniest day":** the highest value, for example "5.2 h", with its date as the caption.
- **"Greyest day":** the lowest value, for example "0.0 h", with its date as the caption.
- **Ties:** the newest date wins, for both sunniest and greyest.
- **Every row equal** (for example a polar-night period, all 0): the two day tiles are shown as one "Every day" tile with "0.0 h" and the caption "Same every recorded day".

**Compare (spec 0018)**
- **Loading:** when a compare city is set, its `daily_sunshine` rows for the same from and to dates are loaded once. This is a third compare load, next to readings and air in `startCompare`.
  - It is cached per city and period key.
  - A stale reply is dropped with the existing `cmpSeq` / `done()` pattern.
  - It uses `COMPARE_TIMEOUT_MS`.
  - It never holds up the main city. Rows are matched by `local_date`, each city in its own time zone.
- **The compare line:** label "<short name> · Sunshine", colour `--chart-compare`, `borderDash [2, 3]`, no points. The main dataset comes first.
- **Compare load failed, empty, timed out, or table missing:** no compare line, no compare sentence and no compare tile line, and no extra message (as for air in 0018). 0018's "no other new Supabase request" check is widened to allow this request.

**Empty, missing and failed data** (0023's rules)
- **Missing table** (before the migration): no card, no tiles and no hint. History looks exactly as it does today.
- **No rows in the period** (a just-added city, or a period that is only today): the card shows "No sunshine totals yet for this period. Each day's total is added just after midnight in the city." instead of a canvas, and the sunshine tiles are absent.
- **Some days missing:** gaps on the chart, and the total caption shows "N of M days recorded".
- **Any other load error:** the card shows "Sunshine couldn't be loaded." instead of a canvas, and the tiles are absent. The rest of History renders. The failure isn't cached, so reopening History or changing the period retries.
- **Slow reply:** no spinner. The card and tiles appear when the query answers, and nothing else waits for them.
- **Period with no readings:** the card is inside `#history-content`, so it is hidden with the rest in History's existing empty state.
- **Demo mode** uses the history reply's `sunshine` and the summary's per-city `sunshine`. When those are missing or `null`, sunshine behaves as if the table were missing. An empty list (`[]`) shows the empty message.

**Phone, keyboard, dark mode**
- **About 400px:** the card line wraps, the chart card is full width with the usual chart-box height, and the tiles and legend wrap within the existing grid. The page has no sideways scroll, including on a 12-month period with a compare city.
- **Keyboard only:** nothing new is focusable, and the Tab order is unchanged. Every value on the chart is also given as text, in the `aria-label` and the tiles.
- **Dark mode:**
  - `--chart-sunshine` is defined on `:root` and in both dark blocks (`prefers-color-scheme` and `data-theme="dark"`).
  - It is at least 3:1 against `--surface` in both themes, and clearly different from `--chart-daylight` and `--chart-compare`.
  - The chart reads its colours from the tokens when it is built.
- **Not colour alone:** the compare line differs by dash, and the legend names each line.

## Backend steps for the owner

Since 2026-12-10, Claude deploys Edge Functions after the release that changed them, and migrations stay with the owner. The released frontend hides all sunshine parts while the table is missing. `collect` and `demo` must not be deployed before the migration has run.

0. **Resume the build (owner):** in a Claude Code session, paste `Approve spec 0027 from branch spec/0027-sunshine-hours-history and build it`. Claude then builds, reviews, tests and releases the frontend, together with the new `collect` and `demo` code and the migration file, but deploys no function yet.
1. **Run the migration (owner):** run `supabase/migrations/0011_daily_sunshine.sql` in the SQL Editor.
   - It creates `daily_sunshine` (`sunshine_s real not null`, 0 to 90000, `unique (city_id, local_date)`).
   - It creates the view `latest_sunshine` with `security_invoker = true`.
   - It enables RLS with the single select policy, which is limited to followed cities through `user_cities.user_id = auth.uid()`, and adds the revokes.
   - It is independent of 0023's `0010` and can run before or after it.
2. **Check RLS (owner):** run the blocks from 0023 Backend step 2, using `daily_sunshine` with the column `sunshine_s`, plus `select count(*) from public.latest_sunshine;` as anon. The anon selects must fail, and the authenticated insert, update and delete must fail. The full SQL is in `supabase/README.md`.
3. **Secrets: none.** The API is keyless. **Cron: no change.** The existing hourly `collect` job does the work at each city's 12am window. Then tell Claude the migration is done.
4. **Deploy `collect` (Claude, from the owner's Mac):** run `supabase functions deploy collect --use-api --remote=fwgrmuchypcbhjzrifml --yes`. `verify_jwt` stays `false` in `supabase/config.toml`.
   - **Immediate check:** `curl -s -o /dev/null -w "%{http_code}" -X POST "<project URL>/functions/v1/collect"`, sent with no secret, must print `401`. A 500 or a boot error means rolling back by redeploying `collect` from the previous `main` commit.
   - **After the next hourly run** (minute 5 UTC): its reply has the `sun_due`, `sun_inserted` and `sun_skipped` keys, and the logs show no new error.
5. **Deploy `demo` (Claude):** run `supabase functions deploy demo --use-api --remote=fwgrmuchypcbhjzrifml --yes`. Then check:
   - `curl -s "<project URL>/functions/v1/demo" -H "apikey: <anon key>"`, using the public values from `common.js`, returns 200, and every city has a `sunshine` key.
   - A history query (`?city=<id>&from=<date>&to=<date>`) has a `sunshine` key.
   - The reply may be cached for up to 10 minutes.
6. **Check collection (owner):** after each city's next 12am local run, which can be up to 24 hours away, run `select c.name, s.local_date, s.sunshine_s / 3600.0 as hours from daily_sunshine s join cities c on c.id = s.city_id order by s.fetched_at desc limit 10;`. It should show one row per city for its previous date, and the collect reply should have `sun_inserted` > 0.
7. **Check that a user sees only followed cities (owner):** once step 6 shows rows, run the positive and negative blocks from 0023 Backend step 7 against `daily_sunshine`, including the no-follow user fallback.

## Acceptance criteria

1. **Migration and RLS (manual, owner):**
   - `0011_daily_sunshine.sql` creates `daily_sunshine` with `sunshine_s real not null` checked 0 to 90000, `unique (city_id, local_date)` and RLS enabled.
   - Its one select policy checks `user_cities.user_id = auth.uid()`.
   - It creates `latest_sunshine` with `security_invoker = true`, and adds the revokes.
   - Every block in Backend steps 2 and 7 gives its expected result.
2. **URL and parsing (Deno):**
   - `sunshineUrl(…, "Europe/Oslo", "2026-12-14")` asks for `daily=sunshine_duration`, `timezone=Europe%2FOslo` and that one date, either through `start_date`/`end_date` or through the reported fallback.
   - `parseSunshine` returns the fixture's value for the asked date, and returns `0` from the zero fixture.
   - It throws for the null fixture and for a date that isn't in `daily.time`.
3. **Collector (Deno, `collectCity`):**
   - A `night` due on 2026-12-15 requests the sunshine URL for 2026-12-14 and passes `insertSunshine` a row with `local_date` 2026-12-14. A `day` due makes no sunshine request and counts nothing.
   - With `getJson` throwing for the sunshine URL, both readings, the air row and the sea row are still inserted, and `failed` has one `"sunshine"` entry.
   - `no-table` makes no request and counts nothing, and `present` gives `sun_skipped` 1 with no request.
   - The existing collect tests pass.
4. **Demo function (Deno):**
   - In both the summary and the history reply, `sunshine` holds only `local_date` and `sunshine_s`, even when the data call returns more.
   - A missing table gives `null` per city (summary) and `[]` (history), and the reply is cached.
   - Any other error leaves `sunshine` out (summary) or sets it to `null` (history), and the reply is not cached.
   - The existing demo tests pass.
5. **Formatting:** `Wx.sunshine.fmt(12345)` is "3.4 h", `fmt(0)` is "0.0 h", `fmt(86400)` is "24.0 h", and `fmt(null)` is `null`.
6. **Card line (mocked):** these use a clock set to the city's local 2026-12-11.
   - A row for 2026-12-10 of 12345 shows "Sunshine yesterday: 3.4 h".
   - A row for 2026-12-08 shows "Sunshine Dec 8: 3.4 h".
   - A row of 0 shows "0.0 h".
   - No row, a failed query or a missing table gives no "Sunshine" text and no uncaught error.
   - After adding a city with a mocked row, its line shows without a reload.
7. **Chart (mocked):** for `7d` ending today, Dec 21:
   - `#history-sun-card` comes directly after `#history-daylight-card`.
   - The main dataset has 7 points, oldest first. Dates without a row and Dec 21 are `null`, and a stored 0 is `0`.
   - The y-axis minimum is 0, with no `max` set.
   - The `aria-label` names the total, the sunniest day and the greyest day.
   - With `window.Chart` missing, the canvas is hidden, but the card title and the tiles still show.
8. **Tiles (mocked):** for `7d` Dec 15–21 with today Dec 21 in the city's zone, and rows Dec 15 5.2 h, Dec 16 0.0 h, Dec 18 5.2 h and Dec 20 1.0 h:
   - "Sunshine total" shows "11.4 h" with "4 of 6 days recorded".
   - "Sunniest day" shows "5.2 h" with "Dec 18" (newest on the tie).
   - "Greyest day" shows "0.0 h" with "Dec 16".
   - An all-zero period shows one "Every day" tile with "0.0 h".
9. **Compare (mocked):** with Oslo (id 7) set on `#history/5/7d/avg/7`:
   - A `daily_sunshine` request is made for city 7 with city 5's from and to dates.
   - The datasets are "<main> · Sunshine", then "Oslo · Sunshine", with `--chart-compare` and `borderDash [2, 3]`.
   - The `aria-label` has a sentence starting "Oslo:", and the total tile has an "Oslo" line.
   - With a mocked clock where it is already the next day in city 5 but not in Oslo, the two "of N days" counts differ by one.
   - When city 7's request fails, or when a newer compare choice supersedes it, there is no Oslo dataset, sentence or tile line, and no extra message.
10. **Empty, missing and failed (mocked):**
    - A missing-table error shows no sunshine card, tiles or hint.
    - An empty reply shows the "No sunshine totals yet for this period…" message and no sunshine tiles.
    - Any other error shows "Sunshine couldn't be loaded." and no tiles, while the table and the other charts still render. Reopening the period makes a new `daily_sunshine` request.
    - Switching °C/°F or Source changes no sunshine value.
    - Demo mode with mocked `sunshine` fields shows the line, chart and tiles with no Supabase call. With those fields missing, none of them shows.
11. **Nothing extra (automated):**
    - No frontend file contains `sunshine_duration` or `api.open-meteo.com`.
    - No new secret, cron job, library or `<script>` tag appears, and the footer is unchanged.
    - `--chart-sunshine` is defined on `:root` and in both dark blocks. Its computed colour has a contrast of at least 3:1 against the computed `--surface` in the light theme and with `data-theme="dark"`. In dark mode, the main dataset's `borderColor` equals the computed dark value.
    - `tests/run.sh` prints `RESULT: PASS`.
12. **Phone and keyboard (manual):**
    - At 400px, Your cities and History (12-month period, with a compare city) have no horizontal page scroll.
    - Tabbing through both pages reaches no new focus stop.

## Owner decisions (auto lane, issue #11)

GitHub issue #11, "Build: Sunshine hours history", was opened by the owner from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane, but not of these details. The decisions below are defaults taken from the spec's recommendations. The owner confirms or changes them when approving at Backend step 0.
1. **Storage:** a separate `daily_sunshine` table and migration `0011`, independent of 0023's `0010`. If both specs ship, one `daily=` request may carry both specs' variables without changing either table.
2. **Fetch timing matches 0023:** fetch only at the 12am run and its 1am and 2am catch-up hours, for the previous local date (`sunshineDate`, which is `null` for the day slot). The 12pm run fetches nothing.
3. **Request form matches 0023:** `start_date`/`end_date` for that date, with `timezone=<IANA zone>`. Fall back to `past_days=1&forecast_days=1` if the first doesn't work, and the developer reports which form is used.
4. **Colour:** a new token, `--chart-sunshine`, on `:root` and in both dark blocks, at least 3:1 against `--surface`. It is used instead of reusing `--chart-day` or `--chart-daylight`.
5. **Footer:** unchanged. The existing "Weather data from Open-Meteo" credit covers the same forecast API, and the developer confirms this against Open-Meteo's licence page and reports.
6. **Backfill:** none, as decided for 0015, 0016, 0022 and 0023.
7. **Stale card value:** a `latest_sunshine` row older than yesterday is still shown, with its date.
8. **Card line:** a separate "Sunshine yesterday" line. 0023 adds no card line, so nothing needs merging.
