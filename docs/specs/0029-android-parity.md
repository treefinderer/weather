# 0029 Android app: everything the website has

**Status: approved (owner, 2026-12-30), with the design brief.** Replaces the "Later slices" table in [spec 0013](0013-android-app.md).

## Request

Owner, 2026-12-30, after trying the first Android version:

> "i can't see daylight, sunshine or AQI in History on phone app"

> "yes create spec to replicate all the features that were added to web app"

## Goal

The Android app does everything a visitor, a demo visitor or a signed-in user can do on the website, with the same numbers and words. It arrives in six phases, each ending in a build the owner can install and try. Daylight, sunshine and air quality come first.

## Scope

**In:** every row of the inventory with a phase number. One approval covers all six phases.

**Stays on the website**

| What | Why |
|---|---|
| Setting a new password from a reset email | Owner decision, 2026-11-08 |
| Email confirmation and unsubscribe links | They arrive by email and must work without the app |
| Links to a city's History, including those in digest emails | They keep opening the website. App links would need a verification file at the domain root, outside this repo |

**Out:** everything 0013 leaves out for good (offline storage of readings, widgets, push notifications, store release, tablet layouts), any new feature the website lacks, and any change to the website, `supabase/` or the workflows.

## Inventory

Taken from the code on this branch and `CHANGELOG.md`. "Done" is spec 0013.

| Feature | Web spec | Phase |
|---|---|---|
| Sign in, sign out, demo, headline reading, period presets, sources, four temperature tiles, temperature chart, readings table | 0001–0003, 0006, 0007, 0017 | Done |
| History: air quality chart, peak tile, AQI and PM2.5 in the table | 0015 | 1 |
| History: UV and pollen chart and peak tile | 0016 | 1 |
| History: daylight chart and summary line | 0020 | 1 |
| History: sunshine chart and tiles | 0027 | 1 |
| History: rain and snow chart and tiles | 0023 | 1 |
| History: sea temperature chart and tile (coastal cities) | 0022 | 1 |
| History: wind and humidity charts and tiles | 0024 | 1 |
| History: "for every source" hints, each shown inside its own section | 0015, 0022, 0027 | 1 |
| City card: air quality with PM2.5, UV and pollen, sea, yesterday's sunshine | 0015, 0016, 0022, 0027 | 1 |
| City card: day and night readings from each source | 0002 | 1 |
| History: "Average of the sources available for each reading." by the temperature chart | 0003 | 1 |
| Credits: Copernicus air quality and marine data | 0015, 0022 | 1 |
| Welcome page: the website's front page, with its screenshots | 0005, 0011, 0014 | 1 |
| Custom date range | 0003 | 2 |
| Weekly or monthly averages chart | 0003 | 2 |
| Compare with a second city, on every chart and tile that supports it; Difference tile | 0018, 0020, 0023, 0024, 0027 | 2 |
| Source agreement: tiles, chart, large-gap days | 0021 | 2 |
| Jumping from a card to a date in the table | 0021 | 2 |
| Week in a story | 0026 | 3 |
| Good days, with the saved activity and "How we count" | 0025 | 3 |
| Which city was it?, with streak and best score | 0028 | 3 |
| City search, add, remove, "3 of 10 cities" | 0002, 0008 | 4 |
| °C/°F setting; °C/°F switch in the demo | 0001, 0017 | 4 |
| Sign up, resend confirmation, reset request, change password | 0001 | 4 |
| Account email shown | 0001 | 4 |
| Satellite picture on city cards, with marker and caption | 0009 | 5 |
| Picture viewer linked to the chart and table | 0009 | 5 |
| Live webcam | 0010 | 5 |
| Credits: NASA imagery, Windy; source code link | 0005, 0009, 0010 | 5 |
| Email digests: switch, time, timezone, days, cities | 0004 | 6 |
| Range alerts: list, add, delete | 0004 | 6 |
| Chat assistant with its daily limit | 0012 | 6 |

Spec 0019 changes only the emails.

## Rules for every phase

