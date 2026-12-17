# 0024 Sunshine hours history: design brief

Spec: `docs/specs/0024-sunshine-hours-history.md`. Precedents: `docs/design/0020-daylight-hours.md`, `0022-sea-temperature-history.md`, `0018-compare-cities.md`. One new colour token. No new SVG, font or motion.

## Direction

Sunshine sits right under Daylight and has to look like its sibling without looking the same. Daylight is a bare gold line on a fixed 0 to 24h scale. Sunshine is a leaf-green line with small round points and a faint green wash under it, so a run of grey weeks reads as an empty, flat strip and a sunny spell as a filled hill. The green is chosen for distance, not symbolism: gold is taken by daylight, orange by Day (12pm), blue by Night and by 0023's precipitation, and teal by the compare city. The city card gets one more quiet line in the same style as the sea and air lines.

## Tokens

One new token, `--chart-sunshine`. Define it on `:root`, in `@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and in `:root[data-theme="dark"]`, right after `--chart-daylight` in each block.

| Token | Light | Dark (both blocks) |
|---|---|---|
| `--chart-sunshine` | `#4d7c0f` | `#84cc16` |

Ratios (WCAG formula) against the card background `--surface` (`#ffffff` light, `#1c1c1e` dark). Relative luminances: `#4d7c0f` 0.160, `#84cc16` 0.482, `#ffffff` 1.000, `#1c1c1e` 0.0117.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Sunshine line, points, legend glyph, tile label glyphs | `--chart-sunshine` | `#4d7c0f` | **4.99:1** | `#84cc16` | **8.61:1** | 3:1 |
| Area under the line | `--chart-sunshine` at 16% alpha | decorative | n/a | decorative | n/a | n/a |
| Compare sunshine line (unchanged token) | `--chart-compare` | `#0f766e` | 5.47:1 | `#2dd4bf` | 9.25:1 | 3:1 |
| Card value "3.4 h", tile values, title, legend text | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| "Sunshine yesterday:" label, chart note, captions, empty and error text, source hint | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Axis ticks | `--chart-text` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Grid | `--chart-grid` | `#e5e5ea` | decorative | `#38383a` | decorative | n/a |
| Focus ring (existing, nothing new uses it) | `--focus` | `#0066cc` | 5.6:1 | `#2997ff` | 5.6:1 | 3:1 |

**Why this green, and how it stays apart** (hue angles):

| Token | Light hue | Dark hue | Shares a canvas with sunshine? |
|---|---|---|---|
| `--chart-sunshine` | 86° | 84° | n/a |
| `--chart-daylight` | 36° | 46° | No, but it is the card directly above |
| `--chart-day` | 18° | 31° | No |
| `--chart-compare` | 175° | 172° | Yes (compare line) |
| `--chart-night` / 0023 precipitation blues | about 225° | about 228° | No |

- About 50° from daylight gold and about 90° from the compare teal in both themes. The dark value is a true green (`#84cc16`) rather than a lighter yellow-green, so on a dark page it never reads as a second `#fcd34d`.
- In light mode the green and the daylight gold have almost the same lightness (0.160 vs 0.163), so for red-green colour-blind readers the hue alone does not separate them. They never share a canvas, and they differ in shape: sunshine has points and an area fill, while daylight is a bare line on a fixed 0 to 24h axis. Each card also has its own title and legend.
- It is not `--ok` (`#1e7a3a`, grass pollen) or `--aqi-fair` (`#2f9a5c`). Those are bluer greens on other cards.
- `colors()` in `history.js` gains `sunshine`, read from the token on every chart build. The fill is that value plus the hex alpha `29` (16%), for example `#4d7c0f29`. That works because `getComputedStyle` returns the token's literal hex. No second token is needed.

## Type

Inter with the existing `--font` stack (`"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, Roboto, "Helvetica Neue", Arial, "Noto Sans", sans-serif`). Every style already exists. Only selectors are added.

