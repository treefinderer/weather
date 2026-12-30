# 0013 Android app: your cities and their history

**Status: approved (owner, 2026-12-29), with the design brief.**
History: approved 2026-11-08 as an accounts-only first slice, put on hold 2026-11-11 before any build, rewritten 2026-12-29 with a more useful first slice.

## Request

> "Let's try building a mobile app for my weather site"

After comparing an installable web app, a wrapper and native:

> "let's try fully native"

Owner decisions:
- **2026-12-29:** Android only for now, in Kotlin and Jetpack Compose. Tried on an emulator on this Mac, then on the owner's phone. An agent may install Android Studio with Homebrew after this spec is approved; the owner personally accepts the licence terms. No developer accounts or store publishing.
- **2026-11-08, still standing:** the Supabase backend as is, behind one data-layer interface. A debug APK for the owner only. Android 8.0 (API 26) minimum. Password reset finishes on the website. City search, when it comes, calls Open-Meteo's keyless geocoding directly. The merge waits for the owner's device check.

## Goal

The owner can open a native Android app, sign in or explore the demo, and see their cities and each city's history, with the same numbers as the website.

## Scope

**In**
- Sign in with an existing account, sign out, and a session kept across restarts.
- Demo mode, read-only, through the existing `demo` Edge Function.
- Your cities: each city with its latest reading.
- History for one city: four period presets, three sources, four summary tiles, the day and night temperature chart, and the readings table.
- About: source credits.
- "Create account" and "Forgot password?" buttons that open the website.
- A Gradle project in `android/` (one `app` module, application id `io.github.treefinderer.weather`, name "Weather Insights"), its own `android/.gitignore`, and its tests.
- One shared fixture and one new test group in `tests/`, so the app and the website are checked against the same expected values.

**Out**
- Every item in the roadmap below, including changing the unit, custom date ranges and the period averages chart.
- The website's per-source readings on city cards. The app shows only the card's headline reading; History has each source.
- Offline storage of readings, widgets, push notifications, Android CI, release signing, tablet layouts.
- Any change to the published website, `supabase/` or `.github/workflows/`.

**Later slices, in proposed order** (each gets the next free spec number when it starts)

| # | Slice |
|---|---|
| 1 | Add and remove cities, with live search |
| 2 | Settings: °C/°F, change password; native sign-up and reset request |
| 3 | More history: custom range, averages chart, wind and humidity, compare cities, source agreement |
| 4 | Air quality, UV and pollen, sea temperature, rain and snow, sunshine, daylight |
| 5 | Satellite pictures and live webcam |
| 6 | Email notification settings and alerts |
| 7 | Week story, good days, city game, chat assistant |

## Behavior

### Sign in and session
- **First screen when signed out:** email, password, "Sign in", "Explore a demo account", "Create account", "Forgot password?". A loading state shows while a stored session is read, so Sign in never flashes for a signed-in user.
- **Website buttons:** both open `https://treefinderer.github.io/weather/` in the browser. The site has no direct link to its sign-up or reset screens, so a line by the buttons says: "Opens the website. To create an account, choose Get started. To reset your password, choose Sign in, then Forgot password?"
- **Messages** match `auth.js`:
  - Wrong details: "Email or password is incorrect." The email stays and the password clears.
  - Unconfirmed: "Please confirm your email first."
  - Network failure or no reply in 20 seconds: "Can't reach the server. Check your connection and try again."
  - Status 502, 503 or 504: the same "Can't reach the server…" message, as on the website.
  - Any other server error: the server's message.
  - Empty field (app only): "Enter your email and password.", with no request.
- While signing in, the button is disabled and reads "Signing in…".
- **Session:** kept in app-private storage, with `allowBackup="false"`, and refreshed automatically. Opening the app offline keeps the user signed in. If the server rejects the refresh token, the app returns to Sign in with "Please sign in again."
- **Sign out:** global, as on the website, so it also ends website sessions. If the call fails, the session is still removed from the phone. All loaded data is dropped.

