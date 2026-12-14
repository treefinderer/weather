# 0021 Source agreement: design brief

Spec: `docs/specs/0021-source-agreement.md`. Precedents: `docs/design/0007-history-redesign.md`, `0018-compare-cities.md`, `0020-daylight-hours.md`. One new colour token. No new SVG, font or image.

## Direction

A quiet, factual card in the same family as the other History charts. Two thin lines (Day orange solid, Night blue dashed) move around a clear zero line, so "the sources agree" reads as "the lines sit on zero". Only the days that matter stand out, as small magenta diamonds. The same diamond appears on the day buttons and on the highlighted table row, so the chart, the list and the table clearly belong together.

## Tokens

One new token, `--chart-gap`. Define it on `:root`, in `@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and in `:root[data-theme="dark"]`, right after `--chart-daylight` in each block. `colors()` in `history.js` gains `gap`, read from the token on every chart build.

| Token | Light | Dark (both blocks) |
|---|---|---|
| `--chart-gap` | `#a21caf` | `#e879f9` |

**Why magenta:** its hue (about 292°) is far from `--chart-day` (orange, about 20°), `--chart-night` (blue, about 228°), `--chart-compare` (teal) and `--chart-daylight` (gold), and it doesn't read as an error red. It also differs by shape (`rectRot`), so it never relies on colour alone.

Everything else reuses tokens that already have both dark overrides. Ratios (WCAG formula):

| Use | Token | Light | On | Ratio | Dark | On | Ratio | Needs |
|---|---|---|---|---|---|---|---|---|
| Large-gap marks, legend diamond, button diamond | `--chart-gap` | `#a21caf` | `--surface` #ffffff | 6.3:1 | `#e879f9` | `--surface` #1c1c1e | 6.9:1 | 3:1 |
| Row-highlight bar | `--chart-gap` | `#a21caf` | `--option-hover` #f5f5f7 | 5.8:1 | `#e879f9` | `--option-hover` #2c2c2e | 5.7:1 | 3:1 |
| Day line (unchanged) | `--chart-day` | `#c2410c` | `--surface` | 5.2:1 | `#ffa94d` | `--surface` | 9.4:1 | 3:1 |
| Night line (unchanged) | `--chart-night` | `#3b5bdb` | `--surface` | 5.6:1 | `#91a7ff` | `--surface` | 7.6:1 | 3:1 |
| Zero line, axis ticks | `--chart-text` | `#6e6e73` | `--surface` | 5.07:1 | `#a1a1a6` | `--surface` | 6.6:1 | 3:1 / 4.5:1 |
| Title, tile values, list heading | `--text` | `#1d1d1f` | `--surface` | 16.8:1 | `#f5f5f7` | `--surface` | 15.6:1 | 4.5:1 |
| Tile values | `--text` | `#1d1d1f` | `--band-alt` #f5f5f7 | 15.4:1 | `#f5f5f7` | `--band-alt` #161617 | 16.6:1 | 4.5:1 |
| Tile labels and captions | `--muted` | `#6e6e73` | `--band-alt` | 4.66:1 | `#a1a1a6` | `--band-alt` | 7.0:1 | 4.5:1 |
| Hint, empty messages | `--muted` | `#6e6e73` | `--surface` | 5.07:1 | `#a1a1a6` | `--surface` | 6.6:1 | 4.5:1 |
| Day buttons text and outline | `--accent` | `#0066cc` | `--surface` | 5.6:1 | `#2997ff` | `--surface` | 5.6:1 | 4.5:1 |
| "Show all N" outline | `--border` | `#86868b` | `--surface` | 3.6:1 | `#7c7c80` | `--surface` | 4.1:1 | 3:1 |
| Focus ring | `--focus` | `#0066cc` | `--surface` | 5.6:1 | `#2997ff` | `--surface` | 5.6:1 | 3:1 |
| Highlighted row text | `--text` | `#1d1d1f` | `--option-hover` | 15.4:1 | `#f5f5f7` | `--option-hover` | 12.8:1 | 4.5:1 |

## Type

No new font. Inter with the existing `--font` stack. Every style below exists already except the list heading and the day buttons.

