# 0020 Daylight hours: design brief

Spec: `docs/specs/0020-daylight-hours.md`. Precedents: `docs/design/0007-history-redesign.md`, `0018-compare-cities.md`. One new colour token. No new SVG, font or motion.

## Direction

A calm, sunny card that looks like the History charts already on the page. A single warm gold line traces the season, the shortest and longest days stand out as two small shapes on it, and one plain sentence above the chart gives today's number. The compare city reuses the 0018 teal with its short dashes, so it reads as "the other one" on this chart too.

## Tokens

One new token, `--chart-daylight`. Define it on `:root`, in `@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and in `:root[data-theme="dark"]`, right after `--chart-compare` in each block.

| Token | Light | Dark (both blocks) |
|---|---|---|
| `--chart-daylight` | `#a16207` | `#fcd34d` |

Ratios (WCAG formula) against the card background `--surface` (#ffffff light, #1c1c1e dark):

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Daylight line, Shortest and Longest marks, legend glyphs | `--chart-daylight` | `#a16207` | 4.92:1 | `#fcd34d` | 11.8:1 | 3:1 |
| Compare daylight line (unchanged) | `--chart-compare` | `#0f766e` | 5.47:1 | `#2dd4bf` | 9.25:1 | 3:1 |
| Summary line, title, legend text | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| Axis ticks | `--chart-text` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |

**Why gold:** sunlight, and a hue (about 40°) that is clearly apart from the compare teal (about 174°) that shares this chart. It is not `--chart-day` (spec decision 5): orange there means "12pm temperature", gold here means "hours of light". `colors()` in `history.js` gains `daylight`, read from the token on every chart build.

## Type

No new styles. Inter with the existing `--font` stack.

| Style | Uses | Size | Weight | Line height |
|---|---|---|---|---|
| "Daylight" title | `#screen-history .chart-card h3` | 19px (400px) to 21px (desktop), clamp as today | 600 | 1.25 |
| Legend | `.chart-legend` | 13px | 500 | 1.3 |
| Summary `#history-daylight-summary` | new rule | 15px at all widths | 400, `--text`, `font-variant-numeric: tabular-nums`, letter-spacing 0 | 1.45 |
| Axis ticks, tooltips | Chart.js, as the other charts | 12px | 400 | – |

## Layout

### Card

- `section.chart-card#history-daylight-card`, the last child of `.history-charts`, after `#history-avg-card`. Same 18px radius, `20px 24px 24px` padding, border, shadow and 16px gap above it as every chart card.
- Order inside: `.chart-head` (h3 "Daylight" + `aria-hidden` legend `#history-daylight-legend`, wrapping as today), then `p#history-daylight-summary`, then `.chart-box` with the canvas.
- **Summary:** `margin: -4px 0 16px` (sits 12px under the head, 16px above the chart), `max-width: 60em`, `overflow-wrap: anywhere`. One paragraph; the browser wraps it. The " · " between Shortest and Longest is in the text, no extra styling. With a compare city the second sentence follows in the same paragraph.
- **Chart box:** the default `.chart-box` height, `clamp(240px, 12vw + 192px, 320px)`, the same as the temperature chart. No per-card override.

### Chart

| Dataset | Colour | Line | Points | `order` |
|---|---|---|---|---|
| Daylight (main) | `--chart-daylight` | width 2.5, solid, `tension: 0` | `pointRadius` 0, `pointHoverRadius` 4 | 1 |
| Shortest day | fill `--chart-daylight`, border `--surface` | `showLine: false` | `rectRot`, radius 6, hover 7, `pointBorderWidth` 2 | 0 |
| Longest day | fill `--chart-daylight`, border `--surface` | `showLine: false` | `triangle`, radius 6, hover 7, `pointBorderWidth` 2 | 0 |
| Compare · Daylight | `--chart-compare` | width 2.5, `borderDash [2, 3]` | `pointRadius` 0, `pointHoverRadius` 4 | 2 |

- The `--surface` ring lifts each mark off the line it sits on. Marks draw on top (lowest `order`), then the main line, then the compare line underneath; the `data.datasets` array keeps the spec's order.
- **Y-axis:** 0 to 24, `stepSize` 6, labels "0h" to "24h", grid in `--chart-grid`, ticks in `--chart-text`. A polar-day line then sits on the top grid line and a polar-night line on the bottom one, both still visible (2.5px line over a 1px grid line).
- **X-axis:** `Wx.fmt.day` labels, `autoSkip` on, `maxRotation: 0`, as the other charts, so a 12-month period shows a handful of labels at 400px.
- **Tooltips:** as the other charts, "Jun 21: 18h 50m", prefixed by the dataset label when a compare city is set.

### Legend glyphs

Same 26 × 10px `.legend-glyph`; new modifiers on `.legend-item`:

- `.legend-daylight`: `::before` 2px solid line in `--chart-daylight`; `::after` hidden (`display: none`), since the line has no points.
- `.legend-shortest`: `::before` hidden; `::after` a 7 × 7px square in `--chart-daylight`, `border-radius: 0`, `transform: translate(-50%, -50%) rotate(45deg)`.
- `.legend-longest`: `::before` hidden; `::after` an 8 × 7px triangle in `--chart-daylight`, `clip-path: polygon(50% 0, 100% 100%, 0 100%)`, `border-radius: 0`.
- `.legend-compare-daylight`: `::before` `repeating-linear-gradient(90deg, var(--chart-compare) 0 2px, transparent 2px 5px)` (the 0018 compare-day dash); `::after` hidden.

### At about 400px

The card is full width in the one-column `.history-charts`. The legend wraps item by item (items never split), the summary wraps in place, and the canvas follows `.chart-box` width with `min-width: 0`, so a 12-month period with a compare city adds no sideways scroll.

## Imagery

None. Glyphs are CSS; marks are Chart.js point styles.

## Motion

None. The chart keeps `animation: false` like the other History charts, so there is nothing to turn off under `prefers-reduced-motion`.

## States

- **Focus:** the card, canvas, legend and summary are not focusable. Do not give `#history-daylight-chart` a `tabindex` or the `#history-temp-chart:focus-visible` ring. The Tab order is unchanged.
- **Hover:** Chart.js tooltip only; hover radius grows by 1 on the marks and shows a 4px point on the lines.
- **Disabled:** not applicable.
- **Hidden:** loading, error, empty period, city gone, invalid latitude, no Chart.js: the whole card uses `hidden`, so the `.history-charts` grid closes up with no gap left behind.
- **All days equal (polar):** no mark datasets and no Shortest or Longest legend items; the flat line sits on the 0h or 24h grid line.
- **Dark mode:** token only. The chart reads `--chart-daylight`, `--chart-compare` and `--surface` through `colors()` on every rebuild, so a scheme or `data-theme` change rebuilds it in `#fcd34d`, with mark rings in `#1c1c1e`.
- **Forced colours:** colours fall back to system colours; the marks still differ by shape and the compare line by dash.
