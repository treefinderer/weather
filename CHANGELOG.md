# Changelog

## 2027-01-01

- Website: outside scripts are pinned by fingerprint (`integrity`), so the browser runs only the exact published files, and the page lists the sources it may load scripts, styles, pictures, requests and frames from. supabase-js is the same version, now from the npm package's own file. Nothing looks or works differently.
- Auto lane: clearer rules for picking an issue. Only issues the owner opened are built. The website is unchanged.
- Android app: postcards. "Make a postcard" under the satellite picture in History turns that day into the same card as on the website, with an optional line of your own that is never stored or sent. Save it with Android's file screen or share it to another app. The website is unchanged. ([spec 0031](docs/specs/0031-android-postcard.md))

## 2026-12-31

- Android app, stage 6, the last one in the plan: email digest settings, range alerts and the chat assistant, which shares the website's 5 questions a day. After a lost connection the app checks whether a setting or alert was saved before you try again, and a chat question is never sent twice. On phones the app's front page also shows each text before its picture. The website is unchanged. ([spec 0029, phase 6](docs/specs/0029-android-parity.md))
- Front page on phones: each feature's heading and text now come before its picture, so the first two pictures no longer follow each other with only empty space between them. The computer layout is unchanged.
- Android app, stage 5: NASA satellite pictures on city cards and in History, where the picture, the temperature chart and the table stay on the same date, and Windy's live webcam after a tap on "Live view". Pictures are deleted from the phone at sign-out, and a shown password no longer appears in recent apps. The website is unchanged. ([spec 0029, phase 5](docs/specs/0029-android-parity.md))
- Android app, stage 4: search for, add and remove cities, change °C/°F, create an account, ask for a password reset email and change your password in the app. The app now changes the same account as the website; each change is sent once, and after a lost connection the app checks before you try again. Reset and confirmation links still open the website. The website is unchanged. ([spec 0029, phase 4](docs/specs/0029-android-parity.md))
- Android app, stage 3: "Week in a story", "Good days" for a hobby, and the "Which city was it?" game in History, with the same results as the website. The chosen hobby and best score are kept on the phone. The website is unchanged. ([spec 0029, phase 3](docs/specs/0029-android-parity.md))
- Postcard from a past day: in History, "Make a postcard" in the Satellite pictures card turns the selected day into a 1200×1600 PNG postcard with that day's NASA satellite picture, the city and date, Day and Night temperature, sky words and wind (following the Source and °C/°F switches), and an optional short line you type that is never saved. Download it, or share it where the browser can share files. Days without a usable picture get a card without it. Picture CORS on the live site not yet verified. ([spec 0030](docs/specs/0030-postcard-from-a-past-day.md), [#15](https://github.com/treefinderer/weather/issues/15))

## 2026-12-30

- Android app, stage 2: a custom date range, comparing two cities with a Difference tile, weekly and monthly averages, and source agreement with buttons that open a day in the table. The website is unchanged. ([spec 0029, phase 2](docs/specs/0029-android-parity.md))
- Android app, first two versions: a native app in `android/` with a Welcome page like the website's, sign in or demo, Your cities, and History with temperature, daylight, sunshine, air quality, UV and pollen, rain and snow, wind, humidity and sea temperature. It shows the same numbers as the website, checked by one shared test file. Installed by hand on the owner's phone, not in any store and not published on the site. The website is unchanged. ([spec 0013](docs/specs/0013-android-app.md), [spec 0029, phase 1](docs/specs/0029-android-parity.md))

## 2026-12-28

