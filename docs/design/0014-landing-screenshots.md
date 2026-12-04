# 0014 Landing: screenshots of Weather Insights, design brief

Spec: `docs/specs/0014-landing-screenshots.md`. Base system: `docs/design/0005-weather-insights-look.md` and `docs/design/0011-landing-new-features.md`. This brief only adds to them.

## Direction

The cartoon illustrations are replaced by the real product, shown on plain graphite laptop, tablet and phone frames that sit flat and face the viewer on the same saturated gradient tiles the old SVGs used. Keeping those tiles keeps the Landing colour rhythm (deep blue hero, then blue, violet, coral, violet, green (Live view, unchanged) and teal), so the page feels the same and only the content inside each tile becomes real. The frames are plain and generic with no logos, notches, side buttons or status bars. All frames are flat with no perspective, because a tilt costs legibility and the text inside is already small.

## Tokens

**No new tokens.** The page treatment uses only existing tokens. The frame and tile colours below are baked into the JPEGs by `tools/screenshots/capture.html`, so they are plain hex values on that unpublished page, not `:root` tokens.

| Use (on the page) | Token | Light | Dark (OS dark and `data-theme="dark"`) |
|---|---|---|---|
| `img.shot` shadow | `--shadow` | `rgba(0,0,0,0.08)` | `rgba(0,0,0,0)` (none) |
| `img.shot` border | `--card-line` | `transparent` | `#38383a` |
| Band behind | `--band` / `--band-alt` | `#ffffff` / `#f5f5f7` | `#000000` / `#161617` |

The border is decorative and has no contrast requirement. Against the dark bands, `#38383a` is 1.8:1 on `#000000` and 1.5:1 on `#161617`, enough to mark the image edge, which the tile colour already separates. No text sits on the page treatment, so there are no new text contrast pairs.

**Frame colours (baked into the image, in capture.html only)**

| Part | Value |
|---|---|
| Bezel and body (laptop lid, tablet, phone) | `#1d1d1f` |
| Outer edge ring (defines the frame on the dark hero tile) | 1px solid `#3a3a3c` outside the bezel, plus a 1px inset `rgba(255,255,255,0.08)` highlight |
| Camera dot | a circle of `#0b0b0c` with a 1px `#3a3a3c` ring, sitting in the bezel and never over the screen |
| Laptop base (deck) | `linear-gradient(to bottom, #f5f5f7 0, #d2d2d7 2px, #c7c7cc 60%, #8e8e93 100%)` |
| Laptop thumb notch | `#a1a1a6` |
| Screen glare (over the iframe, `pointer-events: none`) | `linear-gradient(135deg, rgba(255,255,255,0.05) 0, rgba(255,255,255,0) 45%)` |
| Device shadow on the tile | `0 24px 48px -12px rgba(0,0,0,0.45), 0 2px 6px rgba(0,0,0,0.25)` (laptop base: `0 10px 18px -6px rgba(0,0,0,0.4)`) |

