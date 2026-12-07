# 0016 UV and pollen history

Status: Approved (owner, 2026-12-07)

## Request

> "Build: UV and pollen history" (GitHub issue #2, from the daily idea email, auto lane)
>
> "Extend the air quality history with the daily UV index and, for European cities, grass/birch/alder pollen levels at the 12am and 12pm readings. City cards show a UV and pollen chip; History gets a chart and a peak tile, so you can see when allergy or sunburn season began."
>
> How it fits: "Same keyless Open-Meteo Air Quality API (CC BY 4.0) and same collect runs as spec 0015. Needs new nullable columns on air_quality and a collect update. Pollen is Europe-only (unverified), so hide it elsewhere."

This needs a Supabase migration and a `collect` redeploy, so under the auto lane the build stops after this spec until the owner has done the backend steps.

## Goal

Each city card shows a chip with the latest UV index and, where there is pollen, the pollen level. History adds a "UV and pollen" chart and a peak tile, so visitors can see when sunburn or allergy season began. The "daily" UV index is the 12pm (Day) reading.

## Scope

In:
- **New nullable columns on `air_quality`** (spec 0015). There are no new tables. UV and pollen come from the same request, city, date and slot as the AQI.
- **Migration `supabase/migrations/0008_uv_pollen.sql`.**
  - Adds these columns to `public.air_quality`, each nullable and each `>= 0` when set:
    - `uv_index real`
    - `alder_pollen real`, `birch_pollen real` and `grass_pollen real`, in grains/m³
  - Recreates `public.latest_air_quality` with `create or replace view ... with (security_invoker = true)`, using the same query. This is needed because a view's `*` is fixed when the view is created, so the new columns would otherwise be missing from it.
  - Restates `revoke all on public.latest_air_quality from anon`. RLS and the 0015 policies on `air_quality` stay as they are.
  - Existing rows keep null in the new columns.
- **Collector** (`supabase/functions/collect/logic.ts` only, `index.ts` unchanged):
  - `airQualityUrl` asks for `current=european_aqi,pm2_5,pm10,uv_index,alder_pollen,birch_pollen,grass_pollen&timezone=UTC`.
  - `parseAirQuality` also returns `uv_index`, `alder_pollen`, `birch_pollen` and `grass_pollen`, each null when missing. Its rule for throwing doesn't change: it throws only when both AQI and PM2.5 are missing.
  - `collectCity` passes the new fields to `insertAir` along with the existing ones. The counts, states and isolation don't change.
  - Fixtures: `open-meteo-air.json` gains the new fields with a European city's values. The non-European fixture has `uv_index`, and its pollen is 0, matching what the API is assumed to return there. The developer checks one live non-European reply by hand and reports whether pollen is null, 0 or missing there. The display rule below handles all three cases.
- **Frontend:**
  - `common.js` gets `Wx.uv` (`band(v)` and `fmt(v)`) and `Wx.pollen` (`band(type, v)`, `fmt(v)` and `any(rows)`). `any(rows)` is true when at least one pollen value in the rows is above 0. `band` and `fmt` return `null` for null input.
  - `cities.js`: the chip on the card, using the `latest_air_quality` row the card already loads.
  - `history.js`: the chart card and the tile, using the `air_quality` rows it already loads.
  - Markup goes in `index.html`, styles in `style.css`.
- **Design brief (stage 1b):** `docs/design/0016-uv-pollen-history.md`, covering the chip style, the chart line styles and the tile layout. No new SVG.
- **Docs:**
  - `supabase/README.md` gets a "Spec 0016: UV and pollen" owner checklist that matches "Backend steps for the owner" below.
  - On owner approval, the CLAUDE.md "Air quality (spec 0015)" bullet gets this sentence: "Spec 0016 adds the UV index and alder, birch and grass pollen (shown only when above 0) as nullable columns on the same rows."
- **Tests:**
  - Deno tests in `collect/logic_test.ts`, run by hand.
  - Frontend checks in `tests/tests.js` with Supabase mocked.
  - No test calls Open-Meteo.

Out:
- New History table columns for UV or pollen. The idea asks for a chart and a tile only.
- Other pollen types (mugwort, olive, ragweed), UV or pollen forecasts, and backfilling past dates.
- UV or pollen alerts (0004), and UV or pollen in chat (0012), the Landing page or the Android app (0013).
- Any browser request to Open-Meteo, and any new library, secret, cron job or footer text. The 0015 credit already covers this API. The developer confirms that it also covers the pollen data and reports.
- Hiding pollen by a list of countries or a map box. Whether pollen shows depends only on the recorded values (see "Pollen display rule").
- New colour tokens for UV or pollen bands. Bands are shown as text.

## Behavior

**Collection**
- UV and pollen are recorded in the same request, row and runs as the AQI. They add no requests and no quota use.
- A row that already exists is never refetched. Rows saved before the change keep null UV and pollen.
- **Order:** the migration must run before `collect` is redeployed. If it doesn't, the air inserts are rejected until it runs, though weather readings are still stored. See Backend step 3 for the rollback.

**UV bands (WHO)**
- The value is rounded to a whole number first, and the band comes from the rounded value.
- The bands are: 0–2 Low, 3–5 Moderate, 6–7 High, 8–10 Very high, 11 and over Extreme.
- UV has no unit.

**Pollen bands (per type, in grains/m³)**
- These are the US National Allergy Bureau scale, with its tree scale used for alder and birch. The developer confirms the values against the source and reports.
- The value is rounded to a whole number first.

| Type | Low | Moderate | High | Very high |
|------|-----|----------|------|-----------|
| Alder, birch | 1–14 | 15–89 | 90–1499 | 1500+ |
| Grass | 1–4 | 5–19 | 20–199 | 200+ |

- A value below 0.5 (it rounds to 0) has band "None". "None" is never displayed, because of the display rule below.

**Pollen display rule**
- Pollen is shown only if at least one pollen value (any type) in the shown data is above 0. Otherwise every pollen part is hidden, with no message.
- **"The shown data"** means:
  - the latest row for the card chip
  - the whole period for the History chart and tile
- **On the chart and the tile,** a single type with no value above 0 in the period gets no line in either.
- This covers cities outside Europe (pollen null or 0), European cities out of season, and rows from before the change.
- UV is hidden in the same way when it is null. A UV of 0 is shown, because it is a real reading.

**City card chip**
- One chip sits on the air quality line (0015), for example "UV 6 · High · Pollen: High (Birch)".
- The pollen part shows the highest band reached by any type, and names every type at that band, for example "Moderate (Birch, Alder)".
- The chip uses the row and slot caption the line already shows. A 12am row usually shows "UV 0 · Low".
- If UV is null and no pollen value is above 0, the chip is hidden and the 0015 line shows exactly as before.
- The chip is text and not focusable. Bands are always shown as words, never as colour alone.

**History chart: "UV and pollen"**
- A card below the 0015 "Air quality (European AQI)" chart, with one point per table date:
  - **UV:** the 12pm (Day) value of each date, on the left axis starting at 0.
  - **Pollen:** one line per type that passes the display rule. Each line shows that date's higher 12am/12pm value, on a right axis in grains/m³ starting at 0.
  - If no pollen type passes the rule, there is no right axis and no pollen line.
- **Gaps:** a date with no value for a line is a gap (null). No line is drawn across it.
- The lines differ by dash pattern and marker as well as colour, and the legend names each line as text.
- The card has an `aria-label` summary of the range, the UV spread and the pollen peaks.
- **No UV and no pollen above 0 in the period:** the card shows "No UV or pollen recorded for this period." instead of a canvas.
- The card is rebuilt on a colour-scheme change and hidden when Chart.js is missing, like the existing charts.

**History tile: "UV and pollen peak"**
- **Line 1:** the highest 12pm UV in the period with its band, for example "UV 8 · Very high", with the date as caption.
- **Then one line for each pollen type that passes the display rule:** the type's highest value with its band, for example "Birch 240 · High", with the date and slot.
- **Ties:** on the same date, Day wins. Otherwise the newest date wins.
- **No UV and no pollen above 0:** "–" with the caption "Not recorded yet".

**Errors and the missing migration**
- The chip, chart and tile read the same replies that 0015 already loads. They add no queries and show no spinner.
- **Before the migration** (the rows have no UV or pollen fields), **when 0015 hides air quality** (no table), and **when 0015 shows "Air quality couldn't be loaded."**:
  - the chip, chart card and tile are hidden
  - the 0015 display is unchanged
- °C/°F and the source radio change no UV or pollen value.

**Phone, keyboard, dark mode**
- **About 400px:** the chip wraps onto its own line if needed, and the page has no sideways scroll. The chart card and tile fit the existing grid.
- **Keyboard only:** nothing new is focusable except what Chart.js already exposes.
- **Dark mode:** chip, chart lines and text use existing CSS tokens with both dark-mode overrides (`prefers-color-scheme` and `data-theme="dark"`). The chart reads its colours from the tokens.

## Backend steps for the owner

Do these in order, by hand.
1. **Run the migration** `supabase/migrations/0008_uv_pollen.sql` in the SQL editor. It adds `uv_index`, `alder_pollen`, `birch_pollen` and `grass_pollen` (all `real`, nullable, `>= 0`) to `air_quality`, and recreates `latest_air_quality` with `security_invoker`.
2. **Check the migration:**
   - `select uv_index, birch_pollen from public.latest_air_quality limit 1;` runs without error.
   - Re-run the 0015 RLS checks (0015 Backend step 5 a–c). They must give the same results.
3. **Redeploy `collect`** from the dashboard: Edge Functions → collect → Code. Replace `logic.ts` with the new `supabase/functions/collect/logic.ts`, leave `index.ts` as it is, then click Deploy. JWT verification stays off.
   - This must come after step 1.
   - **Rollback:** if `collect` was deployed before the migration, either run the migration at once, or redeploy the previous `logic.ts` (from `main`) until you can.
4. **Secrets:** none. The API stays keyless.
5. **Cron:** no change. The existing hourly `collect` job does the work.
6. **Check collection:** after the next 12pm local run for a followed city, `select local_date, slot, uv_index, alder_pollen, birch_pollen, grass_pollen from air_quality order by fetched_at desc limit 5;` shows UV for every city. Pollen may be 0 or null, especially in winter or outside Europe.
7. **Resume the build:** in a Claude Code session, paste `Approve spec 0016 from branch spec/0016-uv-pollen-history and build it`.

## Acceptance criteria

1. **Migration (manual, owner):**
   - `0008_uv_pollen.sql` adds the four nullable `real` columns with `>= 0` checks.
   - It recreates `latest_air_quality` with `security_invoker = true` and revokes all on it from `anon`.
   - After it runs, Backend step 2's query succeeds and the 0015 RLS checks still give their expected results.
2. **Parsing (Deno, run by hand):**
   - `airQualityUrl` asks for `european_aqi,pm2_5,pm10,uv_index,alder_pollen,birch_pollen,grass_pollen` with `timezone=UTC`.
   - From the European fixture, `parseAirQuality` returns `uv_index` and all three pollen values.
   - From the non-European fixture, it returns `uv_index` and pollen 0.
   - A reply with UV and pollen but no AQI and no PM2.5 still throws.
   - The existing collect tests pass.
3. **Collector (Deno, run by hand):** with air state `absent`, the row passed to `insertAir` contains `uv_index`, `alder_pollen`, `birch_pollen` and `grass_pollen` from the fixture. With `getJson` throwing for the air URL, both weather readings are still inserted.
4. **Bands:**
   - `Wx.uv.band` gives Low for 2.4, Moderate for 2.5 and 5, High for 6, Very high for 10, Extreme for 11, and `null` for null.
   - `Wx.pollen.band` gives Low for birch 14, Moderate for birch 15, Moderate for grass 5, Very high for grass 200, and `null` for null.
   - `Wx.pollen.any` is false for rows whose pollen values are all 0 or null, and true when one value is 0.6.
5. **Card chip (mocked):**
   - A latest row with UV 6.2, birch 120, grass 3 and alder 0 shows "UV 6", "High" and "Pollen: High (Birch)".
   - A row with UV 4 and pollen all 0 (or all null) shows "UV 4 · Moderate" and no "Pollen" text.
   - A row with UV null and pollen all 0 shows no chip, and the 0015 line text is unchanged.
6. **0015 display unchanged (mocked):** in each of these three cases, cards and History show exactly the 0015 air display, with no chip, no "UV and pollen" chart card and no tile, and no uncaught error is logged:
   - rows lacking the new fields (before the migration)
   - a missing-table error
   - another error on `air_quality`
7. **Chart (mocked):**
   - The "UV and pollen" chart uses each date's 12pm UV and each pollen type's daily higher value.
   - A date with no value for a line is a null gap.
   - It draws no line for a type with no value above 0 in the period, and no right axis when no type passes.
   - A period with UV null and pollen all 0 shows "No UV or pollen recorded for this period."
8. **Tile (mocked):**
   - Given 12pm UV 5 on Mar 3 and 8 on Mar 20, and birch 30 at 12am and 240 at 12pm on Mar 28 (grass and alder 0), the tile shows "UV 8 · Very high" with Mar 20 and "Birch 240 · High" with "Mar 28, Day (12pm)", and has no grass or alder line.
   - Equal values on two dates give the newer date.
   - With UV null and no pollen above 0, it shows "–" and "Not recorded yet".
9. **Units and radios (mocked):** switching °C/°F or the source radio changes no UV or pollen value on the card chip, the chart or the tile.
10. **Not colour alone, and dark mode:**
    - Every band in the chip and tile is shown as text.
    - The pollen lines differ by dash pattern, and the legend names them.
    - No new colour token is added, and the chip and chart colours use existing tokens that have both dark-mode overrides.
11. **Phone and keyboard (manual):**
    - At 400px, Your cities with chips and History with the UV and pollen chart have no horizontal page scroll.
    - Tabbing through both pages reaches no new focus stop except those Chart.js already provides.
12. **Nothing extra:**
    - No frontend file references `air-quality-api.open-meteo.com`.
    - No new secret, cron job, library or History table column appears.
    - The footer credit is unchanged, and `tests/run.sh` prints `RESULT: PASS`.

## Open questions

The spec is written using the recommendation for each question below. These are defaults, not owner decisions. The owner confirms or changes them when approving the spec.

1. **Pollen thresholds.** Should we use the US National Allergy Bureau scale, with the tree scale for alder and birch? Recommendation: yes. It is simple and per type, and the number is always shown next to the band.
2. **UV at 12am.** Should the card chip use the latest row as it is (usually "UV 0" at night), or always the latest 12pm UV? Recommendation: the latest row as it is, with its slot caption. It needs no extra query, and History already uses 12pm values.
3. **UV colours.** Should UV bands get their own colour tokens (the WHO scale)? Recommendation: no, text bands only.
4. **Backfill.** Open-Meteo can return about 92 past days. Should we backfill? Recommendation: no, as decided for 0015.

## Owner decisions (2026-12-07)

The owner approved the spec with "Approve spec 0016 from branch spec/0016-uv-pollen-history and build it". That accepts every recommendation above:
1. Pollen thresholds: the NAB scale, with the tree scale for alder and birch.
2. UV at 12am: the card chip uses the latest row as it is, with its slot caption.
3. UV colours: no new tokens, text bands only.
4. Backfill: none.
5. The evaluator's nice-to-have is folded in. "Above 0" in the pollen display rule means the value rounds to at least 1 (it is 0.5 or more), so a shown pollen value never has band "None". `Wx.pollen.any` uses the same test. Check 4 still holds: 0.6 counts, and 0.4 doesn't.
