# 0019 Digest refresh

Status: Approved (owner, 2026-12-09)

## Request

> Update the daily (and weekly) digest emails to reflect the features built since 0004.

The owner answered "Yes, write the spec" to this proposal:
- **Daily**, per city and slot:
  - an air quality line, for example "Air quality: 32 · Fair · PM2.5 8 µg/m³"
  - UV on the Day slot only, for example "UV 3 · Moderate"
  - pollen only when there is some, for example "Pollen: High (Birch)", using the 0016 rule
  - the temperature change from the same slot the day before, for example "+3°", in the user's unit
  - a "View history" link for each city, to that city's History on the site
- **Weekly:** for each city, the week's air quality peak with its band and the highest Day UV with its band, next to the existing temperature min, max and average.
- **Left out:** satellite pictures, webcams and charts. Signed URLs expire, email apps block images, and the History link covers them.
- **Only the `notify` Edge Function changes.** No migration and no new key. If the table or columns are missing, the email still goes out with weather only.
- The bands must match the site exactly. The plain-text and HTML parts stay in step, and the subject lines stay as they are.

## Goal

Digest emails show the same air quality, UV and pollen bands the site shows, plus a day-to-day temperature change, and each city links to its History page. Readers can see at a glance what changed and open the full history with one click.

## Scope

In:
- **`supabase/functions/notify/logic.ts`:**
  - New `AirRow` type: `city_id`, `local_date`, `slot`, `european_aqi`, `pm2_5_ugm3`, `uv_index`, `alder_pollen`, `birch_pollen`, `grass_pollen`. Every value field is nullable, and the last four may also be missing.
  - Band tables and helpers copied from `common.js` (`Wx.aqi`, `Wx.uv`, `Wx.pollen`), with a comment naming the source.
  - `buildDaily` and `buildWeekly` each get a last parameter `air: AirRow[] = []`. The default keeps existing calls and tests working.
  - A `link` block in `render`.
  - A pure `loadAir(run)` helper for the fallback rules under "Loading air rows".
- **`supabase/functions/notify/index.ts`:** reads `air_quality` with the service role it already uses, for the same city ids and `local_date >= since` as the readings, paged the same way, and passes the rows to both builders.
- **Fixtures:**
  - `supabase/functions/notify/fixtures/air.json`.
  - `supabase/functions/notify/fixtures/bands.json`, shared with the browser tests (see "Keeping the bands in sync").
- **Tests:** new cases in `notify/logic_test.ts` (Deno, run by hand as in 0004), and one band check in `tests/tests.js`.

Out:
- Satellite pictures, webcams, charts and any image in the email.
- Any change to alert emails (0004 range alerts), and alerts on air quality, UV or pollen.
- Migrations, secrets, cron jobs, new libraries, frontend code, and the `collect` and `unsubscribe` functions.
- New Settings options, for example turning the new lines off.
- Subject lines (they stay exactly as in 0004).

## Behavior

### Daily digest (per city, per shown slot)

The digest picks the same slots as today: the newest settled Day and Night slot in the last 36 hours. For each one, it uses the `air_quality` row with the same `city_id`, `local_date` and `slot`. New rows go in that slot's table, after "Conditions", in this order:

1. **Temperature change.** The "Temperature" row gets a suffix, for example `14.2 °C (+3° vs. 27 Oct)`.
   - The change is the slot's Average temperature minus the Average of the same slot on the previous local date for that city. That earlier slot doesn't need to fall within the 36-hour window.
   - It is computed from unrounded values, converted to the user's unit (×9/5 for °F, with no +32 offset), and rounded to a whole number.
   - Shown as `+3°`, `-2°` or `0°` (a value that rounds to -0 shows as `0°`).
   - If either Average is missing, there is no suffix and the row reads as before.
2. **Air quality**, the same numbers as the site:
   - The AQI is a whole number (`Wx.aqi.fmt`).
   - The band label comes from the rounded AQI (`Wx.aqi.band`).
   - PM2.5 has one decimal (`Wx.aqi.pm`), for example `32 · Fair · PM2.5 8.4 µg/m³`.
   - If the AQI is missing, the row shows `PM2.5 8.4 µg/m³`. If PM2.5 is missing, it shows `32 · Fair`.
   - If both are missing, or there is no air row, the row is left out.
3. **UV**, on the Day slot only, for example `3 · Moderate` (`Wx.uv`).
   - A UV of 0 is shown (`0 · Low`).
   - Null or missing UV leaves the row out.
   - The Night slot never has a UV row.