| Style | Uses | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|---|
| Card line | same rule as `.city-air` | 15px | 15px | label 500 `--muted`; value 600 `--text`, tabular-nums | 1.4 | 0 |
| Chart title "Sunshine" | `#screen-history .chart-card h3` | 19px | 21px | 600 | 1.25 | -0.01em |
| Legend | `.chart-legend` | 13px | 13px | 500 | 1.3 | 0 |
| Chart note "Hours of bright sun…" | `.hint` | 14px | 14px | 400 `--muted` | 1.43 | 0 |
| Empty and error text | `.chart-empty` | 15px | 15px | 400 `--muted` | 1.4 | 0 |
| Axis ticks, tooltip | Chart.js, as the other charts | 12px | 12px | 400 | n/a | 0 |
| Tile label | `.stat-label` | 14px | 14px | 600 `--muted` | 1.3 | 0 |
| Tile value "11.4 h" | `.stat-value` | 28px | 34px | 600, tabular-nums | 1.1 | -0.02em |
| Tile caption and compare line | `.stat-caption` | 13px | 13px | 400 `--muted`, tabular-nums | 1.35 | 0 |
| Source hint | `.hint` | 14px | 14px | 400 `--muted` | 1.43 | 0 |

## Layout

### City card: "Sunshine yesterday: 3.4 h"

- **Element:** `<p class="city-air city-sun">`. It goes inside the card after the sea line (`.city-sea`) or the sea caption when there is one, and before the air line (`p.city-air`). Without a sea line it goes after the weather summary's caption. Reusing `.city-air` gives the 15px type, the 12px top margin (10px at 734px and below) and `overflow-wrap: anywhere`. Do not give it `.city-sea`.
- **Content:** `<span class="city-air-label">Sunshine yesterday:</span> <span class="city-sun-num">3.4 h</span>`, or `Sunshine Dec 14:` for an older row. The space between the label and the value is a normal space, so the line can break there. Inside the value, use `&nbsp;` between the number and "h", and give `.city-sun-num` `white-space: nowrap`, weight 600, tabular-nums and `--text`. Copy the `.city-sea-num` rule.
- **Spacing:** sea, sunshine and air read as one group of small facts:
  - `.city-sea + .city-sun { margin-top: 6px; }`
  - `.city-sea-caption + .city-sun { margin-top: 8px; }`
  - `.city-sun + .city-air { margin-top: 6px; }`
  - Without a sea line, the default 12px applies above it. After a `.lede` (no readings), the existing `.city-card > .lede + .city-air` gives 8px. `.city-card > .city-air + .city-media` already keeps 16px before pictures, because the line has the class `city-air`.
- **No caption.** The date is part of the label, so nothing is added under it.
- **At 400px** (card content about 336px): "Sunshine yesterday: 3.4 h" is about 190px wide and stays on one line. A long localised date such as "Sunshine Dec 14: 24.0 h" still fits. If anything ever overflows, it breaks after the colon, never inside "3.4 h".
- **Absent:** with no row, a failed query or a missing table there is no `.city-sun` element at all. The air line then keeps its current spacing, and the card is identical to today.

### Order in History

- **Cards** (`.history-charts`, DOM order): … Averages, Daylight, **Sunshine** (`#history-sun-card`, directly after `#history-daylight-card`, and so the last card).
- **Tiles** (`#history-stats`): Day high, Night low, Day average, Night average, Sea temperature, then 0023's precipitation tiles if shipped, then **Sunshine total, Sunniest day, Greyest day**, then Difference (compare), Air quality peak, UV and pollen peak.

### Chart card "Sunshine"

- `<section class="chart-card" id="history-sun-card" aria-labelledby="history-sun-title" hidden>`. Same 18px radius, `20px 24px 24px` padding, border and shadow as every chart card.
- At 900px and up, add `#history-sun-card` to the `grid-column: 1 / -1` list, so it is full width under Daylight.
- **Inside, in order:**
  1. `.chart-head`: `<h3 id="history-sun-title">Sunshine</h3>` and `<p class="chart-legend" id="history-sun-legend" aria-hidden="true">`.
  2. The note: `<p class="hint" id="history-sun-note">Hours of bright sun each day, estimated by Open-Meteo. Not the same as daylight. A day's total is added just after midnight in the city.</p>`. Give it `max-width: 60em; margin: -4px 0 16px;`, the same as `#history-agree-hint`, so it sits 12px under the head and 16px above the chart. This id is separate from the source hint `#history-sun-hint`. The spec names only that one, so the note's id is the designer's choice.
  3. `<div class="chart-box" id="history-sun-box"><canvas id="history-sun-chart" role="img"></canvas></div>`. Use the short chart height: extend `#history-air-card .chart-box, #history-uvp-card .chart-box, #history-sea-card .chart-box` with `#history-sun-card .chart-box`, so it is `clamp(180px, 6vw + 156px, 220px)`, about 180px at 400px and 220px on desktop.
  4. `<p class="chart-empty" id="history-sun-msg" hidden></p>`. Its text is set per state, as described below.
