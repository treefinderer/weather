# 0014 Landing: screenshots of Weather Insights

## Request

> "change title page, instead of cartoonish pictures, add pictures that look like photos of real graphs on the screen"

Fixed decisions (owner, 2026-12-04, revised the same day, answers in Owner decisions):
- Six Landing pictures become **screenshots of Weather Insights itself** on a real-looking screen. They are not stock photos and not drawn SVG.
- The six are `assets/hero.svg`, `feature-cities.svg`, `feature-readings.svg`, `feature-history.svg`, `feature-satellite.svg` and `feature-email.svg`.
- The Live view section keeps its current drawing, `assets/feature-webcam.svg`.
- Every picture outside Landing stays as it is.
- A design brief (stage 1b) covers the frames, the crops and which screen state each slot shows.

## Goal

A visitor opening Landing sees the real product (city cards, charts, satellite pictures, the digest email) on laptop and phone screens instead of cartoon illustrations. The text, layout and behavior of the page stay the same.

## Scope

In:
- **Twelve JPEG files** in a new folder `assets/shots/`, two widths for each of the six slots (see Files and budgets).
- **A capture tool** in `tools/screenshots/`. `pages.yml` publishes only `index.html`, `style.css`, the root `*.js` files and `assets/`, so `tools/` is never published. The tool has four parts:
  - `capture.html`: its own script inline or in `tools/screenshots/*.js`, never at the repo root.
  - `email.html`: the digest copy.
  - `capture.sh`
  - `fixtures/` with `fixtures/SOURCES.md`.
- **Markup** in `#screen-landing` only. Each of the six `<img>` gets new `src`, `srcset`, `sizes`, `alt`, `loading`, `decoding` and a class `shot`. `width`/`height` keep their current values (hero 1200 × 640, features 640 × 480). The Live view `<img>` is unchanged.
- **Styles**: one picture treatment for `img.shot` (corner radius, border, shadow), using existing tokens only. Bump the `style.css?v=` version.
- **Deleting** the six replaced SVGs. A search outside `docs/` finds them only in the Landing markup and in tests. `assets/feature-webcam.svg` stays.
- **CLAUDE.md** Files bullet, once the owner approves (see Open questions), changed to:
  > `assets/` holds the logo, favicon and illustrations (original SVG). `assets/shots/` holds six Landing screenshots of Weather Insights (JPEG, an owner-approved exception, 2026-12-04), made from sample data by `tools/screenshots/capture.sh`. `tools/` is never published.
  >
  > `docs/design/` holds the design briefs.
- **Design brief** `docs/design/0014-landing-screenshots.md`. It covers:
  - the frames and the tile background
  - the crop and screen state for each slot
  - the alt text
  - a check that the Live view drawing sits comfortably between the screenshots on either side of it (Satellite above, Email below).
- **Tests**: a new "Landing screenshots" group, plus deliberate updates to the earlier checks that assume every image is an SVG (see Tests).

Out:
- Any Landing copy change, section order, bands, flips or grid. The phone stack stays.
- The Live view picture, pictures outside Landing, the logo and the favicon.
- Dark-UI variants of the screenshots, and `<picture>`.
- New runtime libraries, scripts or tokens. The capture tool is an offline authoring aid. The site still deploys exactly the committed files, so there is no build step.
- The owner's real account, cities or email in any picture. Any Windy webcam image.

## Behavior

**How the screenshots are made**
- `capture.html` works like the `tests/tests.js` harness:
  - It fetches `../../index.html`, removes `config.js` and the supabase-js CDN tag, and injects a stand-in for `window.supabase` and `WX_CONFIG` modelled on the harness's `INJECT` block.
  - It loads the page into a same-origin iframe with `<base href="../../">`, so the real `style.css` and feature scripts run.
  - Unlike the harness, it loads the real pinned Chart.js 4 so charts draw, and uses a fixed clock that matches the fixture dates.
  - Stubbed `fetch` answers geocoding from a fixture.
  - `storage.createSignedUrls` returns local fixture image URLs.
  - The session is a sample user `name@example.com`. That is the only email address that may appear.