4. **Pollen**, in either slot, only when at least one type rounds to 1 or more (the 0016 rule, `Wx.pollen.on`).
   - It shows the highest band reached, then every type at that band in `Wx.pollen.TYPES` order, for example `High (Birch)` or `Moderate (Alder, Birch)`.
   - Otherwise the row is left out, with no message.

The rows render as key and value pairs, as today. In the text part they read `Air quality: 32 · Fair · PM2.5 8.4 µg/m³`, `UV: 3 · Moderate` and `Pollen: High (Birch)`.

After each city's slots, including a city that shows "No readings in the last day.", there is a **View history** link:
- The address is `APP_URL` with any `#…` removed, plus `#history/<cityId>/30d/avg`. This is the same route the city card's History button uses (`cities.js`, parsed by `history.js`).
- HTML: `<a href="…">View history</a>`, with the address escaped.
- Text: `View history: <url>`.

### Weekly digest (per city)

Over the same local dates D−7 to D−1, a new key and value table follows the existing Day and Night temperature rows:
- **Air quality peak:** the highest rounded AQI in either slot, with its band, date and slot, for example `64 · Poor (23 Oct, Night (12am))`.
- **Highest UV:** the highest rounded Day UV, with its band and date, for example `6 · High (25 Oct)`. Night UV is ignored.
- **Ties:** the newer date wins. On the same date, Day wins (as in the 0016 tile).
- A row with no value in the week is left out. If both rows are left out, the table is left out.
- Each city also gets the View history link, the same as in the daily digest.

### Loading air rows (`index.ts` and `loadAir`)

- The first query asks for the 0015 columns plus `uv_index, alder_pollen, birch_pollen, grass_pollen`.
- **Missing columns** (code `42703` or `PGRST204`, or a message saying "column … does not exist"): it runs once more with the 0015 columns only. UV and pollen rows are then left out.
- **Missing table** (`42P01` or `PGRST205`), or **any other error or timeout**: it logs one line with no addresses and goes on with `air = []`. Air quality never makes a run return 500, never changes the counts, and never blocks an email.
- Non-numeric, negative or non-finite values count as missing.
- Air rows don't change alert matching, settled slots or which slots are shown.

### Keeping the bands in sync

- Edge Functions can't import `common.js`, so `logic.ts` keeps its own copy of the AQI, UV and pollen band tables and their rounding rules.
- `supabase/functions/notify/fixtures/bands.json` lists cases as `{ "kind": "aqi" | "uv" | "pollen", "type"?: "alder" | "birch" | "grass", "value": number | null, "label": string | null }`. It covers every band edge: AQI 20/20.5/21/100/101, UV 2.4/2.5/5/6/10/11, birch 0.4/0.5/14/15/1499/1500, grass 4/5/199/200, and null.
- Both test suites run every case:
  - `logic_test.ts` against `logic.ts`.
  - `tests/tests.js` fetches the same file (`../supabase/functions/notify/fixtures/bands.json`) and runs it against `Wx.aqi.band(v).label`, `Wx.uv.band` and `Wx.pollen.band`.
- `tests/run.sh` runs `tests/tests.js`, so if someone changes the site's bands without changing the fixture, the gate fails. Comments in both files say "change together with fixtures/bands.json".

### Both parts, escaping, layout

- Every new line is written once as a block and rendered to both the HTML and text parts.
- All values and city names are HTML-escaped. Emails keep their fixed light colors and use no images. Bands are words, never color alone.
- One column, so phone width and dark mode are unchanged from 0004.
- Keyboard: the View history link is an ordinary link.
- **Signed out:** the History route opens only for a signed-in user. The developer checks that the hash survives sign-in, so that after signing in the visitor lands on that city's History. If it doesn't, the developer reports it rather than changing frontend code in this spec.
- **A city the user no longer follows** is not in the digest (0004), so it gets no link. A link to a city that was later removed opens History's existing "city not found" handling.

## Backend steps for the owner

1. **Redeploy `notify`:** in the dashboard, go to Edge Functions → notify → Code. Replace `logic.ts` and `index.ts` with the new files from `supabase/functions/notify/`, then click Deploy. The fixtures and `logic_test.ts` are not deployed.
2. **JWT verification stays off.** Secrets, cron and migrations don't change.
3. **Trigger a test digest:**
   - In Settings, turn on Daily and Weekly, set the weekly day to today and the send time to the current hour, then Save.
   - If today's digest was already sent, delete its log rows in the SQL editor: `delete from notification_log where kind in ('daily','weekly') and period_key = '<today YYYY-MM-DD>';`
   - Then run `curl -X POST "<project URL>/functions/v1/notify" -H "x-collect-secret: <COLLECT_SECRET>"`, or wait for minute 20 of the hour.