- **Canvas:** no `tabindex`, no pick line, no hover selection. It does not get the `#history-temp-chart:focus-visible` ring.

**Datasets**

| Dataset | Label | Colour | Line | Points | Fill | `order` |
|---|---|---|---|---|---|---|
| Main | "Sunshine", or "<main short name> · Sunshine" with a compare city | `--chart-sunshine` | width 2, solid, `tension: 0` | `circle`, filled `--chart-sunshine`, see the radius rule below; `pointHoverRadius` 5, `pointHitRadius` 8 | `fill: 'origin'`, `backgroundColor` token + `29` | 1 |
| Compare | "<short name> · Sunshine" | `--chart-compare` | width 2, `borderDash [2, 3]` | `pointRadius` 0, `pointHoverRadius` 4 | none | 2 |

- **Point radius rule:** keeps the spec's "small round points", so a single day between gaps never disappears.
  - With 45 or fewer dates: radius 3 on every non-null point.
  - With more than 45 dates: a scriptable radius, 3 for a point whose neighbours on both sides are `null` (or the edge), and 0 otherwise. A 12-month line then stays clean, and an isolated day still shows as a dot.
- **Gaps:** `spanGaps: false` on both datasets. Today is always `null`. The fill breaks at gaps too, so a missing day reads as "no data", unlike a 0 that sits on the baseline.
- **Zero is visible:** set `clip: 4` on the main dataset, so a 0.0 h point and the line along the 0 grid line are drawn whole and not cut in half by the chart area. Polar-night weeks then show as a green line on the baseline with points, clearly recorded.
- **Y-axis:** `min: 0`, `suggestedMax: 4` (this is not `max`, so the data can always raise it, and midnight-sun days near 24h are never cut). Use `ticks.precision: 0`, `maxTicksLimit: 6` and a callback giving "0h", "4h" and so on. Ticks are `--chart-text` and the grid is `--chart-grid`. `suggestedMax` keeps an all-grey period from stretching 0 to 1 into decimal ticks.
- **X-axis:** `Wx.fmt.day` labels, `autoSkip`, `maxRotation: 0`, as Daylight, so the two cards line up date for date.
- **Tooltip:** the shared look (`usePointStyle`, `--chart-grid` border). The title is the date ("Dec 3"), and each line reads "5.2 h", prefixed by the dataset label when a compare city is set ("Oslo · Sunshine: 5.2 h"). A date without a row reads "Not recorded".
- `animation: false`, like every History chart.

**Legend** (`aria-hidden`, so it is not read twice):

- `.legend-item.legend-sun`: the text is "Sunshine", or the main short name with a compare city. Its glyph `::before` is a 2px solid line in `--chart-sunshine`, and `::after` is the default 7 × 7px circle in `--chart-sunshine`.
- `.legend-item.legend-compare-sun`, shown only with a compare line: the text is the compare short name. Reuse the `.legend-compare-daylight` rules, adding this class to those selectors: a 2px/3px dash in `--chart-compare` and no marker.

### Tiles

Three `li.stat` tiles (two in the all-equal case), with the same padding, radius, border and shadow as `.stat`.

- **Label glyph:** every sunshine tile's `.stat-label::before` is the 16 × 2px line in `--chart-sunshine`, using a new `.stat-sun` class: `.stat-sun .stat-label::before { background: var(--chart-sunshine); }`. This ties the three tiles to the chart.
- **"Sunshine total"** `li.stat.stat-sun.stat-sun-total`:
  - The value is `.stat-value`, for example "11.4&nbsp;h".
  - Under it is the caption `.stat-caption` "4 of 6 days recorded".
  - **With a compare city that has rows:** one more `p.stat-caption.stat-sun-cmp`, "Oslo 12.0 h · 5 of 6 days". Give it `display: flex; align-items: center; gap: 8px; margin-top: 4px;`, with a `::before` glyph of 16 × 2px `repeating-linear-gradient(90deg, var(--chart-compare) 0 2px, transparent 2px 5px)` (`flex: none`). The city name is in `--text` (a `<span>`), and the rest is in `--muted`. Long city names wrap, using the existing `overflow-wrap: anywhere`.