- Each slot is a URL such as `capture.html?slot=history`. It shows the iframe (or, for the email slot, `email.html`) at a fixed screen size inside a **CSS device frame**, set on a background tile.
  - Device per slot: laptop for hero and history, phone for readings and email, and the designer chooses for the others.
  - Frames are plain and have no brand marks.
  - A slight perspective (at most about 8°) and a soft shadow are optional, as long as UI text stays legible.
  - The frame is baked into the image.
- `capture.sh` serves the repo with `python3 -m http.server`, or reuses the running `site` preview.
  - For each slot it runs `/Applications/Google Chrome.app/Contents/MacOS/Google Chrome --headless --hide-scrollbars --force-device-scale-factor=2 --window-size=W,H --virtual-time-budget=8000 --screenshot=… <url>`. The window size is the small file's size, so the PNG comes out at the large size.
  - It then uses `sips` to write the large JPEG and the small one (`--resampleWidth`) into `assets/shots/`, and deletes the temporary PNGs.
  - It needs only Chrome, `python3` and `sips`. Re-running it after a UI change regenerates all twelve files at the same pixel sizes.
- Fetching fixtures is a separate, rare step (`capture.sh --refresh-fixtures`, using `curl`). A normal capture runs offline apart from Google Fonts and the Chart.js CDN.