**Tiles (the image's own background).** Each tile is a saturated mid-tone gradient, never white or near-black, so it reads as a coloured card on all four band colours (`#ffffff`, `#f5f5f7`, `#161617`, `#000000`), the same way `feature-webcam.svg` does. The stops are the ones from the SVG each slot replaces. On top of each gradient sits a soft glow behind the device, `radial-gradient(ellipse 60% 55% at 50% 45%, rgba(255,255,255,0.22), rgba(255,255,255,0) 70%)`.

| Slot | Tile gradient |
|---|---|
| Hero | `linear-gradient(160deg, #1F2C74 0, #3F5FCF 45%, #8CCBFF 100%)` |
| Your cities | `linear-gradient(135deg, #3E7BFA, #62C6F0)` |
| Twice a day | `linear-gradient(135deg, #5B4FD9, #3FA0F5)` |
| History | `linear-gradient(135deg, #F7A55A, #EE6A82)` |
| From above | `linear-gradient(135deg, #7A56E0, #3D7FEA)` |
| Email | `linear-gradient(135deg, #2FBF9B, #3C8FE0)` |

The JPEG is square-cornered. The page rounds it. Keep at least 24 capture px of plain tile at every corner so no device part is clipped by the radius.

## Type

No page type changes. Inside the screenshots, the app uses its own Inter styles from `style.css`, and the email keeps its own Arial stack from the `S` table. Inter must have finished loading from Google Fonts before the screenshot (wait for `document.fonts.ready` in the iframe). If Inter fails to load, re-run the capture rather than ship the fallback font.

**Legibility.** Captured at 2x (`--force-device-scale-factor=2`), so the large file has twice the pixels. "Size" below is the size in the image at its small width, which on desktop is shown at 98% (hero, 980px) or 83% (features, 534px).

| Slot | Scale `s` | Must stay readable on desktop | Size at small width | Allowed to be small |
|---|---|---|---|---|
| Hero (laptop) | 0.60 | "Your cities" title, "5 of 10 cities", Oslo name, big temperature, condition | title 29px, name 12.6px, temp 34px, body 10.2px | caption and slot text. The phone's text (s 0.46) only needs its temperature (26px) and picture to read |
| Your cities | 0.65 | search label, typed text, suggestion names and regions | 17px → 11px, 14px → 9.1px | the cards behind the list |
| Twice a day | 0.80 | "12am" and "12pm", source names, the values | 15px → 12px, 14px → 11.2px | none |
| History | 0.64 | chart title, legend, the day and night lines, table header | 21px → 13.4px, 13px → 8.3px | Chart.js tick labels (about 7.7px) |
| From above | 0.80 | "Satellite pictures", the picture, the date label, Older and Newer | 21px → 16.8px, 14px → 11.2px | the caption |
| Email | 0.80 | the title, the city heading, the row labels and values | 20px → 16px, 14px → 11.2px | none |

On the phone-width page (about 368px), the feature pictures are shown at 58% of their small width, and only the big numbers, headings and the satellite picture read. That's accepted, because the alt text carries the content.

## Layout

### Page treatment (`style.css`)

- Selector `.landing img.shot` (the six screenshots only. The Live view `<img>` has no `shot` class and gets nothing).
- `border-radius: 18px` (the `.card` radius), `border: 1px solid var(--card-line)`, `box-shadow: 0 4px 24px var(--shadow)`. Same as `.card`, so the light and dark behaviour, including `data-theme="light"` on a dark OS, comes from the token blocks with no new rules.
- Keep `height: auto` and the existing `width: 100%` / `max-width` rules from `.hero-img` and `.feature-inner img`. The 1px border sits inside the box (`box-sizing: border-box` is global), so widths don't change and nothing overflows at 400px.
- No `filter`, no `object-fit`. Hero animation (`wx-rise`) is unchanged.

### The capture page

- The window is the small file's size (hero 960×512, features 640×480) and shows exactly one tile filling it. `html, body { margin: 0; overflow: hidden; }`. All measurements below are capture px at that size, which become twice as many pixels in the PNG.
- Each device holds a "screen" box of `viewport × s`, `overflow: hidden`, with the screen radius. Inside it, an iframe sized to the full viewport, `transform: scale(s)`, `transform-origin: 0 0`. Media queries inside the iframe then see the real viewport width. Do not use `zoom`.
- Set `data-theme="light"` on the iframe's `<html>` so the light UI shows even on a dark Mac.
- Scroll with `contentWindow.scrollTo(0, y)` after render. On desktop widths the top bar is sticky, and on phone widths, when signed in, it is static.
- No focus rings, hover states, tooltips or open chat panel in any shot. The chat launcher (the blue circle) is part of the real UI and may show, but it must not cover a value, label or picture. Change the scroll if it does.
- No fake status bar, browser chrome or mail-app chrome anywhere.

### Device frames

All values are capture px. `W` is the screen width.

- **Laptop:** a lid with a 12px bezel on the top and sides and a 22px chin, radius 14px on the top corners and 6px on the bottom ones, screen radius 4px. A 5px camera dot centred in the top bezel. Directly under the lid, a base (deck) 13px tall, centred on the lid and wider than it (widths per slot below), radius 0 0 12px 12px, with a 96×4px thumb notch centred at its top edge (radius 0 0 5px 5px).
- **Tablet (portrait):** a 14px bezel on all sides, outer radius 30px, screen radius 16px, and a 6px camera dot centred in the top bezel.
- **Phone:** bezel 12px (hero phone 9px), outer radius `0.15 × W`, screen radius `0.115 × W`, and a 6px camera dot centred in the top bezel (hero phone 4px). No side buttons.

### Slots

The sample cities are Oslo, Bergen, Stockholm, Helsinki and Copenhagen, followed in that order. The unit is °C. The fixed clock is **2026-12-01 14:00 Europe/Oslo**, so the newest reading is 12pm on 1 Dec, the newest satellite picture is from 30 Nov, and the History window is 2 Nov to 1 Dec. The fixture window is 1 Nov to 1 Dec. If `metno_nordic` shows a gap, move the whole window and clock together (spec flag), and keep these compositions.

| Slot | Output (small / large) | Device and viewport | `s` | Placement in the tile | Screen state |
|---|---|---|---|---|---|
| **Hero** | 960×512 / 1920×1024, 15:8 | Laptop 960×640, with a phone (412×915) in front of it on the right | laptop 0.60, phone 0.46 | Laptop lid 600×418 (screen 576×384) at x 150, y 36. Base 660×13 at x 120, y 454. Phone outer 208×439 (screen 190×421) at x 716, y 40, overlapping the lid's right edge by about 34px and standing slightly lower than the base, so it reads as in front. | **Laptop:** Your cities, unscrolled, signed in as `name@example.com` (shown in the top bar), "5 of 10 cities", empty search field, Oslo's card with its head, big temperature, condition and caption, and the top of its satellite picture cut by the screen's bottom edge. **Phone:** Stockholm's card, scrolled so the card head sits 8px below the screen top. Shows the name, temperature and the full satellite picture with its caption. |
| **Your cities** | 640×480 / 1280×960, 4:3 | Tablet, portrait, 820×1180 | 0.65 | Tablet outer x 40 to 601, top y 36. It runs off the bottom edge. Screen at x 54, y 50, visible height about 660 app px. | Your cities, unscrolled, "4 of 10 cities" (Oslo, Bergen, Stockholm, Copenhagen). "Helsinki" is typed in the search and the suggestion list is open with the fixture's results (show 4, at most 5, so the list ends above the screen's bottom edge). The first suggestion is highlighted with ArrowDown (`aria-selected`, the inset focus bar). The cards behind the list stay visible. |
| **Twice a day** | 640×480 / 1280×960, 4:3 | Phone 412×915 | 0.80 | Phone outer 354 wide (screen 330), centred (x 143), top y 36. It runs off the bottom edge. Visible height about 540 app px. | Bergen's card. Readings show two per row at this width. Scroll so the "12am" slot title sits about 56 app px below the screen top, which leaves the picture caption and divider above it. Both slots, 12am and 12pm, each with the Open-Meteo and MET Norway readings, are fully visible (MET Norway with no feels-like, as stored). |
| **History** | 640×480 / 1280×960, 4:3 | Laptop 900×600 (3:2) | 0.64 | Lid 600×418 (screen 576×384) at x 20, y 22. Base 616×13 at x 12, y 440. 27px of tile below for the shadow. | Oslo, "Last 30 days", source Average. Scroll so the chart row starts 12 app px below the sticky top bar. Shows the "Day and night temperature" chart with the legend on the left, the Satellite pictures card on the right on its default (newest) picture, and below them the top of the "Daily readings" card with its title, the table edge. Stats and controls are scrolled away. |
| **From above** | 640×480 / 1280×960, 4:3 | Phone 412×915 | 0.80 | The same as Twice a day. | Copenhagen's History on a phone, scrolled so the Satellite pictures card starts about 12 app px below the screen top. Shows the title, the square picture with its centre marker, the caption, and Older, the date label and Newer. Use the newest picture if it reads well. Late-November daylight at Nordic latitudes can be dark, so if it doesn't, press Older to the clearest picture in the window (day or night infrared). This is a real state, and the label shows the honest date. |
| **Email** | 640×480 / 1280×960, 4:3 | Phone 412×915, showing `email.html` | 0.80 | The same as Twice a day. | The daily digest for 1 Dec, all five cities in followed order, unscrolled. Shows the grey body, the white card, "Daily digest, 1 Dec", "Oslo, Norway", "Day (12pm), 1 Dec" with its six rows, and the start of "Night (12am)". The footer and unsubscribe link are below the fold. |