### Demo
- `GET {supabaseUrl}/functions/v1/demo` with only the `apikey` header, as in `demo.js`. The app makes no Auth or table request in demo mode.
- A banner says "You're exploring a demo account. It's read-only." and offers "Exit demo". Temperatures are in °C, the website's demo default.
- A failed call, a non-200 status or an empty city list shows "The demo isn't available right now. Please try again later." and stays on Sign in.
- Demo mode isn't saved: a restarted app opens on Sign in.

### Your cities
- Cities are in the order they were added. Each shows its place name (name, region and country, skipping empty parts), time zone and headline reading, and opens History when tapped.
- **States:** "Loading your cities…"; "Can't load your cities. Check your connection and try again." with Try again; for a city without readings, "No readings yet. First reading at 12am/12pm local time."; for no cities, "No cities yet. Add cities on the website." with an "Open the website" button.

### History
- Opens on Last 30 days and Average. Periods: Last 7, 30 and 90 days, Last 12 months. Sources: Average, Open-Meteo, MET Norway.
- **Order:** controls, tiles, chart, table. The table has 31 dates a page, newest first, with "Days 1–31 of 90", Newer and Older. A new period or source returns to the first page.
- Each date has day (12pm) and night (12am) values for temperature, feels like, humidity, wind, precipitation and conditions. Each date shows its two temperatures; tapping it opens the other fields. The website's note that precipitation is not a daily total sits under the table.
- **Chart:** a day line and a night line that differ by more than color. Missing values leave a gap, never a joined line. Under it, "Tap the chart to see a date."; tapping one shows its day and night temperatures as whole degrees, the same text as the table. On long periods, a value with no neighbors still gets a marker.
- **States:** "Loading history…"; "Couldn't load the history. Check your connection and try again." with Try again; "No readings in this period. Readings are recorded at 12am and 12pm local time."; and "This city is no longer in your list."
- A late reply for an earlier city, period or source is ignored.

### Freshness, credits and access
- Cities and History each have a Refresh action. Returning to the app after more than an hour also reloads. A failed refresh keeps the data on screen and shows the error.
- **Credits** (About, reachable from Sign in, Your cities and History): "Weather data from Open-Meteo and MET Norway. Weather Insights records past readings; it doesn't forecast.", with links to both services and to CC BY 4.0, and the note "Average is calculated by this app." Later slices add their own credits.
- Light and dark follow the system. At 320dp width, in landscape and at 200% font size, nothing is clipped and no screen scrolls sideways. Touch targets are at least 48dp.
- TalkBack names every control, announces errors, and reads the chart as the website's summary sentence. A hardware keyboard reaches every control. Screens and typed email survive rotation; the password is never stored or logged.

## Data and calculation rules

The app must match the code named here. If this section and the code differ, the code wins and the spec is corrected.

### Queries (signed in, protected by RLS)

| Need | Request |
|---|---|
| Unit | `profiles`: `unit` where `id` = user. `F` means °F; anything else, a missing row or a failed read means °C |
| Cities | `user_cities`: `city_id, added_at, cities(id, name, admin1, country, lat, lon, timezone)` where `user_id` = user, by `added_at` ascending |
| Latest | `latest_readings` (view): `city_id` plus the reading columns |
| History | `readings`: the reading columns where `city_id` matches and `local_date` is from–to inclusive, ordered by `local_date` descending, `source`, `slot`; pages of 1,000 until a short page, at most 10 |

- **Reading columns:** `source, slot, local_date, temperature_c, feels_like_c, humidity_pct, wind_speed_ms, precipitation_mm, weather_code`. `source` is `open-meteo` or `met-norway`; `slot` is `day` or `night`. All values are metric and any can be null. `raw` is never requested.
- The app only reads. It never writes to a table or calls an RPC.
- The unit is read at sign-in, at launch and on Refresh.

### Demo replies
- **Summary:** `{ cities: [{ id, name, admin1, country, lat, lon, timezone, readings: [reading columns], … }] }`.
- **History,** `?city=<id>&from=<date>&to=<date>`: `{ readings: [reading columns], … }`. 404 means the city isn't in the demo; 400, 502 and 503 are failures.
- Both also carry webcam, picture, air, sea, rain and sunshine fields, which the app ignores along with any unknown field.

