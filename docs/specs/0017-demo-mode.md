# 0017 Demo mode

Status: Approved (owner, 2026-12-07)

## Request

> "add button Demo to the main page. i need it to allow user get some feel of dashboards and views in the account before he even creates the account. Currently all those views aren't available until you register. To make it easy, just show data and cities from my treefinderer account as Demo. Settings shouldn't be available in demo view to make sure nobody is changing my settings."

## Goal

A signed-out visitor can press "Demo" on the Landing page and browse Your cities and History for the owner's cities, read-only, before creating an account. Nothing the visitor does in the demo can change the owner's account.

## Scope

In:
- **Security model: hiding Settings is not the protection.** Any login shipped in the page could be used outside the UI to change the owner's data. So:
  - **No shared login, and no demo credentials anywhere in the frontend.** The demo never signs in to Supabase Auth.
  - **A new read-only Edge Function `supabase/functions/demo/`** (`index.ts` wiring, `logic.ts` pure and injectable, `logic_test.ts` Deno tests, like `chat` and `webcams`). It uses the service role server-side and has **no write path at all**: no insert, update, delete, upsert, RPC that writes, or Storage upload. It accepts only `GET` (and `OPTIONS` for CORS). Anything else gets 405.
  - **The demo user's id** lives only in the Supabase secret `DEMO_USER_ID`. It never appears in the repo or in any response.
  - **The response never includes** the owner's email, profile (unit), notification settings, alert rules, notification log, `user_cities.added_at`, any user id, or any `raw` jsonb column. Only allow-listed columns are selected; the function never uses `select *`.
  - JWT verification off (anonymous access). No migration and no new table.