- **"Sunniest day"** `li.stat.stat-sun`: the value is "5.2 h" and the caption is "Dec 18".
- **"Greyest day"** `li.stat.stat-sun`: the value is "0.0 h" and the caption is "Dec 16". 0.0 h is shown in `--text` like any other value. It is a real reading, so do not give it `.stat-none`.
- **"Every day"** (all rows equal) `li.stat.stat-sun`: it replaces Sunniest and Greyest. The value is "0.0 h" and the caption is "Same every recorded day".
- **Grid spans:** these make the tiles fill whole rows with no lone empty cell.
  - Desktop (4 columns): `.stat-sun-total { grid-column: span 2; }`. This gives Total (2) + Sunniest (1) + Greyest (1). With "Every day", that tile also gets `grid-column: span 2` (`.stat-sun-every`), so the row is Total (2) + Every day (2).
  - Phone (2 columns, the existing `max-width` media block): Total spans `1 / -1`, then Sunniest and Greyest share a row. "Every day" also spans `1 / -1`.
  - Because the sea tile and the precipitation tiles before them span full rows (or fill whole rows themselves), the sunshine group always starts at the beginning of a row. If 0023's tiles end mid-row, the developer adds `grid-column-start: 1` to `.stat-sun-total`.

### Source hint

- `<p class="hint" id="history-sun-hint" hidden>Sunshine is from Open-Meteo for every source.</p>`, inside `.history-source-field`, after `#history-sea-hint` (and after 0023's hint if that has shipped). It has the 420px max width.
- Margin: `.history-source-field .hint:not([hidden]) + #history-sun-hint { margin-top: 4px; }`. Otherwise it gets the 8px default.
- Add `history-sun-hint` to the fieldset's `aria-describedby`.
- Show it only when the chart has at least one row. Keep it hidden when the table is missing, when the period is empty and in the error state.

### At about 400px

- **Card:** full width in the one-column `.history-charts`, with 16px page padding.
- **Head:** the title and legend wrap item by item, and items never split.
- **Note and canvas:** the note wraps to about four lines. The canvas follows `.chart-box` (`min-width: 0`), so a 12-month period with a compare city adds no sideways scroll. `autoSkip` thins the x labels to a handful.
- **Tiles:** Total on its own row, with its compare line wrapping under the caption, then Sunniest | Greyest.
- **City card:** one extra line.

## Imagery

None. The spec asks for no new SVG. Glyphs are CSS, and markers are Chart.js point styles.

## Motion

None. The chart keeps `animation: false`, and nothing else moves, so there is nothing to turn off under `prefers-reduced-motion`.

## States

- **Focus:** nothing new is focusable. The card, canvas, legend, note, tiles and card line get no `tabindex`, and the Tab order is unchanged. Existing controls on the page keep the global ring (`2px solid var(--focus)`, offset 3px).
- **Hover:** the Chart.js tooltip only. Points grow to radius 5, and the compare line shows a 4px point. There is no hover on the card line or the tiles.
- **Disabled:** not applicable. The Source radio and °C/°F don't change any sunshine value, and they are never disabled because of sunshine.
- **Loading:** no spinner. The card stays `hidden`, and its tiles and hint are absent until the reply arrives.
- **Missing table** (or demo fields missing or `null`): the card, tiles and source hint are all absent. The grid closes up, and History looks exactly as today.
- **Empty** (no rows in the period, or demo `[]`):
  - The card is shown with its title and note.
  - The legend and `#history-sun-box` are hidden.
  - `#history-sun-msg` shows "No sunshine totals yet for this period. Each day's total is added just after midnight in the city." in `--muted`.
  - The tiles and source hint are absent.
- **Error** (any other load error): the same layout as Empty, but the message reads "Sunshine couldn't be loaded.", also in `--muted`, following the 0022 precedent. The tiles and source hint are absent, and the rest of History renders.
- **Some days missing:** gaps in the line and fill, and the total caption shows "N of M days recorded".
- **Compare failed, empty, timed out or superseded:** no compare dataset, no compare legend item, no `.stat-sun-cmp` line and no message. The main chart looks as it does without a compare city.
- **Chart.js missing:** `#history-sun-box` and `#history-sun-legend` are hidden. The card stays shown with its title, note and any empty or error message, and the tiles still show. Note that this differs from 0022, where the whole card hid.
- **History empty state** (no readings in the period): the card is inside `#history-content`, so it hides with the rest.
- **Dark mode:** tokens only. `colors()` reads `--chart-sunshine`, `--chart-compare`, `--chart-text` and `--chart-grid` on every build, and the chart is rebuilt on a colour-scheme or `data-theme` change. The line, points and fill then switch to `#84cc16`. The main dataset's `borderColor` must equal the computed dark value (spec check 11).
- **Forced colours:** the lines become system colours. Main and compare still differ by dash and by points, and the legend names each line. The tile label glyphs are decorative.