- **The website's code wins.** The files named below define calculations, wording, limits and empty messages. If this spec or a web spec differs from them, follow the code and correct the spec.
- **Order:** each phase has its own branch from `main` (phase 1: from the 0013 branch, see the owner decision) (`feature/0029-1-weather-data` and so on), review, QA, installable APK and owner phone check, and merges before the next starts. The APK installs over the previous one and keeps the sign-in.
- **Reads fail softly.** Optional data never blocks cities or readings. A failed part shows its own website message, or nothing where the website shows nothing. Refresh tries it again.
- **Late replies** for an earlier city, period, comparison or account are ignored.
- **Demo** stays read-only and uses only `GET /functions/v1/demo`. Its replies already carry everything phases 1 to 3 and 5 need, so no function changes. It shows no search, Remove, Settings or chat.
- **Charts** stay drawn in Compose, by one shared chart component. A tap shows the date's values, and each chart speaks the website's summary sentence. 0013's layout, TalkBack, keyboard and contrast rules apply to every new control.
- **Data layer:** all network code, including geocoding and image URLs, stays in the app's `data` package. The app holds only the Supabase URL and anon key, and requests only `INTERNET`, also after libraries merge their manifests.
- **CLAUDE.md:** each phase's developer updates the "Android app" bullet with what the app now reads, writes and depends on. Phase 1 also points 0013's "Later slices" here.

### Design brief

`docs/design/0029-android-parity.md`, approved together with this spec. History grows from one chart to about 14 cards and up to 16 tiles, so the brief must solve:
- the order of cards and tiles, keeping the owner's three items easy to find;
- which cards start collapsed, what a collapsed card still shows, and whether that is remembered;
- a way to jump between cards, and back to where you were after jumping to a table row;
- drawing charts only when near the screen, so 12 months stays smooth;
- bars, two axes and four compare lines at 320dp and 200% font, told apart without color;
- a city card that stays short with all its extras, and what is one tap away;
- where Settings and chat live. 0013 has only a More menu.

### Writing real data (phases 4 and 6)

0013 only reads. From phase 4 the app changes the owner's real account, so:
- **One write at a time.** The button is disabled and says what is happening from the first tap. A double tap sends one request.
- **No automatic retry.** On failure the typed values stay and the website's message shows. The user retries.
- **Unknown outcome.** After a timeout or lost connection the write may have worked. The app reloads the affected list or setting before allowing a retry, so nothing is added twice. Creating an account and changing a password have nothing to reload, so a message says the change may have gone through and how to check.
- **Confirmation (app only)** before removing a city or deleting an alert, because a mis-tap is easier on a phone. Removing a city says that its alerts are deleted too, since the database does that.
- **Server rules decide.** RLS limits each user to their own rows. The limits of 10 cities (`city_limit`) and 20 alerts (`alert_limit`) and duplicates (code `23505`) show the website's messages, even if the app's list was out of date.
- **Session ended** during a write returns to Sign in with 0013's message, and the write isn't replayed.
- **Agents test writes, sign-up, emails and chat with mocks only,** never the live project or the owner's account. Demo reads may be live.

## Phase 1: all the weather data (large)

- **Reads:**

| Data | Table, and view for cards | Columns, besides `city_id` and `local_date` |
|---|---|---|
| Air, UV, pollen | `air_quality`, `latest_air_quality` | `slot, european_aqi, pm2_5_ugm3, uv_index, alder_pollen, birch_pollen, grass_pollen` |
| Sea | `sea_temperature`, `latest_sea_temperature` | `slot, sea_surface_temperature_c` |
| Rain and snow | `daily_precip` (no card line) | `precip_mm, snow_cm` |
| Sunshine | `daily_sunshine`, `latest_sunshine` | `sunshine_s` |

- History filters by city and inclusive dates and pages by 1,000, as for readings. Daylight needs no request: it is calculated from `lat`. Wind and humidity are already loaded.
- **UV columns:** the website reads `air_quality` again without the UV and pollen columns if the server lacks them. The app doesn't, because the live schema has them.
- **Rules:** `history.js` (`airTile`, `airChart`, `airCells`, `uvpSeries`, `uvpTile`, `uvpChart`, `seaTile`, `seaChart`, `precipTiles`, `precipChart`, `sunTiles`, `sunChart`, `windTile`, `humidityTile`, `readingChart`, `daylightChart`, `renderDaily`), `cities.js` (`airLine`, `uvpChip`, `seaLine`, `sunLine`, `entry`) and `common.js` (`aqi`, `uv`, `pollen`, `sunshine`, `daylight`).
- **Table:** AQI and PM2.5 join each date's opened fields. Dates with only an air row are now listed, as on the website, and can be opened (0013 kept rows without readings closed).
- **Demo:** fields `air`, `sea`, `sunshine` (cards) and `air`, `sea`, `precip`, `sunshine` (history). A missing or null field follows `showDemo` and `loadDemo`.
- **Chart component:** built here to take a second city's lines, so phase 2 doesn't rebuild it.