The alternating layout already places the pictures: Your cities, History and Live view on the left, and Twice a day, From above and Email on the right. On phones each picture stacks above its text with no change.

## Imagery

All six are JPEG files in `assets/shots/` (`<stem>-640.jpg` / `-1280.jpg`, hero `-960` / `-1920`), at quality about 80. There are no new SVGs.

| Slot | Files | Alt text |
|---|---|---|
| Hero | `hero-960.jpg`, `hero-1920.jpg` | Screenshot of Weather Insights: the Your cities screen with five Nordic cities, showing Oslo's latest temperature, with Stockholm's city card and its satellite picture beside it at phone size |
| Your cities | `feature-cities-640.jpg`, `feature-cities-1280.jpg` | Screenshot of Weather Insights: the Your cities screen with Helsinki typed into the city search and a list of suggestions open above the saved cities |
| Twice a day | `feature-readings-640.jpg`, `feature-readings-1280.jpg` | Screenshot of Weather Insights: a city's 12am and 12pm readings from Open-Meteo and MET Norway, side by side on its city card at phone size |
| History | `feature-history-640.jpg`, `feature-history-1280.jpg` | Screenshot of Weather Insights: the History chart for Oslo over the last 30 days, with day and night temperatures, the satellite picture viewer and the top of the daily readings table |
| From above | `feature-satellite-640.jpg`, `feature-satellite-1280.jpg` | Screenshot of Weather Insights: the satellite picture viewer in Copenhagen's History at phone size, with a NASA satellite picture of the area and Older and Newer buttons |
| Email | `feature-email-640.jpg`, `feature-email-1280.jpg` | Screenshot of Weather Insights: the daily digest email at phone size, opening with Oslo's day and night readings |

