# 0025 Good days for hobbies: design brief

Spec: `docs/specs/0025-good-days-hobbies.md`. Precedents: `docs/design/0024-wind-humidity-charts.md`, `0021` (Source agreement day buttons and row highlight), `0007` (History cards). No new colour token, SVG, font or image. The one mark (a tick) is drawn in CSS.

## Direction

The card reads like a calendar you can scan at a glance. Pill chips pick the hobby, one plain sentence gives the counts, and a row of small squares shows the period with the good days as larger filled orange tiles with a tick. It uses the Day orange (`--chart-day`) already on the History charts, so "good" looks like part of the same page. Bad and no-data days are small and quiet outlines, so the good days stand out and a 12-month strip stays short on a phone.

## Tokens

No new tokens. Every token below already exists on `:root` and in both dark blocks (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). Everything sits on `--surface` (`#ffffff` light, `#1c1c1e` dark) unless stated otherwise.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Title, count sentence, chip text, rule list | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| Empty message, strip end dates, legend-key text, note footer | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Good cell fill and border, legend glyph | `--chart-day` | `#c2410c` | 5.18:1 | `#ffa94d` | 8.94:1 | 3:1 |
| Tick on a good cell (on `--chart-day`) | `--surface` | `#ffffff` | 5.18:1 | `#1c1c1e` | 8.94:1 | 3:1 |
| Bad cell outline (solid), no-data cell outline (dashed), unchecked chip border | `--border` | `#86868b` | 3.62:1 | `#7c7c80` | 4.10:1 | 3:1 |
| Checked chip fill | `--btn-bg` | `#0071e3` | 4.70:1 vs surface | `#0071e3` | 3.63:1 vs surface | 3:1 |
| Checked chip text (on `--btn-bg`) | `--on-accent` | `#ffffff` | 4.70:1 | `#ffffff` | 4.70:1 | 4.5:1 |
| Unchecked chip hover fill | `--seg-hover` | `#dcdce1` | (text 12.5:1) | `#2c2c2e` | (text 13.4:1) | 4.5:1 |
| "How we count" summary text and chevron | `--accent` | `#0066cc` | 5.56:1 | `#2997ff` | 5.65:1 | 4.5:1 |
| Focus ring (chips, strip button, summary) | `--focus` | `#0066cc` | 5.56:1 | `#2997ff` | 5.65:1 | 3:1 |
| Divider above "How we count" | `--hairline` | `#d2d2d7` | decorative | `#38383a` | decorative | n/a |
| Jumped-to table row (existing, spec 0021) | `--option-hover`, `--chart-gap` | `#f5f5f7`, `#a21caf` | bar 6.2:1 | `#2c2c2e`, `#e879f9` | bar 6.6:1 | 3:1 |

The good cell uses `background-color: var(--chart-day)` with no opacity or blend, so its computed background in dark mode is exactly `rgb(255, 169, 77)` (acceptance 12).

## Type

Inter with the existing `--font` stack (`"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, Roboto, "Helvetica Neue", Arial, "Noto Sans", sans-serif`). No new font.

| Style | Uses | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|---|
| Card title "Good days" | `#screen-history .chart-card h3` (existing) | 19px | 21px | 600 | 1.25 | -0.01em |
| Legend key "Good", "Not good", "No reading" | `.chart-legend` (existing) | 13px | 13px | 500 | 1.3 | 0 |
| Fieldset legend "Activity" | as `.history-source legend` | 15px | 15px | 600 `--text` | 1.35 | 0 |
| Chip labels | new `.good-chips label` | 15px | 15px | 600 | 1 | 0 |
| Count sentence | `#history-good-summary`, same as `#history-daylight-summary` but 17px | 17px | 17px | 400 `--text`, `tabular-nums` | 1.45 | 0 |
| Strip end dates | `.good-strip-ends` | 13px | 13px | 400 `--muted`, `tabular-nums` | 1.35 | 0 |
| Empty message | `.chart-empty` (existing) | 15px | 15px | 400 `--muted` | 1.4 | 0 |
| "How we count" summary | `#history-good-how > summary` | 15px | 15px | 600 `--accent` | 1.3 | 0 |
| Rule list | `#history-good-how li` | 15px | 15px | 400 `--text`; activity name 600 | 1.45 | 0 |
| Note footer (12pm and moon sentences) | `.hint` (existing) | 14px | 14px | 400 `--muted` | 1.43 | 0 |

## Layout

### Placement

`section.chart-card#history-good-card` with `aria-labelledby="history-good-title"`, directly after `#history-humidity-card` and before `#history-air-card`. At 900px and up, add `#history-good-card` to the `grid-column: 1 / -1` list so it is full width like Wind and Humidity. Card padding is the existing `.chart-card` (20px 24px 24px desktop, 16px at 734px and below).

