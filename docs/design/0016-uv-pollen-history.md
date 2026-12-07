# 0016 UV and pollen history: design brief

Spec: `docs/specs/0016-uv-pollen-history.md`. Precedent: `docs/design/0015-air-quality-history.md`. No new SVG, font, motion or colour token.

## Direction

UV and pollen are one more quiet part of the 0015 air display, not a new feature area. On the card they are a small neutral chip at the end of the air line. In History they get one more chart card and one more full-width tile. Bands are always words in `--text`. Colour only helps tell the chart lines apart, and each line also has its own dash pattern and marker.

## Tokens

There are no new tokens. Every colour below already exists on `:root` and in both dark overrides (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). The chip, chart and tile sit on `--surface` (#ffffff light, #1c1c1e dark), and the chip's own fill is `--badge-bg`. Ratios use the WCAG formula.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| UV line and legend | `--chart-day` | `#c2410c` | 5.18:1 on #fff | `#ffa94d` | 8.94:1 on #1c1c1e | 3:1 |
| Alder line and legend | `--chart-night` | `#3b5bdb` | 5.67:1 | `#91a7ff` | 7.43:1 | 3:1 |
| Birch line and legend | `--aqi-extremely-poor` | `#7d2181` | 8.73:1 | `#b87fd6` | 5.71:1 | 3:1 |
| Grass line and legend | `--ok` | `#1e7a3a` | 5.38:1 | `#30d158` | 8.41:1 | 3:1 |
| Axis ticks and titles | `--chart-text` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Grid | `--chart-grid` | as today | n/a | as today | n/a | decorative |
| Chip fill | `--badge-bg` | `#e8e8ed` | n/a | `#2c2c2e` | n/a | n/a |
| Chip text (all of it) | `--text` | `#1d1d1f` | 13.6:1 on #e8e8ed | `#f5f5f7` | 12.8:1 on #2c2c2e | 4.5:1 |
| Tile values and bands | `--text` | `#1d1d1f` | 16.8:1 on #fff | `#f5f5f7` | 15.6:1 on #1c1c1e | 4.5:1 |
| Tile label, captions, "–", empty chart text | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |

- **Don't use `--muted` inside the chip.** It is only 4.15:1 on the light `#e8e8ed`, which fails AA. The chip's label, separators and bands all use `--text`.
- `colors()` in `history.js` gains `alder`, `birch` and `grass`, read from the three tokens above. The UV line reuses `c.day`. UV is the 12pm value, so it matches the "Day (12pm)" orange in the charts above it.

## Type

Inter with the existing `--font` stack. Phone and desktop sizes are the same except for the inherited clamps.

| Style | Size | Weight | Line height | Letter spacing |
|---|---|---|---|---|
| Card chip | 13px | 500; the UV number 600, tabular-nums | 1.4 | 0 |
| Chart title | uses `#screen-history .chart-card h3` (19 to 21px) | 600 | 1.25 | -0.01em |
| Chart legend | uses `.chart-legend` (13px) | 500 | 1.3 | 0 |
| Axis ticks and axis titles | 12px, like the existing charts | 400 | n/a | 0 |
| Chart empty text | uses `.chart-empty` (15px) | 400, `--muted` | 1.4 | 0 |
| Tile label | uses `.stat-label` (14px) | 600, `--muted` | 1.3 | 0 |
| Tile entry line ("UV 8 · Very high") | 17px | 600, tabular-nums | 1.3 | -0.01em |
| Tile entry caption | uses `.stat-caption` (13px) | 400, `--muted` | 1.35 | 0 |

## Layout

### Card chip

- **Element:** `<span class="uvp-chip">`, the last child of `p.city-air`, after the PM2.5 part. Put one normal space before it as a text node, so it can drop to a new line and the space disappears at the break. Don't give it a left margin.
- **Box:** `display: inline-block; max-width: 100%; padding: 1px 8px; border-radius: 10px; background: var(--badge-bg); color: var(--text); vertical-align: 1px`. Use 10px and not a full pill, because the chip can wrap onto two lines. At 13px × 1.4 plus 2px padding it is 20px tall, which fits inside the 21px air line, so lines don't move apart when there is no wrap.
- **Text:** "UV 6 · High · Pollen: High (Birch)". It has up to two parts, each `white-space: nowrap`, with a normal space between them:
  - UV part: "UV&nbsp;6&nbsp;·&nbsp;High", with the number in a 600 span. If pollen follows, the part ends with "&nbsp;·".
  - Pollen part: "Pollen:&nbsp;High&nbsp;(Birch,&nbsp;Alder)". It names the types at the top band. Order them by value, highest first, then by name. They always read Title case, comma-separated.
  - UV null with pollen present: only the pollen part shows. Pollen absent: only "UV 4 · Moderate" shows. If both are absent, there is no chip and no extra space.
  - Add `overflow-wrap: anywhere` as a last resort.
- **At 400px** (card content box about 336px): "Air quality: ● 32 · Fair · PM2.5 8.4 µg/m³" already fills most of a line, so the chip normally starts on line two. The longest chip, "UV 11 · Extreme · Pollen: Very high (Alder, Birch, Grass)", is about 390px at 13px. Inside the chip, the pollen part breaks onto its second line. There is no sideways scroll.
- **Caption:** this is the existing `.city-air-caption`, and the chip adds none.
- Not focusable, no `title`, no `aria-*`. Screen readers read its text after the PM2.5 part.

### History chart card: "UV and pollen"

- `<section class="chart-card" id="history-uvp-card" aria-labelledby="history-uvp-title">` goes right after `#history-air-card` and before `#history-avg-card`.
- At 900px and up, add `#history-uvp-card` to the `grid-column: 1 / -1` rule. Below 900px it stacks in source order.
- **Head:** `.chart-head` with `<h3 id="history-uvp-title">UV and pollen</h3>` and `<p class="chart-legend" id="history-uvp-legend" aria-hidden="true">`. JS adds the legend items only for the lines it draws.
- **Box:** `<div class="chart-box" id="history-uvp-box">`, sized like the air chart. Extend the selector to `#history-air-card .chart-box, #history-uvp-card .chart-box` (180px at 400px, 220px on desktop).
- **Canvas:** `<canvas id="history-uvp-chart" role="img" aria-label="…">`. No `tabindex`, no pick line, no hover selection.
- **Lines.** All are 2.5 wide, with `spanGaps: false`, `tension: 0` and the existing point-radius rule (3, or 0 above 45 dates).

| Line | Legend text | Colour | `borderDash` | `pointStyle` | Axis |
|---|---|---|---|---|---|
| UV | "UV (12pm)" | `--chart-day` | none (solid) | `circle` | left `y` |
| Alder | "Alder" | `--chart-night` | `[3, 3]` (dotted) | `rect` | right `y1` |
| Birch | "Birch" | `--aqi-extremely-poor` | `[8, 4]` (dashed) | `triangle` | right `y1` |
| Grass | "Grass" | `--ok` | `[10, 3, 3, 3]` (dash-dot) | `rectRot` (diamond) | right `y1` |

  Keep this dataset and legend order: UV, Alder, Birch, Grass. Skip any line that fails the display rule.
- **Axes:**
  - x: the same labels and dates as the air chart.
  - Left `y`: `min: 0`, `suggestedMax: 6`, `ticks.stepSize: 2`, integer labels. Title "UV", 12px, `--chart-text`. The grid lines are drawn as today.
  - Right `y1`: only when at least one pollen line is drawn. `position: "right"`, `min: 0`, `ticks.maxTicksLimit: 5`, integers with `Intl.NumberFormat` grouping ("1,500"). Title "grains/m³" in 12px `--chart-text`, and `grid.drawOnChartArea: false`.
- **Legend glyphs.** Reuse `.legend-item` and `.legend-glyph`, which are 26 × 10px with a 2px line in `::before` and a marker in `::after`. Add these modifier classes:
  - `.legend-uv`: solid `--chart-day` line, with a 7px circle.
  - `.legend-alder`: `repeating-linear-gradient(90deg, var(--chart-night) 0 3px, transparent 3px 6px)`, with a 6px square.
  - `.legend-birch`: `repeating-linear-gradient(90deg, var(--aqi-extremely-poor) 0 8px, transparent 8px 12px)`. The marker is an 8 × 7px triangle (`clip-path: polygon(50% 0, 100% 100%, 0 100%)`).
  - `.legend-grass`: `repeating-linear-gradient(90deg, var(--ok) 0 10px, transparent 10px 13px, var(--ok) 13px 16px, transparent 16px 19px)`. The marker is a 6px square with `transform: translate(-50%, -50%) rotate(45deg)`.
  - At 400px the legend wraps under the title like the existing legends do (`flex-wrap`, gap 4px 16px).
- **Tooltip:** the band is always given as text. Examples: "UV (12pm): 6 High" and "Birch: 240 grains/m³ High".
- **aria-label.** Use this pattern:
  > "UV and pollen, Mar 1 to Mar 31. UV at 12pm 0 to 8. Pollen peaks: birch 240 on Mar 28, grass 12 on Mar 30."
  - With no UV: "UV not recorded."
  - With no pollen line: leave out the whole "Pollen peaks" sentence, because pollen is hidden without a message.
  - List the types in the legend order.
- **Empty** (no UV and no pollen at or above 0.5 in the period): hide `#history-uvp-box` and the legend, and show `<p class="chart-empty" id="history-uvp-empty">No UV or pollen recorded for this period.</p>`. The title stays.
- **Hidden** (`hidden` on the whole card): when the air card would be hidden (no table, a failed load, or no Chart.js), and when the rows lack the new fields (before the migration). Rebuild it on a colour-scheme change, as the other charts are rebuilt.

### History tile: "UV and pollen peak"

- `li.stat.stat-uvp`, right after `li.stat-air` in `#history-stats`. Like the air tile it spans the full row (`grid-column: 1 / -1`), with the same padding, radius, border and shadow. Hide the label glyph (`.stat-uvp .stat-label::before { display: none; }`).
- **Label:** "UV and pollen peak".
- **Body:** `<ul class="uvp-peaks">` (no bullets, `margin: 0; padding: 0`). It is a grid with `grid-template-columns: repeat(auto-fit, minmax(min(100%, 200px), 1fr)); gap: 12px 24px`. That gives up to 4 columns on desktop and one column at 400px, where the tile content is about 300px.
- **Each entry** is an `li` with two lines:
  - `<p class="uvp-peak">` holds "UV&nbsp;8 ·&nbsp;Very&nbsp;high" or "Birch&nbsp;240 ·&nbsp;High" in the entry-line type, with `margin: 0`. The name, number and band are all `--text`, and the "·" is `--muted`.
  - `<p class="stat-caption">` holds the date ("Mar 20") for UV, and the date and slot ("Mar 28, Day (12pm)") for pollen. It keeps the existing 6px top margin.
- **Order:** UV, Alder, Birch, Grass. Only include lines that pass the display rule. If UV is null but pollen shows, the first entry is the first pollen type.
- **Empty** (no UV and no pollen at or above 0.5): no list. Use the air tile's empty pattern instead: `.stat-value.stat-none` "–" and the caption "Not recorded yet".
- **Not rendered:** in the same cases as the chart card's "Hidden" above.

## Imagery

None. The spec asks for no new SVG, and the legend glyphs are CSS.

## Motion

None. Charts keep `animation: false`, so there is nothing to turn off under `prefers-reduced-motion`.

## States

- **Focus:** nothing new is focusable. The chip is a span and the canvas has no `tabindex`.
- **Hover:** none on the chip or tile. The chart tooltip shows on hover, as on the air chart.
- **Disabled:** none.
- **Error:** before the migration, with a missing table, or with a failed air load, the chip, chart card and tile are absent, and the 0015 display is unchanged.
- **Empty:**
  - Chip: absent.
  - Chart: "No UV or pollen recorded for this period."
  - Tile: "–" with "Not recorded yet".
- **Units and radios:** °C/°F and the source radio don't touch any of these parts.
- **Dark mode:** tokens only. The chart reads them through `colors()` on every rebuild.

## Note for the developer

`cities.js` and `history.js` select explicit air columns (`AIR_COLS`). If they also name `uv_index` and the pollen columns, the query fails before the migration and the whole 0015 air display disappears, which breaks check 6. To keep 0015 intact, either select `*` and test for the new fields on the row, or retry with the 0015 columns when the error says a column is missing.