4. **What to check:**
   - The reply shows `"sent": 2`.
   - The daily email has the air quality line, UV on the Day slot only, the temperature change, pollen only if there is some, and a working View history link that opens that city's History after sign-in.
   - The weekly email has the peak and highest-UV rows.
   - The plain-text version (the "Show original" view in your mail app) has the same lines.
   - Subjects are unchanged.
   - Running curl again sends nothing new.

## Acceptance criteria

Checks 1 to 10 are Deno tests in `notify/logic_test.ts` using `fixtures/air.json`. Check 8 also runs in `tests/tests.js`.

1. A Day slot with air row AQI 32.4, PM2.5 8.44, UV 3.4, birch 120, grass 3 and alder 0 gives the text lines `Air quality: 32 · Fair · PM2.5 8.4 µg/m³`, `UV: 3 · Moderate` and `Pollen: High (Birch)`. The HTML part has the same three values.
2. A Night slot whose air row has UV 5 has no `UV:` line. Pollen that is all 0, all null, or 0.4 gives no `Pollen:` line. Alder 20 with birch 30 gives `Pollen: Moderate (Alder, Birch)`.
3. AQI null with PM2.5 8 gives `Air quality: PM2.5 8.0 µg/m³`. Both null, or no air row, gives no `Air quality:` line. Day UV 0 gives `UV: 0 · Low`.
4. Averages of 11.0 °C the day before and 14.2 °C give `14.2 °C (+3° vs. 27 Oct)`. In °F the same values give `+6°`. A change of -0.4 gives `0°`. A missing earlier slot gives `14.2 °C` with no suffix.
5. Each digest city, including one with no readings, has a `View history` link to `https://treefinderer.github.io/weather/#history/<id>/30d/avg`, escaped in the HTML part and in full in the text part.
6. The weekly digest's fixture shows `Air quality peak: 64 · Poor (23 Oct, Night (12am))` and `Highest UV: 6 · High (25 Oct)`. Night UV and dates outside D−7 to D−1 are ignored, and ties go to the newer date, with Day winning on the same date.
7. Called with no `air` argument or with `[]`, both builders produce no Air quality, UV, Pollen, peak or highest-UV text. Their subjects are exactly `Weather: daily digest, 28 Oct` and `Weather: week of 21–27 Oct`, and the existing 0004 tests pass unchanged.
8. Every case in `fixtures/bands.json` passes against `logic.ts` (Deno) and against `Wx.aqi`, `Wx.uv` and `Wx.pollen` (`tests/tests.js`). `tests/run.sh` prints `RESULT: PASS`.
9. For each new daily and weekly fixture email, every content line of the text part appears in the HTML part, in the same order, once tags are stripped and entities decoded.
10. `loadAir` returns the rows when the full query succeeds. After a missing-column error it retries with the 0015 columns only and returns those rows. After a missing-table error or any other error it returns `[]` without throwing.
11. (Manual, owner) After Backend step 3, both test emails arrive with the new lines and unchanged subjects, and the View history link opens that city's History once signed in. A second curl sends nothing new.
12. `git diff main` touches only `supabase/functions/notify/`, `tests/tests.js` and `docs/`. There is no migration, no new secret, and no image or `<img>` in either email part.

## Open questions

The spec is written using the recommendation for each question. These are defaults, not owner decisions.

1. **PM2.5 decimals.** Your example shows "PM2.5 8", but the site shows one decimal ("8.4 µg/m³"). Recommendation: one decimal, so the email matches the site exactly.
2. **History link period.** Should the link open 30 days (the same as the city card's History button) or 7 days? Recommendation: 30 days, average source (`/30d/avg`).
3. **Link in the weekly digest.** The request named the link for the daily digest. Recommendation: put it in the weekly digest too (already written into the spec), because it costs nothing and helps readers.
4. **Temperature change precision.** Whole degrees, as in your example, or one decimal like the readings? Recommendation: whole degrees.

## Owner decisions (2026-12-09)

The owner approved the spec with "Approve as recommended":
1. PM2.5 is shown to one decimal, as on the site.
2. The History link opens 30 days.
3. The weekly digest has the History link too.
4. The temperature change is in whole degrees.

Note: renumbered from 0018 on 2026-12-09, because the auto lane released "Compare two cities" as 0018 at the same time.
