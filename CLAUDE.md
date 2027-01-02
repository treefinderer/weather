# Weather

A weather-history web app, live at https://treefinderer.github.io/weather/ (repo `treefinderer/weather`).
Users sign in, pick up to 10 cities, and the app records each city's weather at 12am and 12pm local time from several services, then shows the history as tables and charts.
The `pages` GitHub Actions workflow deploys the frontend on every push to `main`.

## Architecture (decided 2026-10-25)

- **Frontend:** static HTML/CSS/JS on GitHub Pages. It talks to Supabase with `supabase-js`, loaded from jsDelivr at a pinned exact version.
- **Backend:** Supabase: Postgres (SQL), Supabase Auth (email + password, password-reset emails), Row Level Security so each user sees only their own rows, and a scheduled Edge Function that collects readings.
- **Weather sources:** keyless only, Open-Meteo and MET Norway (sends a `User-Agent` naming the app). Each reading is stored per source.
- **Email notifications (spec 0004):** sent through Resend's API from an Edge Function. The `RESEND_API_KEY` is kept only as a Supabase secret. There is no verified domain yet (owner, 2026-10-28), so Resend delivers only to the owner's own address until a domain is added. The sender address must be configurable without a code change.
- **Webcams (spec 0010):** Windy Webcams API v3, keyed (owner-approved exception, 2026-11-01); `WINDY_API_KEY` only as a Supabase secret, used by the `webcams` Edge Function; the browser only embeds Windy's player URL and never calls the API.
- **Chat assistant (spec 0012):** Cloudflare Workers AI (`@cf/meta/llama-3.1-8b-instruct-fp8`), keyed, free tier only (owner-approved exception, 2026-11-03). `CF_ACCOUNT_ID`, `CF_API_TOKEN` and `CHAT_SALT` live only as Supabase secrets and are used by the `chat` Edge Function. The browser calls only that function. No conversation is stored; `chat_usage` keeps daily counts per user id or salted IP hash.
- **Air quality (spec 0015):** Open-Meteo Air Quality API (keyless, CC BY 4.0, Copernicus CAMS data), called only by the `collect` Edge Function at the same 12am and 12pm runs. Stored in `air_quality`, one row per city, date and slot (not per source). Credited in the footer; the browser never calls the API. Spec 0016 adds the UV index and alder, birch and grass pollen (shown only when above 0) as nullable columns on the same rows.
- **Sea temperature (spec 0022):** Open-Meteo Marine API (keyless, CC BY 4.0, Copernicus Marine data), called only by the `collect` Edge Function at the same 12am and 12pm runs. Stored in `sea_temperature`, one row per city, date and slot; a null value means not coastal (grid cell over 25 km away). The `demo` function returns it too. Credited in the footer; the browser never calls the API.
- **Daily rain and snow (spec 0023):** Open-Meteo daily `precipitation_sum`, `rain_sum`, `showers_sum` and `snowfall_sum` (keyless, already credited), fetched only by the `collect` Edge Function at the 12am run for the city's finished previous day. Stored in `daily_precip`, one row per city and local date. The `demo` function returns it too.
- **Sunshine (spec 0027):** Open-Meteo daily `sunshine_duration` (keyless, CC BY 4.0, already credited), fetched only by the `collect` Edge Function at the 12am run for the city's finished previous day. Stored in `daily_sunshine`, one row per city and local date. The `demo` function returns it too. The browser never calls the API.
- **Demo (spec 0017):** a read-only `demo` Edge Function (service role, JWT off, GET only) returns the cities, readings, air quality and signed picture URLs of the account named by the `DEMO_USER_ID` secret (the owner's own account, owner decision 2026-12-07), never any user id or personal data. The browser has no demo login.
- **Android app (specs 0013 and 0029):** native Kotlin and Jetpack Compose in `android/`, a debug APK for the owner only, never published. Owner-approved exceptions for `android/` only (2026-12-29): a Gradle build step, and the libraries pinned in `android/gradle/libs.versions.toml` (Compose with Material 3, AndroidX, supabase-kt with Ktor, kotlinx; from phase 5 also supabase-kt's storage and Coil 3). The web rules are unchanged. All server calls sit in the app's `data` package; only the Supabase URL and anon key may be in the app. It reads the same tables and `demo` function as the website and must show the same numbers: `tests/fixtures/android-parity.json` is checked by both `tests/run.sh` and `./gradlew testDebugUnitTest`. For the weather it reads, besides `profiles`, `user_cities`, `readings` and `latest_readings`, the optional `air_quality`, `sea_temperature`, `daily_precip` and `daily_sunshine` for History and `latest_air_quality`, `latest_sea_temperature` and `latest_sunshine` for the cards, each failing on its own. Daylight is calculated on the phone. Week in a story, Good days and Which city was it? (phase 3) need no new table: the game reads the other cities' `readings` for the period only after Play. The chosen activity and the game's streak and best score stay on the phone, in the app's own preferences, and a round never outlives its session. From phase 4 it also writes to the signed-in account: it adds a city (`follow_city`), removes one (`user_cities`) and saves the unit (`profiles`), and through Supabase Auth it signs up, resends the confirmation, asks for a reset link and changes the password. Writes go through `data/WriteClient.kt`, which sends each once, never retries and uses no PKCE; email links open the website. City search calls Open-Meteo's geocoding directly (keyless) with only the search text. The demo has no write path. Agents test writes with mocks only. From phase 5 it also reads `latest_pictures`, `city_pictures` and the webcam columns of `cities`. Pictures load through one-hour signed URLs from the private `city-pictures` bucket (in the demo, the reply's `url`s), and the copies on the phone sit in a private cache keyed by storage path and emptied at sign-out. Windy's player opens only after "Live view" is tapped, in a locked-down WebView (`ui/LiveView.kt`) that may show no other page; the app never calls Windy's API or the `webcams` function. From phase 6 it also reads and writes `notification_settings` (never `unsub_id`) and `alert_rules`, calls the RPC `notify_allowed`, and posts to the `chat` function: one request per question, never resent, and nothing stored or logged. After a lost reply, a write is checked by reading before another try. Test email settings, alerts and chat with fakes only: the 5 chat questions a day are shared with the website, and just opening the chat calls the live function. Its Welcome page has the words of `screen-landing` in `index.html` (a test compares them), and the build packs `assets/shots/` into the APK, so the repo has each picture once. Keep `res/drawable/feature_webcam.xml` in step with `assets/feature-webcam.svg`. All six phases of spec 0029 are built. Postcards (spec 0031) are drawn on the phone from the data History already has, with no new request, and the user's typed line is never stored or sent. They are saved through Android's file screen, or shared through a private FileProvider folder whose files are deleted at the next share, a fresh open, sign-out and Exit demo. Agents test with demo mode and mocks, never the owner's password.
- **Roadmap:** 0001 accounts (sign up, sign in, password reset, °C/°F) → 0002 cities (up to 10) + twice-daily collection → 0003 history table, graph and charts → 0004 notifications.

## Files

- `index.html` (markup), `style.css` (all styles), `common.js` (shared helpers on `window.Wx`).
- A new feature gets its own IIFE `.js` file, loaded after `common.js`, and shares only through `window.Wx`.
- `assets/` holds the logo, favicon and illustrations (original SVG). `assets/shots/` holds six Landing screenshots of Weather Insights (JPEG, an owner-approved exception, 2026-12-04), made from sample data by `tools/screenshots/capture.sh`. `tools/` is never published.

  `docs/design/` holds the design briefs.
- `supabase/migrations/` holds the SQL schema and RLS policies, `supabase/functions/` the Edge Functions.
- Read only the files a change touches.

## Rules

- No build step. The only runtime libraries are `supabase-js` and Chart.js 4 (spec 0003), each from a pinned CDN URL. Scripts from a CDN need `integrity` and `crossorigin`, and a new outside host must be added to the policy in `index.html`. Colors are CSS tokens on `:root` with both dark-mode overrides. Fonts from Google Fonts only, always with a fallback stack.
- Must work at about 400px with no sideways scroll, and with keyboard only.
- The Supabase project URL and anon key may be committed (they are public by design, and RLS protects the data). The service-role key and any other secret must never be committed. They live only in Supabase secrets.
- Every table has RLS enabled, with policies limited to `auth.uid()`.
- Local preview: `python3 -m http.server 8000` (the `site` entry in `.claude/launch.json`); the tests also show at http://localhost:8000/tests/.
- Edge Functions: Claude deploys them from the owner's Mac with the Supabase CLI (owner decision 2026-12-10), after the release that changed them: `supabase functions deploy <name> --use-api --remote=fwgrmuchypcbhjzrifml --yes`, then checks the function answers. `supabase/config.toml` keeps `verify_jwt = false` for every function. Migrations and secrets stay with the owner (SQL Editor and dashboard). Cloud sessions can't deploy.
- `tests/run.sh` must print `RESULT: PASS` before anything merges. A hook enforces this on pushes to `main`.
- Never force-push (a hook blocks it). If a push asks for a login, stop and ask the owner.

## Workflow (ADLC)

The main session orchestrates: it briefs agents with only the files involved and doesn't write feature code itself.

| # | Stage | Who | Gate |
|---|-------|-----|------|
| 1 | Spec, `docs/specs/NNNN-slug.md`, short, at most about 12 checks | `product-analyst` | **Owner approves** |
| 1b | Design brief `docs/design/NNNN-slug.md` and SVG assets in `assets/`, only when the spec changes how the site looks | `designer` | Owner approves together with the spec |
| 2 | Build on `feature/NNNN-slug` | `developer` | `tests/run.sh` PASS |
| 3 | Review | `code-reviewer` (sonnet) | APPROVE |
| 4 | Tests added to `tests/tests.js`, short `docs/qa/NNNN-slug.md` | `qa-tester` (sonnet) | `tests/run.sh` PASS |
| 5 | Release: merge, push, curl check | orchestrator, using the `release` skill | No owner gate |

- `NNNN` is the next free number in `docs/specs/`.
- A REQUEST CHANGES review or a QA FAIL goes back to `developer` with the findings. After two failed rounds, stop and ask the owner.
- **Fast lane:** trivial changes (wording, a color, a typo) skip stage 1. Tell the owner you're using it.
- After each stage, give the owner a one- or two-line status.
- To review the owner's own branch, run `code-reviewer`, plus `qa-tester` if behavior changes.
- **Auto lane (owner-approved 2026-12-04):** a GitHub issue titled `Build: <name>` opened by the owner from a daily idea email counts as approval of the idea and of the whole lane. A cloud task then follows the `idea-builder` skill: spec, an agent evaluates it, feedback folded in, then stages 2–5. Frontend only. If the idea needs a Supabase change or a new key or library, it still writes and evaluates the spec, then stops: it pushes the spec to a `spec/NNNN-slug` branch and emails the owner "Spec ready". It also stops if review or QA fails twice.