### Welcome page (added and approved by the owner, 2026-12-30)

Owner, 2026-12-30: "i don't like the front page of app. it only shows login window. Make it look similar to web app with the screenshots"

- **The app opens on Welcome when signed out,** not on Sign in. Wording, order and pictures are those of `screen-landing` in `index.html`: hero, the six feature sections, "How it works" and the closing section. On narrow screens both the app and the website put each section's text above its picture (owner, 2026-12-31).
- **Pictures** are the website's own files, `assets/shots/` and `assets/feature-webcam.svg`, packed into the app by the build from that folder, so there is one copy in the repo. They load without a connection. The website files don't change. The exception is the webcam drawing: Android can't draw SVG, so `res/drawable/feature_webcam.xml` is a converted copy, and a unit test fails when the SVG changes until the copy is reviewed.
- **Honest about what the app has:** a section whose feature isn't in the app yet carries the badge "On the website for now". Each phase removes its badges: phase 4 Your cities, phase 5 From above and Live view, phase 6 Email.
- **Buttons:** "Get started" opens the website until phase 4, with "Opens the website." under it. "Explore a demo account" opens the demo. "Sign in" opens the Sign in screen, which keeps its form and loses the demo button.
- **Where it leads:** a stored session still opens Your cities, with no Welcome in between. Sign out and Exit demo return to Welcome. "Please sign in again." opens Sign in directly. Back on Sign in goes to Welcome; Back on Welcome leaves the app.
- **Check:** UI tests cover these routes, both button targets, the badges and spoken picture descriptions. Screenshots match the brief in light, dark and 320dp at 200% font.

## Phase 2: ranges and comparing (medium)

- **Reads:** the same tables for a second city, with nothing new on the server.
- **Rules:** `history.js`: range checks in the `history-controls` submit handler, averages in `renderCharts`, `startCompare`, `compareTile`, `dailyCompare`, `sourceGaps`, `agreeStats`, `renderAgree`, `showAgreeDay`.
- **Phone:** tapping a large-gap mark on the chart selects that date; the buttons below it jump to the table. The system date picker replaces the date fields, limited to today in the city. The website's four range messages still apply. "Compare with" is hidden with fewer than two cities.
- **Jump to a date:** opens the right table page, opens and marks the row, and moves TalkBack focus to it. Back returns to the card.
- **Demo:** a compared city is a second `demo` history request. A 404 ends the comparison.
- **Difference from the website:** signed in, when the second city's readings can't be loaded, the website still tries its sunshine and rain totals. The app asks for those only after the readings, so it shows none of them, with "Couldn't load Oslo's readings.". Refresh, or choosing the city again, retries.

## Phase 3: story, good days and the game (medium)

- **Reads:** nothing new. The game loads other cities' readings for the period only after Play.
- **Rules:** `story.js` (`weekStory`), `goodday.js` (`goodDay`, `tally`, `renderRules`), `guess.js` (`deal`, `answer`), and their `history.js` hooks (`historyRowsFor`, `historyOpenDay`).
- **Phone:** the chosen activity, streak and best score are stored on the phone only. The website keeps its own in the browser, so the two scores don't match. A round survives rotation, but not closing the app.
- **Good days strip:** 365 days can't each be a 48dp target. The brief decides how to reach a good day by touch and TalkBack.
- **Demo:** all three work, as on the website.
- **Sign-out:** the activity, streak and best score stay, and every account and the demo share them, as in the website's browser storage.
- **Differences from the website:** a period or city opened again asks for the other cities' readings on the next Play, because the app keeps no earlier periods. A session that has ended returns to Sign in, instead of leaving cities out. (Until phase 5 the Good days strip had no dates with only a satellite picture.)