### Calculations
1. **Dates:** "today" is the current date in the city's time zone (UTC if the zone is unknown). A period of N days (7, 30, 90 or 365) runs from today − (N − 1) to today.
2. **Average:** the mean of the two sources when both have a value, otherwise the one that does. Each field is averaged on its own, in metric, before converting or rounding. For conditions, History uses Open-Meteo's code when it isn't null, otherwise MET Norway's.
3. **Headline reading** (`summary` in `cities.js`): the newest date, with day newer than night on the same date.
   - The temperature is the average for that date and slot.
   - The condition is Open-Meteo's if its code maps to a label, otherwise MET Norway's; with neither, it is left out.
   - The caption reads "Average of Open-Meteo and MET Norway · Day (12pm), Dec 29", or names the one source with a temperature. When neither has a temperature, the value is "–" and the caption names the sources with a reading, without "Average of" ("Open-Meteo and MET Norway · …").
4. **Tiles** (`renderStats`): Day high, Night low, Day average and Night average over the whole period for the chosen source. High and low show their date, the newest on a tie. Averages show the number of days with a value ("1 day", "12 days").
5. **Table dates:** every date from the newest to the oldest with a reading from either source, whichever is chosen, including empty dates between.
6. **Formatting** (`Wx.fmt`): a missing value is "–".
   - Temperature: whole °C, or °F = C × 9/5 + 32.
   - Wind: m/s × 3.6 as whole km/h, or × 2.236936 as whole mph with °F.
   - Precipitation: mm to at most 1 decimal without a trailing zero ("0.4 mm", "3 mm"), or mm ÷ 25.4 to 2 decimals in inches with °F.
   - Humidity: whole %. Dates: "Oct 24", in English whatever the phone's language.
7. **Rounding** follows JavaScript: halves round up (2.5 → 3, −2.5 → −2), and zero never shows a minus sign. Numbers are parsed as 64-bit doubles. Inches round the double's exact value, as `toFixed(2)` does (3.683 mm is 0.14499… in, so "0.14 in").
8. **Chart values** are in the user's unit to 1 decimal. The spoken summary rounds those chart values again, as `summary` in `history.js` does, so it can differ by a degree from a tile on both platforms.
9. **Conditions:** the same code tables as `Wx.condition` in `common.js`, including `_day`, `_night` and `_polartwilight` suffixes. An unknown code is "–".

**Known difference:** the website also lists dates that have only a satellite picture or air quality row. The app has neither yet, so its table can have fewer empty dates and a lower "of N". The values shown are the same.

### Proving they match
- `tests/fixtures/android-parity.json` holds a fixed time, cities, reading rows and the expected text and chart values for the headline, tiles, table and chart, for all three sources in °C and °F.
- It covers one source missing, a null field, a gap of several dates, a tie for the high, negative halves, a city already on tomorrow's date, both sources' condition codes and an unknown code.
- A new group in `tests/tests.js` feeds the rows to the real website and compares what it shows. The Android unit tests read the same file. A change to the website's rules therefore fails the web test until the fixture is updated, which then fails the app's.
- Expected values come from the website's behavior, never from the Kotlin code. The file isn't inline as `tests/CLAUDE.md` asks, because both suites need it.

## Build, safety and verification