- **Two read endpoints** on the one function:
  - `GET /functions/v1/demo` (summary): the demo account's followed cities, in their followed order (at most 10), each with `id, name, admin1, country, lat, lon, timezone`, the `webcam_*` display fields the card already uses (`webcam_status, webcam_title, webcam_page_url, webcam_player_url`), its latest readings (the `latest_readings` columns), its latest air quality with UV and pollen (the `latest_air_quality` columns, without `raw`), and its latest satellite picture as a signed URL.
  - `GET /functions/v1/demo?city=<id>&from=YYYY-MM-DD&to=YYYY-MM-DD` (history): for one city that the demo account follows, the period's readings (both sources), air quality rows and satellite pictures with signed URLs. A city the demo account doesn't follow gets 404 with no detail. A bad date, `from > to` or a span over 366 days (History's `MAX_DAYS`) gets 400.
- **Size and caching:**
  - Readings, air and picture queries page like History (`PAGE_SIZE` 1000, `MAX_PAGES` 10), so a reply is bounded by 10 cities (summary) or 366 days for one city (history).
  - Replies carry `Cache-Control: public, max-age=600` and the function keeps an in-memory cache per instance for 10 minutes, keyed by endpoint, city and period. Data changes only twice a day.
  - Signed picture URLs last 2 hours, longer than any cache, so a cached reply never hands out an expired URL.
  - **Abuse protection, recommended: the cache and caps only, no per-IP limit.** The endpoint is read-only and capped, and a per-IP counter like `chat_usage` would add a database write per request, the very thing this function avoids. Supabase does not promise a CDN in front of Edge Functions, so the in-memory cache, not a CDN, is what absorbs repeats. If abuse ever shows, the owner can undeploy the function and the Demo button degrades as below (see Open questions).
- **Frontend:**
  - A new IIFE file `demo.js`, loaded after `common.js` (and after `auth.js`, `cities.js`, `history.js`), that fetches both endpoints the way `chat.js` calls `chat` (plain `fetch` with the `apikey` header, a timeout) and exposes the demo state on `window.Wx` (for example `Wx.demo.active` and its data). `cities.js` and `history.js` read from it instead of Supabase while demo mode is on, and render with their existing code.
  - Markup in `index.html`, styles in `style.css`.
- **Design brief (stage 1b):** `docs/design/0017-demo-mode.md`, covering the Demo button's place in the hero, the demo banner, and the unit toggle in the banner. No new SVG.
- **Docs:** `supabase/README.md` gets a "Spec 0017: demo" owner checklist matching "Backend steps for the owner". On owner approval, CLAUDE.md Architecture gets: "**Demo (spec 0017):** a read-only `demo` Edge Function (service role, JWT off, GET only) returns the account named by the `DEMO_USER_ID` secret's cities, readings, air quality and signed picture URLs, never any user id or personal data. The browser has no demo login."
- **Tests:** Deno tests in `demo/logic_test.ts` with injected data access; frontend checks in `tests/tests.js` with the demo endpoint mocked. No test calls the live function.

Out:
- Demo data for anyone other than the owner's account, or a choice of demo accounts.
- The chat assistant in demo mode (hidden, see Behavior).
- Any change to the owner's data from the demo, including the unit preference.
- Live webcam lookups: the demo shows the stored webcam player only; it never calls the `webcams` function or Windy's API.
- Showing the demo to signed-in users (they have their own data).
- Landing screenshots (0014) and the Android app (0013).

## Behavior

**Entering**
- The Landing hero gains a "Demo" button next to "Get started" and "Sign in" in the signed-out actions (`.when-out`), so signed-in users don't see it. It is a real `<button>`, reachable with Tab and activated with Enter or Space.
- Pressing it shows "Loading the demo…" on the button (disabled while it runs) and requests the summary. On success, the Your cities screen opens in demo mode and focus moves to its heading.
- **Recommendation: the button is always shown, and a failure shows a friendly message.** Checking the function on every Landing visit would cost an invocation per visitor. When the request fails, times out (the app's usual timeout), returns non-2xx (including 404 before the function is deployed) or returns no cities, the visitor stays on Landing, the button is enabled again, and a polite live message below the hero actions reads "The demo isn't available right now. Please try again later." No uncaught error is logged.

**In demo mode**
- **Banner** at the top of Your cities and History, in a landmark with a heading or `role="region"` and a label: "Demo — sign up to track your own cities", with a "Sign up" button (opens the Sign up screen), an "Exit demo" button (returns to Landing), and a °C/°F toggle.
- **Header:** no account email, Settings or Sign out. The header "Sign in" button shows.
- **Your cities:** the owner's cities as cards with latest readings, air quality, UV and pollen, satellite picture and the stored webcam player, as today. Hidden: the city search and add form, the "x of 10" limit text, every Remove button, and any empty-state prompt to add a city. The "History" button on each card works.
- **History:** table, temperature chart, satellite picture viewer, air quality chart, UV and pollen chart, averages, stats tiles, period select (including Custom range up to 366 days), source radios and paging all work, using the history endpoint. Each city and period reply is cached in memory for the demo session, like History's cache; failures are not cached. "Back to cities" returns to the demo list.
- **Hidden or disabled in demo:** Settings (screen and button), unit saving to `profiles`, notifications and alert rules, add and remove city, and the chat launcher and panel. **Recommendation for chat: hidden**, so demo visitors can't run down the shared free Workers AI quota; it returns when the visitor leaves demo.
- **°C/°F:** the banner toggle switches `Wx.unit` for the demo only, in memory. It is never sent anywhere. It starts at °C and resets to °C on exit.
- **Nothing in the demo calls Supabase with the anon client for data**, and nothing writes: the only network calls are the two `demo` endpoints, the signed picture URLs and the Windy player embed.

**Leaving**
- "Exit demo" returns to Landing with focus on its heading and clears all demo data from memory.
- "Sign up" in the banner and the header "Sign in" leave demo mode first, then open their screen. Signing in or up shows the user's own cities, never the demo's.
- A reload while in demo returns to Landing (demo state is in memory only, see Open questions). A `#history/...` hash with no session and no demo behaves as today.

**Errors inside the demo**
- A failed history request shows History's existing "Couldn't load the history…" message with Try again. A city id the function rejects (404) shows the existing "This city is no longer in your list." message.
- A signed picture URL that fails to load shows the existing "Picture unavailable" state.
- **Empty or slow replies:** a demo city with no readings yet shows the existing "No readings yet" card text; History shows its existing empty message. Partial data (no air rows for a period) follows 0015 and 0016 as for a signed-in user.

**Phone, keyboard, dark mode**
- **About 400px:** the hero actions wrap (three controls), the banner wraps with its buttons below the text, and no screen scrolls sideways.
- **Keyboard only:** the Demo, Sign up, Exit demo and unit controls are reachable in a logical order and show the focus ring. Hidden controls are removed from the tab order (`hidden`, not just faded).
- **Dark mode:** the banner uses existing CSS tokens (or new ones with both overrides).

## Backend steps for the owner

The frontend works before step 3 (the Demo button shows its "not available" message).
1. **Find your user id:** Authentication → Users → your treefinderer account → copy the UID.
2. **Add the secret** `DEMO_USER_ID` with that UID: Edge Functions → Secrets.
3. **Deploy the function** `demo` from the dashboard (Edge Functions → Deploy a new function → name `demo`), pasting `supabase/functions/demo/index.ts` and `logic.ts`, leaving out `logic_test.ts`. Turn **JWT verification off**.
4. **Check it** (replace `<ref>` and `<anon>`):
   - `curl -s -H "apikey: <anon>" https://<ref>.supabase.co/functions/v1/demo` lists your cities, and the reply contains no email, no `user_id`, no `raw` and no UID (search the output for your UID; there must be no match).
   - The same with `?city=999999999&from=2026-11-01&to=2026-11-30` returns 404.
   - `curl -s -X POST ...` to the same URL returns 405.
5. **Migration, cron:** none.

## Acceptance criteria

1. **No credentials or ids in the frontend:** no file outside `supabase/` contains the owner's UID, a password, or the service-role key, and `demo.js` never calls `auth.signIn*`.
2. **Read-only function (Deno, injected deps):** `logic.ts` exposes no write dependency; `GET` succeeds, and `POST`, `PUT`, `PATCH` and `DELETE` return 405 without touching the data deps.
3. **Allow-listed output (Deno):** given fixture rows that include `user_id`, `added_at`, `raw`, an email and profile and notification fields, the summary and history replies contain none of these keys or values, and contain the demo cities in followed order.
4. **History endpoint limits (Deno):** a city the demo user doesn't follow gives 404; a bad date, `from > to`, or a span over 366 days gives 400; a valid request returns readings, air rows and pictures with signed URLs for that period only.
5. **Caching (Deno):** two identical requests within 10 minutes call the data deps once, and every 200 reply has `Cache-Control: public, max-age=600`.
6. **Demo button:** on Landing while signed out, a "Demo" button is in the hero actions and reachable by Tab; it is absent while signed in.
7. **Entering (mocked):** pressing Demo with a mocked summary of two cities shows Your cities with both cards, the banner text "Demo — sign up to track your own cities", a Sign up button and an Exit demo button, and focus on the Your cities heading.
8. **Read-only UI (mocked):** in demo mode the city search and add form, every Remove button, the Settings button, the account email, the Sign out button and the chat launcher are hidden, and no request goes to Supabase tables, RPCs or other functions.
9. **History in demo (mocked):** opening History for a demo city renders the table, temperature chart and air quality chart from the mocked history endpoint, and changing the period makes one new history request.
10. **Unit:** the banner °C/°F toggle changes card and History temperatures, sends no request, and the unit is back to °C after Exit demo.
11. **Leaving:** Exit demo shows Landing; Sign up in the banner shows the Sign up screen with demo mode off; a mocked sign-in afterwards shows the user's own cities, not the demo's.
12. **Unavailable and phone:** with the summary mocked to fail (network error, and separately 404), the visitor stays on Landing and sees "The demo isn't available right now. Please try again later." with no uncaught error. At 400px, Landing and the demo screens have no horizontal scroll. `tests/run.sh` prints `RESULT: PASS`.

## Open questions

1. **Abuse protection.** Is the in-memory cache plus caps enough, or do you want a per-IP daily limit like `chat_usage` (needs a migration and a write per request)? Recommendation: cache and caps only; revisit if invocation counts climb.
2. **Reload during demo.** Should a reload keep the visitor in demo (for example a `#demo` hash), or return to Landing? Recommendation: return to Landing for now; it keeps routing unchanged.
3. **Your city list is public.** The demo shows your followed city names and coordinates to anyone. Are you happy with that, or would you rather follow a separate set through a dedicated demo account? Recommendation: a dedicated demo account (its UID in `DEMO_USER_ID`), so your own list stays private and you can change it freely; no code difference.
4. **Webcams in demo.** Show the stored Windy player on demo cards? Recommendation: yes; it costs no Windy API call.

## Owner decisions (2026-12-07)

The owner said "yes, approve with my account and build it":
1. Abuse protection: the cache and caps only, with no per-IP limit.
2. A reload returns to Landing.
3. **The owner's own account.** `DEMO_USER_ID` is the owner's user id, so the demo always shows the owner's current cities and live data, not a snapshot. A city the owner adds or removes appears in the demo within the cache time. The owner accepts that the city names are public.
4. Webcams are shown.