- "Which city was it?" game in History: a card shows one real past reading from your own record (date, Day or Night, temperature, wind, humidity, sky words, no city name) and you pick which of your followed cities it was. Each answer reveals the city with a link to its table row; rounds of 10 cards with a streak and best score kept in this browser. Follows the Source and units switches, works in demo mode, by keyboard (arrows, 1-9, 0) and at 400px. Frontend only. From the daily idea email ([issue #14](https://github.com/treefinderer/weather/issues/14), [spec 0028](docs/specs/0028-which-city-was-it.md))
- Week in a story in History: a new card at the top of a city's History tells the week in three or four plain sentences ("A grey, cool week in Bergen. The night into Wednesday brought the first frost since Sep 28 (-2°C)."). Each highlighted day jumps to its table row, and Previous / Next week read the older weeks of the chosen period. Written by fixed rules from the readings already loaded, with no AI. Follows the Source and units switches, works in demo mode, by keyboard and at 400px. Frontend only. From the daily idea email ([issue #12](https://github.com/treefinderer/weather/issues/12), [spec 0026](docs/specs/0026-week-story.md))

## 2026-12-23

- Rain, snow and sunshine: History gets a "Rain and snow" chart with each finished day's totals (tiles for the period total, wettest day and dry days) and a "Sunshine" chart with hours of sun per day (total, sunniest and greyest day). City cards show yesterday's sunshine. Both work with Compare, the units switch and demo mode. From Open-Meteo's keyless daily values, fetched only by `collect`. Needs migrations 0010 and 0011, then redeployed `collect` and `demo` functions; hidden until then. From the daily idea email ([issue #9](https://github.com/treefinderer/weather/issues/9), [spec 0023](docs/specs/0023-daily-rain-snow-totals.md); [issue #11](https://github.com/treefinderer/weather/issues/11), [spec 0027](docs/specs/0027-sunshine-hours-history.md))
- Sea temperature: a city now counts as coastal when its sea grid cell is up to 25 km away (was 15 km), so Gold Coast shows its sea temperature again. Rome, and places a similar distance inland, now show the nearest sea's temperature too. Needs a redeployed `collect` function. ([spec 0022](docs/specs/0022-sea-temperature-history.md))
- Good days in History: pick Run, Cycle, Washing line or Starry night and a new card counts the good days for that hobby in the chosen period ("Oslo gave you 9 good running days in this period, Lisbon 22"), with a strip of days whose good ones jump to their table row and a "How we count" note with the fixed rules. Follows the Source switch, works with Compare and in demo mode, by keyboard and at 400px. Frontend only. From the daily idea email ([issue #13](https://github.com/treefinderer/weather/issues/13), [spec 0025](docs/specs/0025-good-days-hobbies.md))

## 2026-12-17

- Wind and humidity in History: a Wind chart (Day and Night, in km/h or mph by your unit setting) and a Humidity chart for the chosen period, plus Windiest and Most humid / Driest tiles with their date and slot. Follows the Source switch, works with Compare and in demo mode, by keyboard and at 400px. Frontend only. From the daily idea email ([issue #10](https://github.com/treefinderer/weather/issues/10), [spec 0024](docs/specs/0024-wind-humidity-charts.md))

## 2026-12-14

- Sea temperature: coastal city cards show the latest sea surface temperature (for example "Sea: 19°C"), and History adds a "Sea temperature" chart and a high/low tile. Cities away from the coast show nothing. From the keyless Open-Meteo Marine API, called only by `collect`. Needs migration 0009 and redeployed `collect` and `demo` functions; hidden until then. From the daily idea email ([issue #5](https://github.com/treefinderer/weather/issues/5), [spec 0022](docs/specs/0022-sea-temperature-history.md))
- History: a Source agreement card shows how far Open-Meteo and MET Norway differ for each Day and Night reading, with the average and largest gap and which source ran warmer. Days with a gap over 3°C (5.4°F) are marked and jump to their row in the table. Frontend only, works in demo mode, by keyboard and at 400px. From the daily idea email ([spec 0021](docs/specs/0021-source-agreement.md), [issue #8](https://github.com/treefinderer/weather/issues/8))

## 2026-12-11

- Daylight in History: a Daylight chart shows the hours of daylight for each day of the chosen period, marks the shortest and longest days, and says how much the latest day changed since the day before. Works with Compare and handles polar day and night. Computed in the browser from the city's latitude. ([spec 0020](docs/specs/0020-daylight-hours.md), [issue #6](https://github.com/treefinderer/weather/issues/6))

## 2026-12-09

- Digest emails: the daily digest now shows air quality, UV (Day only) and pollen (when there is some) with the site's bands, the temperature change from the day before, and a View history link per city; the weekly digest adds the air quality peak and highest UV. Needs a redeployed `notify` function; weather only until the air quality data exists. ([spec 0019](docs/specs/0019-digest-refresh.md))
- History: a "Compare with" picker draws a second followed city's day and night temperatures, AQI and UV over the first city's on the same charts, and a Difference tile shows e.g. "Oslo 3.1°C colder" on average over shared readings. Kept in the link, works in demo mode, by keyboard and at 400px. Frontend only. From the daily idea email ([issue #3](https://github.com/treefinderer/weather/issues/3), [spec 0018](docs/specs/0018-compare-cities.md))

## 2026-12-07

- Demo: the main page button now reads "Explore a demo account", and the same button sits in the header next to Sign in for signed-out visitors (shortened to "Demo" on phones). ([spec 0017](docs/specs/0017-demo-mode.md))
- Demo: a Demo button on the main page lets visitors look around Your cities and History with the owner's live cities and data before signing up. It's read-only (no Settings, city changes, notifications or chat), and it's served by a new `demo` Edge Function that never returns personal data. Needs the `demo` function and the `DEMO_USER_ID` secret; until then the button says the demo isn't available. ([spec 0017](docs/specs/0017-demo-mode.md))
- UV and pollen: city cards show the latest UV index and, where there is pollen, the alder, birch or grass level. History gets a "UV and pollen" chart and a peak tile. The data comes from the same keyless Open-Meteo Air Quality call. Needs migration 0008 and a redeployed `collect` function; hidden until then. From the daily idea email ([issue #2](https://github.com/treefinderer/weather/issues/2), [spec 0016](docs/specs/0016-uv-pollen-history.md))

## 2026-12-04

- Air quality: city cards and History show the European air quality index and PM2.5 at the 12am and 12pm readings, with a chart and a peak tile, from Open-Meteo's keyless Air Quality API. Needs migration 0007 and a redeployed `collect` function; hidden until then. From the daily idea email ([issue #1](https://github.com/treefinderer/weather/issues/1), [spec 0015](docs/specs/0015-air-quality-history.md))
- Landing page: six of the seven drawings are now screenshots of Weather Insights itself, in laptop and phone frames, made from real sample weather for Nordic cities and real NASA satellite pictures by a capture script in `tools/screenshots/`. Live view keeps its drawing. ([spec 0014](docs/specs/0014-landing-screenshots.md))

## 2026-11-05

- History: the satellite picture viewer opens on the newest saved picture instead of today's slot, whose picture isn't saved until after midnight; today's empty slots now say so. ([spec 0009](docs/specs/0009-satellite-pictures.md))

## 2026-11-04

- Chat assistant: the default model is now `@cf/meta/llama-3.1-8b-instruct-fp8`, because Cloudflare no longer serves the `-fp8-fast` variant. ([spec 0012](docs/specs/0012-chat-assistant.md))

## 2026-11-03

- Chat assistant: a chat button on every page opens "Ask Weather Insights", answered by a free Cloudflare Workers AI model. Visitors can ask about the site; signed-in users also about their own cities' history. 5 questions a day, nothing stored. ([spec 0012](docs/specs/0012-chat-assistant.md))
- Landing page: new Satellite pictures and Live view sections with original illustrations and source credits, an updated hero subline, and a Windy credit in the footer. ([spec 0011](docs/specs/0011-landing-new-features.md))

## 2026-11-02

- Fix: Your cities loads even before the webcam migration is applied (it retries without the webcam details instead of showing "Can't load your cities").

## 2026-11-01

- Live webcam: each city card can open a live view from the most viewed nearby Windy webcam (looked up once per city on the server, refreshed weekly), with the Windy credit. ([spec 0010](docs/specs/0010-live-webcam.md))
- Satellite pictures: the collector saves one NASA GIBS satellite picture per city for each day and night reading, shared by everyone who follows the city. The latest picture shows on each city card, and History has a picture viewer linked to the temperature chart and the table. ([spec 0009](docs/specs/0009-satellite-pictures.md))
- City search is now an autocomplete: after 2 letters up to 10 suggestions drop down and update as you type, and one click (or arrow keys and Enter) adds the city. The Search button is gone. ([spec 0008](docs/specs/0008-city-search-typeahead.md))

## 2026-10-30

- History redesigned: large city title, one controls card with a Source switch, period summary tiles (day high, night low, day and night averages), chart cards with legends and the table in its own card. ([spec 0007](docs/specs/0007-history-redesign.md))
- Fix: scripts and styles now carry a version number that changes on every release, so browsers load updates right away instead of keeping old copies for up to 10 minutes.
- Fix: city search results now disappear when the search box is cleared or Esc is pressed, and a late search reply no longer brings them back.
- Your cities and Settings redesigned: large titles, city cards with a big averaged temperature, condition icon and caption, an empty-state picture, grouped Settings cards and a °C/°F segmented control. ([spec 0006](docs/specs/0006-cities-settings-redesign.md))
- Renamed to Weather Insights, with a new logo and favicon, an apple.com-style landing page with original illustrations explaining what the site does, a footer crediting the data sources, and a refreshed look on every screen. ([spec 0005](docs/specs/0005-weather-insights-look.md))

## 2026-10-28

- Email notifications: daily and weekly weather digests and range alerts (at most one per alert per day), set up in Settings, with one-click unsubscribe. Limited to allowlisted addresses until a sending domain is added. ([spec 0004](docs/specs/0004-email-notifications.md))

## 2026-10-27

- History: open any city's history to see a day-by-day table and a day/night temperature chart for the last 7, 30 or 90 days, 12 months or a custom range, from either source or their average, with weekly or monthly averages for longer periods. ([spec 0003](docs/specs/0003-history-views.md))
- Your cities: search for and follow up to 10 cities, and see each one's latest 12am and 12pm readings from Open-Meteo and MET Norway, collected automatically every day. ([spec 0002](docs/specs/0002-cities-collection.md))

## 2026-10-25

- Accounts: sign up with email confirmation, sign in and out, reset or change your password, and choose °C or °F in Settings. ([spec 0001](docs/specs/0001-accounts.md))

## 2026-10-24

- Project set up: placeholder page, test suite, GitHub Pages deploy and the ADLC agent workflow.