### Inside the card, top to bottom

1. **`.chart-head`** (existing): `h3#history-good-title` "Good days" on the left. On the right, an `aria-hidden="true"` `p.chart-legend#history-good-legend` with three key items. Each glyph is a mini cell drawn like the strip cells at 10 by 10 px:
   - "Good": filled `--chart-day`, 3px radius (no tick at this size).
   - "Not good": 2px solid `--border` outline, empty.
   - "No reading": 1px dashed `--border` outline, empty.
   Hide the legend whenever the strip is hidden.
2. **`fieldset#history-good-activity`**: no border, padding or margin, `min-width: 0`. Its `legend` is "Activity" (float left, full width, 8px below, as `.history-source legend`). The chips are in a `div.good-chips`, a flex row with `flex-wrap: wrap` and an 8px gap. The fieldset has 16px below it.
   - Each chip is a `label` wrapping its `input type="radio"`. The input is visually hidden with the `.segmented input` technique (in the DOM, focusable, arrow keys work natively).
   - The chip is `inline-flex`, centred, at least 44px tall, 0 18px padding (0 16px at 734px and below), `border-radius: 980px`, a 1px `--border` border, `--surface` background and `--text` label. It never shrinks below its label (`white-space: nowrap`).
   - The checked chip has a `--btn-bg` background and border with `--on-accent` text, the same as the checked `.segmented` option. Filled versus outlined marks the choice as well as colour does.
   - Order: Run, Cycle, Washing line, Starry night.
3. **`p#history-good-summary`**: `max-width: 60em`, 12px below it, `overflow-wrap: anywhere`. It holds the one or two sentences from the spec as plain text, with no bold numbers.
4. **`div#history-good-strip`**: a flex row with `flex-wrap: wrap`, `align-items: center`, a 6px column gap and a 6px row gap (4px and 4px at 734px and below), `max-width: 100%`, no padding or background. It has one child per date, oldest first:

   | Cell | Element | Desktop | At 734px and below | Look |
   |---|---|---|---|---|
   | Good | `button.good-cell.is-good` | 28 × 28 px, 7px radius | 24 × 24 px, 6px radius | `--chart-day` fill, 1px `--chart-day` border, white tick (see below) |
   | Bad | `span.good-cell.is-bad` | 14 × 14 px, 3px radius | 10 × 10 px, 2px radius | transparent, 2px solid `--border` |
   | No data | `span.good-cell.is-none` | 14 × 14 px, 3px radius | 10 × 10 px, 2px radius | transparent, 1px dashed `--border` |

   - Use `box-sizing: border-box`, `flex: none`, `padding: 0` and `margin: 0` on every cell, so the sizes above are the measured `getBoundingClientRect()` sizes.
   - **Tick:** `.is-good::after` is a CSS check. It is centred and nudged up 1px, with no SVG. It measures 6 × 11 px (desktop) or 5 × 10 px (phone), with 2px `--surface` right and bottom borders and `rotate(45deg)`. The tick is `aria-hidden` by nature (pseudo-element). The button's name comes only from its `aria-label`.
   - Each cell also gets a `title` matching its meaning, for mouse users: "Oct 3, good running day", "Oct 4, not a good running day" or "Oct 5, no reading". Bad and no-data cells stay `aria-hidden="true"`.
   - Rows of mixed sizes are expected: a row holding a good cell is 24 or 28 px tall, a row of only small cells is 10 or 14 px. `align-items: center` keeps the small cells on the row's middle line.
5. **`p.good-strip-ends`** (`aria-hidden="true"`), 8px below the strip, full width. A flex row with `justify-content: space-between` shows the first date on the left and the last on the right, with `Wx.fmt.day` labels and the year added when the period spans two years, as on the buttons. Hide it with the strip. It's optional for 7-day periods, but keep it for consistency.
6. **`p.chart-empty#history-good-empty`** (hidden by default). When shown, the summary, legend key, strip and strip ends are hidden, and it sits directly under the chips with 0 margin.
7. **`details#history-good-how`**: 20px above, 4px top padding, 1px `--hairline` top border (as `#history-agree-days`).
   - `summary`: `inline-flex`, `align-items: center`, 8px gap, 44px minimum height, `list-style: none`, with the WebKit marker hidden. It's preceded by a CSS chevron: `::before` 7 × 7 px with 2px `currentColor` right and bottom borders. It is `rotate(-45deg)` (pointing right) when closed and `rotate(45deg)` (pointing down) when `[open]`.
   - Body: a `ul` with 20px left padding and `margin: 4px 0 0`, each `li` with 6px between items and `max-width: 60em`. Each item starts with the activity name in 600 weight ("Run", "Cycle", "Washing line", "Starry night"), followed by the plain-words rule from the spec. Then the two closing sentences, each in a `p.hint` with 8px above.

