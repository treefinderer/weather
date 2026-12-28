# 0022 Sea temperature history

Status: Approved (owner, 2026-12-14)

## Request

> "Build: Sea temperature history" (GitHub issue #5, opened by the owner from the daily idea email on 2026-12-10, auto lane)
>
> "For coastal cities, city cards show the latest sea surface temperature at the 12am and 12pm readings, and History gets a chart and a peak/low tile for the sea next to air temperature. Cities far from the coast show nothing."
>
> Why: "Weather apps mostly show air temperature, while people planning swims or beach trips want the water temperature and how it has been changing." Source (search result only, not opened): https://open-meteo.com/en/docs/marine-weather-api
>
> How it fits: "Same pattern as air quality (spec 0015/0016): the collect Edge Function calls Open-Meteo's keyless Marine API (sea_surface_temperature, optionally wave_height) at the 12am and 12pm runs, stores one row per city, date and slot with RLS like air_quality, and the browser never calls the API. Frontend reuses the Chart.js charts, tiles and demo mode. Needs a new migration and a redeployed collect function."

This needs a Supabase migration and two Edge Function redeploys (`collect` and `demo`). That is the auto lane's stop condition, so the build stops after this spec. The spec goes to the owner on the branch `spec/0022-sea-temperature-history`, and the build resumes only after the owner approves it and has done the backend steps.

## Goal

Coastal city cards show the latest recorded sea surface temperature, for example "Sea: 19°C". History adds a "Sea temperature" chart directly below the air temperature chart and a "Sea temperature" tile with the period's high and low. Cities with no sea value never show any sea element.

## Scope

In:
- **Separate table, as in 0015.** Sea temperature has one source and one value per city, date and slot, so it gets its own table. `readings` and `air_quality` are untouched.
- **Migration `supabase/migrations/0009_sea_temperature.sql`**, following `0007_air_quality.sql`:
  - Table `public.sea_temperature`:
    - `id` identity, `city_id` (references `cities`), `local_date date`, `slot` (`day`/`night`), `observed_at timestamptz`, `fetched_at timestamptz default now()`
    - `sea_surface_temperature_c real`, nullable, check `between -5 and 45` when set
    - `wave_height_m real`, nullable, `>= 0` when set (stored only)
    - `grid_distance_km real`, nullable, `>= 0` when set: the distance from the city to the grid cell the API used
    - `raw jsonb` (the reply's `current` block, or the chosen hourly entry, plus its `latitude`/`longitude`)
    - `unique (city_id, local_date, slot)`
  - View `public.latest_sea_temperature` (`security_invoker = true`): the newest row per city **with a non-null `sea_surface_temperature_c`**, where on the same date day (12pm) is newer than night (12am). Inland cities therefore have no row in the view. This can be an older value when the newest rows are null. That is acceptable because the card caption always shows the row's date and slot when they differ from the weather summary (see "City card").
  - RLS enabled. One select policy `sea_temperature_select_followed` for `authenticated`: `exists (select 1 from public.user_cities uc where uc.city_id = sea_temperature.city_id and uc.user_id = (select auth.uid()))`. So a user sees only cities they follow.
  - `revoke all on public.sea_temperature, public.latest_sea_temperature from anon`. Insert, update, delete and truncate are revoked from `authenticated`. Only the collector writes, with the service role.
- **Collector** (`supabase/functions/collect/`):
  - `logic.ts` gains:
    - `marineUrl(lat, lon)`: `https://marine-api.open-meteo.com/v1/marine?latitude=..&longitude=..&current=sea_surface_temperature,wave_height&timezone=UTC`.
      - The developer checks the live docs and reports two things: whether `current` supports both variables, and which `cell_selection` the Marine API uses by default.
      - **Hourly fallback:** if `current` is not supported, the URL asks for `hourly=sea_surface_temperature,wave_height&timezone=UTC` instead, and the parser uses the hourly entry at the run's UTC hour. The developer reports which form was used.
    - `SEA_MAX_KM = 25` and `parseMarine(body, city, nowUtc)`. It returns `{observed_at, sea_surface_temperature_c, wave_height_m, grid_distance_km, raw}`.
      - **Values:** it reads the `current` block, or for the hourly form, the entry whose time is the run's UTC hour (`nowUtc` rounded down to the hour).
      - **When it throws:** only for a broken reply, so a catch-up hour retries. A broken reply has no `current` block or no time, or, in the hourly form, no `hourly.time` list or no entry at the run's UTC hour.
      - **Inland:** the temperature is a null row when `sea_surface_temperature` is null or missing, or when the grid cell is more than `SEA_MAX_KM` from the city. The distance is the great-circle distance to the reply's `latitude`/`longitude`. Both `sea_surface_temperature_c` and `wave_height_m` are then null, and the row is still stored (see "Coastal rule").
  - `collectCity` gets a `sea` state and an injected `insertSea(row)`.
    - The state takes the values `present`, `absent`, `unknown` and `no-table`, with the same meanings as `air`.
    - `insertSea` has the same contract as `insertAir`.
    - It also returns `sea_due`, `sea_inserted` and `sea_skipped`.
    - The sea step is in its own try/catch, so a sea failure never blocks or undoes a weather reading or an air row.
  - `Failure.source` widens to include `"marine"`.
  - `index.ts` changes only its wiring:
    - one existence read on `sea_temperature` for the due cities and dates. A missing-table error from `isMissingTable` gives `no-table`.
    - the real `fetch` and a Supabase upsert (`ignoreDuplicates`) as deps
    - the three counts in the reply
    - Pictures still run after it.
  - New fixtures:
    - `fixtures/open-meteo-marine.json`: a coastal city, grid cell under 25 km
    - `fixtures/open-meteo-marine-null.json`: null SST
    - `fixtures/open-meteo-marine-far.json`: a value from a grid cell more than 25 km away
    - `fixtures/open-meteo-marine-hourly.json`: the hourly form, with an entry at 12:00 UTC
- **Demo function** (`supabase/functions/demo/`, spec 0017):
  - `logic.ts`: `SEA_COLS = ["local_date", "slot", "sea_surface_temperature_c"]` (no wave height, distance or raw), plus `latestSea(ids)` and `sea(id, from, to, start)` in `Deps`.
  - **Summary:** each city gets `sea`. It is the allow-listed `latest_sea_temperature` row, `null` when the city has none, or left out when the read failed.
  - **History body:** gets `sea`, the allow-listed rows in range, or `null` when the read failed.
  - **Errors:**
    - A missing-table error (before the migration) gives the same shapes as "no row" and "empty list", and the reply can still be cached.
    - Any other sea error leaves the field out (summary) or sets it to `null` (history) and logs the message. The reply is then not cached, as for air.
  - `index.ts`: the two queries, naming their columns, never `*`.
- **Frontend:**
  - `cities.js`:
    - reads `latest_sea_temperature` in `load()`, next to `latest_air_quality`
    - adds a `loadSea(id)` that `add()` calls next to `loadAir(id)`
    - in demo mode, the card uses `Wx.demo.cities[i].sea`
  - `history.js`:
    - reads `sea_temperature` for the city and period in parallel with the other loads, paged and cached the same way. Failures are not cached.
    - in demo mode, uses the `sea` list from `Wx.demo.history` instead
    - draws the chart card and the tile
  - Markup goes in `index.html`, styles in `style.css`. There is no new colour token: the chart uses the existing day and night line tokens and conventions.
- **Footer credit**, next to the air quality credit. The developer confirms the wording against Open-Meteo's licence page and the Marine API's data sources, and reports it. Expected: "Sea temperature from Open-Meteo Marine (CC BY 4.0)". The underlying model is named too if Open-Meteo asks for that.
- **Docs:**
  - `supabase/README.md` gets a "Spec 0022: sea temperature" owner checklist that matches "Backend steps for the owner", with the SQL written in full.
  - On owner approval, CLAUDE.md Architecture gets this bullet: "**Sea temperature (spec 0022):** Open-Meteo Marine API (keyless, CC BY 4.0), called only by the `collect` Edge Function at the same 12am and 12pm runs. Stored in `sea_temperature`, one row per city, date and slot; a null value means not coastal. The `demo` function returns it too. Credited in the footer; the browser never calls the API."
- **Tests:**
  - Deno tests in `collect/logic_test.ts` and `demo/logic_test.ts`, run by hand.
  - Frontend checks in `tests/tests.js`, with Supabase and the demo function mocked.
  - No test calls Open-Meteo.
- **No design brief.** The card line, chart card and tile reuse existing styles, and nothing new is drawn.

Out:
- Sea temperature in any of these:
  - the History table
  - the compare overlay (0018)
  - notifications (0004), chat (0012) or the digest (0019)
  - the Landing page or the Android app (0013)
- Showing wave height (it is stored only), lake temperatures, forecasts, and backfilling past dates.
- Any browser request to `marine-api.open-meteo.com`, and any new library, secret, cron job or colour token.
- A per-city "coastal" flag on `cities`, or a coastline map. Whether a city is coastal is decided from each recorded value only.

## Behavior

**Coastal rule**
- For the UI, a city is "coastal" when it has at least one non-null `sea_surface_temperature_c` in the shown data. The shown data is the latest row for the card, and the whole period for History.
- **When the collector stores a null row:** the Marine API gives no value (an inland grid cell), or the grid cell it used is more than 25 km from the city. The API may snap to the nearest sea cell, which can be far from an inland city.
  - The null row marks the slot as done. So inland cities are not fetched again in every catch-up hour, and they never show up in `failed`.
- Lakes and large rivers count as inland, unless the Marine API itself returns a value within 25 km.
- **Data cost:** one extra Open-Meteo request per due city per slot, so 2 per city per day, inland cities included. With 10 cities a user, that stays far inside the free limit. There is no batching, for the reasons given in 0015.

**Collection**
- Sea temperature is recorded at the same run, city, `local_date` and slot as the weather readings (`dueSlot`). It is retried in the same catch-up hours, only while no row exists.
- A broken reply or a network error is a `"marine"` failure, and it is retried.
- **Run time:** the marine request runs in parallel with that city's weather and air requests, inside the existing batches of 5 cities. So each city's wall time grows only when the Marine API is the slowest of the calls.
  - It uses the same per-request timeout as the other sources.
  - The developer reports a run's duration before and after the change, and checks that it stays well inside the Edge Function time limit of the project's Supabase plan.
- **Before the migration** (if `collect` is redeployed first): the existence read fails with a missing-table error.
  - The sea step is skipped: no request, no count and no `failed` entry.
  - Weather, air and pictures are stored as before.

**City card**
- A line "Sea: 19°C" sits directly under the weather summary (spec 0006), above the air quality line.
- **Caption:** the line is followed by a caption with its own slot and date, for example "Night (12am), Dec 3", in two cases:
  - the slot and date differ from the weather summary's. This also flags an older value, when the newest rows were null.
  - the card has no weather summary yet. Then the caption always shows.
- The value follows the °C/°F setting, with the same rounding as the air temperatures (`Wx.fmt.temp`). It changes as soon as the unit is switched.
- **No row in `latest_sea_temperature`, or the query fails for any reason:** the card has no sea line at all, no message and no uncaught error. "No row" covers an inland city, a coastal city not recorded yet, and the time before the migration. The query runs alongside the others and never blocks the list.
- **A newly added city:** `loadSea(id)` follows the `loadAir` rules. It ignores a stale reply, re-renders the cards on success, and leaves no line on failure.

**History**
- **Chart card "Sea temperature"**, placed directly after the "Day and night temperature" card:
  - Day (12pm) and night (12am) lines with the temperature chart's dash and marker conventions. The dates are the table's dates, so the two charts line up. A date with no sea value is a gap (null).
  - The y-axis is in the chosen unit and doesn't start at 0. The chart is rebuilt on a unit or colour-scheme change, and hidden along with the others when Chart.js is missing.
  - An `aria-label` summary, for example "Sea temperature, Sep 28 to Oct 27. Day 18 to 21°C, night 17 to 20°C."
  - The canvas is not focusable and has no picture link. Only the existing temperature chart keeps its keyboard tooltip.
- **Tile "Sea temperature"**, after the four temperature tiles:
  - Two lines:
    - "High 21°C", with its date and slot as the caption, for example "Oct 3, Day (12pm)"
    - "Low 17°C", with its date and slot
  - Values are compared in °C before rounding.
  - **Ties:** on the same date, Day wins. Otherwise the newest date wins. Both rules apply to the high and the low.
- **No non-null sea value in the period:** the chart card and the tile are absent, with no message, and the page looks exactly as it does today. This covers an inland city, nothing recorded yet, and a missing table.
- **Any other load error:**
  - The chart card shows "Sea temperature couldn't be loaded." instead of a canvas, and the tile is absent.
  - The rest of History renders as usual.
  - The failure is not cached, so reopening History or changing the period retries.
- Dates with only a sea row are not added to the table. The chart and tile use the table's dates.
- The source radio changes no sea value. While the sea card is shown, the hint "Sea temperature is from Open-Meteo Marine for every source." shows under the Source fieldset, next to the air hint.
- **Demo mode** shows the same card line, chart and tile from the demo function's `sea` fields. When those fields are missing or `null`, nothing sea-related shows.

**Phone, keyboard, dark mode**
- **About 400px:** the card line wraps if needed, the chart card and tile fit the existing grid, and the page has no sideways scroll.
- **Keyboard only:** nothing new is focusable. Every sea value on the chart is also given as text, as a range in the `aria-label` and as the high and low in the tile.
- **Dark mode:** text, lines and gridlines use existing tokens that have both overrides (`prefers-color-scheme` and `data-theme="dark"`). The chart reads its colours from the tokens.

**Slow, empty or failed replies:** there is no sea spinner anywhere. Sea parts appear when their query answers, and nothing else waits for them.

## Backend steps for the owner

Do these in order, by hand. The frontend works before, between and after them.
1. **Run the migration** `supabase/migrations/0009_sea_temperature.sql` in the SQL editor.
2. **Check RLS** in the SQL editor. Run each block on its own. Replace `<uid>` with your user id (Authentication → Users) and `<city>` with one of your followed city ids. The "followed cities only" check needs collected rows, so it comes later, in step 9.
   ```sql
   -- a) anon can't read: each select must fail with "permission denied"
   begin; set local role anon; select count(*) from public.sea_temperature; rollback;
   begin; set local role anon; select count(*) from public.latest_sea_temperature; rollback;
   -- b) writes are rejected: each block must fail with "permission denied"
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   insert into public.sea_temperature (city_id, local_date, slot, observed_at) values (<city>, current_date, 'day', now());
   rollback;
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   update public.sea_temperature set sea_surface_temperature_c = 1;
   rollback;
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   delete from public.sea_temperature;
   rollback;
   ```
3. **Redeploy `collect`** from the dashboard: Edge Functions → collect → Code. Replace `index.ts` and `logic.ts` with the new files, leaving out `logic_test.ts` and `fixtures/`, then click Deploy. JWT verification stays off.
4. **Redeploy `demo`** the same way, with `index.ts` and `logic.ts`. JWT verification stays off, and `DEMO_USER_ID` is unchanged.
5. **Check the demo:** run `curl -s "<project URL>/functions/v1/demo" -H "apikey: <anon key>"`, using the public values from `common.js`. Every city in the reply has a `sea` key, which is `null` until a sea row exists. The reply may be cached for up to 10 minutes after the redeploy.
6. **Secrets: none.** The Marine API is keyless.
7. **Cron: no change.** The existing hourly `collect` job does the work. There is no new job.
8. **Check collection:** run `select c.name, s.local_date, s.slot, s.sea_surface_temperature_c, s.grid_distance_km from sea_temperature s join cities c on c.id = s.city_id order by s.fetched_at desc limit 10;`.
   - It should show a value for coastal cities and null for inland ones, and the collect reply should have `sea_inserted` > 0.
   - Rows appear only at each city's next 12am or 12pm local run, which can be up to 12 hours away. Calling `collect` by hand fills only slots that are due, so it doesn't help sooner.
9. **Check that a user sees only followed cities.** Run this once step 8 shows rows for a city you don't follow. To get such rows, have a second account follow another city first. It must return 0.
   ```sql
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   select count(*) from public.sea_temperature s
     where not exists (select 1 from public.user_cities uc where uc.city_id = s.city_id and uc.user_id = '<uid>');
   rollback;
   ```
10. **Resume the build:** in a Claude Code session, paste `Approve spec 0022 from branch spec/0022-sea-temperature-history and build it`.

## Acceptance criteria

1. **Migration and RLS (manual, owner):**
   - `0009_sea_temperature.sql` creates `sea_temperature` with `unique (city_id, local_date, slot)` and RLS enabled.
   - Its select policy checks `user_cities.user_id = auth.uid()`.
   - It creates `latest_sea_temperature` with `security_invoker = true`, leaving out null SST rows.
   - Every block in Backend steps 2 and 9 gives its expected result.
2. **Parsing (Deno):**
   - `marineUrl` asks for `sea_surface_temperature,wave_height` with `timezone=UTC`.
   - From `open-meteo-marine.json`, `parseMarine` returns the SST, the wave height, a distance under 25 and a UTC `observed_at`.
   - The null fixture and the far fixture (over 25 km) both return `sea_surface_temperature_c: null` without throwing.
   - A reply with no `current` block throws.
   - **Hourly form:** with a 12:00 UTC run time, the hourly fixture returns the 12:00 entry's SST and `observed_at`. The same fixture with an 18:00 UTC run time (no entry at that hour) throws.
3. **Collector isolation (Deno, `collectCity`):**
   - With `getJson` throwing for the marine URL, both weather readings and the air row are still inserted, and `failed` has one `"marine"` entry.
   - With sea state `no-table`, no marine URL is requested and nothing is counted for sea.
   - With `present`, `sea_skipped` is 1 and no request is made.
   - With `absent` and the null fixture, `insertSea` receives a row with null SST, and `sea_inserted` is 1.
   - The existing collect tests still pass.
4. **Demo function (Deno):**
   - The summary and history replies contain only `local_date`, `slot` and `sea_surface_temperature_c` in `sea`, even when the data call returns extra fields.
   - A missing-table error gives `sea: null` per city (summary) and `sea: []` (history), and the reply is cached.
   - Any other sea error leaves `sea` out (summary) or sets it to `null` (history), and the reply is not cached.
   - The existing demo tests still pass.
5. **Card line (mocked):**
   - A `latest_sea_temperature` row of 18.6 shows "Sea: 19°C", then "Sea: 65°F" after switching to °F, without a reload.
   - With no row, a failed query or a missing-table error, the card has no "Sea" text and no uncaught error is logged.
6. **Card caption and new city (mocked):**
   - A sea row from the night slot, while the weather summary is from the day slot, shows "Night (12am)" and its date.
   - A city with a sea row but no weather summary shows the caption.
   - After adding a city whose mocked sea row exists, its card shows the sea line without a reload.
7. **History chart (mocked):**
   - The "Sea temperature" card is the next chart card after "Day and night temperature".
   - It uses the table's dates, with null gaps.
   - Its `aria-label` names the range and the day and night spread in the chosen unit.
8. **History tile (mocked):**
   - Given day 21.2 on Oct 3, night 17.4 on Oct 20 and day 17.4 on Oct 12, the tile shows "High 21°C" with "Oct 3, Day (12pm)" and "Low 17°C" with "Oct 20, Night (12am)".
   - Equal day and night values on one date give "Day (12pm)".
9. **Inland, empty and errors (mocked):**
   - Each of these shows no sea chart card, no sea tile and no sea hint, and the rest of History is unchanged:
     - a period whose sea rows all have null SST
     - a period with no sea rows
     - a missing-table error
   - Any other error on `sea_temperature` shows "Sea temperature couldn't be loaded." in the sea card and no sea tile, while the temperature table and charts still render.
   - Reopening the same period makes a new `sea_temperature` request.
10. **Units, radios and demo (mocked):**
    - Switching °C/°F changes the sea chart axis, the tile and the card line.
    - Switching the source radio changes no sea value.
    - Demo mode with mocked `sea` fields shows the card line, chart and tile. With those fields missing, none of them shows.
11. **Nothing extra (automated):**
    - No frontend file references `marine-api.open-meteo.com`.
    - No new secret, cron job, library or colour token appears in the repo.
    - The footer contains the Open-Meteo Marine credit with "CC BY 4.0".
    - `tests/run.sh` prints `RESULT: PASS`.
12. **Phone and keyboard (manual):**
    - At 400px, Your cities and History with sea data have no horizontal page scroll.
    - Tabbing through both pages reaches no new focus stop.

## Open questions

Each question below has a recommendation, and the spec is written using it. These are defaults until the owner confirms or changes them when approving the spec.

1. **Coastal distance.** Is 25 km between the city and the Marine API's grid cell the right cut-off for "far from the coast"?
   - Marine grid cells can be coarse, and some data sets have cells of several tens of km near coasts. So 25 km might hide real seaside cities.
   - Recommendation: start with 25 km. The developer reports the real `grid_distance_km` for a few coastal cities (for example Lisbon, Barcelona, Sydney, a fjord city such as Bergen) and a few inland ones (for example Madrid, Geneva). The cut-off is then tuned to separate them before release. It is one constant in `logic.ts`.
2. **Inland cities keep being asked.** The collector requests the Marine API for every city at every slot, and stores a null row for inland ones. Should it instead stop asking once a city has, say, 10 null rows in a row? Recommendation: no, keep asking. It is 2 free requests a day per city, and it needs no extra state.
3. **Wave height.** Should it be stored only, or also shown on the card and in History? Recommendation: store it only for now, like PM10 in 0015. Showing it later is a frontend-only change.
4. **Separate chart or overlay.** Should the sea lines be drawn on the existing "Day and night temperature" chart instead of on a separate card below it? Recommendation: a separate card directly below. That leaves the temperature chart unchanged: its keyboard tooltip, its picture link and the 0018 compare overlay.
5. **History table column.** Should the table get a "Sea" column per slot? Recommendation: no, to keep the table narrow at 400px. The tile and the chart summary already give the values as text.
6. **Backfill.** The Marine API can return past days. Should History start with past sea values? Recommendation: no, as decided for 0015 and 0016.

## Owner decisions (2026-12-14)

The owner said "Approve spec 0022 from branch spec/0022-sea-temperature-history and build it", which accepts every recommendation above:
1. The coastal cut-off starts at 25 km. The developer reports real `grid_distance_km` values and tunes the cut-off before release.
2. Inland cities are still asked at every slot.
3. Wave height is stored only.
4. Sea temperature gets its own chart card, directly below the temperature chart.
5. The History table gets no Sea column.
6. No backfill.

**Order of backend steps (since 2026-12-10, Claude deploys functions):** build and release the frontend first. Hiding missing data covers the time before the migration. The owner then runs migration 0009. After that, Claude deploys `collect` and `demo` with the CLI. `collect` must not be deployed before the migration.
Issue #5 approves the idea only. The auto lane stopped at its stop condition (a migration plus Edge Function changes), so this spec goes to the owner on the branch `spec/0022-sea-temperature-history`. Nothing here is an owner decision yet.

The defaults the spec uses until the owner says otherwise:
1. A 25 km cut-off, to be tuned from the developer's distance report.
2. No back-off for inland cities.
3. Wave height stored only.
4. A separate sea chart card.
5. No History table column.
6. No backfill.

When the owner approves, these are recorded here as "Owner decisions (date)", as in 0015 and 0016.

Note: renumbered from 0020 on 2026-12-14, because "Daylight hours" was released as 0020 while this spec waited on its branch.
7. **Placement (orchestrator, from the design brief):** the sea chart card goes directly after the Satellite pictures card, so the temperature chart and its linked picture stay together. Check 7 counts "directly below" as skipping the picture card.
8. **Coastal cut-off, tuned as decision 1 allows:** `SEA_MAX_KM = 15`. Live grid distances on 2026-12-14: coastal cities Bergen 2.5, Gold Coast 3.7, Lisbon 6.2, Sydney 7.6, Barcelona 11.2 and Odesa 11.9 km. Rome, about 25 km inland, snapped to sea 21.9 km away. Madrid, Geneva, Houston, Dallas and Kyiv got null.
9. **Coastal cut-off raised (owner, 2026-12-23):** `SEA_MAX_KM = 25`, replacing item 8. Live on 2026-12-23, Gold Coast's grid cell was 19.6 km away (3.7 km on 2026-12-14; cause unknown), so it was stored as not coastal. The others: Bergen 2.7, Lisbon 6.6, Sydney 7.8, Odesa 10.5, Barcelona 11.6 and Rome 20.6 km; Madrid, Houston and Kyiv got null. The owner accepts that Rome, and other places a similar distance inland, now show the nearest sea's temperature.