## Phase 4: cities and account (large, first writes)

- **City search:** `GET https://geocoding-api.open-meteo.com/v1/search?name=…&count=10&language=en&format=json`, called directly (decision of 2026-11-08). No key and no user data. Rules in `cities.js` (`search`, `runSearch`): 2 letters, 300 ms pause, 10-second limit, results without a time zone or coordinates dropped. Open-Meteo is already credited; About names the search and links to GeoNames, its source.
- **Add:** RPC `follow_city(p_id, p_name, p_admin1, p_country, p_lat, p_lon, p_timezone)`, then the new city's latest rows. **Remove:** delete from `user_cities` by `user_id` and `city_id`. Rules: `add` and `remove` in `cities.js`.
- **Unit:** upsert `{ id, unit }` in `profiles` (`saveUnit` in `auth.js`). On failure the old unit stays. The demo switch is never saved.
- **Account:** Supabase Auth sign-up, resend, reset request and change password, with `auth.js` rules and messages. Change password checks the current one by signing in, as the website does; a wrong one mustn't end the session.
- **Email links** use `https://treefinderer.github.io/weather/` as their redirect, so they open the website. The auth library must use the implicit flow, not PKCE: a PKCE link can be completed only by the app that asked for it, so the website couldn't finish it.
- **Changes to 0013:** the "Create account" and "Forgot password?" buttons and the empty city list now open app screens, and the "Opens the website" line goes. The reset message adds that the link opens the website.
- **Safety:** passwords are never logged, stored or kept across rotation. While a password is shown with the eye, the screen is kept out of recent apps and screenshots, and the password is hidden again as soon as another window is in use (recent apps, the notification shade, a system dialog). What was typed stays.
- **Demo:** only the °C/°F switch.
- **How writes are sent:** by a small client of the app's own, not by supabase-kt, whose calls use whichever session is current when they are sent and can store one after sign-out. Its HTTP engine never sends a request again. The bodies are supabase-js's, without its two empty PKCE fields.
- **Change password** keeps the session from the check of the current password, as the website does, because the server then ends every other session. The website is signed out in other browsers.
- **Differences from the website:** a write refused with 401 refreshes the session, or returns to Sign in, and isn't sent again. A reply of 408, 502 to 504 or 520 to 527 to a change of the list or unit counts as an unknown outcome, so it is checked first. A write goes on when its screen is left, and its outcome shows on whichever screen is open, until the session ends. The browser's own messages for an empty or malformed email and an empty current password become "Enter your email address." and "Enter your current password.".

## Phase 5: pictures and webcam (medium)

- **Pictures:** read `latest_pictures` and `city_pictures` (`city_id, local_date, slot, layer, bbox, storage_path`), then ask Storage for one-hour signed URLs in the private `city-pictures` bucket, one batch per load. Sign again after 50 minutes. In the demo, use the `url` in the reply.
- **Rules:** `Wx.pic` in `common.js`, `mediaFor` in `cities.js`, and `steps`, `defaultStep`, `renderPicture`, `select` in `history.js`. Choosing a point or a table row changes the picture, and the picture changes them, so from this phase the temperature chart always has a selected date. Dates with only a picture are now listed, which closes 0013's known difference.
- **Phone:** pictures load only when near the screen. Any stored copy stays in the app's private cache, keyed by path rather than signed URL, and is deleted at sign-out. What the player left in the WebView's own cache, cookies and storage goes with it, at sign-out, at the end of a session and on leaving the demo. On newer WebViews the player's address can stay in an index of theirs until the app is started again: each start deletes the WebView's folders.
- **Webcam:** read `webcam_id, webcam_title, webcam_page_url, webcam_player_url, webcam_status` from `cities`. If that fails, load cities without them, as `cities.js` does. Rules and Windy credit: `webcam.js`. The app never calls Windy's API or the `webcams` function.
- **WebView,** created only after "Live view" is tapped and destroyed on hide, on leaving the screen and at sign-out:
  - JavaScript on, because the player needs it, with no JavaScript bridge into the app.
  - File and content access, mixed content, third-party cookies, location, camera and microphone all off.
  - Only the stored `https` player URL loads as the page. Any other top-level link opens in the browser.
  - It pauses in the background. A load failure shows "Picture unavailable" and the camera link stays.
