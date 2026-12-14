# 0022 Sea temperature history: design brief

Spec: `docs/specs/0022-sea-temperature-history.md`. Precedents: `docs/design/0015-air-quality-history.md`, `0016-uv-pollen-history.md`, `0020-daylight-hours.md`, `0021-source-agreement.md`. No new colour token, SVG, font or motion.

## Direction

Sea temperature is one more quiet line on the city card and one more small chart in History, in the same calm family as air quality. It reuses the Day orange and Night blue, because it is read the same way (12pm and 12am), but it is drawn with hollow markers and a thinner line, so a glance tells "water" from "air" without relying on colour. Where there is no sea, nothing changes at all.

## Tokens

No new tokens. Everything below already exists on `:root` and in both dark blocks (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). The card line, chart and tile all sit on `--surface` (#ffffff light, #1c1c1e dark). Ratios by the WCAG formula.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Card value "19°C", tile entries, chart title, legend text | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| "Sea:" label, captions, hint, error text | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Sea Day line, its marker rings, legend glyph | `--chart-day` | `#c2410c` | 5.18:1 | `#ffa94d` | 8.94:1 | 3:1 |
| Sea Night line, its marker rings, legend glyph | `--chart-night` | `#3b5bdb` | 5.67:1 | `#91a7ff` | 7.43:1 | 3:1 |
| Marker fill (hollow centre) | `--surface` | `#ffffff` | n/a | `#1c1c1e` | n/a | n/a |
| Axis ticks | `--chart-text` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Grid | `--chart-grid` | `#e5e5ea` | decorative | `#38383a` | decorative | n/a |

`colors()` in `history.js` already returns `day`, `night`, `text`, `grid` and `surface`; the sea chart reads them on every build, so no `colors()` change is needed.

## Type

Inter with the existing `--font` stack. Every style already exists; only selectors are added.

| Style | Uses | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|---|
| Card sea line | same rule as `.city-air` | 15px | 15px | "Sea:" 500 `--muted`; value 600 `--text`, tabular-nums | 1.4 | 0 |
| Card sea caption | `.city-caption` | 14px | 14px | 400 `--muted` | 1.43 | 0 |
| Chart title "Sea temperature" | `#screen-history .chart-card h3` | 19px | 21px | 600 | 1.25 | -0.01em |
| Legend | `.chart-legend` | 13px | 13px | 500 | 1.3 | 0 |
| Axis ticks, tooltip | Chart.js, as the other charts | 12px | 12px | 400 | n/a | 0 |
| Error text | `.chart-empty` | 15px | 15px | 400 `--muted` | 1.4 | 0 |
| Tile label "Sea temperature" | `.stat-label` | 14px | 14px | 600 `--muted` | 1.3 | 0 |
| Tile entry "High 21°C" | same rule as `.uvp-peak` | 17px | 17px | 600 `--text`, tabular-nums | 1.3 | -0.01em |
| Tile entry caption | `.stat-caption` | 13px | 13px | 400 `--muted` | 1.35 | 0 |
| Source hint | `.hint` | 14px | 14px | 400 `--muted` | 1.43 | 0 |
| Footer credit | `.footer p` | 13px | 13px | 400 | 1.5 | 0 |

## Layout

### City card: "Sea: 19°C"

- **Element:** `<p class="city-air city-sea">`, inside `.city-summary`, right after the weather summary's own `.city-caption` and before `p.city-air` (the air line with its UV/pollen chip). Reusing `.city-air` gives the 15px type, 12px top margin (10px at 734px and below) and `overflow-wrap: anywhere` for free.
- **Content:** `<span class="city-air-label">Sea:</span>&nbsp;<span class="city-sea-num">19°C</span>`, with the whole line `white-space: nowrap` (it is about 75px wide, so it never needs to wrap). `.city-sea-num` is weight 600, tabular-nums, `--text`.
- **Caption:** when the spec asks for one, `<p class="city-caption city-air-caption city-sea-caption">Night (12am), Dec 3</p>` directly after the sea line, `margin: 2px 0 0` (inherited from `.city-air-caption`). It wraps normally.
- **Spacing with the air line:** sea and air read as one group, so the air line moves closer:
  - `.city-sea + .city-air { margin-top: 6px; }` (no sea caption)
  - `.city-sea-caption + .city-air { margin-top: 8px; }` (after the sea caption)
  - The air line's own caption and UV/pollen chip are unchanged; the chip still sits at the end of the air line and wraps to its next line at 400px, as in 0016.
- **No weather summary** (card has only the "no readings" `.lede`): the sea line follows the `.lede` with `margin-top: 8px` (extend `.city-card > .lede + .city-air` to cover `.city-sea`, which it already does by class), then its caption, then the air line with the gaps above. When `.city-media` follows the sea line or its caption directly, keep the 16px gap: extend `.city-card > .lede + .city-media, .city-card > .city-air + .city-media` with `.city-card > .city-sea-caption + .city-media`.
- **At 400px** (card content about 336px): line 1 "Sea: 19°C", optional caption, then "Air quality: ● 32 · Fair · PM2.5 8.4 µg/m³", then the chip on the next line. Nothing scrolls sideways.
- **Absent:** no row or a failed query gives no `.city-sea` and no caption, so the card is pixel-identical to today.

### Order in History

- **Tiles** (`#history-stats`): Day high, Night low, Day average, Night average, **Sea temperature**, then Difference (compare, 0018), Air quality peak, UV and pollen peak.
- **Cards** (`.history-charts`), in DOM order: `#history-charts-msg`, Day and night temperature, Satellite pictures, **Sea temperature**, Air quality, UV and pollen, Source agreement, Averages, Daylight hours. Compare (0018) stays inside the temperature chart and the tile list; it is never drawn on the sea chart.
- **Why after the picture card:** the picture card is the temperature chart's companion (pointing at a temperature shows its picture). At 900px and up they share a row (`1fr 360px`), and at 400px the picture sits right under the chart so a tap shows the picture on screen. Putting the sea card between them would split that pair. After the picture card, the sea card is the next *chart* after the temperature chart and sits directly below it, full width, on desktop. QA's check 7 should therefore skip `.pic-card` when it looks for "the next chart card".

### Chart card "Sea temperature"

- `<section class="chart-card" id="history-sea-card" aria-labelledby="history-sea-title" hidden>`, after `#history-pic-card` and before `#history-air-card`.
- At 900px and up, add `#history-sea-card` to the `grid-column: 1 / -1` list.
- **Head:** `.chart-head` with `<h3 id="history-sea-title">Sea temperature</h3>` and `<p class="chart-legend" id="history-sea-legend" aria-hidden="true">` holding two items: `.legend-item.legend-sea-day` "Day (12pm)" and `.legend-item.legend-sea-night` "Night (12am)".
- **Box:** `<div class="chart-box" id="history-sea-box"><canvas id="history-sea-chart" role="img"></canvas></div>`, sized like the air chart: extend the selector to `#history-air-card .chart-box, #history-uvp-card .chart-box, #history-sea-card .chart-box` (180px at 400px, 220px on desktop).
- **Error:** `<p class="chart-empty" id="history-sea-msg" hidden>Sea temperature couldn't be loaded.</p>` after the box.
- **Canvas:** no `tabindex`, no pick line, no hover selection, no picture link.

**Lines.** Same day/night convention as the temperature chart (Day solid with round markers, Night dashed with square markers), but set apart from the air temperature and compare lines by line weight and hollow markers, not by colour:

| Dataset label | Colour | Width | `borderDash` | `pointStyle` | Marker |
|---|---|---|---|---|---|
| "Sea · Day (12pm)" | `--chart-day` | 2 | `[]` | `circle` | hollow: `pointBackgroundColor` `--surface`, `pointBorderColor` `--chart-day`, `pointBorderWidth` 2 |
| "Sea · Night (12am)" | `--chart-night` | 2 | `[6, 4]` | `rect` | hollow: fill `--surface`, border `--chart-night`, `pointBorderWidth` 2 |

- Point radius: 3.5 with 45 or fewer dates, 0 above (the existing rule), `pointHoverRadius` 5, `pointHoverBorderWidth` 2, `pointHitRadius` 8. `spanGaps: false`, `tension: 0`, `animation: false`.
- How it differs from the other temperature lines: air temperature uses 2.5px lines and filled circle/square markers; compare uses `--chart-compare` with `[2, 3]` / `[12, 4]` dashes and triangle/asterisk markers. The sea chart never shares a canvas with either, and its title, legend and tooltip all say "Sea".
- **X-axis:** the table's dates and `Wx.fmt.day` labels, identical to the temperature chart (`autoSkip`, `maxRotation: 0`), so the two charts line up. Missing values are `null` gaps.
- **Y-axis:** the chosen unit, same tick format as the temperature chart, ticks in `--chart-text`, grid in `--chart-grid`, `beginAtZero: false`, `maxTicksLimit: 6`. Sea temperature changes slowly, so keep a minimum visible span: `suggestedMin`/`suggestedMax` are the period's min and max minus/plus 1°C (2°F), widened around their midpoint to at least 4°C (7°F). A steady sea then looks steady instead of jagged.
- **Tooltip:** shared look (`usePointStyle`, `--chart-grid` border). Title "Oct 3"; line "Sea · Day (12pm): 19°C".
- **aria-label**, in the chosen unit, whole degrees as `Wx.fmt.temp`:
  - Both slots: "Sea temperature, Sep 28 to Oct 27. Day 18 to 21°C, night 17 to 20°C."
  - Min equals max: "Day 19°C".
  - One slot without values: "Day 18 to 21°C, night not recorded."
  - The dates are the period's first and last table dates.

### Legend glyphs

The 26 × 10px `.legend-glyph`, with hollow markers to match the chart:

- `.legend-sea-day`: `::before` solid 2px `--chart-day` (the default); `::after` 7 × 7px circle, `background: var(--surface)`, `box-shadow: inset 0 0 0 2px var(--chart-day)`.
- `.legend-sea-night`: `::before` `repeating-linear-gradient(90deg, var(--chart-night) 0 6px, transparent 6px 10px)`; `::after` 7 × 7px square, `border-radius: 0`, `background: var(--surface)`, `box-shadow: inset 0 0 0 2px var(--chart-night)`.
- In `forced-colors: active`, give both `::after` a `border: 2px solid CanvasText` instead of the shadow, so the marker still shows.

### Tile "Sea temperature"

- `li.stat.stat-sea`, the fifth item of `#history-stats`, spanning the full row (`grid-column: 1 / -1`), as the air and UV tiles do. A fifth tile alone in one cell would leave an empty row on desktop and a lone half on the phone. Same padding, radius, border and shadow as `.stat`.
- Hide the label glyph (`.stat-sea .stat-label::before { display: none; }`), since the values can come from either slot.
- **Label:** "Sea temperature".
- **Body:** `<ul class="uvp-peaks sea-peaks">` (reuse the 0016 grid: `repeat(auto-fit, minmax(min(100%, 200px), 1fr))`, gap `12px 24px`). Desktop: High and Low side by side. 400px (tile content about 300px): stacked.
- **Each entry:** `<p class="uvp-peak">High&nbsp;21°C</p>` then `<p class="stat-caption">Oct 3, Day (12pm)</p>`; the same for "Low 17°C". "High" and "Low" are in `--text` like the number.
- **Not rendered:** no non-null value in the period, or a load error. There is no empty tile.

### Source hint

- `<p class="hint" id="history-sea-hint" hidden>Sea temperature is from Open-Meteo Marine for every source.</p>`, inside `.history-source-field`, right after `#history-air-hint`. It shares the 420px max width.
- Margin: `margin-top: 8px` when it is the only visible hint, `4px` after a visible hint (`.history-source-field .hint:not([hidden]) + #history-sea-hint { margin-top: 4px; }`).
- Add `history-sea-hint` to the fieldset's `aria-describedby`.
- Shown only when the sea chart has values. It stays hidden in the error state, because it describes values that aren't there.

### Footer

A new `<p>` right after the air quality credit and before "Imagery", with the existing `.footer p` and `a` styles. Expected wording (the developer confirms it against the licence page): "Sea temperature from <a href="https://open-meteo.com/">Open-Meteo Marine</a> (<a href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>)."

### At about 400px

The sea card is full width in the one-column `.history-charts` with 16px padding, under the picture card. The legend wraps under the title item by item. The canvas follows `.chart-box` with `min-width: 0`. The tile stacks High over Low. No sideways page scroll.

## Imagery

None. The spec asks for no new SVG. Glyphs are CSS; markers are Chart.js point styles.

## Motion

None. The chart keeps `animation: false`, so there is nothing to turn off under `prefers-reduced-motion`.

## States

- **Focus:** nothing new is focusable. The canvas, legend, tile and card line get no `tabindex`; the Tab order is unchanged. The footer links use the existing link focus ring (`--focus`, 5.6:1 on both surfaces).
- **Hover:** Chart.js tooltip only; markers grow to radius 5. No hover on the card line or tile.
- **Disabled:** not applicable.
- **Empty or inland** (no non-null value, no rows, missing table): card, tile and hint absent (`hidden`); the grid closes up and History looks exactly as today. Card line absent.
- **Error** (any other sea error): card shown with its title; legend and `#history-sea-box` hidden; `#history-sea-msg` shown directly under the head. Tile and hint absent.
- **No Chart.js:** the whole sea card is hidden along with the other chart cards; the tile still shows when there are values.
- **Loading:** no spinner. Sea parts appear when their reply arrives.
- **Units:** °C/°F rebuilds the chart, the tile and the card line.
- **Dark mode:** tokens only. The chart reads `--chart-day`, `--chart-night`, `--surface`, `--chart-text` and `--chart-grid` on every rebuild, so a scheme or `data-theme` change redraws the lines and the hollow centres in the dark values.
- **Forced colours:** lines become system colours; Day and Night still differ by dash and marker shape.
