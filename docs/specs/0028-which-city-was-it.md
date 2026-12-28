# 0028 Which city was it?

## Request

> "Build: Which city was it?" (GitHub issue #14, opened by the owner from the daily idea email, auto lane)
>
> Idea: "A small "Which city was it?" game in History. It shows one real past reading from your own record (date, Day or Night slot, temperature, wind, humidity, sky words, no city name) and you pick which of your followed cities it was. Each answer reveals the city with a link to that table row, then deals the next card; a streak and best score are kept in this browser (localStorage)."
>
> Why: "The app's record of a few cities becomes something you play with, and each round teaches how your cities really differ."
>
> How it fits: "Frontend only: a new IIFE file using readings already loaded for History through window.Wx. Follows the Source switch and the °C/°F setting, works in demo mode, needs 2 or more cities (otherwise a short note). No new data source, no Supabase change, no new library. Keyboard: arrow keys or 1-9 to answer; buttons wrap at 400px."
>
> Size: "Small: one card over data already on the page, about 10 checks (random pick from the chosen period, no repeat in a round, reveal and row link, streak and best, empty states, keyboard, 400px, demo)."

## Goal

A "Which city was it?" card in History shows one past reading from the chosen period and source, without the city name. The visitor guesses which followed city it came from, sees the answer with a link to that row, and builds a streak that this browser remembers.

## Scope

In:
- **How History holds readings today (checked 2026-12-28).** History loads only the city on show and, with Compare (spec 0018), one compare city. It uses `fetchRows(sb, cityId, from, to)` (`readings`, `COLS`, paged) when signed in, and `Wx.demo.history(cityId, from, to)` in demo mode. Both go into History's `cache`, keyed `cityId|from|to`. The game needs every followed city, so the other cities' readings are **not on the page yet**.
- **How the game gets them, using existing frontend paths only.** After the visitor presses Play, each followed city that isn't already in `cache` for the period on show is loaded:
  - signed in, with the same `fetchRows` query on `readings` that Compare already sends (RLS policy `readings_select_followed` already allows every followed city);
  - in demo mode, with the same `Wx.demo.history(cityId, from, to)` call that Compare already makes, stored with `storeDemo`.
  - Every city uses the main city's `range.from` to `range.to`. Replies go into the same `cache`, so a later Compare or History visit for that city and period sends no request again. The main city and a loaded compare city are never requested again.
- **Hooks in `history.js`** (small; History publishes nothing else new):
  - `Wx.historyCities()` returns the followed list (or the demo cities) as `[{ id, name }]`, where `name` is History's `shortName`. It returns `null` until the list has loaded or when its load failed.
  - `Wx.historyRowsFor(cityId)` resolves to `{ status: "ready", g }` (grouped like `shown.g`), `{ status: "failed" }` or `{ status: "gone" }` (demo 404). It uses the cache or loads as above, with Compare's 20 s timeout.
  - `Wx.historyOpenDay(cityId, date)`. For the city on show, it does what `Wx.historyShowDay(date)` does. For another city, it opens `#history/<cityId>/<period>/<source>` (same period and source, no compare). Once that view is ready, it shows the date the same way, if the date is in the table.
  - The game reads values with `Wx.historyValue` (same Average rule as the table) and re-renders on the `wx-history-render` event (spec 0025).
- **Card** in `index.html`: `section.chart-card#history-guess-card`, the last card in `.history-charts`, after `#history-sun-card` (Sunshine, spec 0027, which follows Daylight). It has `h3#history-guess-title` "Which city was it?" and holds:
  - the reading (`#history-guess-reading`);
  - the answer group (`div#history-guess-answers`, `role="group"`, `aria-label` "Which city was it?");
  - the reveal (`p#history-guess-result`, `aria-live="polite"`);
  - the score line (`p#history-guess-score`);
  - the left-out note (`p.hint#history-guess-left`, hidden by default);
  - `p.chart-empty#history-guess-empty` (hidden by default).
- **Code:** a new IIFE file `guess.js`, loaded with a local `<script>` tag after `goodday.js`. The tag carries the same `?v=` cache-buster as the other local tags. The file shares only through `window.Wx`. Styles go in `style.css`. Tests go in a "Which city" group in `tests/tests.js`.

Out:
- Any Supabase change: no migration, Edge Function change, deploy, secret or RLS change. No new library, CDN script or external URL.
- Air quality, sea, UV, pollen, feels-like or pictures on the card, and hints or difficulty levels.
- A score saved to the account, or shared between browsers. A leaderboard.
- Changes to the other cards, the table, Your cities, Landing, notifications, chat and the Android app.

## Behavior

**Before play**
- The card shows "Guess which of your cities a past reading came from." and a Play button (`#history-guess-play`). **Nothing is requested until Play is pressed.**
- With fewer than 2 followed cities, the card shows only "Follow at least 2 cities to play." and no Play button.
- The card is hidden while the followed list is loading or has failed (`Wx.historyCities()` is `null`). It is also hidden whenever `#history-content` is hidden (loading, error, empty period, city gone).

**Loading**
- After Play, the card reads "Loading your cities' readings…" and the Play button is disabled. Cities load in parallel.
- A city is **left out of the round** in either of these cases:
  - **Couldn't load:** its load fails, times out, or comes back `gone` in demo mode.
  - **No readings:** it loaded but has **zero cards** for the period and source (see *Cards and rounds*).
- A left-out city gets no answer button, so there are no free wrong options. `#history-guess-left` lists each one, for example "Left out: Lisbon (couldn't load), Rome (no readings)."
- **Cities in the round** are the followed cities that loaded and have at least one card. When fewer than 2 remain, `#history-guess-empty` shows "Needs readings from at least 2 of your cities in this period." Pressing Play again retries only the cities that couldn't load.

**Cards and rounds**
- A **card** is one city, date and slot where the chosen source (by `Wx.historyValue`) has a non-null temperature. Wind, humidity and sky may be missing and then show "–".
- A card shows:
  - the date, as `Wx.fmt.day`, with the year added when the period spans two calendar years, as in spec 0025;
  - the slot: "Day (12pm)" or "Night (12am)";
  - `Wx.fmt.temp`, `Wx.fmt.wind`, `Wx.fmt.pct` humidity and `Wx.condition` sky words.
  - It never shows the city name, its country or its time zone.
- **Rounds:**
  - A round has 10 cards, or fewer if the cities in the round have fewer cards between them.
  - Cards are picked at random (`Math.random`) from the cards of all cities in the round.
  - **No card repeats within a round.** A card may come up again in a later round (after "Play again" or a new deal).
- **Answer buttons** list the cities in the round, in followed-list order. Each one is numbered: "1 Oslo", "2 Lisbon" and so on, with "0" for a 10th city. The buttons wrap onto more lines and never scroll sideways.
- **Answering:**
  - The buttons become disabled.
  - The correct button gets a check mark and the text "(right answer)". A wrong pick gets a cross and "(your pick)". So the result never relies on colour alone.
  - `#history-guess-result` reads "Right, it was Lisbon." or "Not quite, it was Lisbon."
  - Next to it, a link "Show Oct 3 in Lisbon's table" calls `Wx.historyOpenDay(cityId, date)`.
  - A Next button (`#history-guess-next`) takes focus. It reads "See score" after the last card.
- **End of round:** the card reads "Round over: 7 of 10 right." and shows a "Play again" button, which takes focus. Play again deals a new round from the same loaded data, with no request.
- **Score line:** "Card 3 of 10 · Streak 4 · Best 9".

**Streak and best**
- A right answer adds 1 to the streak. A wrong answer sets it to 0. Best is the highest streak so far.
- Both are kept with `Wx.save("guess", { streak, best })`, which is `localStorage` key `wx-guess`. They are shared by every account and demo mode in this browser.
- A stored value that is missing or not two whole numbers ≥ 0 counts as `{ streak: 0, best: 0 }`. With blocked storage, the game still works and keeps the score in memory only.
- Leaving a card unanswered (a source, period or city change, leaving History, or following the row link) doesn't change the streak.

**Source, unit and period**
- **Source switch:** the round is dealt again from memory with the new source, starting at card 1, with no request. Cities in the round are worked out again, because a city may have cards under one source and none under another.
- **°C/°F:** the card on show stays the same card, and only its temperature and wind units change (km/h for °C, mph for °F, as `Wx.fmt`). No request is made.
- **Period or city change:** the game goes back to "Before play". The next Play loads only the cities not cached for the new period.

**Row link**
- For the city on show, the link turns the table to that date's page, highlights the row and focuses its date cell (as spec 0021 does). The hash and the game stay as they are.
- For another city, the link opens that city's History with the same period and source, highlights the row once it loads, and focuses its date cell. Browser Back returns. The round ends, the streak is kept, and the game there starts at "Before play".

**Keyboard**
- The answer group is a single Tab stop with a roving `tabindex`. Left/Up and Right/Down move between buttons, wrapping at the ends. Enter or Space answers.
- While focus is inside the card and the card is unanswered, keys 1–9 (and 0 for a 10th city) answer with that button.
- Number keys are ignored in these cases:
  - Ctrl, Alt or Meta is held;
  - focus is in an `input`, `select` or `textarea`;
  - focus is anywhere outside the card.
- Tab order in the card: Play (or the answer group), then the row link, then Next. Every stop has a visible focus ring.

**Phone, dark mode, network**
- **About 400px:** the card is full width, buttons wrap, and every button is at least 44 px tall. There is no sideways scroll.
- **Dark mode:**
  - The card uses `.chart-card` as it is: `background: var(--surface)` and `border: 1px solid var(--card-line)`.
  - The reading and result text use `var(--text)`. The score line and left-out note use `var(--muted)`.
  - The answer buttons are `.btn-secondary`: `color: var(--accent)` and `border-color: var(--accent)`.
  - The right and wrong marks use `var(--ok)` and `var(--danger)`, besides their text.
  - These are all existing tokens with both dark overrides (`@media (prefers-color-scheme: dark)` and `:root[data-theme="dark"]`). No new token is added.
- **Network:** a slow city shows the loading line until its reply or the 20 s timeout. An empty reply means that city has no cards and is left out as "no readings". The card doesn't use Chart.js, so it still works when the charts are unavailable.

## Acceptance criteria

1. **Regression and no extras:**
   - `tests/run.sh` prints `RESULT: PASS`.
   - `index.html` adds only one local `<script src="guess.js?v=…">` (same cache-buster style as the other local tags), after `goodday.js`, and no external URL.
   - Nothing under `supabase/` changes.
   - Opening History (signed in or demo) makes the same requests as before this spec.
2. **Requests on Play** (counted by a spy on the mocked Supabase client's `from("readings")` calls, and on `Wx.demo.history` in demo mode):
   - Signed in with 3 followed cities, Oslo on show and Lisbon as the compare city, both loaded: pressing Play gives exactly one `from("readings")` call chain, filtered by `city_id` = the third city and the same range. There is none for Oslo or Lisbon.
   - Pressing Play again later gives none.
   - In demo mode, the same case calls `Wx.demo.history` once, for the third city only.
3. **Too few cities and left-out cities:**
   - With 1 followed city, the card reads "Follow at least 2 cities to play." and has no Play button.
   - With 3 cities where Rome has no cards for the chosen source: Rome has no answer button, and the note reads "Left out: Rome (no readings)."
   - With 2 cities where one has no cards, the card shows "Needs readings from at least 2 of your cities in this period."
4. **Failed city:** with 3 cities where Lisbon's query fails, the round uses the other two (2 answer buttons) and shows "Left out: Lisbon (couldn't load)." Pressing Play again retries only Lisbon.
5. **Card content:**
   - A card shows the date, "Day (12pm)" or "Night (12am)", the temperature, wind, humidity and sky words, and contains no followed city's name.
   - A reading with a null wind shows "–" for wind.
   - A date-slot whose chosen-source temperature is null is never dealt.
6. **Rounds:**
   - With `Math.random` stubbed and 4 cities × 30 dates loaded, a round deals 10 cards with 10 distinct city-date-slot triples.
   - With only 6 possible cards, the round has 6 distinct cards and then reads "Round over: n of 6 right."
   - Play again deals a new round, which may include cards from the previous one, with no request.
7. **Answer, reveal and row link:**
   - Picking the right city shows "Right, it was <City>." and the button gets the check mark and "(right answer)".
   - Picking a wrong one shows "Not quite, it was <City>.", with "(your pick)" on the chosen button and "(right answer)" on the correct one.
   - All answer buttons are disabled, and focus is on Next.
   - When the card's city is the one on show, "Show <date> in <City>'s table" turns the table to the date's page, highlights its row and focuses its date cell, with the hash unchanged.
   - For another city, the hash becomes `#history/<thatId>/<period>/<source>`.
8. **Streak and best:**
   - From `wx-guess` = `{ streak: 2, best: 5 }`: a right answer stores `{ streak: 3, best: 5 }`, and a wrong one then stores `{ streak: 0, best: 5 }`.
   - From `{ streak: 5, best: 5 }`, a right answer stores `{ streak: 6, best: 6 }`.
   - A stored `"abc"` reads as Streak 0 · Best 0.
   - The score line shows "Card <i> of <n> · Streak <s> · Best <b>".
9. **Source and unit:**
   - Switching the source deals a new round at card 1, with no request, and the streak unchanged.
   - Switching to °F keeps the same card (same date and slot) and shows °F and mph, with no request.
   - A card under Average shows the mean of both sources' temperature.
10. **Keyboard:**
    - Tab reaches the answer group once. Right moves focus to the next button and wraps from the last to the first.
    - Pressing "2" while focus is in the card answers with the 2nd city.
    - "2" with Ctrl, Alt or Meta held, or with focus in the table or the period `select`, does nothing to the game.
    - Enter on Next deals the next card, and focus moves to the answer group.
11. **Phone:** at 400px with 10 cities, `document.documentElement.scrollWidth` is at most the viewport width, and each answer button is at least 44 px tall.
12. **Dark mode and states:**
    - With `data-theme="dark"` on `<html>`, these computed values equal the computed dark value of the token:
      - `#history-guess-card`: `background-color` = `--surface`, `border-color` = `--card-line`;
      - `#history-guess-reading`: `color` = `--text`;
      - `#history-guess-score`: `color` = `--muted`;
      - an answer button: `color` and `border-color` = `--accent`.
    - The card is hidden while History loads, on a readings error, in the empty state and when the followed list failed.
    - With `window.Chart` undefined, the game still plays.

## Stop conditions

No backend change is needed, so the auto lane can continue to stage 2. The game uses only:
- the `readings` query the browser already sends for Compare, under the existing RLS;
- the existing `demo` function `?city=&from=&to=` call.

The issue says "readings already loaded for History", but History loads only one or two cities. So the game **adds browser requests** of those existing kinds for the other followed cities, only after Play:
- up to 9 more cities, and 2 pages each for a 12-month period;
- in demo mode, each call also signs that city's picture URLs on the server, as Compare does.

The owner accepted this (see *Owner decisions*, item 1). If the developer finds that a needed field or city can't be read this way, they stop and report it, and don't change anything under `supabase/`.

## Open questions

None. All five were resolved under the auto lane (see *Owner decisions*).

## Owner decisions (auto lane, issue #14)

The owner opened GitHub issue #14, "Build: Which city was it?", from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The five open questions were decided as the spec recommended:
1. **Loading the other cities:** every followed city's readings for the period load when Play is pressed, using History's existing query or the demo call and reusing its cache. Nothing is loaded before Play.
2. **Round length and dealing:** 10 cards per round, with a Next button rather than dealing the next card automatically.
3. **Whose score:** one streak and best per browser (`wx-guess`), shared by every account and demo mode. No user id is stored.
4. **Card position:** the last card in the charts column, after Daylight (now after Sunshine, spec 0027, which follows Daylight).
5. **Row link to another city:** following it opens that city's History and ends the round. The streak is kept.