### Highlight of the jumped-to table row

`Wx.historyShowDay(date)` uses exactly the spec 0021 look, with no new CSS. The row gets `.is-agree-target`: every cell gets an `--option-hover` background, and the date cell is bold with a 4px inset `--chart-gap` bar on its left. If the viewer's pick is on the same date, the bar sits next to the pick bar, as today. Focus moves to the date cell (`tabindex="-1"`, so no outline, per the existing rule). The highlight is the visible cue. The highlight is replaced when another day is shown, the same as the Source agreement buttons.

### At about 400px

The screen padding is 16px and the card padding is 16px, so the inner width is about 336px.
- The chips wrap: "Run", "Cycle" and "Washing line" on the first line, "Starry night" on the second. Each stays 44px tall.
- The legend key wraps under the title when it doesn't fit beside it (existing `.chart-head` wrap).
- **The strip:** small cells have a 14px pitch, so about 24 fit per line. A 12-month strip (366 cells) is about 16 to 20 lines, roughly 300 to 420 px tall depending on how many good days there are. A 7-day strip fits on one line. Nothing scrolls sideways, and the strip has no `overflow` of its own.
- Good cells are 24 × 24 px, the only touch targets. With 4px gaps, neighbouring good targets don't overlap.
- The sentence and the note wrap. Long city names break with `overflow-wrap: anywhere`.

## Imagery

None. The tick, the cell outlines, the legend glyphs and the summary chevron are all CSS. Nothing changes for dark mode other than the token values.

## Motion

- Chip background and colour fade in 150ms `ease`, as `.segmented label`.
- The "How we count" chevron turns in 150ms `ease` (`transition: transform`).
- Good cell hover ring: `box-shadow` in 120ms `ease`.
- Nothing animates when the strip is redrawn (activity, source, period or unit change). The cells swap instantly.
- The existing global `@media (prefers-reduced-motion: reduce)` rule removes all of these, so no extra rule is needed.

## States

**Activity chips**
- **Default:** outlined pill, `--text` label.
- **Hover** (unchecked only): `--seg-hover` background. A checked chip doesn't change on hover.
- **Checked:** `--btn-bg` fill and border, `--on-accent` label.
- **Focus:** `label:has(input:focus-visible)` gets a 2px `--focus` outline with a 2px offset (as `.segmented`). The ring follows the arrow keys between radios.
- **Disabled:** never. The card is hidden instead of being disabled.

**Good cell (button)**
- **Default:** filled orange with the tick.
- **Hover:** a halo of `box-shadow: 0 0 0 2px var(--surface), 0 0 0 4px var(--chart-day)`. `cursor: pointer`.
- **Focus** (the roving `tabindex="0"` one): 2px `--focus` outline with a 2px offset and a radius that matches the cell. Blue against orange, it differs from hover in both colour and position.
- **Active/pressed:** no extra style. The table jump is the feedback.

**Bad and no-data cells:** no hover, focus or cursor change. They're not interactive.

**Strip with 0 good days:** only outlines, no Tab stop. The sentence says "0 good running days …".

**"How we count" summary**
- **Hover:** underline the text.
- **Focus:** 2px `--focus` outline with a 2px offset and a 6px radius.
- **Open:** chevron down, list shown.

**Empty (every date no data):** the chips and "How we count" stay, and `#history-good-empty` shows the spec's sentence in `--muted`. The summary, legend key, strip and ends are hidden.

**Loading, readings error, empty period, city gone:** the whole card is `hidden` with the rest of `#history-content`. Without Chart.js, the card still shows, since it draws no chart.

**Compare city:** text only, no colour or strip of its own. While loading or after an error, only the main sentence shows.

**Units:** only the note's numbers change. The strip and sentence don't move.

**Dark mode:** tokens only, as listed above.

**Forced colours** (`@media (forced-colors: active)`):
- Good cell: `background: Highlight`, `border-color: Highlight`, tick `border-color: HighlightText`.
- Bad cell: 2px solid `CanvasText`.
- No-data cell: 1px dashed `GrayText`.
- Legend glyphs follow the same rules.
- The three states still differ by size, fill, border style and tick.

## Owner decisions (auto lane, issue #13)

- Keep the small key and the first/last dates under the strip (both `aria-hidden`).
- The jumped-to row reuses Source agreement's highlight (spec 0021), for one consistent "you jumped here" look.
