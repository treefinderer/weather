# 0015 Air quality history

## Request

> "Build: Air quality history" (GitHub issue #1, from the daily idea email; owner pressed Yes on 2026-12-04)
>
> "Each city card and the History page gain an Air quality view: European AQI and PM2.5 recorded at the same 12am and 12pm readings, shown in the History table, a Chart.js line and a daily-peak summary tile."
>
> Why: "people following a few cities want to see how air changed over time, not just today's number." Sources: https://apps.apple.com/us/app/-/id6482578819 and https://github.com/open-meteo/open-meteo

Fixed by the idea: same collector, a new keyless source (Open-Meteo Air Quality API, `https://air-quality-api.open-meteo.com/v1/air-quality`, CC BY 4.0, credited in the footer), one migration and a collector update, no new library.

## Goal

Each city card shows the latest European AQI with its band (for example "32 · Fair") and the PM2.5 value. History adds AQI and PM2.5 to the table, adds a small AQI chart and an "Air quality peak" tile, so visitors can see how the air changed over the period.

## Scope

In:
- **Separate table, not new columns on `readings`.**
  - `readings` stores one row per weather source. Its `source` check allows only `open-meteo` and `met-norway`, and `notify` (0004), `chat` (0012) and the History source radios all read it per source.
  - Air quality has one source and one value per city, date and slot. A table of its own keeps all of that untouched, and a missing row simply means "not recorded".
- **Migration `supabase/migrations/0007_air_quality.sql`.** It follows the 0004 pattern (`0004_city_pictures.sql`).
  - Table `public.air_quality` with these columns:
    - `id` identity
    - `city_id` (references `cities`)
    - `local_date date`
    - `slot` (`day`/`night`)
    - `observed_at timestamptz`
    - `fetched_at timestamptz default now()`
    - `european_aqi real`, `pm2_5_ugm3 real` and `pm10_ugm3 real`, each nullable and each `>= 0` when set
    - `raw jsonb` (the `current` block only)
    - `unique (city_id, local_date, slot)`
  - View `public.latest_air_quality` (`security_invoker = true`): the newest row per city, where on the same date day (12pm) is newer than night (12am).
  - RLS is enabled, with one select policy for `authenticated` covering followed cities only (the same `user_cities` check as `readings`).
  - `revoke all on public.air_quality, public.latest_air_quality from anon`, both named explicitly as in 0004.
  - Insert, update, delete and truncate are revoked from `authenticated`. Only the collector writes, with the service role.
- **Collector** (`supabase/functions/collect/`):
  - `logic.ts` gains:
    - `airQualityUrl(lat, lon)`: `current=european_aqi,pm2_5,pm10&timezone=UTC`
    - `parseAirQuality(body)`: returns `{observed_at, european_aqi, pm2_5_ugm3, pm10_ugm3, raw}`. It throws when both AQI and PM2.5 are missing, so a catch-up hour retries.
    - `isMissingTable(error)`: true for PostgREST `PGRST205` or Postgres `42P01`. The developer confirms the code Supabase returns.
    - **`collectCity(city, due, deps)`, a pure, injectable function.** The weather-source step moves from `index.ts` into it, with no behaviour change, and the air step is added.
      - Its inputs are the city, the due slot, the existing-row keys for readings, and an air state: `present`, `absent`, `unknown` (the existence read failed for another reason, so fetch anyway) or `no-table`.
      - It also takes three injected functions:
        - `getJson(url, headers)`
        - `insertReading(row)`, which resolves to `"inserted"` or `"duplicate"` or throws
        - `insertAir(row)`, with the same contract
      - It returns `{pairs, inserted, skipped, air_due, air_inserted, air_skipped, failed}`.
      - Every step is in its own try/catch, so an air failure never blocks or undoes a weather reading.
  - `index.ts` changes only its wiring:
    - It reads existing `air_quality` rows for the due cities and dates in one query, next to the readings query.
    - If that read fails with `isMissingTable`, the state is `no-table`, and the city's air step is skipped: no request, no `failed` entry, no count.
    - It passes real `fetch` and Supabase upserts (`ignoreDuplicates`) as deps. Pictures still run after it.
    - It adds `air_due`, `air_inserted` and `air_skipped` to the reply.
    - `Failure.source` widens to `Source | "gibs" | "air-quality" | null`.
  - New fixtures: `fixtures/open-meteo-air.json`, `fixtures/open-meteo-air-empty.json`, and a non-European city.
- **Frontend:**
  - `common.js` gets `Wx.aqi`, shared by both views:
    - `band(v)`: returns `{key, label}`, or `null` for null input
    - `fmt(v)`: the AQI as a whole number
    - `pm(v)`: for example "8.4 µg/m³"
  - `cities.js` reads `latest_air_quality` in `load()`. It gets a new `loadAir(id)` that `add()` calls next to `loadReadings(id)` and `loadPicture(id)`.
  - `history.js` reads `air_quality` (table columns, chart and tile).
  - Markup goes in `index.html`, styles in `style.css`.
- **Design brief (stage 1b):** `docs/design/0015-air-quality-history.md`, covering the six band colour tokens, the swatch, and placement on the card and History. No new SVG.
- **Footer credit**, next to the existing weather credit. The developer confirms the exact wording against Open-Meteo's licence page and the CAMS terms, and reports it. Expected: "Air quality from Open-Meteo (CC BY 4.0), using Copernicus Atmosphere Monitoring Service data."
- **Docs:**
  - `supabase/README.md` gets a "Spec 0015: air quality" owner checklist matching "Backend steps for the owner" below, including the SQL checks.
  - On owner approval, CLAUDE.md Architecture gets this bullet: "**Air quality (spec 0015):** Open-Meteo Air Quality API (keyless, CC BY 4.0, Copernicus CAMS data), called only by the `collect` Edge Function at the same 12am and 12pm runs. Stored in `air_quality`, one row per city, date and slot (not per source). Credited in the footer; the browser never calls the API."
- **Tests:**
  - Deno tests in `collect/logic_test.ts`, run by hand as in `supabase/README.md`.
  - Frontend checks in `tests/tests.js` with Supabase mocked.
  - No test calls Open-Meteo.
  - **Code-review note:** `index.ts` has no tests, so the reviewer checks its wiring by reading it:
    - the missing-table read gives `no-table`
    - the deps are the real fetch and upserts
    - the counts reach the reply
    - pictures still follow the readings

Out:
- **Range alerts for PM2.5 or AQI** in the 0004 notifications. That is a later idea.
- **Air quality in the chat assistant context (0012),** on the Landing page, or in the Android app (0013).
- **Backfilling** dates from before the change (see Open questions), and forecasts.
- **Showing PM10** in the UI. It is stored only (see Open questions).
- **Any browser request to Open-Meteo Air Quality.** Only the collector calls it.
- **A new library, secret or cron job.**

## Behavior

**Collection**
- Air quality is recorded at the same run, city, `local_date` and slot as the weather readings (`dueSlot`). It is retried in the same catch-up hours, and only while no row exists.
- **Data cost:** one extra Open-Meteo request per due city per slot, so 2 per city per day. With 10 cities a user, that is far inside Open-Meteo's free limit.
- **No batching.**
  - The collector already makes one request per city per source, 5 cities at a time.
  - Open-Meteo accepts several coordinates in one call, but it counts each location as a call anyway.
  - Cities due in the same run often differ in slot or date.
  - Batching would save no quota and would add a shared point of failure.
- **Before the migration** (the function redeployed first): the air existence read fails with a missing-table error. The air step is skipped quietly, with no request and no `failed` entry, and weather readings and pictures are stored as before.
- **Unknown or unsupported locations:** if the API returns nulls for a place (for example no `european_aqi` outside the model's area), the row stores whatever is present. A row with neither AQI nor PM2.5 is not stored. The developer checks a non-European fixture and reports whether `european_aqi` is global.

**Bands (European AQI, as defined in Open-Meteo's `european_aqi` docs and the EEA categories)**
- The value is rounded to a whole number first, and the band comes from the rounded value, so the number and the label always agree.

| AQI | Label | Token |
|-----|-------|-------|
| 0–20 | Good | `--aqi-good` |
| 21–40 | Fair | `--aqi-fair` |
| 41–60 | Moderate | `--aqi-moderate` |
| 61–80 | Poor | `--aqi-poor` |
| 81–100 | Very poor | `--aqi-very-poor` |
| over 100 | Extremely poor | `--aqi-extremely-poor` |

- The light colours start from the EEA palette (Good `#50F0E6`, Fair `#50CCAA`, Moderate `#F0E641`, Poor `#FF5050`, Very poor `#960032`, Extremely poor `#7D2181`). The designer may adjust them, and sets both dark-mode overrides (OS `prefers-color-scheme` and `data-theme="dark"`).
- **Colour is never the only signal.** The band label is always shown as text next to a small swatch. The swatch has an outline so it stays visible on light and dark backgrounds, and it is `aria-hidden`.
- **Units:** AQI has no unit. PM2.5 is shown in µg/m³ with one decimal. Neither changes with °C/°F.

**City card**
- Below the summary (spec 0006), one line reads "Air quality: [swatch] 32 · Fair · PM2.5 8.4 µg/m³". It is followed by a caption with its own slot and date when they differ from the weather summary's, for example "Night (12am), Dec 3".
- **The table exists but the city has no air row yet:** "Air quality: not recorded yet".
- **A row without an AQI** (for example a place where `european_aqi` is never given): "Air quality: – · PM2.5 8.4 µg/m³", with no swatch and no band. The reverse applies when PM2.5 is missing.
- **The `latest_air_quality` query fails for any reason** (including before the migration):
  - The line is hidden.
  - The card, readings, picture and webcam render as before, and nothing is logged as an uncaught error.
  - The query runs alongside the existing ones and never blocks the list, like pictures in `load()`.
- **A newly added city:** `loadAir(id)` follows the same rules as `loadReadings`. It reads `latest_air_quality` for that city, ignores the reply if the user changed or the city was removed, and re-renders the cards. A city already followed by someone else shows its latest air row without a reload. On failure the card keeps no air line.

**History**
- **Loading:** `air_quality` rows for the city and period load in parallel with `fetchRows`, paged the same way. Successful replies are cached per city and period.
  - **A failed air load is not cached**, so reopening History or changing the period retries it.
  - **The table doesn't exist** (`PGRST205` or `42P01`): the air columns, hint, chart card and tile are hidden with no message, so the page looks exactly as it does today.
  - **Any other error:** the weather history still shows, the air cells read "–", and one quiet line "Air quality couldn't be loaded." appears above the table.
- **Dates with only an air row** appear in the table and count in the pagination ("Days 1–31 of N"). The temperature chart includes them with a gap (null), so its dates match the table. They are not added as picture-viewer steps.
- **Source note:**
  - The existing source hint shows only for Average.
  - A separate hint `#history-air-hint`, "Air quality is from Open-Meteo for every source.", shows under the Source fieldset whatever source is chosen, whenever the air table is available.
  - The table caption names both sources.
- **Table:**
  - Each slot group gains two columns after Conditions: "AQI" (for example "32 Fair", the label as text with the swatch) and "PM2.5" (µg/m³ in the header, so cells show the number only).
  - Rows saved before the change, and missing values, show "–".
  - The air values are the same whichever source radio is chosen.
  - The air cells carry `data-slot` like the others, so the selected-slot outline (`markTable`) covers them.
- **Chart:**
  - A separate small card "Air quality (European AQI)" sits below the temperature chart. It has day and night lines using the temperature chart's dash and marker conventions, a y-axis starting at 0, and the table's dates.
  - It has an `aria-label` summary, for example "European AQI, Sep 28 to Oct 27. Day 12 to 48, night 10 to 35."
  - **With no AQI values in the period** (including a city with PM2.5 only), the card shows "No air quality index recorded for this period." instead of a canvas. PM2.5 still shows in the table.
  - The card follows the existing rules: it is rebuilt on a colour-scheme change, and hidden along with the others when Chart.js is missing.
  - **Recommendation: a separate chart, not a toggle.** It leaves the temperature chart and its keyboard tooltip untouched, adds no new control or hash state, and keeps both visible together.
- **Tile:**
  - "Air quality peak" is added to the stats list. It shows the highest daily peak AQI in the period (a day's peak is the higher of its 12am and 12pm values) with its band label, and the caption gives the date and slot, for example "Nov 14, Day (12pm)".
  - **Ties:** equal day and night values on the same date give Day. Equal peaks on different dates give the newest date.
  - **With no AQI values** (including a city with PM2.5 only), it shows "–" and the caption "Not recorded yet".
- °C/°F switching changes no air value.

**Phone, keyboard, dark mode**
- **About 400px:** the card line wraps, and the page has no sideways scroll. The two extra columns per slot stay inside the table's existing scroll container. The chart card and tile fit the grid like the existing ones.
- **Keyboard only:** nothing new is focusable except what Chart.js already exposes. Every value is readable as text in the table, so the chart is not the only way to get it.
- **Dark mode:** swatches, chart lines and text use tokens with both overrides. The chart reads its colours from the tokens, as the existing charts do.

**Network errors, slow or empty replies:** the card line and History air parts never show a spinner of their own. They appear when their query answers, and the rest of the page never waits for them.

## Backend steps for the owner

Do these in order, by hand. The frontend works before, between and after them, and so does the redeployed collector if step 2 happens first.
1. **Run the migration** `supabase/migrations/0007_air_quality.sql` in the SQL editor.
2. **Redeploy `collect`** from the dashboard: Edge Functions → collect → Code. Replace `index.ts` and `logic.ts` with the new `supabase/functions/collect/index.ts` and `logic.ts`, leaving out `logic_test.ts` and `fixtures/`, then click Deploy. JWT verification stays off.
3. **Secrets:** none. Open-Meteo Air Quality is keyless.
4. **Cron:** no change. The existing hourly `collect` job does the work.
5. **RLS checks in the SQL editor.** Run each block on its own. Replace `<uid>` with your user id (Authentication → Users) and `<city>` with one of your followed city ids.
   ```sql
   -- a) anon can't read: each select must fail with "permission denied"
   begin; set local role anon; select count(*) from public.air_quality; rollback;
   begin; set local role anon; select count(*) from public.latest_air_quality; rollback;
   -- b) a signed-in user sees only followed cities: must return 0
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   select count(*) from public.air_quality a
     where not exists (select 1 from public.user_cities uc where uc.city_id = a.city_id and uc.user_id = '<uid>');
   rollback;
   -- c) writes are rejected: each statement, in its own block, must fail with "permission denied"
   begin; set local role authenticated;
   select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
   insert into public.air_quality (city_id, local_date, slot, observed_at) values (<city>, current_date, 'day', now());
   rollback;
   -- repeat c) with:  update public.air_quality set european_aqi = 1;   and:  delete from public.air_quality;
   ```
   Check b) after air rows exist for a city you don't follow, or have a second account follow another city first.
6. **Check collection:** after the next 12am or 12pm local run for a followed city, `select * from air_quality order by fetched_at desc limit 5;` shows rows, and the collect reply has `air_inserted` > 0.

## Acceptance criteria

1. **Migration and RLS:**
   - `0007_air_quality.sql` creates `air_quality` with `unique (city_id, local_date, slot)` and RLS enabled, plus `latest_air_quality` with `security_invoker`.
   - It revokes all on both from `anon` and revokes writes from `authenticated`.
   - Every SQL check in Backend step 5 gives its expected result: anon denied on both, 0 rows from unfollowed cities, and insert, update and delete denied. This is checked by the owner after applying the migration.
2. **Parsing (Deno):**
   - From `fixtures/open-meteo-air.json`, `parseAirQuality` returns the AQI, the PM2.5 and PM10 values and a UTC `observed_at`.
   - The empty fixture (no AQI and no PM2.5) throws.
   - `airQualityUrl` asks for `european_aqi,pm2_5,pm10` with `timezone=UTC`.
   - `isMissingTable` is true for `PGRST205` and `42P01` and false for other codes.
   - The existing collect tests still pass.
3. **Collector isolation (Deno, `collectCity` with injected deps):**
   - With `getJson` throwing for the air URL, both weather readings are still inserted and `failed` has one `"air-quality"` entry.
   - With air state `no-table`, no air URL is requested, and nothing is counted or listed for air.
   - With air state `present`, no air URL is requested and `air_skipped` is 1.
   - With `absent`, one air request is made and `air_inserted` is 1.
4. **Bands:** `Wx.aqi.band` gives:
   - Good for 0, 20 and 20.4 (it rounds to 20)
   - Fair for 20.5 and 21
   - Moderate for 60
   - Poor for 61
   - Very poor for 100
   - Extremely poor for 101
   - `null` for null
5. **Card line (mocked):**
   - With `latest_air_quality` returning AQI 32 and PM2.5 8.44, the card shows "32", "Fair" as text and "8.4 µg/m³".
   - With no row it shows "Air quality: not recorded yet".
   - A row with PM2.5 only shows "–" and the PM2.5 value with no band.
   - After adding a city whose mocked `latest_air_quality` row exists, the new card shows its air line without a reload.
6. **Before the migration (mocked):** with `latest_air_quality` and `air_quality` returning a missing-table error, cards and History render exactly as before. The air line, hint, columns, chart card and tile are absent, no message about air quality shows, and no uncaught error is logged.
7. **History table (mocked):**
   - Each slot group has "AQI" and "PM2.5" columns, and their cells have `data-slot`. Selecting a date and slot outlines them too.
   - A date with weather readings but no air row shows "–" in them.
   - A date with only an air row appears as a table row.
   - Switching the source radio between Average, Open-Meteo and MET Norway leaves the air cells unchanged, and "Air quality is from Open-Meteo for every source." stays visible.
   - Switching °C/°F changes temperatures but no air cell.
8. **Chart and tile (mocked):**
   - The "Air quality (European AQI)" chart's `aria-label` names the range and the day and night AQI spread.
   - Given day 30 and night 55 on one date and a peak of 40 on another, the "Air quality peak" tile shows "55", "Moderate" and that date with "Night (12am)".
   - Equal day and night values on one date give "Day (12pm)".
   - A period with PM2.5 but no AQI shows "No air quality index recorded for this period." and the tile shows "–".
9. **Other errors (mocked):**
   - A non-missing-table error on `air_quality` shows "Air quality couldn't be loaded.", while the temperature table and charts still render.
   - Reopening the same period makes a new `air_quality` request.
10. **Colour not the only signal:** every place that shows a swatch also shows the band label as text, and the swatch is `aria-hidden`. The six `--aqi-*` tokens are defined on `:root` and in both dark-mode overrides.
11. **Footer and secrets:** the footer contains the Open-Meteo air quality credit with "CC BY 4.0". No frontend file references `air-quality-api.open-meteo.com`, and no new secret or cron job appears in the repo.
12. **Phone and suite:** at 400px, the Your cities list and History with air data have no horizontal page scroll. All earlier tests pass, and `tests/run.sh` prints `RESULT: PASS`.

## Open questions

1. **Backfill.** Open-Meteo Air Quality can return up to about 92 past days, so History could start with three months of air data for existing cities. Those values would be modelled hourly values picked at 12am and 12pm after the fact, not recorded at the time. Should we backfill? Recommendation: no. Keep the history to what was recorded, as it is for weather.
2. **PM10.** It is stored at no extra cost. Should it also show in the table and on the card? Recommendation: store it only for now, to keep the table narrow at 400px. Showing it later is a small change.
3. **Card line on every card.** Should the air line show on all city cards, or only when the user turns it on in Settings? Recommendation: on all cards, with no setting. It is one line, and hidden when there is no data source.

## Spec evaluation

Changes after the 2026-12-04 spec evaluation:
- **Collector testability.** The per-city weather and air steps move into a pure, injectable `collectCity` in `logic.ts`, and `isMissingTable` is added. AC 3 is now Deno tests. `index.ts` wiring is a code-review note.
- **RLS.** SQL checks are added as owner Backend step 5, and AC 1 references them.
- **New city.** `loadAir(id)` is added for a newly added city (AC 5).
- **Missing table before the migration.** The collector skips the air step with no request and no `failed` entry.
- **History details:**
  - Air cells get `data-slot` for the selection outline.
  - A separate, always-visible air source hint is added.
  - Air-only dates appear in the table, pagination and temperature chart (as gaps), but not in the viewer.
  - A same-date day and night tie gives Day.
  - Failed air loads aren't cached.
- **Smaller additions:**
  - The migration revokes `anon` on the view explicitly, following the 0004 pattern.
  - `Failure.source` widens to include `"air-quality"`.
  - The CLAUDE.md bullet wording is added, to apply on owner approval.
  - The spec now says what the card, chart and tile show for PM2.5-only cities.

## Owner decisions (2026-12-04)

Spec approved ("Approve as recommended"), from GitHub issue #1. This includes the CLAUDE.md Architecture bullet in this spec.

1. No backfill. Only air quality recorded at the time is stored.
2. PM10 is stored but not shown.
3. The air line shows on every city card, with no setting.