- **First step:** try the player in a WebView before building around it. If Windy refuses to run there, Live view opens the camera's page in the browser and the owner is told. Result: it runs and plays in Android 17's WebView with every setting above, so there is no such fallback. The Android 8.0 emulator has no WebView at all: there Live view shows "Picture unavailable" with the camera link, and the player tests are skipped.
- **Demo:** pictures and webcams work. The reply has no file names, so the app names a kept picture by city, date and slot.
- **Signed URLs:** asked for with storage-kt's own request, but read by the app: storage-kt fails the whole batch when one file is missing, and the website shows the others. `latest_pictures` and `city_pictures` are read after the cities and readings, like the other optional parts. After 50 minutes the whole screen is loaded again, when it comes back or when a picture is chosen; this replaces 0013's hour for all data. If that load fails, it is tried again each time the screen comes back.
- **Differences from the website:**
  - Signed in, a refresh that can't read or sign the pictures keeps the earlier ones. History says that the refresh failed, Your cities shows no message. The website shows "Picture unavailable". In the demo, a reply whose signing failed replaces the earlier pictures and shows "Picture unavailable".
  - Pictures arrive a moment after the readings, so until the user chooses a step the viewer moves to the newest picture when it comes.
  - Only one live view is open at a time.
  - The player has no fullscreen: its button does nothing in the app. The website allows it.
  - Cities are asked for again without their webcams only when the server answered with an error, not when the connection was lost.
  - Opening a table row selects its date. The website selects a cell, with its slot. The newest row starts open, and is usually not selected: it is selected only when it is also the viewer's step. When it isn't, the first tap on it closes it and the next one selects it.

## Phase 6: email settings and chat (medium, writes)

- **Email settings:** RPC `notify_allowed()`, table `notification_settings` (`enabled, timezone, send_hour, daily, weekly, weekly_day, digest_city_ids`; upsert on `user_id`) and `alert_rules` (`city_id, metric, condition, slot, min_value, max_value`; select, insert, delete). Rules: `notifications.js`. The app never reads or sends `unsub_id`.
- Values are converted to metric before saving. Anything but `true` from `notify_allowed` shows the website's "not available for your account yet" text.
- **Phone:** the timezone list offers only region names and UTC, because the server rejects some of Android's older zone names.
- **Chat:** `POST /functions/v1/chat` with `{ messages }`, the anon key as `apikey`, and the user's token, or the anon key when signed out. An empty list asks for the remaining count and uses no question. Rules: `chat.js` (30-second limit, 500 characters, last 10 turns, limit and busy messages). There is no AI key in the app.
- The 5 questions a day are shared with the website. Signed-out users can chat from Sign in, as on the website. Nothing is stored, and signing in or out clears the conversation. Replies show as plain text.
- **Demo:** neither is available.
- **Unknown outcomes:** a lost Save is compared with the stored row. A lost Add counts as done when the list has an equal alert whose id wasn't there before. A lost Delete counts as done when the alert is gone. Until that is known the app offers only "Try again", which checks and never sends. A chat question with a lost reply shows the website's "unavailable" message and isn't sent again; it may have used one of the day's questions.
- **Differences from the website:**
  - The database allows the same alert twice, so there is no duplicate message. The website has none either.
  - A decimal comma counts as a decimal point, because phone keyboards can offer only that one.
  - When a signed-in user's session can't be refreshed for lack of a connection, no question is sent. The website would send it as a visitor's.
  - Unsaved settings survive turning the phone, not Android closing the app. Leaving while they are being saved asks nothing; if saving then fails, they are in the form again.
  - A phone set to an older zone name (US/Pacific) gets the offered name for the same zone (America/Los Angeles). One without an offered name (GMT+05:00) gets UTC and a line that says so when no usable zone is saved; with one saved, that one stays selected and no line shows, where the website says it isn't the device's. The website lists whatever the browser reports.

## Backend, libraries and testing

