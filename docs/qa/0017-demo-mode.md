# QA 0017 Demo mode

Date: 2026-12-07. Commit tested: 6167893 plus the added checks. Result: `RESULT: PASS 1324/1324`. Verdict: PASS.

Group "Demo mode (0017)" in `tests/tests.js`, demo endpoint mocked, Supabase client spied.

| Criterion | Result |
|---|---|
| 1 No UID, password, service key; demo.js has no auth or Supabase client calls | PASS |
| 6 Demo button in hero, Tab stop, absent when signed in | PASS |
| 7 Entering: cards, banner, buttons, focus, GET with anon key only | PASS |
| 8 Read-only: search, Remove, Settings, email, Sign out, chat hidden in DOM and out of the tab order; zero Supabase calls (no insert/update/delete/upsert/rpc/auth); only demo URLs fetched | PASS |
| 9 History: table, charts, one request per new period, cached periods reused; 404 shows "no longer in your list"; failure shows Try again and is not cached | PASS |
| 10 Unit toggle changes temps, no request, stored unit radios untouched, back to C on exit | PASS |
| 11 Exit, banner Sign up, header Sign in leave demo; later mocked sign-in shows own cities only | PASS |
| 12 Network error, 404, 503, no cities: stays on Landing with the friendly message, no console error; no sideways scroll at 400px on Landing, Your cities, History; Demo shares the first hero line | PASS |

Manual (not testable here): criteria 2 to 5 (Deno `logic_test.ts`: GET only, allow-listed output, 404/400 limits, 10-minute cache and `Cache-Control`), and the owner's curl checks against the deployed function (no UID/email/`raw` in output, 404 for a foreign city, 405 for POST). Dark-mode look of the banner not checked.

Findings: none.