None of the alt texts says "photo" or names a real device. They describe what each picture shows. If a re-capture changes a city or screen, update the alt text and this table together.

**Dark mode:** the same files in all themes (light UI only, as the spec says). The coloured tile carries the image on dark bands, and the page adds the 1px `--card-line` border.

**Live view check (`assets/feature-webcam.svg`):** it needs nothing.
- Its green-to-teal tile sits between the violet-blue From above tile and the teal-blue Email tile, the same neighbours it had before, so the colour rhythm is unchanged.
- Its own corners are drawn at `rx="32"` (about 27px at 534px wide, about 18px at phone width), against 18px on the screenshots. The neighbours are in separate bands, about 240px apart vertically, on alternating backgrounds, so the difference doesn't show.
- In dark mode it has no border while its neighbours have a 1px `#38383a` one. Its saturated tile already stands clear of `#161617`, so this is fine.

## Motion

None new. The screenshots don't animate beyond the existing hero `wx-rise`, which is off under `prefers-reduced-motion: reduce`. In the capture, let Chart.js finish its animation within the virtual-time budget before the screenshot.

## States

- No new controls. The images aren't focusable and aren't in links, so there is no focus, hover or disabled state.
- **Error / slow:** if a JPEG fails or is slow, `width`/`height` with `height: auto` keep the box. In light mode the empty box shows only its soft shadow, and in dark mode only its 1px border. The text beside it reads normally. There is no placeholder art.
- **Empty:** not applicable. Signed-in and signed-out visitors see the same pictures.

## Orchestrator decisions (2026-12-04)

The owner approved the spec with "Approve, build it". The brief's open questions are settled inside that approval:

1. **Hero:** the laptop plus a phone in front, as described above.
2. **Twice a day:** scroll the phone so the "Bergen" card heading is visible above the readings. If it can't fit with both sources' 12am and 12pm readings, the alt text drops the city name. Alt text never names what the picture doesn't show.
3. **Capture window:** move it to late summer so the Nordic satellite pictures are in daylight. Fixed clock 2026-09-01 14:00 Europe/Oslo, fixtures from 2026-08-02 to 2026-09-01. Every date in the brief shifts with it, and the email digest is for 1 Sep. If `metno_nordic` has gaps in that window, move the window rather than fill them.

## Build notes (developer, 2026-12-04)

- **Twice a day:** both slots fill the phone screen, so the "Bergen" heading can't show with them (decision 2). The alt drops the city name, and the scroll puts the slots 16 app px below the screen top instead of cutting the picture caption half way.
- **History:** the chat launcher covered Newer at the planned scroll, so the capture scrolls on until Newer clears it (about 24 app px). The chart cards' top edges then sit under the sticky bar, and the "Daily readings" title shows whole at the bottom.
- **File sizes:** quality 80 where it fits the cap. The satellite texture makes History (55-60) and From above (70-75) step down until they fit.