| Style | Uses | Size (400px → desktop) | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|
| "Source agreement" title | `#screen-history .chart-card h3` | 19px → 21px (clamp as today) | 600 | 1.25 | -0.01em |
| Legend | `.chart-legend` | 13px | 500 | 1.3 | 0 |
| Hint under the title | `.hint` | 14px | 400 | 1.43 | 0 |
| Tile label | `.stat-label` | 14px | 600 | 1.3 | 0 |
| Tile value | `.stat-value`, smaller inside this card | 22px → 26px, `clamp(22px, 0.6vw + 19.6px, 26px)` | 600 | 1.1 | -0.02em, tabular-nums |
| Tile caption | `.stat-caption` | 13px | 400 | 1.35 | 0, tabular-nums |
| "Days over 3°C" heading (`h4`) | new rule | 15px | 600 | 1.3 | 0 |
| Day buttons, "Show all N" | `.btn-secondary` | 14px | 500 | 1.2 | 0, tabular-nums |
| Empty and "No day over…" text | `.chart-empty` | 15px | 400 | 1.4 | 0 |
| Axis ticks, tooltips | Chart.js, as the other charts | 12px | 400 | – | – |

## Layout

### Card

- `section.chart-card#history-agree-card`, right before `#history-avg-card` in `.history-charts`. Same 18px radius, `20px 24px 24px` padding (16px on phones, as today), border, shadow and 16px grid gap as every chart card. At 900px and up, add `#history-agree-card` to the full-width list (`grid-column: 1 / -1`) next to `#history-avg-card`.
- Order inside:
  1. `.chart-head`: `h3#history-agree-title` and the `aria-hidden` legend `#history-agree-legend`, wrapping as today.
  2. The hint `p.hint#history-agree-hint`, `margin: -4px 0 16px`, `max-width: 60em` (sits 12px under the head).
  3. `ul#history-agree-stats` (tiles).
  4. `.chart-box` with `canvas#history-agree-chart`, the default height `clamp(240px, 12vw + 192px, 320px)`. No per-card override.
  5. `p.chart-empty#history-agree-empty` (only in the No pairs state, then it directly follows the hint).
  6. `#history-agree-days` (the list).

### Tiles (`ul#history-agree-stats`, class `agree-stats`)

- Grid, `list-style: none`, `padding: 0`, `margin: 0 0 20px`, `gap: 12px`. Three equal columns (`repeat(3, minmax(0, 1fr))`) from 735px up.
- Each `li` reuses the `.stat-label` / `.stat-value` / `.stat-caption` markup, but is a flat tile, not a floating card: `background: var(--band-alt)`, `border-radius: 12px`, `padding: 12px 14px`, no border, no shadow. Hide the coloured dash (`.agree-stats .stat-label::before { display: none; }`), because the tiles cover both slots.
- Values: "1.9°C", "3.5°C", "Open-Meteo" / "MET Norway" / "Neither". The value wraps (`overflow-wrap: anywhere`) rather than overflow.
- **At 734px and below:** two columns; the third tile, Warmer source (class `agree-warmer`), spans both (`grid-column: 1 / -1`).

### Chart

| # | Dataset | Colour | Line | Points | `order` |
|---|---|---|---|---|---|
| 1 | Day (12pm) | `--chart-day` | the temperature chart's Day width, solid, `borderDash []` | `circle`, same radius and hover radius as the temperature chart | 1 |
| 2 | Night (12am) | `--chart-night` | same width, `borderDash [6, 4]` | `rect`, same radii | 2 |
| 3 | Over 3°C / Over 5.4°F | fill `--chart-gap`, border `--surface` | `showLine: false` | `rectRot`, `pointRadius` 6, `pointHoverRadius` 7, `pointBorderWidth` 2 | 0 |

- Keep `data.datasets` in the spec's order; `order` only draws the marks on top. The 2px `--surface` ring lifts each diamond off the line under it (same as the 0020 marks).
- `spanGaps: false`, `tension: 0`, `animation: false`, as the other History charts.
- **Y-axis:** signed, in the user's unit. `suggestedMin: -2`, `suggestedMax: 2` (°C; `-4` and `4` in °F) so a period of near-perfect agreement isn't zoomed into noise. Tick labels "+2°", "0°", "−2°" (U+2212), in `--chart-text`.
- **Zero line:** a scriptable grid colour and width: the 0 tick draws in `--chart-text` at 1.5px, every other grid line in `--chart-grid` at 1px. No dashed or extra threshold lines.
- **X-axis:** `Wx.fmt.day` labels, `autoSkip` on, `maxRotation: 0`, as the temperature chart, so 12 months shows a handful of labels at 400px.
- **Tooltips:** the shared tooltip look; mode and intersect as the temperature chart; `filter` drops dataset 3.
- **Pointer:** in `onHover`, set the canvas `cursor: pointer` only when the hovered point is on a large day, otherwise `default`. No hover guide line, no `--pick` ring.

### Legend glyphs (`#history-agree-legend`)

The same 26 × 10px `.legend-glyph`:

- "Day (12pm)": plain `.legend-item` (default day glyph).
- "Night (12am)": `.legend-night`.
- "Over 3°C" / "Over 5.4°F": new `.legend-gap`. `::before` hidden; `::after` a 7 × 7px square in `--chart-gap`, `border-radius: 0`, `transform: translate(-50%, -50%) rotate(45deg)`. Hide this legend item whenever dataset 3 is left out (no large days).

### Day list (`#history-agree-days`)

- `margin-top: 20px`, `padding-top: 16px`, `border-top: 1px solid var(--hairline)`.
- `h4`: the type above, `--text`, `margin: 0 0 12px`.
- Buttons sit in a `ul.agree-days`: `display: flex`, `flex-wrap: wrap`, `gap: 8px`, `margin: 0`, `padding: 0`, `list-style: none`.
- **Day button:** `.btn-secondary` (accent outline pill) with `min-height: 44px`, `padding: 0 16px`, `white-space: nowrap`, `font-variant-numeric: tabular-nums`, `display: inline-flex`, `align-items: center`, `gap: 8px`. A `::before` diamond (7 × 7px, `--chart-gap`, rotated 45°, `content: ""`, so it isn't read out) ties it to the chart mark. Text: "Oct 24 · 3.6°C".
- **"Show all N":** the last item in the same flex row, same size as a day button, but neutral so it doesn't read as a day: `color: var(--text)`, `border-color: var(--border)`, no diamond. When expanded it is removed (or `hidden`) and the extra buttons join the same row.
- The shared hidden text "Shows this day in the table" uses the existing `.visually-hidden`.
- **No large days:** the heading stays, followed by `p.chart-empty` "No day over 3°C in this period." with no list.

### Table-row highlight (`tr.is-agree-target`)

- Every cell of the row: `background: var(--option-hover)` (opaque, so the sticky date cell still covers cells scrolling under it).
- The date `th`: `font-weight: 700` and a 4px bar on its left, `box-shadow: inset 4px 0 0 var(--chart-gap)`.
- When the same row also holds the viewer's pick (`.is-pick-date`), stack both bars: `box-shadow: inset 3px 0 0 var(--pick), inset 7px 0 0 var(--chart-gap)`. `.is-pick` cells keep their own `--pick-bg` and outline; the target background doesn't override them (put the target rule before the `.is-pick` rules, or use `:not(.is-pick)`).
- Scroll: `row.scrollIntoView({ block: 'center' })`, so the row isn't hidden under the sticky top bar.

### At about 400px

The card is full width in the one-column `.history-charts`, with 16px padding. Tiles go 2 + 1 as above. The legend wraps item by item. The chart follows `.chart-box` with `min-width: 0`. Day buttons wrap onto as many rows as they need (each about 115px wide, so 2 per row on a 336px content box), and "Show all N" wraps with them. The table keeps its own `.table-wrap` horizontal scroll, as today. The page has no sideways scroll.

## Imagery

None. The legend and button diamonds are CSS; the marks are Chart.js point styles.

## Motion

None new. The chart keeps `animation: false`. `scrollIntoView` uses `behavior: 'smooth'` only when `prefers-reduced-motion: no-preference`, otherwise `'auto'`. Buttons keep the existing 150ms colour transition from the global rule.

## States

- **Focus:** day buttons and "Show all N" use the global `:focus-visible` ring (2px `--focus`, offset 3px), following the pill shape. The canvas, tiles, legend and hint get no `tabindex`. The table date cell gets focus via `tabindex="-1"`; the global rule hides its outline, so the row highlight is the visual cue.
- **Hover:** buttons use the `.btn-secondary` hover (`--badge-bg`). Large-day chart points show a pointer cursor and grow by 1px; Day and Night points show the tooltip.
- **Active target:** only one row has `is-agree-target`. The day buttons don't stay pressed.
- **Disabled:** not used. The list never shows disabled buttons.
- **No pairs:** the tiles, chart box and day list are hidden; `#history-agree-empty` shows in `.chart-empty` style right after the hint. The legend is hidden too.
- **No Chart.js:** only the `.chart-box` is hidden; the tiles and day list stay, and the card closes up with no gap.
- **Hidden card:** loading, error, empty period, city gone: `hidden` on the card, so the grid closes up.
- **Dark mode:** token only. `colors()` reads `--chart-gap`, `--chart-day`, `--chart-night`, `--chart-text`, `--chart-grid` and `--surface` on every rebuild, so a scheme or `data-theme` change rebuilds the chart in the dark values.
- **Forced colours:** colours become system colours; Day and Night still differ by dash and marker, and the marks by their diamond shape. The row highlight keeps its `font-weight: 700` date.
