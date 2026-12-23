# 0023 Daily rain and snow totals

Status: Approved by the owner on 2026-12-22 with the default decisions below. Built together with spec 0027 on `feature/0023-rain-snow-sunshine`.

## Request

> "Build: Daily rain and snow totals" (GitHub issue #9, opened by the owner from the daily idea email, auto lane)
>
> "History gets a Rain and snow chart: the total rain (mm) and snowfall (cm) for each day of the chosen period, plus period tiles (total, wettest day, number of dry days). It works with Compare and the units switch."
>
> Why: "Today's table only shows rain at the 12am and 12pm readings, which is not a daily total (spec 0003 says a daily-total version needs new collection). Rain apps such as Precip and Rain Gauge sell day, week and year totals." Source: https://github.com/open-meteo/open-meteo/blob/main/README.md
>
> How it fits: "The collect function already runs at 12am and 12pm. At the 12am run it would also fetch the finished day's precipitation and snowfall sums from Open-Meteo (keyless, CC BY 4.0, already credited). New table daily_precip (city, date, precip_mm, snow_cm) with RLS like air_quality, and a demo function change. Needs a Supabase migration and redeploys, so the auto lane stops at Spec ready."

This needs a Supabase migration and two Edge Function redeploys (`collect` and `demo`). That is the auto lane's stop condition. A frontend-only slice is not useful, because no daily totals exist until collection starts. So the build stops after this spec, which goes to the owner on the branch `spec/0023-daily-rain-snow-totals`.

## Goal

History gets a "Rain and snow" chart with each finished day's total precipitation and snowfall for the chosen period, plus three tiles: the period total, the wettest day and the number of dry days. Both follow the °C/°F units switch and the Compare picker.

## Scope

In:
- **Migration `supabase/migrations/0010_daily_precip.sql`**, following `0007_air_quality.sql`:
  - Table `public.daily_precip`:
    - `id` identity, `city_id` (references `cities`), `local_date date` (a calendar day in the city's own time zone), `fetched_at timestamptz default now()`
    - `precip_mm real not null`, `>= 0`: Open-Meteo `precipitation_sum` (rain, showers and melted snow)
    - `rain_mm real`, nullable, `>= 0` when set: `rain_sum + showers_sum` (stored only, see Owner decision 1)
    - `snow_cm real`, nullable, `>= 0` when set: `snowfall_sum`
    - `raw jsonb`: that day's entries from the reply's `daily` block, plus `daily_units` and `timezone`
    - `unique (city_id, local_date)`. There is no slot: one row per city and day.
  - RLS enabled. One select policy `daily_precip_select_followed` for `authenticated`: `exists (select 1 from public.user_cities uc where uc.city_id = daily_precip.city_id and uc.user_id = (select auth.uid()))`.
  - `revoke all on public.daily_precip from anon`. Insert, update, delete and truncate are revoked from `authenticated`. Only the collector writes, with the service role.
  - No view: no city card uses it.
- **Collector** (`supabase/functions/collect/`):
  - `logic.ts` gains:
    - `precipDate(due)`: the day before `due.localDate` for a `night` slot, `null` for a `day` slot.
    - `dailyPrecipUrl(lat, lon, timezone, date)`: `https://api.open-meteo.com/v1/forecast?latitude=..&longitude=..&daily=precipitation_sum,rain_sum,showers_sum,snowfall_sum&timezone=<URL-encoded IANA zone>&start_date=<date>&end_date=<date>`. The developer checks against the live docs that the forecast endpoint accepts a past `start_date`/`end_date` (else `past_days=1&forecast_days=1`) and reports which form is used.
    - `parseDailyPrecip(body, date)` returns `{precip_mm, rain_mm, snow_cm, raw}`. It reads the `daily` entry whose `time` equals `date`. It **throws** (so a catch-up hour retries) when there is no `daily` block, no entry for `date`, or `precipitation_sum` is missing, null or negative. `rain_mm` is `rain_sum + showers_sum`, or whichever of them is present, or null when both are missing. A negative rain or snow value becomes null.
  - `collectCity` gets a `precip` state (`present`, `absent`, `unknown`, `no-table`, same meanings as `air`) and an injected `insertPrecip(row)` with the `insertAir` contract. It returns `precip_due`, `precip_inserted` and `precip_skipped`. The step runs only when `precipDate(due)` is not null, in its own try/catch, so a failure never blocks or undoes a reading, air or sea row.
  - `Failure.source` widens to include `"precip"`. The name is deliberate: it names the step (as `"air-quality"` and `"marine"` do), not the API host, because the request goes to the same `api.open-meteo.com` host as the `"open-meteo"` weather source and must not be confused with a weather reading failure.
  - `index.ts` changes only its wiring: one existence read on `daily_precip` (`city_id, local_date`) for the night-due cities and their previous dates (`isMissingTable` gives `no-table`), an upsert on `city_id,local_date` with `ignoreDuplicates`, and the three counts in the reply.
  - New fixtures: `fixtures/open-meteo-daily.json` (a day with rain and snow), `fixtures/open-meteo-daily-dry.json` (all sums 0), `fixtures/open-meteo-daily-null.json` (`precipitation_sum` null).
- **Demo function** (`supabase/functions/demo/`): `PRECIP_COLS = ["local_date", "precip_mm", "snow_cm"]` and `precip(id, from, to, start)` in `Deps`. The history body gets `precip`: the allow-listed rows in range, `[]` on a missing-table error (still cacheable), or `null` on any other error (logged, not cached), as for `sea`. The summary reply is unchanged. `index.ts` names the columns, never `*`.
- **Frontend:**
  - `common.js`: `Wx.fmt.snow(cm)`, the partner of the existing `Wx.fmt.rain(mm)`. Metric: rounded to 1 decimal, for example "4 cm" or "2.5 cm". °F: `cm / 2.54` to 1 decimal, for example "1.6 in". Null gives "–".
  - `history.js`: loads `daily_precip` for the city and period in parallel with the other loads, paged and cached like `sea_temperature` (failures not cached). With a compare city set, it loads the compare city's rows too. In demo mode it uses the `precip` list from `Wx.demo.history`. It draws the chart card and the tiles.
  - Markup in `index.html`, styles in `style.css`.
- **Design brief (stage 1b):** a short `docs/design/0023-daily-rain-snow-totals.md` for the bar style, the snow line, the compare bars and compare line, and the tiles, because this is the first bar chart. It uses existing colour tokens only; no SVG.
- **Docs:** `supabase/README.md` gets a "Spec 0023: daily rain and snow" checklist matching "Backend steps for the owner", with the SQL in full. On approval, CLAUDE.md Architecture gets: "**Daily rain and snow (spec 0023):** Open-Meteo daily `precipitation_sum`, `rain_sum`, `showers_sum` and `snowfall_sum` (keyless, already credited), fetched only by the `collect` Edge Function at the 12am run for the city's finished previous day. Stored in `daily_precip`, one row per city and local date. The `demo` function returns it too."
- **Tests:** Deno tests in `collect/logic_test.ts` and `demo/logic_test.ts`, run by hand. Frontend checks in `tests/tests.js`, with Supabase and the demo function mocked. No test calls Open-Meteo.

Out:
- Totals on city cards, in the History table, the Weekly/Monthly averages chart, notifications (0004), chat (0012), the digest (0019), the Landing page or the Android app (0013).
- Backfilling any date other than the previous day, and refetching a stored day.
- Weekly or monthly total bars, hourly rain, forecasts, and sources other than Open-Meteo.
- Any browser request to Open-Meteo, and any new library, secret, cron job or footer text.
- Changes to the existing per-slot Precipitation column.

## Behavior

**What a "day" is**
- A day is a calendar day in the city's own time zone, the same `local_date` as the readings. Open-Meteo sums it in that zone because the request passes the city's IANA `timezone`. Days with a daylight-saving change (23 or 25 hours) are summed by Open-Meteo as they are.
- Values are Open-Meteo's model totals, not gauge measurements. The chart's hint says so (see History).

**Collection**
- Only at the 12am (night) run, for the previous local date. The 12pm run fetches nothing new. A missing row is retried in the night window's catch-up hours (local 1am and 2am). After that the day stays missing; nothing backfills it.
- A broken reply, an HTTP error or a timeout is a `"precip"` failure, retried as above.
- One extra Open-Meteo request per followed city per day, run in parallel with the city's other requests inside the existing batches and with the same timeout.
- **Before the migration:** the existence read fails with a missing-table error, so the step is skipped: no request, no count and no `failed` entry. Everything else is stored as before.

**History: "Rain and snow" card**
- Placed directly after the "Sea temperature" card's place and before "Air quality (European AQI)".
- **X-axis:** every calendar date from the period's start to its end, oldest first, so missing days show as gaps.
- **Precipitation:** one bar per date with a row, from `precip_mm`, on the left axis starting at 0, in mm (metric) or inches (°F). Dataset label "Precipitation".
- **Snowfall:** drawn only when at least one date in the period has `snow_cm` of 0.1 or more. A dashed line with markers on a right axis starting at 0, in cm (metric) or inches (°F). Dataset label "Snowfall". Null and missing dates are gaps.
- Tooltips show the date and both values with units, for example "Oct 3: Precipitation 18.2 mm, Snowfall 4 cm". A date with no row shows "Not recorded".
- **Hint** under the card title: "Daily totals from Open-Meteo, for every source. A day's total is added just after midnight in the city." The Source radio changes nothing here.
- **`aria-label`** summary, for example "Rain and snow, Oct 1 to Oct 7. Total 23.4 mm over 6 recorded days, wettest Oct 3 with 18.2 mm, snowfall 4 cm, 3 dry days."
- The canvas is not focusable. The chart is rebuilt on a unit or colour-scheme change.
- **Chart.js missing:** only the canvas (and its legend) is hidden. The card with its title and hint, the empty and error messages, and the three tiles still show, because none of them needs Chart.js.

**Tiles** (after the Sea temperature tile, main city only except where noted)
- "Days counted" for every tile means the dates of the period up to and including yesterday in the city's time zone (`todayIn(tz)` minus 1). Today never has a total yet.
- **"Total precipitation":** the sum of `precip_mm` over the period's rows, for example "23.4 mm". A second line "Snow 4 cm" when the snow total is at least 0.1 cm. Caption "6 of 6 days recorded" (rows / days counted).
- **"Wettest day":** the row with the highest `precip_mm`, for example "18.2 mm" with the caption "Oct 3". On a tie the newest date wins. When every row has `precip_mm` under 0.1: "–" with "No rain or snow".
- **"Dry days":** "3 of 6", where 6 is the number of rows (recorded days, not days counted), with the caption "Days with no rain or snow". A **dry day** is a row with `precip_mm < 0.1` and `snow_cm` null or `< 0.1`. A missing day is neither dry nor wet.
- Sums are made from stored values and rounded only for display.

**Units (°C/°F switch)**
- Metric: precipitation in mm to 1 decimal (`Wx.fmt.rain`), snow in cm to 1 decimal (`Wx.fmt.snow`).
- °F: precipitation in inches to 2 decimals (`Wx.fmt.rain`, for example "0.92 in"), snow in inches to 1 decimal (for example "1.6 in").
- Switching re-renders the chart axes, tooltips, `aria-label` and tiles without a request. The dry-day rule is always applied to the stored mm and cm values.

**Compare (spec 0018)**
- With a compare city set, its `daily_precip` rows for the same from–to dates are loaded once (cached, stale replies dropped with the `seq` pattern) and matched by `local_date`, each city in its own time zone.
- Dataset labels become "Paris · Precipitation", "Oslo · Precipitation", and, where drawn, "Paris · Snowfall", "Oslo · Snowfall". The main city's datasets come first.
- **Periods of up to 31 days:** compare precipitation is drawn as bars next to the main bars, using `--chart-compare`, outline-only (no fill), while the main bars are filled.
- **Periods longer than 31 days** (90 days, 12 months, and long custom ranges): side-by-side bars would be too thin to see at 400px, so compare precipitation is drawn as a line on the left axis instead: `--chart-compare`, dashed `[2, 3]`, no markers, with gaps for missing dates. The main city keeps its filled bars.
- In both cases the compare data differs from the main city by shape (outline or line versus filled bar) as well as colour. The compare snow line has its own dash and marker, different from the main snow line.
- The exact dash and marker of every line (main snow, compare snow, compare precipitation) are set in the design brief `docs/design/0023-daily-rain-snow-totals.md`, so the compare precipitation line and the compare snow line never look the same.
- The "Total precipitation" tile gets one more line for the compare city when it has rows, for example "Oslo 12 mm · 6 of 6 days". The compare city's days counted run up to yesterday in the compare city's own time zone (its `timezone` from `Wx.followed` or `Wx.demo.cities`), not the main city's. The other tiles stay main-city only.
- If the compare load fails, is empty, or the table is missing, no compare dataset, line or tile line is drawn and no extra message shows (as for air in 0018).
- 0018's check 3 ("no other new Supabase request") is widened to allow this `daily_precip` request for the compare city.

**Empty, missing and failed data**
- **Missing table** (before the migration): no card, no tiles, no hint. History looks exactly as today.
- **No rows in the period** (just added city, or a period that is only today): the card shows "No daily totals yet for this period. Each day's total is added just after midnight in the city." instead of a canvas, and the three tiles are absent.
- **Some days missing:** gaps on the chart; the Total caption shows "N of M days recorded".
- **Any other load error:** the card shows "Rain and snow totals couldn't be loaded." instead of a canvas, the tiles are absent, and the rest of History renders. Reopening History or changing the period retries.
- **Slow reply:** no spinner. The card and tiles appear when the query answers; nothing else waits.
- **Demo mode:** uses the history reply's `precip`. Missing or `null` `precip` shows nothing rain-and-snow related (as the missing table); `[]` shows the empty message.

**Phone, keyboard, dark mode**
- **About 400px:** the card and tiles fit the existing grid, tile texts and the legend wrap, a 12-month period's 365 bars stay inside the card, and the page has no sideways scroll.
- **Keyboard only:** no new focus stop. All values are available as text in the tiles and the `aria-label`.
- **Dark mode:** bars, lines, text and gridlines use existing tokens with both overrides (`prefers-color-scheme` and `data-theme="dark"`). The chart reads its colours when built.

## Backend steps for the owner

Since 2026-12-10, Claude deploys Edge Functions after the release that changed them; migrations stay with the owner. The released frontend hides everything while the table is missing, and `collect` and `demo` must not be deployed before the migration has run.

0. **Resume the build (owner):** paste `Approve spec 0023 from branch spec/0023-daily-rain-snow-totals and build it` in a Claude Code session. Claude then builds, reviews, tests and releases the frontend together with the new `collect` and `demo` code and the migration file, but deploys no function yet.
1. **Run the migration** `supabase/migrations/0010_daily_precip.sql` in the SQL Editor (owner).
2. **Check RLS** in the SQL Editor (owner), each block on its own, with `<uid>` your user id and `<city>` a followed city id:
   ```sql
   -- a) anon can't read: must fail with "permission denied"
   begin; set local role anon; select count(*) from public.daily_precip; rollback;
   -- b) writes are rejected: each must fail with "permission denied"
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   insert into public.daily_precip (city_id, local_date, precip_mm) values (<city>, current_date, 0);
   rollback;
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   update public.daily_precip set precip_mm = 1;
   rollback;
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   delete from public.daily_precip;
   rollback;
   ```
3. **Secrets: none** (the API is keyless). **Cron: no change**: the existing hourly `collect` job does the work at each city's 12am window. Tell Claude the migration is done.
4. **Deploy `collect`** (Claude, from the owner's Mac): `supabase functions deploy collect --use-api --remote=fwgrmuchypcbhjzrifml --yes`. `verify_jwt` stays `false` in `supabase/config.toml`. Immediate check, so a broken deploy shows before the next 12am run:
   - `curl -s -o /dev/null -w "%{http_code}" -X POST "<project URL>/functions/v1/collect"` with no secret must print `401`. This shows the new code boots. A 500 or a boot error means roll back by redeploying `collect` from the previous `main` commit.
   - After the next hourly run (minute 5 UTC), the owner or Claude looks at the dashboard's collect invocations and logs: the run returns 200, its reply has the `precip_due`, `precip_inserted` and `precip_skipped` keys, and the logs show no new error.
5. **Deploy `demo`** (Claude): `supabase functions deploy demo --use-api --remote=fwgrmuchypcbhjzrifml --yes`, then check that `curl -s "<project URL>/functions/v1/demo?city=<id>&from=<date>&to=<date>" -H "apikey: <anon key>"` has a `precip` key (the reply may be cached for up to 10 minutes).
6. **Check collection** (owner) after each city's next 12am local run (up to 24 hours away): `select c.name, p.local_date, p.precip_mm, p.rain_mm, p.snow_cm from daily_precip p join cities c on c.id = p.city_id order by p.fetched_at desc limit 10;` shows one row per city for its previous date, and the collect reply has `precip_inserted` > 0.
7. **Check that a user sees only followed cities** (owner), once step 6 shows rows:
   ```sql
   -- a) positive: your followed cities' rows are visible. Must be more than 0.
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   select count(*) from public.daily_precip;
   rollback;
   -- b) negative: rows of cities you don't follow are hidden. Must return 0.
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   select count(*) from public.daily_precip p
     where not exists (select 1 from public.user_cities uc where uc.city_id = p.city_id and uc.user_id = '<uid>');
   rollback;
   ```
   If you follow every city that has rows, block b) can't fail and proves nothing. Run this instead, as a user who follows no city (an id that isn't in Authentication → Users). It must return 0 although rows exist:
   ```sql
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-000000000000","role":"authenticated"}', true);
   select count(*) from public.daily_precip;
   rollback;
   ```

## Acceptance criteria

1. **Migration and RLS (manual, owner):** `0010_daily_precip.sql` creates `daily_precip` with `unique (city_id, local_date)`, RLS enabled, and a select policy that checks `user_cities.user_id = auth.uid()`. Every block in Backend steps 2 and 7 gives its expected result.
2. **URL and parsing (Deno):**
   - `dailyPrecipUrl(…, "America/New_York", "2026-12-14")` asks for `precipitation_sum,rain_sum,showers_sum,snowfall_sum` with `timezone=America%2FNew_York` and that one date.
   - From `open-meteo-daily.json`, `parseDailyPrecip` returns `precip_mm`, `rain_mm` (rain plus showers) and `snow_cm`. The dry fixture returns 0 for all three.
   - The null fixture throws, and so does a reply with no entry for the asked date.
3. **Collector (Deno, `collectCity`):**
   - A `night` due on 2026-12-15 requests the precip URL for 2026-12-14 and passes `insertPrecip` a row with `local_date` 2026-12-14. A `day` due makes no precip request and counts nothing.
   - With `getJson` throwing for the precip URL, both readings, the air row and the sea row are still inserted, and `failed` has one entry with source `"precip"`.
   - State `no-table` makes no request and counts nothing; `present` gives `precip_skipped` 1 and no request. The existing collect tests pass.
4. **Demo function (Deno):** the history reply's `precip` holds only `local_date`, `precip_mm` and `snow_cm` even when the data call returns more. A missing-table error gives `precip: []` and the reply is cached; any other error gives `precip: null` and it is not cached. The summary reply is unchanged and the existing demo tests pass.
5. **Chart (mocked):** for a 7-day period ending today (Oct 7) with rows Oct 1–6, the "Rain and snow" card is the card directly before "Air quality (European AQI)", has 7 x-axis dates with Oct 7 a gap, a "Precipitation" bar dataset, and a "Snowfall" dataset only when a row has `snow_cm` ≥ 0.1. Its canvas is not focusable and its `aria-label` names the total, the wettest day and the dry days. With `window.Chart` missing, the canvas is hidden but the three tiles still show, and so do the empty message (empty reply) and the error message (failed reply).
6. **Tiles (mocked):** with Oct 1 0, Oct 2 3.2, Oct 3 18.2 (snow 4), Oct 4 0, Oct 5 0.04, Oct 6 2.0 mm, the tiles show "Total precipitation" "23.4 mm" with "Snow 4 cm" and "6 of 6 days recorded"; "Wettest day" "18.2 mm" with "Oct 3"; "Dry days" "3 of 6". Removing the Oct 4 row gives "5 of 6 days recorded" and "Dry days" "2 of 5". Two equal wettest values give the newer date.
7. **Units (mocked):** after switching to °F without a reload, the same data shows "0.92 in", "Snow 1.6 in" and "0.72 in", the chart's axes are in inches, and "Dry days" is still "3 of 6".
8. **Compare (mocked):** with Oslo (id 7) set on `#history/5/7d/avg/7`:
   - a `daily_precip` request is made for city 7 with city 5's from and to dates;
   - the chart's datasets start "Paris · Precipitation", "Oslo · Precipitation"; the Oslo dataset is a bar dataset with `--chart-compare` as border and no fill;
   - on `#history/5/90d/avg/7` (and `12m`) "Oslo · Precipitation" is instead a line dataset with `borderDash` `[2, 3]` and `--chart-compare` as colour, while "Paris · Precipitation" stays a filled bar dataset;
   - the Total tile has an "Oslo" line whose days counted end at yesterday in Oslo's time zone (with a mocked clock where it is already the next day in city 5 but not in Oslo, the two "of N days" counts differ by one);
   - when city 7's request fails, only city 5's datasets are drawn with their plain labels, the Total tile has no Oslo line, and no extra message shows.
9. **Empty, missing and failed (mocked):** a missing-table error shows no card, no tiles and no hint. An empty reply shows the "No daily totals yet for this period…" message and no tiles. Any other error shows "Rain and snow totals couldn't be loaded." and no tiles while the table and other charts still render, and reopening the period makes a new `daily_precip` request.
10. **Demo (mocked):** demo mode with a mocked `precip` list shows the chart and tiles from it with no Supabase call; with `precip` missing or `null`, nothing rain-and-snow related shows.
11. **Nothing extra (automated):** no frontend file references `api.open-meteo.com`; no new secret, cron job, library or colour token appears; the footer is unchanged; `tests/run.sh` prints `RESULT: PASS`.
12. **Phone, keyboard and dark mode (manual):** at 400px, History with a 12-month period and a compare city has no horizontal page scroll; tabbing through History reaches no new focus stop; the bars and lines take the dark token colours both with the system set to dark (`prefers-color-scheme: dark`, no `data-theme`) and with `data-theme="dark"` on a light system.

## Open questions

Each has a default answer, taken from its recommendation, for the owner to confirm at Backend step 0: see "Owner decisions (auto lane)". They are kept here for the record.

1. **What the bars show:** total precipitation (rain, showers and melted snow) or rain only? Default: total precipitation.
2. **Dry-day threshold:** under 0.1 mm or under 1 mm? Default: under 0.1 mm, with snow under 0.1 cm.
3. **Long periods:** one bar per day, or weekly and monthly totals? Default: one bar per day for every period.
4. **When to fetch:** at the 12am run or at the next 12pm run? Default: the 12am run.
5. **Backfill** of past days? Default: none.
6. **Imperial snow:** inches to 1 decimal? Default: yes.

## Owner decisions (auto lane)

GitHub issue #9, "Build: Daily rain and snow totals", was opened by the owner from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane, but not of these details. The answers below are defaults taken from the spec's recommendations, not owner decisions. The build still stops at "Spec ready" because of the migration and Edge Function changes, and the owner confirms or changes each default when approving at Backend step 0. Until then the spec is written using them.
1. **Bars show total precipitation** (`precipitation_sum`: rain, showers and melted snow), so the total, the wettest day and the dry-day count all describe the same number. Rain only is stored in `rain_mm`, so switching later is a frontend-only change.
2. **Dry day:** `precip_mm < 0.1` and `snow_cm` null or `< 0.1`.
3. **Daily bars for every period**, so gaps and single storms stay visible; the tiles give the totals.
4. **Fetch at the 12am run**, for the previous local date, with catch-up at 1am and 2am. The developer reports, for two cities, how much a 12am total differs from the same day fetched again at 12pm.
5. **No backfill**, as decided for 0015, 0016 and 0022.
6. **Snow under °F in inches to 1 decimal**; rain stays in inches to 2 decimals.
