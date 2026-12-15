# 0023 Daily rain and snow totals: design brief

Spec: `docs/specs/0023-daily-rain-snow-totals.md`. Precedents: `docs/design/0018-compare-cities.md` (compare colour, dashes, markers), `0022-sea-temperature-history.md` (card, tile and legend patterns). This is the site's first bar chart. No new colour token, SVG, font or motion.

## Direction

A plain rain-gauge chart: one solid blue bar per day, so wet spells and dry gaps read at a glance, with snow as a thin graphite (light) or snow-white (dark) dashed line floating over the bars on its own axis. The compare city stays the same single teal as everywhere else in History, but it never looks like a main bar: it is a hollow outline next to each main bar for short periods, and a dotted line for long ones. Every dataset differs from every other by shape (filled bar, hollow bar, dotted line, dashed line with diamonds, dash-dot line with triangles), so the chart still reads in greyscale and forced colours.

## Tokens

No new tokens. Everything below already exists on `:root` and in both dark blocks (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`), so both dark paths get the same values without any CSS change to the token blocks. The card and tiles sit on `--surface` (#ffffff light, #1c1c1e dark). Ratios by the WCAG formula.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Main precipitation bars (fill), legend glyph, Total and Wettest label glyph | `--chart-night` | `#3b5bdb` | 5.67:1 | `#91a7ff` | 7.43:1 | 3:1 |
| Main snow line and diamond markers, legend glyph | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 3:1 |
| Compare precipitation (bar outline or dotted line), compare snow line and triangles, compare glyphs | `--chart-compare` | `#0f766e` | 5.47:1 | `#2dd4bf` | 9.25:1 | 3:1 |
| Marker halo (`pointBorderColor`) | `--surface` | `#ffffff` | n/a | `#1c1c1e` | n/a | n/a |
| Chart title, legend text, tile values, snow line in the tile, compare line in the tile | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| Hint, tile labels, captions, " of 6", empty and error messages, "–" | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Axis ticks | `--chart-text` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Horizontal grid | `--chart-grid` | `#e5e5ea` | decorative | `#38383a` | decorative | n/a |
| Compare line separator in the Total tile | `--hairline` | `#d2d2d7` | decorative | `#38383a` | decorative | n/a |

**Why these colours.**
- Blue (`--chart-night`) for precipitation is the conventional "water" colour and is already a chart colour in both themes.
- Snow uses `--text`, not another hue. It is the existing token with the most separation from the blue bars it crosses: about 3.0:1 light and 2.2:1 dark against `--chart-night`, against about 1.1 to 1.5:1 for `--chart-day`, `--chart-gap` and `--aqi-extremely-poor`. It also reads as "snow white" in dark mode, and it is far from teal (2.5:1 light).
- Compare keeps `--chart-compare` (0018).
- `colors()` in `history.js` already returns `night`, `compare`, `surface`, `grid` and `text` (`text` is `--chart-text`). Add one key, `snow: v("--text")`, read on every build like the others.

## Type

Inter with the existing `--font` stack. Only selectors are added. Phone means 734px and below (about 400px), desktop 735px and up.

| Style | Uses | Phone | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|---|
| Card title "Rain and snow" | `#screen-history .chart-card h3` | 19px | 21px | 600 | 1.25 | -0.01em |
| Legend | `.chart-legend` | 13px | 13px | 500 | 1.3 | 0 |
| Hint under the title | `.hint` | 14px | 14px | 400 `--muted` | 1.43 | 0 |
| Axis ticks, tooltip | Chart.js, as the other charts | 12px | 12px | 400 | n/a | 0 |
| Empty or error text | `.chart-empty` | 15px | 15px | 400 `--muted` | 1.4 | 0 |
| Tile label | `.stat-label` | 14px | 14px | 600 `--muted` | 1.3 | 0 |
| Tile value "23.4 mm", "18.2 mm", "3" | `.stat-value` | 28px | up to 34px (existing clamp) | 600, tabular-nums | 1.1 | -0.02em |
| " of 6" in Dry days | new `.stat-of` | 0.6em (about 17px) | 0.6em (about 20px) | 500 `--muted` | inherits | 0 |
| "Snow 4 cm" | new `.precip-snow` | 15px | 15px | 600 `--text`, tabular-nums | 1.35 | 0 |
| Tile caption | `.stat-caption` | 13px | 13px | 400 `--muted` | 1.35 | 0 |
| "Oslo 12 mm · 6 of 6 days" | new `.precip-compare` | 14px | 14px | 500 `--text`, tabular-nums | 1.35 | 0 |

## Layout

### Order in History

- **Cards** (`.history-charts`, DOM order): `#history-charts-msg`, Day and night temperature, Satellite pictures, Sea temperature, **Rain and snow**, Air quality, UV and pollen, Source agreement, Averages, Daylight hours. The new card goes after `#history-sea-card` and before `#history-air-card` even when the sea card is hidden, so it is always directly before Air quality.
- **Tiles** (`#history-stats`): the four temperature tiles, Sea temperature, then **Total precipitation, Wettest day, Dry days**, then Difference (compare), Air quality peak, UV and pollen peak.

### Card "Rain and snow"

- **Markup:** `<section class="chart-card" id="history-precip-card" aria-labelledby="history-precip-title" hidden>` with:
  1. `.chart-head`: `<h3 id="history-precip-title">Rain and snow</h3>` and `<p class="chart-legend" id="history-precip-legend" aria-hidden="true">`.
  2. `<p class="hint" id="history-precip-hint">Daily totals from Open-Meteo, for every source. A day's total is added just after midnight in the city.</p>`. Styling: `margin: -8px 0 16px; max-width: 60ch;`. The head's 16px bottom margin then leaves 8px above the hint and 16px below it.
  3. `<div class="chart-box" id="history-precip-box"><canvas id="history-precip-chart" role="img"></canvas></div>`. There is no `tabindex`.
  4. `<p class="chart-empty" id="history-precip-msg" hidden></p>`. It holds the empty text or the error text.
- **Width:** at 900px and up, add `#history-precip-card` to the `grid-column: 1 / -1` list, so the card runs full width like the sea card. On desktop the plot is then about 800px wide.
- **Height:** `#history-precip-box { height: clamp(220px, 4vw + 204px, 260px); }`. That is 220px at 400px and 260px on wide screens. The card is taller than the 180 to 220px air and sea charts, because thin bars and a second axis need the room. It is shorter than the temperature chart.
- **At 400px:** the screen has 16px padding and the card has 16px padding, so the content is about 336px wide. The left axis takes about 32px ("0.25 in" or "10 mm"). When a snow line is drawn, the right axis takes about 30px. That leaves about 275px of plot. Chart.js keeps `responsive: true` and `maintainAspectRatio: false` inside the `min-width: 0` box, so 365 bars are drawn inside the plot and never widen the page.
- **Legend at 400px:** the items wrap one by one under the title, as today. Long city names must not overflow, so add `#history-precip-legend .legend-item { max-width: 100%; overflow-wrap: anywhere; }`. The glyph keeps `flex: none`.

### Bars: width and spacing

Chart.js `bar` datasets on a category x-axis. Choose the band by `n`, the number of x-axis dates (not the period name), so custom ranges follow the same rules. Main bars have `borderWidth: 0`. Use `borderRadius: 2` for `n` ≤ 31 and `0` above, with `borderSkipped: "start"`. `grouped: true` (the default) sets main and compare side by side, main first, on the left.

| `n` (typical period) | Datasets that are bars | `categoryPercentage` | `barPercentage` | `maxBarThickness` | Bar width at about 400px (275px plot) | Desktop (about 800px plot) |
|---|---|---|---|---|---|---|
| ≤ 14 (7d) | main only | 0.7 | 0.9 | 28 | about 25px, gap about 14px | 28px (capped) |
| ≤ 14 | main + compare | 0.8 | 0.9 | 18 | about 14px each, pair gap about 8px | 18px each (capped) |
| 15–31 (30d) | main only | 0.85 | 0.9 | 20 | about 7px, gap about 2px | 20px (capped) |
| 15–31 | main + compare | 0.9 | 0.9 | 12 | about 3.7px each, pair gap about 1px | 12px each (capped) |
| 32–100 (90d) | main only (compare is a line) | 0.9 | 1.0 | none | about 2.7px, gap about 0.3px | about 8px, gap about 1px |
| > 100 (12m) | main only (compare is a line) | 1.0 | 1.0 | none | about 0.75px, no gap | about 2.2px, no gap |

- At 12 months the bars run together into a solid "skyline". Wet spells read as filled blocks and dry spells as empty baseline. That is intended, and the tiles carry the exact numbers.
- The x-axis has `grid.display: false` (vertical lines would fight thin bars) and ticks `Wx.fmt.day` with `autoSkip: true`, `autoSkipPadding: 12` and `maxRotation: 0`, as the other charts. Dates with no row are `null` values, so they are true gaps.

### Datasets: exact styles

Line datasets have `tension: 0`, `spanGaps: false`, `yAxisID` as shown, and the scriptable point radius described under the table. `order` keeps lines over bars and main over compare. Chart.js draws a higher `order` first, so a lower number sits on top. The `data.datasets` array order stays as the spec says: "Paris · Precipitation", "Oslo · Precipitation", "Paris · Snowfall", "Oslo · Snowfall". Without a compare city the labels are plain "Precipitation" and "Snowfall".

| Dataset | Type | Axis | Colour | Fill | `borderWidth` | `borderDash` | `pointStyle` / marker | `order` |
|---|---|---|---|---|---|---|---|---|
| Main precipitation | `bar` | `y` (left) | `--chart-night` | `backgroundColor` `--chart-night` (solid) | 0 | n/a | `pointStyle: "rect"` (tooltip swatch only) | 3 |
| Compare precipitation, `n` ≤ 31 | `bar` | `y` | `borderColor` `--chart-compare` | `backgroundColor: "transparent"` (hollow) | 1.5 when `n` ≤ 14, 1 when 15–31 | n/a | `pointStyle: "rect"`, `borderSkipped: false` (all four sides drawn) | 3 |
| Compare precipitation, `n` > 31 | `line` | `y` | `--chart-compare` | none | 2 | `[2, 3]` (dotted) | none: `pointRadius: 0`, `pointHoverRadius: 3`, `pointHitRadius: 6` | 2 |
| Main snow | `line` | `y1` (right) | `--text` | none | 2 | `[6, 4]` (dashed) | `rectRot` (diamond), filled `--text`, `pointBorderColor` `--surface`, `pointBorderWidth: 1.5` | 0 |
| Compare snow | `line` | `y1` | `--chart-compare` | none | 2 | `[12, 3, 2, 3]` (dash-dot) | `triangle`, filled `--chart-compare`, `pointBorderColor` `--surface`, `pointBorderWidth: 1.5` | 1 |

- **Snow markers only on snow days:** the snow lines use a scriptable `pointRadius`. It is 0 when the value is `null` or below 0.1 cm. Otherwise the diamond is 4 (`n` ≤ 45) or 2.5 (`n` > 45), and the triangle 4.5 or 3, because a triangle looks smaller than a diamond. `pointHoverRadius` is that value plus 1.5, and `pointHitRadius` is 6. Zero days are still drawn as values on the 0 line, and missing days are gaps.
- **Each snow line is drawn only for a city** with at least one date at 0.1 cm or more. The `y1` axis exists only when at least one snow line is drawn.
- **Telling them apart without colour:**
  - Main precipitation is the only filled shape.
  - Compare precipitation is a hollow box (31 days or fewer) or a fine dotted line with no markers (more than 31 days).
  - Main snow is a medium dash with diamonds on the right axis.
  - Compare snow is a long dash-dot with triangles.
  - The two teal lines (compare precipitation `[2, 3]` with no markers, compare snow `[12, 3, 2, 3]` with triangles) differ in rhythm and in markers, and their units differ on the axes.
- **The surface halo** on the snow markers keeps them visible where they sit on a blue bar or the teal line.
- **Narrow compare bars:** in the 15–31 band at 400px, a hollow bar is about 3.7px wide with a 1px border, so it shows a thin teal frame beside a solid blue bar. The fixed order (main left, compare right) and the shape are the cues. Wider screens show a clear hollow box.

### Axes

- **Left `y` (precipitation):**
  - `beginAtZero: true` and `maxTicksLimit: 5`.
  - `suggestedMax` is 5 (mm) or 0.2 (in), so a near-dry period doesn't blow 0.1 mm up to full height.
  - Tick text is the number with trailing zeros trimmed plus the unit, for example "0", "5 mm", "10 mm" or "0.25 in". Tick colour `--chart-text`, grid `--chart-grid`, axis border off.
- **Right `y1` (snow):**
  - `position: "right"`, `beginAtZero: true`, `suggestedMax` 2 (cm) or 1 (in), `maxTicksLimit: 5`.
  - Ticks "2 cm" or "0.5 in" in `--chart-text`.
  - `grid.drawOnChartArea: false`, so only the left axis draws gridlines.
- The unit on every tick tells the two axes apart without colour.

### Tooltip

- `interaction: { mode: "index", intersect: false }`. A tap or hover anywhere in a date's column shows the tooltip, which matters for 1px bars and for gaps.
- The shared tooltip look stays: `usePointStyle` and the `--chart-grid` border. Each line's swatch is its dataset's point style: a solid square, a hollow square for compare bars, a teal square for the compare line (since it has no marker, set `pointStyle: "line"` for its tooltip swatch), a diamond or a triangle.
- The title is "Oct 3". Each line reads, for example, "Paris · Precipitation: 18.2 mm". A date with no row for that city shows "Paris · Precipitation: Not recorded".

### Legend glyphs (HTML, `aria-hidden`)

These use the same 26 × 10px `.legend-glyph`. Bars have no line: their `::before` is `display: none`.

- `.legend-precip`: `::after` is a 10 × 10px square, `border-radius: 1px`, `background: var(--chart-night)`.
- `.legend-compare-bar`: `::after` is a 10 × 10px square, `border-radius: 0`, `background: transparent`, `border: 1.5px solid var(--chart-compare)`, `box-sizing: border-box`.
- `.legend-compare-precip-line`: `::before` is `repeating-linear-gradient(90deg, var(--chart-compare) 0 2px, transparent 2px 5px)` and `::after` is `display: none`.
- `.legend-snow`: `::before` is `repeating-linear-gradient(90deg, var(--text) 0 6px, transparent 6px 10px)`. `::after` is a 6 × 6px diamond: `background: var(--text)`, `border-radius: 0`, `transform: translate(-50%, -50%) rotate(45deg)`.
- `.legend-compare-snow`: `::before` is `repeating-linear-gradient(90deg, var(--chart-compare) 0 12px, transparent 12px 15px, var(--chart-compare) 15px 17px, transparent 17px 20px)`. `::after` is an 8 × 7px triangle: `background: var(--chart-compare)`, `border-radius: 0`, `clip-path: polygon(50% 0, 100% 100%, 0 100%)`.
- The legend lists the drawn datasets in array order. The compare precipitation item switches between `.legend-compare-bar` and `.legend-compare-precip-line` with `n`.
- **`forced-colors: active`:** `.legend-precip` and the snow `::after` get `background: CanvasText`; `.legend-compare-bar` gets `border-color: CanvasText`. The gradient lines need `forced-color-adjust: none` on these glyphs so the dashes stay visible.

### Tiles

The three tiles are `li.stat` in `#history-stats`, right after `li.stat-sea`, with the same padding, 18px radius, border and shadow as every `.stat`.

| Tile | Class | Desktop (4 columns) | Phone (2 columns) | Label glyph |
|---|---|---|---|---|
| Total precipitation | `stat-precip-total` | `grid-column: span 2` | `grid-column: 1 / -1` | 8 × 10px block in `--chart-night` (a mini bar): `.stat-precip-total .stat-label::before, .stat-precip-wet .stat-label::before { width: 8px; height: 10px; border-radius: 1px; background: var(--chart-night); }` |
| Wettest day | `stat-precip-wet` | 1 column | 1 column | same mini bar |
| Dry days | `stat-precip-dry` | 1 column | 1 column | none (`display: none`) |

So on desktop the three tiles fill one row of four. On a phone, Total is a full row and Wettest and Dry sit side by side below it. Nothing is left as an empty half-cell.

- **Total precipitation:**
  - `.stat-value` shows "23.4 mm".
  - Then, only when there is snow, `<p class="precip-snow">Snow&nbsp;4&nbsp;cm</p>`, with `margin: 4px 0 0`.
  - Then `.stat-caption` "6 of 6 days recorded".
  - Then, only with compare rows, `<p class="precip-compare">`: `margin: 10px 0 0; padding-top: 10px; border-top: 1px solid var(--hairline); display: flex; align-items: center; gap: 8px; overflow-wrap: anywhere;`. It starts with a 10 × 10px hollow-square glyph (`::before`, `flex: none`, `border: 1.5px solid var(--chart-compare)`, `box-sizing: border-box`), which matches the compare bars. The text is "Oslo 12 mm · 6 of 6 days".
- **Wettest day:** `.stat-value` shows "18.2 mm" and `.stat-caption` shows "Oct 3". With no wet day, the value is `.stat-value.stat-none` "–" and the caption "No rain or snow".
- **Dry days:**
  - The value is `<p class="stat-value">3<span class="stat-of"> of 6</span></p>`, with `.stat-of { font-size: 0.6em; font-weight: 500; color: var(--muted); letter-spacing: 0; }`.
  - The caption is "Days with no rain or snow".
  - Even "120 of 365" fits the roughly 146px half-tile content width at 400px without breaking.
- Tiles are not focusable and have no `title`. They are absent (not rendered) when the card shows the empty or error message, or when the table is missing.

### At about 400px, in summary

The card is a full-width single column with 16px padding. The legend wraps item by item and the hint wraps under it. The chart is 220px tall, with about 275px of plot when both axes are shown. Bar widths are as in the table. Tiles: Total is a full row, Wettest and Dry are halves. There is no sideways page scroll for any period, with or without a compare city.

## Imagery

None. No SVG is needed: the glyphs are CSS and the markers are Chart.js point styles.

## Motion

None. The chart keeps `animation: false` like every other History chart, so nothing needs turning off under `prefers-reduced-motion`.

## States

- **Focus:** nothing new is focusable. The canvas has no `tabindex`, and the legend, hint and tiles are static, so the Tab order is unchanged. Values are available as text in the tiles and in the canvas `aria-label`.
- **Hover:** bars keep their colours (`hoverBackgroundColor` and `hoverBorderColor` equal the normal values). The index tooltip is the only hover feedback. Snow markers grow by 1.5 on hover.
- **Disabled:** not applicable.
- **Empty** (no rows in the period): the card is shown with its title and hint. The legend and `#history-precip-box` are hidden, and `#history-precip-msg` shows "No daily totals yet for this period. Each day's total is added just after midnight in the city." in `--muted`. Tiles are absent.
- **Error** (any other load error): the same layout, with "Rain and snow totals couldn't be loaded." in `--muted`, as the sea card's error. Tiles are absent and the rest of History renders.
- **Missing table, or demo `precip` missing or `null`:** the card stays `hidden` and no tiles are drawn, so History looks exactly as today.
- **No Chart.js:** unlike the other chart cards, this card stays visible. Only the legend and `#history-precip-box` are hidden. The title, hint, messages and the three tiles still show.
- **Compare failed or empty:** no compare dataset, no compare legend item and no `.precip-compare` line. Labels go back to plain "Precipitation" and "Snowfall".
- **Loading:** no spinner. The card and tiles appear when the reply arrives.
- **Units:** switching between °C and °F rebuilds the chart (axes, ticks, `suggestedMax`, tooltips, `aria-label`) and the tiles, with no request.
- **Dark mode:** tokens only. The chart reads `--chart-night`, `--text`, `--chart-compare`, `--surface`, `--chart-text` and `--chart-grid` through `colors()` on every rebuild. Both a system scheme change (`prefers-color-scheme: dark` with no `data-theme`) and `data-theme="dark"` on a light system redraw the bars, lines and marker halos in the dark values. The CSS glyphs and tiles follow the tokens directly.
- **Forced colours:** lines and fills become system colours. The datasets still differ by filled versus hollow bar, dash pattern and marker shape.
