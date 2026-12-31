# 0030 Postcard from a past day

## Request

> "Build: Postcard from a past day" (GitHub issue #15, opened by the owner from the daily idea email, auto lane)
>
> Idea: "In History, a "Make a postcard" button on any table row or satellite picture turns that day into a postcard: the NASA satellite picture of the city saved that day, the city and date, Day and Night temperatures, sky words, wind, and an optional short line the user types ("Our first walk by the fjord"). It can be downloaded as a PNG or shared through the phone's share sheet. A keepsake made from the user's own record."
>
> Why: "People like to remember what a meaningful day looked like (birthdays, trips, first snow), and the app already holds a view from space of each followed city for each reading."
>
> How it fits: "Frontend only: a new IIFE file that draws the card on a canvas from the readings and signed satellite picture URLs History already loads (crossOrigin anonymous; check that Storage sends CORS headers). Download through canvas.toBlob, sharing through navigator.share with a file where the browser supports it, else download only. The typed line is never saved. Follows the Source and units switches, works in demo mode, by keyboard and at 400px. No new data source, library or Supabase change."
>
> Size: "Small to medium: one card renderer and one dialog, data already loaded."

## Goal

In History, the visitor can turn the day selected in the Satellite pictures viewer into a postcard image. The postcard shows that day's satellite picture, the city, the date, the Day and Night weather and an optional line they type. They can download it as a PNG or, where the browser allows it, share it through the phone's share sheet.

## Scope

In:
- **What History already holds (checked 2026-12-31).** Everything the card needs is already in `history.js` memory for the period on show. No new request is needed, apart from loading the picture's image again (see *Picture*).
  - Readings: `shown.g.by[date][source][slot]`, read with `value(rec, slot, field, source)`, which is `Wx.historyValue`.
  - Pictures: `shown.g.pic[date][slot]` rows (`local_date, slot, layer, bbox, storage_path`). Their signed URLs are in `pics.urls[storage_path]`, valid for 1 hour and refreshed after 50 min (`PIC_MAX_AGE_MS`). In demo mode, `storeDemo` keeps the demo reply's signed `https://` URLs under `demo:<date>/<slot>` paths.
  - The viewer's selection: `sel = { date, slot }`. A click on a table row's Day or Night cells sets it, and so do the chart and **Older**/**Newer**.
  - `Wx.historyView()` exposes `g` and the city, but **not** the signed URLs or `sel`.
- **One small hook in `history.js`:** `Wx.historyPostcard()`. It returns `null` when `Wx.historyView()` is `null` or nothing is selected. Otherwise it returns:
  - `{ city: { id, name, place }, date, slot, source, day, night, picture }`. `name` is `shortName(city)` and `place` is History's `place(city)`.
  - `day` and `night` are each `{ temperature_c, wind_speed_ms, weather_code }`, taken from `value(...)` for the route's source. Any of them may be `null`.
  - `picture` is `{ url, row }` for the selected slot's picture, or else the same date's other slot, or `null`. `url` is `null` when the row exists but has no signed URL, or when `pics.failed`.
  - History publishes nothing else new.
- **Button:** `button.btn-secondary#history-postcard` "Make a postcard". It sits in `#history-pic-card`, under `.pic-nav`, and acts on the viewer's selected date. Clicking any row's Day or Night cells already selects that date, so every row can become a postcard (Owner decision 1).
- **Dialog** in `index.html`: a native `<dialog id="postcard-dialog" aria-labelledby="postcard-title">`, opened with `showModal()`. It holds:
  - `h2#postcard-title` "Postcard";
  - the preview `canvas#postcard-canvas width="1200" height="1600"`, styled `max-width: 100%; height: auto`, with `role="img"` and an `aria-label` that holds all the card's text;
  - `label` "Your line (optional)" for `input#postcard-line` (`type="text"`, `maxlength="80"`, `autocomplete="off"`), plus a counter `#postcard-count` ("0 / 80");
  - `p#postcard-note` (`aria-live="polite"`), for a missing picture or a sharing problem;
  - the buttons `#postcard-download` "Download PNG", `#postcard-share` "Share…" (hidden unless supported) and `#postcard-close` "Close".
- **`<dialog>` is new to the codebase.** Real Esc closes it through the browser's native dialog behaviour, which fires `cancel` and then `close`.
  - `postcard.js` returns focus to `#history-postcard` and clears the line in the dialog's `close` handler. Every way of closing then behaves the same: Esc, the Close button, or `close()`.
  - In the headless Chrome harness, a dispatched Escape keydown doesn't close a native dialog, and a synthetic Tab doesn't move focus. So the tests dispatch a `cancel` event or call `close()`, and they check Tab order from the DOM (see criterion 11).
- **Code:** a new IIFE file `postcard.js`, loaded with a local `<script>` tag after `guess.js`, with the same `?v=` cache-buster as the other local tags. It shares only through `window.Wx`. For tests it exposes `Wx.postcard.lines(data, unit)`, which returns the card's text lines, and `Wx.postcard.fileName(data)`. Styles go in `style.css`, and tests in a "Postcard" group in `tests/tests.js`.
- **Design brief (stage 1b):** `docs/design/0030-postcard-from-a-past-day.md` covers the card layout, type sizes, the fallback panel and the dialog. It adds no new SVG unless the designer needs a fallback glyph. The existing `.pic-empty-glyph` look is preferred.

Out:
- **Any Supabase change:** no migration, Storage or bucket CORS setting, Edge Function, deploy, secret or RLS change. If signed Storage URLs turn out not to send CORS headers, fixing that would be a Supabase change, so it is out (see *Stop conditions*).
- Any new library (no html2canvas or similar), CDN script or external URL. Server-side rendering.
- Saving the typed line or the postcard anywhere: account, `localStorage`, `sessionStorage`, URL hash or any request. Also a gallery of past postcards.
- A postcard button in every table row, postcards on Your cities or Landing, multi-day postcards, choosing the picture slot by hand, printing, and the Android app.
- Air quality, sea, UV, pollen, sunshine or rain totals on the card.

## Behavior

**Opening**
- `#history-postcard` is shown whenever `#history-pic-card` shows. It is disabled when `Wx.historyPostcard()` is `null`.
- It is also disabled while a postcard is drawing or the dialog is open, so a second press does nothing.
- Pressing it opens the dialog for the viewer's date at that moment, and focus moves to `#postcard-line`. While drawing, `#postcard-note` reads "Making your postcard…" and Download and Share are disabled.
- The dialog is modal, so Source, °C/°F and the viewer can't change while it is open. Reopening after a change uses the new values.

**The card** (a PNG, 1200 × 1600 px; the preview scales it down with CSS)
- Top: the satellite picture, square, with the city marker placed with `Wx.pic.spot(row.bbox, city)` when it can be worked out, and left out otherwise.
- Below it, from `Wx.postcard.lines`:
  - the city's `place`, for example "Oslo, Oslo, Norway";
  - the date with weekday and year, for example "Wednesday, Dec 3, 2025";
  - "Day (12pm)" followed by temperature, sky words and wind, for example "14°C · Partly cloudy · Wind 12 km/h". Then the same for "Night (12am)". Values use `Wx.fmt.temp`, `Wx.condition` and `Wx.fmt.wind` in the current unit (km/h for °C, mph for °F);
  - the typed line, if any, wrapped to at most 2 lines;
  - a small footer: "Weather Insights", the source credit ("Weather: Open-Meteo", "Weather: MET Norway", or "Weather: Open-Meteo and MET Norway" for Average) and, only when the picture is drawn, `Wx.pic.CREDIT` ("Imagery: NASA GIBS / EOSDIS").
- **Source and units:** values follow the Source switch with the table's Average rule (the mean of both sources' values, and Open-Meteo's sky words first). The source name is part of the credit.
- **Missing readings:** a missing value shows "–", as the table does. When a slot has no temperature for the chosen source, its line reads "Day (12pm) · –". A date with a picture but no readings still makes a card, with both lines showing "–". The card is never refused for missing values.
- **Fonts:** drawing waits for `document.fonts.ready` and uses the page's own font stack, so a slow or blocked Google Fonts load falls back to the stack.
- **Colours:** read with `getComputedStyle` at draw time from new tokens `--postcard-paper`, `--postcard-ink` and `--postcard-muted`, defined on `:root` and in both dark blocks. A dark-mode visitor gets a dark card (Owner decision 3).
- **Memory:** one canvas is reused, about 7.7 MB (1200 × 1600 × 4 bytes) while the dialog is open. This is fine on phones and needs no change.

**Picture**
- The image is loaded into a new `Image` with `crossOrigin = "anonymous"` from `picture.url`, with a 10 s timeout. The viewer's own `<img>` is not reused.
- After `drawImage`, the code checks the canvas with `getImageData(0, 0, 1, 1)` inside `try`.
- **Fallback card:** the card is redrawn without the picture in any of these cases:
  - `picture` is `null`, or its `url` is `null`;
  - the image errors or times out (including a signed URL that expired);
  - the check throws (a tainted canvas when CORS headers are missing).
- The fallback card is the same size, with a plain `--postcard-muted` panel and glyph in place of the picture, and no NASA credit.
- `#postcard-note` reads "No satellite picture for this day, so the postcard has none." when there was no picture, and "The satellite picture couldn't be added." when it failed.
- Download and Share still work. A failure never shows an uncaught error.

**Your line**
- It is optional, at most 80 characters (`maxlength`). Pasted longer text is cut to 80. Line breaks and control characters are removed and the text is trimmed. An empty line adds nothing to the card.
- The counter updates as the visitor types, and the card redraws (debounced, about 150 ms) without loading the picture again.
- It is drawn with `fillText`, never as HTML. It is cleared when the dialog closes and is **never saved or sent**.

**Download and share**
- **Download PNG:** `canvas.toBlob(cb, "image/png")`, then a temporary `a[download]` with an object URL, which is revoked afterwards.
  - The file name is `postcard-<city>-<YYYY-MM-DD>.png`, for example `postcard-oslo-2025-12-03.png`.
  - `<city>` is the short name, lower-cased with accents removed. Anything that isn't a letter or digit becomes `-`, and an empty result becomes `city`.
- **Share…** stays hidden until the first draw has produced a PNG blob, because `canShare` needs the file. It is then shown only when `navigator.canShare` exists and returns true for `{ files: [file] }` with that PNG file.
  - It calls `navigator.share({ files: [file], title: "<name>, <date>" })`, with no text and no URL.
  - A rejection named `AbortError` (the visitor cancelled) does nothing.
  - Any other rejection shows "Couldn't share. Use Download instead."
  - Where sharing isn't supported (most desktop browsers), only Download shows.

**Phone, keyboard, dark mode, network**
- **About 400px:** the dialog is at most the viewport width minus 32 px wide and fits the viewport height, and its content scrolls inside it. The preview scales to the dialog width, buttons wrap and are at least 44 px tall, and the page has no sideways scroll.
- **Keyboard only:**
  - The button is one new Tab stop in the viewer card, after **Newer** in DOM order.
  - Native `showModal()` keeps Tab inside the dialog. Tab order follows DOM order: line field, Download, Share (when shown), Close. No element has a positive `tabindex`.
  - Esc (native `cancel`) or Close closes the dialog. The `close` handler returns focus to `#history-postcard`.
  - Every stop shows the `--focus` ring. The preview canvas is not focusable, and its `aria-label` gives its text.
- **Dark mode:** the dialog uses `var(--surface)`, `var(--text)`, `var(--muted)` and `var(--card-line)`, and the buttons are `.btn-secondary`. The new postcard tokens are in both dark blocks (`@media (prefers-color-scheme: dark)` and `:root[data-theme="dark"]`). The `::backdrop` uses an existing token or a translucent black.
- **Network:**
  - The only new request is the picture's `Image` load, which often comes from the browser cache.
  - A slow image keeps "Making your postcard…" until it arrives or the 10 s timeout, then gives the fallback card. Offline also gives the fallback card.
  - The postcard doesn't use Chart.js, so it works when the charts are unavailable.
- **Demo mode:** works the same, using the demo reply's signed picture URLs, with no Supabase call.
- **Empty states:** the button is hidden with `#history-content` (loading, error, empty period, city gone).

## Acceptance criteria

1. **Regression and no extras:**
   - `tests/run.sh` prints `RESULT: PASS`.
   - `index.html` adds only one local `<script src="postcard.js?v=…">`, after `guess.js`, and no external URL. Nothing under `supabase/` changes.
   - Opening History (signed in or demo) and making a postcard add no new fetch/XHR or Supabase call. The only new request is the picture `Image` load.
2. **Selected day:**
   - After clicking the Night cells of the Dec 3 row and pressing `#history-postcard`, the dialog opens, and the preview `aria-label` contains the Dec 3 date with weekday and year.
   - Clicking a row for a date that has readings but no picture row, then pressing the button, gives the fallback card with "No satellite picture for this day, so the postcard has none."
   - With no selection the button is disabled. While the dialog is open, a second press does nothing.
3. **Card text:** for mocked Dec 3 readings with source Open-Meteo in °C, `Wx.postcard.lines` gives:
   - the place and the date;
   - a "Day (12pm)" line and a "Night (12am)" line, each with `Wx.fmt.temp`, `Wx.condition` and `Wx.fmt.wind` output;
   - "Weather: Open-Meteo".
4. **Source and unit:** under Average, the Day temperature is the mean of both sources and the credit names both. In °F the lines show °F and mph.
5. **Missing readings:** a null Night temperature gives a "Night (12am) · –" line and the card is still made. A date with a picture and no readings gives two "–" lines.
6. **Picture drawn:** with `picture.url` pointing to a same-origin JPEG in `assets/shots/`, `drawImage` is called with it, the lines include "Imagery: NASA GIBS / EOSDIS", and `#postcard-note` is empty. `#postcard-canvas` has `width="1200"` and `height="1600"`.
7. **Fallback:** each of these cases gives a 1200 × 1600 card with no picture, no NASA credit, the matching `#postcard-note` text, a working Download and no uncaught error:
   - `picture: null`;
   - an image URL that fails at once, without waiting for the timeout (for example a missing same-origin path);
   - `getImageData` stubbed to throw a `SecurityError`.
8. **Your line:**
   - Typing "Our first walk by the fjord" adds it to the lines and shows "27 / 80".
   - Pasting 85 characters keeps 80.
   - After Close and reopening, the field is empty.
   - Spies show no `localStorage` or `sessionStorage` write, hash change or request containing the text.
9. **Download:** `toBlob` is called with `"image/png"`. The file name for Oslo on 2025-12-03 is `postcard-oslo-2025-12-03.png`, and `Wx.postcard.fileName` turns "São Paulo" into `postcard-sao-paulo-…`.
10. **Share:**
    - Share is hidden before the first PNG blob exists.
    - With `navigator.canShare` stubbed to true, Share shows after the first draw. Pressing it calls `navigator.share` once, with one `image/png` file of that name and no `text` or `url`.
    - Without `canShare`, Share stays hidden.
    - An `AbortError` rejection shows nothing. Any other rejection shows "Couldn't share. Use Download instead."
11. **Keyboard and demo** (headless Chrome harness, synthetic events):
    - After a click on `#history-postcard`, the dialog is `open` and `document.activeElement` is `#postcard-line`.
    - Dispatching a `cancel` event on the dialog, or calling `close()`, closes it. Focus is then on `#history-postcard` and `#postcard-line` is empty.
    - **Tab order, checked from the DOM:** `#history-postcard` comes after `#history-pic-newer`. Inside the dialog the order is line field, Download, Share, Close. No new element has a positive `tabindex`.
    - In demo mode with mocked demo pictures, a postcard is made with no Supabase call.
12. **Phone, dark mode and states:**
    - At 400px with the dialog open, `document.documentElement.scrollWidth` is at most the viewport width.
    - The dialog's height is at most the viewport height, and its content scrolls inside it.
    - The preview is no wider than the dialog, and each dialog button is at least 44 px tall.
    - With `data-theme="dark"`, the dialog's `background-color` and `color` equal the computed dark `--surface` and `--text`.
    - `--postcard-paper`, `--postcard-ink` and `--postcard-muted` are defined on `:root` and in both dark blocks.
    - With `window.Chart` undefined, a postcard is still made.

## Stop conditions

No backend change is planned, so the auto lane goes on to stage 2.

**CORS check.** Agents never use the owner's password, so only the `demo` function's picture URLs are checked. The check runs only if the Supabase host can be reached from the session:
1. Read one signed picture URL from the `demo` reply.
2. Run `curl -sI -H "Origin: https://treefinderer.github.io" "<that URL>"` and look for an `Access-Control-Allow-Origin` header.

What happens next:
- **The host can't be reached** (for example from a cloud sandbox): build as specified. The fallback card covers a tainted canvas. CORS is marked "unverified" in `docs/qa/0030-postcard-from-a-past-day.md` and in the release note. This is not a stop.
- **The check runs and shows the header:** build as specified, and record the result in the QA doc.
- **The check runs and shows no `Access-Control-Allow-Origin` header:** the picture could never be drawn, and the only fix is a Supabase Storage setting, which is out of scope. The developer stops, reports the headers, and changes nothing under `supabase/` or in the dashboard. The orchestrator then emails the owner, as for any auto-lane stop.

## Owner decisions (auto lane, issue #15)

The owner opened GitHub issue #15, "Build: Postcard from a past day", from the daily idea email. Under the CLAUDE.md auto lane, that counts as approval of the idea and of the whole lane. The five open questions were decided as the spec recommended:
1. **Button placement:** one "Make a postcard" button in the Satellite pictures viewer, acting on the selected day. A click on any table row's Day or Night cells selects that day. There is no button in each row.
2. **Which picture:** the selected slot's picture, or else the same day's other slot.
3. **Dark mode:** the PNG follows dark mode, with colours read at draw time from `--postcard-paper`, `--postcard-ink` and `--postcard-muted`.
4. **Line length:** 80 characters, wrapped to at most 2 lines on the card.
5. **Credits on the card:** "Weather Insights", the weather source credit, and "Imagery: NASA GIBS / EOSDIS" when the picture is drawn.