- **Backend changes: none needed.** Browser origin rules (CORS) don't apply to a native app. Functions already have JWT checks off, and `chat` checks the user itself. RLS already allows each read and write above, including signing pictures of followed cities. The email redirect is the address the website already uses. If a phase turns out to need a migration, secret, function or dashboard change, it stops and asks the owner.
- **New libraries, `android/` only, phase 5:**
  - Coil 3 (Compose, with its Ktor network module): image loading, downsizing and caching, which are error-prone by hand.
  - `storage-kt` from the supabase-kt release already in use: signed URLs.
  - WebView and the date picker need no new library.
- **Same numbers:** each phase first extends `tests/fixtures/android-parity.json` with rows and the website's own output, then the web group "Android parity" and `ParityTest` both check it. It covers both units, three sources, missing values and ties, and:

| Phase | Fixture adds |
|---|---|
| 1 | Card lines, tiles, chart values and summaries; band edges, zero sunshine, no snow, inland city, polar day and night |
| 2 | Range checks, week and month averages, a compared city with gaps, twins by name, a gap of exactly 3°C |
| 3 | Story sentences, good-day counts and rules text, a game dealt from fixed random numbers |
| 4 | Search replies and the filtered results |
| 5 | Viewer steps, default picture, captions, marker position |
| 6 | Alert text, metric conversion and range limits |

- **Older Android:** 0013 ran only on Android 17. Each phase's UI tests also run on Android 8.0 (API 26, the minimum), and phase 5 adds Android 12. The Windy player may not run in the old WebView on an Android 8 emulator; there the fallback link is enough.
- **Keeping in step (recommendation):** a new web feature doesn't appear in the app by itself. Each new web spec gets one line, "Android: same / later / not needed", and "later" items are batched into an app phase now and then. Changed web rules are already caught by the shared fixture.

## Acceptance criteria

Every phase:
1. `./gradlew testDebugUnitTest lintDebug assembleDebug` exits 0, `tests/run.sh` prints `RESULT: PASS`, and both check that phase's fixture rows.
2. UI tests pass on Android 17 and API 26, and screenshots match the brief in light, dark and 320dp at 200% font.
3. The APK's only key is the anon key, it requests only `INTERNET`, and the branch changes no published website file, `supabase/` or workflow.
4. **Owner's phone check:** the phase's features work on the owner's phone and match the website. The result is recorded in `docs/qa/0029-android-parity.md` before the merge.

By phase:

5. **Phase 1:** in the live demo, one city's daylight, sunshine and air quality key numbers, facts, summaries and card lines (PM2.5 under "Show details") equal the website's at the same time. With one optional read failing [mocked], the rest of History still shows.
6. **Phase 2:** a custom range, a comparison and a large-gap day each work in the demo, and tapping the day opens and marks its table row, also on another page.
7. **Phase 3:** the story, good days and a full 10-card round work in the demo, and the activity and best score are still there after a restart.
8. **Phase 4 [mocked]:** add, remove, unit, sign-up, resend, reset request and change password send exactly the requests above. A double tap sends one, Remove asks first, and a timeout reloads the list before a retry.
9. **Phase 4 [mocked]:** reset and confirmation requests carry the website's redirect and no PKCE challenge, and a wrong current password leaves the user signed in.
10. **Phase 5:** in the demo, choosing a chart point, a table row or Older and Newer keeps picture, chart and table on the same date. At sign-out [fake data] the picture cache is empty.
11. **Phase 5:** no request goes to windy.com before "Live view" is tapped, the WebView has the settings above, and hiding it destroys it.
12. **Phase 6 [mocked]:** saving settings, adding an alert in °F and deleting it send the website's payloads, and Delete asks first. Chat sends one request per question and locks at the limit. Demo mode shows neither.

## Owner decision (2026-12-30)

All six phases and the design brief approved, in this order. Satellite pictures on city cards sit behind "Show details". New web specs carry one line, "Android: same / later / not needed".

The welcome page was approved the same day. Phase 1 is built on top of the unmerged 0013 branch, and the owner checks both on the phone together. Nothing merges to `main` before the owner confirms both checks. Later the same day the owner asked for phase 2 to start in parallel: its branch starts from phase 1's, takes in phase 1's last fixes, and merges only after phase 1 has. From phase 3, each phase starts from `main`. The owner then asked for phase 4 to start in parallel too: its branch starts from phase 3's, takes in phase 3's last fixes, and merges only after phase 3 has.