**Sample data (real, not the owner's)**
- **Cities**: four to six Nordic cities inside MET Norway's MET Nordic model area, for example Oslo, Bergen, Stockholm, Helsinki and Copenhagen. All slots use them.
- **Both sources come from one endpoint**, Open-Meteo's keyless Historical Forecast API, `https://historical-forecast-api.open-meteo.com/v1/forecast`. It archives what each weather model actually forecast. That is the closest match to what the collector records, which is the current value from each source, not a reanalysis.
  - Open-Meteo column: the default `models=best_match`.
  - MET Norway column: `models=metno_nordic`. This is MET Norway's own MET Nordic model (about 1 km, Nordic region). Use `metno_nordic`, not `metno_seamless`: outside its area `metno_seamless` silently falls back to other models, but `metno_nordic` returns nulls, so wrong data can't slip in.
  - Request `hourly` variables with `timezone=auto` and a `start_date`/`end_date` window, and keep the 00:00 and 12:00 local hours.
  - Map fields the way the collector stores them: no feels-like for MET Norway, and MET-style condition codes for that column. The developer maps WMO codes to the app's MET condition set, or leaves the code empty if a code has no counterpart.
- **How far back**: Open-Meteo's historical-forecast archive starts in 2022 for most models. The start date for `metno_nordic` is not documented per model in this spec. Before fetching, the developer confirms it with one test request and notes it in `SOURCES.md`. Data is published with a delay of about a day.
- **The periods shown**: the longest is 30 days (History), ending a few days before the capture date. That sits well inside the archive. ⚠ **Flag**: if the test request shows any null for a chosen city or date, that city is outside the model area or the archive has a gap. Replace the city or move the window. Never fill gaps from another model.
- **Geocoding**: one saved Open-Meteo geocoding reply for the search slot.
- **Satellite**: real NASA GIBS images (public domain) for the sample cities and dates, fetched once into `fixtures/`.
- **Credits**: `fixtures/SOURCES.md` lists each fixture's request URL, licence (Open-Meteo data CC BY 4.0, MET Norway model data CC BY 4.0 via Open-Meteo, NASA GIBS public domain) and fetch date. On the site, the existing footer credits for Open-Meteo, MET Norway and NASA GIBS, and the satellite section's "Imagery: NASA GIBS / EOSDIS" line, cover the data shown. No new on-page credit is needed.
- No fixture contains an email address other than `@example.com`, and no real user id or token.

**Slots** (the design brief can adjust the screen state)

| Slot | Device | Screen |
|---|---|---|
| Hero | laptop | Your cities with four or five city cards: latest readings and satellite thumbnails |
| Your cities | laptop or tablet | The city search with suggestions open, above the list |
| Twice a day | phone | One city card: 12am and 12pm readings from both sources |
| History | laptop | The History chart, day and night, over 30 days, with the table edge visible |
| From above | designer | The History picture viewer, or a card with its satellite picture |
| Email | phone | The daily digest email (`tools/screenshots/email.html`) |

Live view keeps `assets/feature-webcam.svg` with `alt=""`, 640 × 480, unchanged.

**Email slot**
- `supabase/functions/notify/logic.ts` is TypeScript and nothing on this machine runs it. So `tools/screenshots/email.html` is a static copy of what `buildDaily()` outputs: the same markup and the same inline styles, filled with the sample cities and readings.
- Its unsubscribe link is a placeholder on `example.com`.
- A test checks that every style string in `logic.ts`'s style table (`S`) appears in `email.html`. If someone changes the template, that test fails until the copy is updated.

**Files and budgets**
- **Format: JPEG**, quality about 80. A framed screenshot has gradients, shadows and satellite imagery, and PNG of that is roughly 3-5 times larger. Captured at 2x, UI text stays crisp. `sips` can't write WebP.
- Two widths per slot, cropped to the slot's ratio in the file:
  - hero, 15:8: `hero-960.jpg` (960 × 512) and `hero-1920.jpg` (1920 × 1024)
  - features, 4:3: `<stem>-640.jpg` (640 × 480) and `<stem>-1280.jpg` (1280 × 960), for `feature-cities`, `feature-readings`, `feature-history`, `feature-satellite` and `feature-email`
- `sizes`:
  - hero: `(max-width: 734px) calc(100vw - 32px), min(980px, calc(100vw - 44px))`
  - features: `(max-width: 734px) calc(100vw - 32px), 540px`
  - `src` is the smaller file.
- Caps per file:
  - hero: 960 ≤ 100 KB, 1920 ≤ 280 KB
  - each feature: 640 ≤ 60 KB, 1280 ≤ 160 KB
  - totals: the six large files ≤ 1,080 KB, the six small files ≤ 400 KB
- Loading: the hero has no `loading="lazy"` and has `fetchpriority="high"`. The five feature screenshots have `loading="lazy"` and `decoding="async"`. `width`/`height` with `height: auto` reserve the box, so there is no layout shift.

**Alt text**
- For the six screenshots, the alt says honestly what the picture is. It starts with "Screenshot of Weather Insights" and names the screen and the sample city, for example "Screenshot of Weather Insights: the History chart for Oslo over 30 days". The exact text goes in the design brief.
- It never says "photo" and never describes the frame as a real device.
- The Live view drawing keeps `alt=""`.
- No picture is focusable or inside a link.

**Treatment and dark mode**
- Light-UI screenshots only, on a background tile chosen by the designer that reads on all four band colours (`#ffffff`, `#f5f5f7`, `#161617`, `#000000`).
- `img.shot` has rounded corners (the card radius).
- Light (default, and `data-theme="light"` on a dark OS): a `--shadow` drop shadow and a transparent `--card-line` border.
- OS dark and `data-theme="dark"`: a 1px `--card-line` border, and no shadow because `--shadow` is transparent there.
- No new tokens and no CSS `filter`.
- The Live view SVG gets none of this treatment. The designer checks that it still sits comfortably next to the screenshots, in tile colour and corner radius, in both themes.

**Phone width, keyboard, network**
- At about 400px there is no sideways scroll, and each feature stacks with the picture above the text. Pictures never exceed the column width.
- No new Tab stops.
- Landing still makes no API calls. If a picture fails or is slow, its box stays reserved and the text reads normally. Signed-in and signed-out visitors see the same pictures. Empty API replies and unknown locations don't apply.

**Tests** (`tests/tests.js`)
- New group "Landing screenshots". It checks that:
  - the twelve files exist and start with the JPEG header `FF D8 FF`
  - `naturalWidth`/`naturalHeight` are exact
  - each file is within its cap, and the totals hold
  - the attributes, `shot` class and alt rules hold
  - the six old SVGs return 404 and `feature-webcam.svg` still loads
  - `assets/shots/` holds only the twelve JPEGs (from the local server's directory listing)
  - the capture tool doesn't ship: the `pages.yml` staging step is unchanged, and no capture file sits at the root or in `assets/`
  - fixtures and `email.html` contain no email address outside `example.com`
  - `SOURCES.md` exists
  - every `S` style string in `logic.ts` appears in `email.html`
  - there is no sideways scroll at 400px
- Deliberate updates, not weakened:
  - 0005 group, "all img src under assets/" (and the matching "every img" checks): allow `assets/shots/*.jpg` only on the six Landing slots, and still require SVG elsewhere, including Live view.
  - 0011 group, check 6: the satellite image moves to the new file and alt rules. The webcam image check stays as it is. "No external image on Landing" still requires local `assets/` paths.

## Acceptance criteria

1. The six slots (hero, Your cities, Twice a day, History, From above, Email) load from `assets/shots/` as `.jpg`. Live view still shows `assets/feature-webcam.svg` with `alt=""` at 640 × 480. Landing copy, order, bands and flips are unchanged, and images outside Landing are the same SVGs as before.
2. The six replaced SVGs return 404 and nothing references them. `assets/feature-webcam.svg` still exists.
3. Each screenshot has a `srcset` with two existing files (hero 960w/1920w, features 640w/1280w), a `sizes` attribute, the smaller file as `src`, and the class `shot`. It keeps its `width`/`height` (hero 1200 × 640, features 640 × 480). Each file's pixel size matches Files and budgets exactly.
4. The hero has `fetchpriority="high"` and no `loading="lazy"`. The five feature screenshots have `loading="lazy"` and `decoding="async"`.
5. Every file in `assets/shots/` is one of the twelve JPEGs, each within its cap. The six large files total at most 1,080 KB, and the six small files at most 400 KB.
6. Each screenshot's alt starts with "Screenshot of Weather Insights", names its screen, matches the design brief, and doesn't contain "photo". No picture is focusable or inside a link.
7. Each screenshot shows the current light UI with real sample weather for Nordic cities, in a plain device frame with no brand marks. The MET Norway values come from `metno_nordic`, with no gap filled from another model. The owner sees no email except `name@example.com`, and none of their own cities or data.
8. `tools/screenshots/capture.sh` regenerates all twelve files at the same pixel sizes using only Chrome, `python3` and `sips`. `fixtures/SOURCES.md` lists each fixture's URL, licence and fetch date, and the confirmed earliest `metno_nordic` date.
9. Nothing from `tools/` is published: the `pages.yml` staging step is unchanged, and no capture file sits at the repo root or in `assets/`.
10. The Email screenshot comes from `tools/screenshots/email.html`, and every style string in `logic.ts`'s `S` table appears in that file.
11. In light mode the screenshots have rounded corners and a soft shadow. With OS dark mode, and separately with `data-theme="dark"`, they have a visible 1px `--card-line` border and no shadow. `data-theme="light"` on a dark OS shows the light treatment. There are no new tokens and no `filter`, and the Live view drawing is unchanged.
12. At 400px (signed out and signed in) Landing has no horizontal scrollbar, each feature shows its picture above the text, and Tab never lands on a picture. The approved CLAUDE.md wording is in place, and `tests/run.sh` prints `RESULT: PASS` with the new group and the updated 0005 and 0011 checks.

## Open questions

1. **Exception and tool folder.** Do you approve screenshots in `assets/shots/`, a capture tool in unpublished `tools/screenshots/`, and the CLAUDE.md wording in Scope? Recommendation: yes. This is decided together with approval of the whole spec.

## Owner decisions (2026-12-04)

- Screenshots of Weather Insights, not stock photos (this replaces the stock-photo draft).
- Sample data: Nordic sample cities. The MET Norway column uses MET's own model through Open-Meteo (`metno_nordic` on the Historical Forecast API).
- Live view keeps its current drawing. Six slots become screenshots, and `assets/feature-webcam.svg` stays.
- Email slot: a static copy of the digest HTML with sample data, plus a test that its styles match `logic.ts`.
- Dark mode: light-UI screenshots only.

- **Spec approved (2026-12-04):** "Approve, build it". This also approves open question 1: screenshots in `assets/shots/`, the unpublished `tools/screenshots/` capture tool, and the CLAUDE.md wording in Scope.
