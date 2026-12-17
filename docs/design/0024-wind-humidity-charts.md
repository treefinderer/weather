# 0024 Wind and humidity charts: design brief

Spec: `docs/specs/0024-wind-humidity-charts.md`. Precedents: `docs/design/0022-sea-temperature-history.md`, `0020-daylight-hours.md`, `0018-compare-cities.md`. No new colour token, SVG, font or motion.

## Direction

Two more charts in the History stack that look just like the temperature chart: the same orange Day line and blue Night line, the same dashes and markers, the same teal compare lines. People already know how to read them. Only the title, the axis unit and the tile change, so wind and humidity sit quietly in the page and add no new visual style.

## Tokens

No new tokens. Every one below already exists on `:root` and in both dark blocks (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). Everything sits on `--surface` (#ffffff light, #1c1c1e dark). Ratios as worked out in 0020/0022.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Day line, filled round markers, legend glyph | `--chart-day` | `#c2410c` | 5.18:1 | `#ffa94d` | 8.94:1 | 3:1 |
| Night line, filled square markers, legend glyph | `--chart-night` | `#3b5bdb` | 5.67:1 | `#91a7ff` | 7.43:1 | 3:1 |
| Compare Day and Night lines, legend glyphs | `--chart-compare` | `#0f766e` | 5.47:1 | `#2dd4bf` | 9.25:1 | 3:1 |
| Axis ticks | `--chart-text` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Grid | `--chart-grid` | `#e5e5ea` | decorative | `#38383a` | decorative | n/a |
| Titles, legend text, tile values | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| Tile label, captions, empty message | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |

`colors()` in `history.js` already returns all of these; no change to it.

## Type

Inter with the existing `--font` stack. No new styles; only selectors are added.

| Style | Uses | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|---|
| Card titles "Wind", "Humidity" | `#screen-history .chart-card h3` | 19px | 21px | 600 | 1.25 | -0.01em |
| Legend | `.chart-legend` | 13px | 13px | 500 | 1.3 | 0 |
| Axis ticks, tooltips | Chart.js, as the other charts | 12px | 12px | 400 | n/a | 0 |
| Empty message | `.chart-empty` | 15px | 15px | 400 `--muted` | 1.4 | 0 |
| Tile labels "Wind", "Humidity" | `.stat-label` | 14px | 14px | 600 `--muted` | 1.3 | 0 |
| Tile entries "Windiest 31 km/h" | `.uvp-peak` | 17px | 17px | 600 `--text`, tabular-nums | 1.3 | -0.01em |
| Tile captions "Oct 3, Day (12pm)" | `.stat-caption` | 13px | 13px | 400 `--muted` | 1.35 | 0 |

## Layout

### Card order (`.history-charts`, DOM order)

`#history-charts-msg`, Day and night temperature, Satellite pictures, Sea temperature, **Wind**, **Humidity**, Air quality, UV and pollen, Source agreement, Averages, Daylight hours.

### Both cards

- Built like the sea card: `section.chart-card` with `aria-labelledby` the title, `.chart-head` (h3 + `aria-hidden` legend), `.chart-box`, then `p.chart-empty` (hidden).
- At 900px and up, add `#history-wind-card` and `#history-humidity-card` to the `grid-column: 1 / -1` list, so each is full width like the sea card.
- **Chart box height:** the small chart height, `clamp(180px, 6vw + 156px, 220px)`: add both ids to the `#history-air-card .chart-box, ...` selector. That is 180px at 400px and 220px on desktop.
- **Legend:** the existing temperature legend items, so no new glyph CSS:
  - `.legend-item.legend-day` "Day (12pm)" and `.legend-item.legend-night` "Night (12am)".
  - With a compare city, `slotLegend` adds `.legend-compare-day` "Oslo · Day (12pm)" and `.legend-compare-night` "Oslo · Night (12am)", as on the temperature chart.
- **Canvas:** `role="img"`, no `tabindex`, no pick line, no picture link.

### Lines (both charts, `lineConfig` with no pick)

| Dataset | Colour | `borderDash` | Marker |
|---|---|---|---|
| Day (12pm) | `--chart-day` | solid | filled circle |
| Night (12am) | `--chart-night` | `[6, 4]` | filled square |
| "Oslo · Day (12pm)" | `--chart-compare` | `[2, 3]` | triangle |
| "Oslo · Night (12am)" | `--chart-compare` | `[12, 4]` | asterisk |

Widths, point radius (3.5 up to 45 dates, 0 above), hover and `spanGaps: false` exactly as the temperature chart. `animation: false`. X-axis: the table dates with `Wx.fmt.day` labels, `autoSkip`, `maxRotation: 0`, so all History charts line up.

### Axes

- **Wind:** `beginAtZero: true`, `maxTicksLimit: 6`, tick labels the number and unit with a space: "0 km/h", "10 km/h", "20 km/h" for °C users; "0 mph", "5 mph" for °F users. A calm period (all 0) still draws a flat line on the bottom grid line; Chart.js picks a small default range above it, which is fine.
- **Humidity:** `min: 0`, `max: 100`, `stepSize: 20`, labels "0%", "20%" … "100%" (no space before %). A line at 100% sits on the top grid line and is still visible.
- **Tooltips:** shared look. Title "Oct 3"; lines "Day (12pm): 18 km/h", "Night (12am): 84%", prefixed by the city short name for compare lines.

### Empty message

- When the field has no value for the source in the period, hide the legend and `.chart-box`; show `#history-wind-empty` (or `#history-humidity-empty`) directly under the head, in `.chart-empty` (15px, `--muted`, no icon, no box). The card keeps its title and padding, so it reads as a short card with one grey sentence.
- Wording, exactly as the spec: "No wind readings for this source in this period." and "No humidity readings for this source in this period."

### Tiles (`#history-stats`)

- **Order:** the four temperature tiles, Sea temperature (when shown), **Wind**, **Humidity**, Difference (when shown), then air and UV/pollen.
- **Width:** each tile spans two columns (`grid-column: span 2`). On desktop (4 columns) Wind and Humidity share one row as halves; at 400px (2 columns) each is a full row. Hide the label glyph (`.stat-wind .stat-label::before, .stat-humidity .stat-label::before { display: none; }`), since the values can come from either slot, as on the sea tile.
- **Wind tile:** label "Wind"; body `ul.uvp-peaks` with one entry: `p.uvp-peak` "Windiest&nbsp;31&nbsp;km/h", then `p.stat-caption` "Oct 3, Day (12pm)".
- **Humidity tile:** label "Humidity"; `ul.uvp-peaks` with two entries: "Most humid&nbsp;97%" with "Oct 20, Night (12am)", and "Driest&nbsp;41%" with "Oct 5, Day (12pm)". On desktop the two sit side by side when the half tile is wide enough (the 200px `auto-fit` minimum), otherwise stacked; at 400px they stack.
- Use `&nbsp;` between the number and its unit so "31 km/h" never splits across lines.
- **Absent:** no value in the period gives no tile (no empty tile). The grid closes up; if only one of the two shows, it is a half-row tile on desktop and a full row on the phone.

### At about 400px

Both cards are full width in the one-column `.history-charts`, 180px chart boxes. Legends wrap item by item (four items with a compare city wrap onto two lines). The empty message and tile entries wrap. The canvas follows `.chart-box` with `min-width: 0`; tick labels like "20 km/h" fit in the y-axis without sideways scroll.

## Imagery

None. Glyphs are the existing CSS legend items; markers are Chart.js point styles.

## Motion

None. The charts keep `animation: false`, so there is nothing to turn off under `prefers-reduced-motion`.

## States

- **Focus:** nothing new is focusable; the Tab order is unchanged.
- **Hover:** Chart.js tooltip only; markers grow to the hover radius.
- **Disabled:** not applicable.
- **Empty field:** card with empty message, tile absent (see above).
- **Loading, readings error, empty period, city gone, no Chart.js:** both cards `hidden` with the others; the grid closes up. Without Chart.js the tiles still show.
- **Units:** °C/°F rebuilds the Wind chart and tile at once (axis, tooltip, tile change unit); Humidity is unchanged.
- **Dark mode:** tokens only. The charts read `--chart-day`, `--chart-night`, `--chart-compare`, `--chart-grid` and `--chart-text` on every rebuild, so a scheme or `data-theme` change redraws them in the dark values.
- **Forced colours:** lines become system colours; Day, Night and compare still differ by dash and marker shape.
