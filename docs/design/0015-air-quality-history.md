# 0015 Air quality history: design brief

Spec: `docs/specs/0015-air-quality-history.md`. No new SVG, no new font, no new motion.

## Direction

Air quality should feel like part of the existing calm, Apple-like cards. It is one more quiet line and one more column pair, not a new dashboard. The EEA band colours appear only as small round swatches next to a text label. Text stays `--text` or `--muted`, so colour is never needed to read anything. The air chart reuses the temperature chart's day and night lines, so people already know how to read it.

## Tokens

Add to `:root`, and the same names to both dark overrides (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`).

The light values start from the EEA palette, darkened only as far as needed to reach 3:1 on white. EEA's Good, Fair, Moderate and Poor are all below 3:1 on white (for example #F0E641 is about 1.3:1). The dark values are the EEA hues, lightened for #1c1c1e.

| Token | Light | Ratio on `--surface` #ffffff | Dark | Ratio on `--surface` #1c1c1e |
|---|---|---|---|---|
| `--aqi-good` | `#0e8fa0` | 3.85:1 | `#50d8e6` | 9.97:1 |
| `--aqi-fair` | `#2f9a5c` | 3.56:1 | `#5cc98a` | 8.28:1 |
| `--aqi-moderate` | `#a88600` | 3.46:1 | `#e8c547` | 10.1:1 |
| `--aqi-poor` | `#d83a3a` | 4.58:1 | `#ff5c5c` | 5.62:1 |
| `--aqi-very-poor` | `#960032` | 8.97:1 | `#e0457a` | 4.30:1 |
| `--aqi-extremely-poor` | `#7d2181` | 8.73:1 | `#b87fd6` | 5.71:1 |
| `--aqi-outline` (swatch ring) | `rgba(0, 0, 0, 0.3)` | n/a | `rgba(255, 255, 255, 0.4)` | n/a |

- The swatches also sit on the table's selected cell (`--pick-bg`) and hovered cells (`--option-hover`). The lowest ratios there are:
  - Light: Moderate is 3.13:1 on `#eef4fd` and 3.17:1 on `#f5f5f7`.
  - Dark: Very poor is 3.40:1 on `#14304d` and 3.52:1 on `#2c2c2e`.
  - Every band passes 3:1 in both.
- **No new text colour.** Band labels and numbers use `--text`, and the "Air quality:", "–" and empty texts use `--muted`. Both already pass AA: `--muted` is 5.1:1 on white and 6.6:1 on #1c1c1e. Never colour the label text with an `--aqi-*` token.
- The air chart uses the existing `--chart-day`, `--chart-night`, `--chart-grid` and `--chart-text`, with no new chart token.

## Type

Inter, already loaded, with the existing `--font` stack. Every size below already exists in `style.css`. The 12px unit line matches the chart tick size.

| Style | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|
| Card air line | 15px | 15px | 400; the AQI number 600 | 1.4 | 0 |
| Card air caption | uses `.city-caption`: 14px | 14px | 400, `--muted` | 1.43 | 0 |
| Table AQI and PM2.5 cells | inherits `.history-table`: 14px, tabular-nums | 14px | 400 (600 when `is-pick`) | 1.43 | 0 |
| Table PM2.5 unit line in the header | 12px | 12px | 500, `--muted` | 1.3 | 0 |
| Air chart title | uses `#screen-history .chart-card h3` | same | 600 | 1.25 | -0.01em |
| Air chart empty text | 15px | 15px | 400, `--muted` | 1.4 | 0 |
| Air tile value | uses `.stat-value`: 28px | 34px | 600 | 1.1 | -0.02em |
| Air tile band label (beside the value) | 15px | 15px | 600, `--text` | 1.3 | 0 |
| Air tile caption | uses `.stat-caption`: 13px | 13px | 400 | 1.35 | 0 |
| `#history-air-hint` and `#history-air-msg` | uses `.hint`: 14px | 14px | 400, `--muted` | 1.43 | 0 |
| Footer credit | uses `.footer p`: 13px | 13px | 400 | 1.5 | 0 |

## Layout

### Swatch (one class, `.aqi-swatch`, used everywhere)

- An empty `<span class="aqi-swatch aqi-{key}" aria-hidden="true">`, where `{key}` is `good`, `fair`, `moderate`, `poor`, `very-poor` or `extremely-poor`. Its background is the matching token.
- **Shape and size:** a circle, `display: inline-block`, 10px × 10px, `border-radius: 50%`, `flex: none`.
- **Outline:** `box-shadow: inset 0 0 0 1px var(--aqi-outline)`. It sits inside the circle, so the size doesn't change. In `forced-colors: active`, add `border: 1px solid CanvasText` so it still shows.
- **Position:** `vertical-align: -1px` in running text, with 6px space after it before the number.
- Only show it when there is a band. With no AQI there is no swatch and no empty gap.
- The band label is always printed as text right after the number.

### City card air line

- A `<p class="city-air">` is the last child inside `.city-summary`, after `.city-summary-row` and `.city-caption`. It sits above the summary's hairline, so the picture and webcam spacing don't change.
- **Spacing:** `margin: 12px 0 0` on desktop and `10px 0 0` at 734px and below.
- **A card with no weather summary** (only the existing "no readings" `.lede`): place `.city-air` straight after that `.lede`, with `margin: 8px 0 0`. When `.city-media` follows, keep its existing 16px top gap: extend the rule `.city-card > .lede + .city-media` to also match `.city-card > .city-air + .city-media`.
- **Content:** the line uses three styles.
  - "Air quality:" in `--muted`, weight 500, followed by a normal space.
  - Then the swatch, the AQI number (weight 600, tabular-nums) and the band label, in `--text`.
  - The " · " separators are in `--muted`.
- **Wrapping:** the line can break only between its parts, never inside one.
  - Join the parts with non-breaking spaces: "32&nbsp;·&nbsp;Fair&nbsp;·" then a normal space, then "PM2.5&nbsp;8.4&nbsp;µg/m³".
  - At 400px the card's content box is about 336px. If the line wraps, the PM2.5 part moves to line two, and the "·" stays at the end of line one.
  - Add `overflow-wrap: anywhere` as a last resort.
- **Caption:** when the air slot or date differs from the weather summary's, add a `<p class="city-caption city-air-caption">` right after `.city-air`, with `margin: 2px 0 0`. Example: "Night (12am), Dec 3".
- **States** (text exactly as the spec gives it):
  - Full: "Air quality: [swatch] 32 · Fair · PM2.5 8.4 µg/m³"
  - PM2.5 only: "Air quality: – · PM2.5 8.4 µg/m³", where "–" is `--muted` and there is no swatch.
  - AQI only: "Air quality: [swatch] 32 · Fair · PM2.5 –"
  - No row yet: "Air quality: not recorded yet". The whole line is `--muted` with no swatch.
  - Query failed or table missing: no `.city-air` element at all, so the spacing is exactly as today.

### History controls: air source hint

- `<p class="hint" id="history-air-hint">Air quality is from Open-Meteo for every source.</p>` goes inside `.history-source-field`, right after `#history-source-hint`.
- It shares that hint's `max-width: 420px`.
- **Margin:** `margin-top: 8px` when it is the only hint shown. When it follows a visible `#history-source-hint`, use `4px` (`#history-source-hint:not([hidden]) + #history-air-hint { margin-top: 4px; }`).
- Add `history-air-hint` to the fieldset's `aria-describedby`, next to `history-source-hint`.
- It is hidden (`hidden`) when the air table is missing.

### Stats: "Air quality peak" tile

- It is a fifth `li.stat.stat-air`, last in `#history-stats`.
- **It always spans the full row** (`grid-column: 1 / -1`). The grid has 4 columns on desktop and 2 on the phone, so a fifth tile in one cell would sit alone in an otherwise empty row. Spanning keeps the four temperature tiles exactly as they are.
- Same padding, radius, border and shadow as `.stat`.
- **Label:** "Air quality peak". Hide the label's day/night line glyph (`.stat-air .stat-label::before { display: none; }`), because the peak can be either slot.
- **Value row:**
  - `.stat-value` holds the number ("55").
  - Then, inline, `<span class="stat-band">`: the swatch at 12px for this tile only, a 6px gap, then "Moderate".
  - `.stat-band` is `display: inline-flex; align-items: center; gap: 6px; margin-left: 10px; vertical-align: 0.2em; white-space: nowrap`, with the band-label type above.
- **Caption:** "Nov 14, Day (12pm)" (`.stat-caption`).
- **Empty** (air loaded, no AQI in the period): the value is "–" with `.stat-none`, with no `.stat-band`, and the caption is "Not recorded yet".
- **Not rendered** when the air table is missing, or when the air load failed for another reason. "Not recorded yet" would be untrue then, and `#history-air-msg` already explains.

### Air chart card

- `<section class="chart-card" id="history-air-card" aria-labelledby="history-air-title">` goes in `.history-charts` after `#history-pic-card` and before `#history-avg-card`.
- At 900px and up, add `#history-air-card` to the rule that sets `grid-column: 1 / -1`. It then sits full-width under the temperature and picture pair. Below 900px it stacks in source order, under the picture card.
- **Head:** the same `.chart-head` as the temperature card.
  - `<h3 id="history-air-title">`: "Air quality (European AQI)"
  - The same `aria-hidden` HTML legend, "Day (12pm)" and "Night (12am)", with the same glyphs
- **Box:** `.chart-box` with an override `#history-air-card .chart-box { height: clamp(180px, 6vw + 156px, 220px); }`. That is 180px at 400px and 220px on desktop, smaller than the temperature chart.
- **Canvas:** `<canvas id="history-air-chart" role="img" aria-label="…">`, with no `tabindex`, no pick line and no hover selection.
- **Lines:** reuse `lineConfig` without `pick`.
  - Day: `--chart-day`, solid, circle markers
  - Night: `--chart-night`, dash `[6, 4]`, square markers
  - Width 2.5, the same point radius rule, `spanGaps: false`, `tension: 0`
- **Axes:**
  - x: identical to the temperature chart, with the same labels and dates (air-only dates included).
  - y: `min: 0`, `suggestedMax: 60`, `ticks.stepSize: 20`, so the grid lines fall on the band boundaries 20, 40, 60, 80 and 100. Tick labels are plain integers with no "°" and no unit.
- **Tooltip:** "Day (12pm): 32 Fair". Add the band label from `Wx.aqi.band` so the tooltip doesn't rely on colour.
- **Empty (air loaded, no AQI in the period):**
  - Hide `.chart-box` and the legend.
  - Show `<p class="chart-empty">No air quality index recorded for this period.</p>` with `margin: 0`, using the chart-empty type above. The card keeps its title and padding.
- **The card is hidden when:**
  - the air table is missing
  - the air load failed for another reason (`#history-air-msg` explains)
  - Chart.js is missing (hidden along with the other chart cards)

### History table: AQI and PM2.5 columns

- Today the table is `white-space: nowrap` inside `.table-wrap` (`overflow-x: auto`), with a sticky Date column. It already scrolls sideways at 400px, and the extra columns only lengthen that scroll. The page itself must not scroll sideways.
- There are no fixed column widths, and none are needed. Keep the cells short:
  - **"AQI" column**, after Conditions in each slot group, and before the next group's `slot-start` border.
    - The cell holds the swatch, the number in `<span class="aqi-num">` (`display: inline-block; min-width: 3ch; text-align: right`) and a space, then the label: "● 32 Fair".
    - It is left-aligned (`text-align: left`), so the swatches line up in a column.
    - The widest value, "105 Extremely poor", is about 150px at 14px.
  - **"PM2.5" column.** The header has two lines: "PM2.5", then `<span class="th-unit">µg/m³</span>` (block, 12px, weight 500, `--muted`).
    - This keeps the column about 50px wide instead of about 90px. The accessible name stays "PM2.5 µg/m³".
    - Cells show "8.4", right-aligned like the other numbers.
  - The colgroup `colSpan` grows by 2 for each slot.
  - At 400px the padding stays `8px 12px`, as today.
- **Missing values:** "–", the same as other missing cells. The AQI cell then has no swatch and no label.
- Every air `td` has `data-slot`, so the existing selected-cell outline and slot hover cover it. The outline's `is-pick-last` moves to the PM2.5 cell.
- **Air-only rows:** those dates aren't viewer steps. Give the row a class (for example `tr.is-air-only`) and set `cursor: default` on its cells. Exclude it from the `(hover: hover)` slot highlight, so it doesn't look clickable.
- **Caption** (visually hidden): "Daily readings, {source}, newest first. Air quality from Open-Meteo."
- **Error line:** `<p class="hint" id="history-air-msg" role="status" hidden>Air quality couldn't be loaded.</p>`.
  - It goes inside `.history-table-card`, between `#history-table-title` and `.table-wrap`, with `margin: 0 0 12px`.
  - It is quiet, so it stays `--muted` and not `--danger`, because the rest of the page loaded.
  - The spec says "above the table". This puts it right where the "–" cells are. The air hint stays visible.

### Footer

- A new `<p>` goes right after the "Weather data from Open-Meteo and MET Norway…" line and before "Imagery":
  > Air quality from <a href="https://open-meteo.com/">Open-Meteo</a> (<a href="https://creativecommons.org/licenses/by/4.0/">CC BY 4.0</a>), using <a href="https://atmosphere.copernicus.eu/">Copernicus Atmosphere Monitoring Service</a> data.
- It uses the existing `.footer p` and `.footer a` styles, and `overflow-wrap: anywhere` already covers 400px.
- The developer confirms the final wording against the licence pages, as the spec says.

## Imagery

None. The swatch is CSS, and the spec asks for no new SVG.

## Motion

None. The chart keeps `animation: false`, and the swatches and lines appear with no transition. Nothing to turn off under `prefers-reduced-motion`.

## States

- **Focus:** nothing new is focusable. The air canvas has no `tabindex`. The table keeps its existing focusable `.table-wrap` region, and the footer links use the existing link focus ring (`--focus`, which already passes 3:1).
- **Hover:**
  - Air cells take part in the existing slot hover (`--option-hover`), except on air-only rows.
  - Footer links use the existing underline-off hover.
- **Disabled:** none.
- **Error:**
  - Missing table: everything air-related is hidden and there is no message.
  - Other History error:
    - `#history-air-msg` shows, and the air cells read "–".
    - The hint stays visible, and the air chart card and the tile are hidden.
    - Air-only dates can't appear, because no air rows loaded.
  - Card query failure: no air line.
- **Empty** (air loaded, nothing to show):
  - Card: "Air quality: not recorded yet"
  - Chart: "No air quality index recorded for this period."
  - Tile: "–" with "Not recorded yet"
  - Cells: "–"
- **Loading:** no spinner. The air parts appear when their reply arrives.
- **Dark mode:** handled by tokens only. The chart is rebuilt on a scheme change, as the other charts are.

## Orchestrator decisions (2026-12-04)

- If the air data fails to load for any reason other than a missing table, the air chart and the peak tile are hidden. The page shows only the error line and "–" table cells. QA checks this.
- The orchestrator re-checked the contrast ratios above with the WCAG formula against `--surface` (#ffffff light, #1c1c1e dark), and all of them pass 3:1.