- **Data layer:** one Kotlin interface in the app's `data` package, in the app's own types, with a signed-in and a demo implementation. Only this package knows Supabase, HTTP or the URLs.
- **Libraries,** pinned exactly in `android/gradle/libs.versions.toml`: Compose with Material 3; AndroidX Activity, Lifecycle and Navigation; supabase-kt (auth and postgrest) with Ktor; kotlinx coroutines and serialization. The chart is drawn with Compose. The developer confirms that supabase-kt supports API 26 and behaves as described under Session, and handles any difference in the data layer.
- **Secrets:** the repo is public. The app holds only the public Supabase URL and anon key from `config.js`. The manifest asks only for `INTERNET` and turns cleartext traffic off.
- **`android/.gitignore`** covers `.gradle/`, `build/`, `local.properties`, `.idea/`, `.kotlin/`, `*.apk`, `*.aab`, `*.jks` and `*.keystore`. The root `.gitignore` has no Android entries.
- **Not published:** `pages.yml` copies only `index.html`, `style.css`, root `*.js` and `assets`, so `android/` and `tests/` stay out. No published file changes, so the release skips the `?v=` cache bump.
- **Design brief needed:** `docs/design/0013-android-app.md`, by the designer, approved together with this spec. It owns layout, colors, type, icon, the phone form of the table and the chart's look.
- **Setup, after approval:** an agent installs Android Studio with Homebrew. The owner reads and accepts the licence terms, in the setup wizard or `sdkmanager --licenses`. An agent then creates the emulator.
- **Agents verify** with `./gradlew testDebugUnitTest lintDebug assembleDebug`, and with UI tests and screenshots on the emulator. They use demo mode, a fake data layer and mocked HTTP only.
- **Agents never enter, ask for or handle the owner's password.** Real sign-in, on emulator or phone, is the owner's step, and agents take no screenshots while a real account is signed in.
- **Merge gate:** the branch merges only after the owner's phone check (criterion 12), recorded in `docs/qa/0013-android-app.md`.
- **CLAUDE.md:** the developer adds this Architecture bullet:

  "**Android app (spec 0013):** native Kotlin and Jetpack Compose in `android/`, a debug APK for the owner only, never published. Owner-approved exceptions for `android/` only (2026-12-29): a Gradle build step, and the libraries pinned in `android/gradle/libs.versions.toml` (Compose with Material 3, AndroidX, supabase-kt with Ktor, kotlinx). The web rules are unchanged. All server calls sit in the app's `data` package; only the Supabase URL and anon key may be in the app. It reads the same tables and `demo` function as the website and must show the same numbers: `tests/fixtures/android-parity.json` is checked by both `tests/run.sh` and `./gradlew testDebugUnitTest`. Agents test with demo mode and mocks, never the owner's password."

## Acceptance criteria

1. **Build:** in `android/`, `./gradlew testDebugUnitTest lintDebug assembleDebug` exits 0 and produces `app-debug.apk`.
2. **Website unchanged:** the branch changes nothing outside `android/`, `docs/`, `tests/`, `CLAUDE.md` and `CHANGELOG.md`, and `tests/run.sh` prints `RESULT: PASS`. After release the site returns 200 and `https://treefinderer.github.io/weather/android/settings.gradle.kts` returns 404.
3. **Same numbers:** the web test group and the Android unit tests both pass against `tests/fixtures/android-parity.json`, covering every case listed under "Proving they match".
4. **Safe contents:** the only key in `android/` and the APK is the anon key (its JWT role is `anon`); the only permission requested in the app's own manifest is `INTERNET`; `allowBackup` and cleartext traffic are off; Supabase and Ktor imports appear only in the `data` package.
5. **Sign-in [mocked]:** wrong details, unconfirmed email, network failure and a 20-second timeout each show their message and re-enable the button; a double tap sends one request.
6. **Session [mocked]:** a stored session opens Your cities without showing Sign in, also offline; a rejected refresh token shows "Please sign in again."; Sign out returns to Sign in even when its request fails.
7. **Queries [mocked]:** requests match the Queries table; a 12-month history of 1,460 rows takes two requests and lists 365 dates; no write or RPC is ever sent.
8. **Demo [emulator, live]:** from Sign in, the demo opens Your cities and a city's History, and one city's headline, 30-day tiles and first five table dates match the website's demo at the same time. Mocked HTTP shows only `demo` requests are made.
9. **States [emulator, fake data]:** Your cities and History each show their loading, empty and error states, Try again recovers, and a late reply for an earlier period doesn't replace the current one.
10. **Look [emulator screenshots]:** Sign in, Your cities, History and About match the design brief in light and dark, and at 320dp width with 200% font nothing is clipped or scrolls the screen sideways.
11. **Access and credits [emulator]:** UI tests find a spoken name on every control and the summary sentence on the chart; About shows the credits with working links; both website buttons open the site.
12. **Owner's phone check:** the owner signs in with their real account, sees the same cities, unit and History numbers as the website, is still signed in after force-closing the app, can use each screen with TalkBack, and can sign out.

## Owner decision (2026-12-29)

Spec and design brief approved, including: the "Create account" and "Forgot password?" buttons open the website's home page for now, and a date's other fields are one tap away in the readings table.
