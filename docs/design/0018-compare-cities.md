# 0018 Compare cities: design brief

Spec: `docs/specs/0018-compare-cities.md`. Precedents: `docs/design/0007-history-redesign.md`, `0015-air-quality-history.md`, `0016-uv-pollen-history.md`. One new colour token. No new SVG, font or motion.

## Direction

The comparison is a quiet overlay, not a new mode. The main city keeps its warm orange and blue lines. The compare city is a single cool teal, drawn with its own dashes and markers, so it reads as "the other one" at a glance and still reads without colour. The picker is one more plain select in the controls card, styled exactly like Period.

## Tokens

One new token, `--chart-compare`, defined on `:root`, in `@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and in `:root[data-theme="dark"]`. Put it right after `--chart-night` in each block.

| Token | Light | Dark |
|---|---|---|
| `--chart-compare` | `#0f766e` | `#2dd4bf` |

Ratios (WCAG formula) against the card background `--surface` (#ffffff light, #1c1c1e dark):

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Compare lines, markers, legend glyphs, tile label glyph | `--chart-compare` | `#0f766e` | 5.47:1 | `#2dd4bf` | 9.25:1 | 3:1 |
| Main Day / UV line (unchanged) | `--chart-day` | `#c2410c` | 5.18:1 | `#ffa94d` | 8.94:1 | 3:1 |
| Main Night line (unchanged) | `--chart-night` | `#3b5bdb` | 5.67:1 | `#91a7ff` | 7.43:1 | 3:1 |
| Picker label, tile value | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| `#history-compare-msg` loading and empty text, tile label and caption, "–" | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| `#history-compare-msg` failure text | `--danger` | `#b3261e` | 6.54:1 | `#ff6961` | 6.11:1 | 4.5:1 |
| Focus ring | `--focus` | `#0066cc` | 5.56:1 | `#2997ff` | 5.71:1 | 3:1 |

**Why teal:** the main lines are orange (hue about 20°) and blue (about 228°). Teal sits at about 174°, far from both, and far from the purple birch line. Its lightness is close to the main lines in both themes, so no line looks fainter or more important than another. The nearest neighbour is the grass line (`--ok`, about 138°), which only appears on the UV and pollen chart and has its own dash-dot and diamond, so it stays distinct. `colors()` in `history.js` gains `compare`, read from this token on every chart build.

## Type

No new styles. Inter with the existing `--font` stack.

| Style | Uses | Size | Weight | Line height |
|---|---|---|---|---|
| "Compare with" label | `.history-field label` | 15px | 600 | 1.35 |
| Select text | `.history-controls .history-field select` | as Period today | 400 | 1.3 |
| `#history-compare-msg` | `.hint` | as `.hint` today | 400 | as `.hint` |
| Legend | `.chart-legend` | 13px | 500 | 1.3 |
| Difference label | `.stat-label` | 14px | 600 | 1.3 |
| Difference value | `.stat-value` | 28px (400px) to 34px (desktop), clamp as today | 600, tabular-nums, -0.02em | 1.1 |
| Difference caption | `.stat-caption` | 13px | 400 | 1.35 |

## Layout

### Picker in the History controls card

- Markup: `<div class="history-field" id="history-compare-field">` with the label, `select#history-compare`, then `<p class="hint" id="history-compare-msg" role="status" aria-live="polite">`. It is the third child of `.history-controls`, after `.history-source-field` and before `#history-custom`.
- **Desktop (735px and up):** the card grid is `280px | 420px`, so the field drops to row 2, column 1, directly under Period and the same 280px wide. Row gap stays 16px. Column 2 of row 2 stays empty. The Custom range panel keeps spanning the full width below it with its hairline top border.
- **Phone (734px and down, about 400px):** the existing one-column grid with 20px gaps. The field is full width under the Source hints. The select keeps `width: 100%` and `min-width: 0`; long names are cut off by the browser inside the select and never widen the card.
- The select looks exactly like Period: `--bg` fill, 12px radius, `appearance: none`, the existing `assets/select-chevron.svg` at right 16px, padding 10px 44px 10px 14px. The current `.history-controls .history-field select` rule already covers it; no new rule is needed.
- `#history-compare-msg`: `margin: 8px 0 0`. Add `#history-compare-msg:empty { display: none; }` so an empty line takes no space. Loading and empty messages are `--muted`; the "Couldn't load" message adds a class (for example `.is-error`) that sets `--danger`.
- **Hidden:** `hidden` on the whole field. The grid then closes up, so the Custom panel follows Source with no extra gap.

### Chart lines

All lines keep width 2.5, `spanGaps: false`, `tension: 0` and the existing point-radius rule. Dashes and markers are exactly the spec's table:

| Chart | Line | Colour | `borderDash` | `pointStyle` |
|---|---|---|---|---|
| Temperature, AQI | Main Day | `--chart-day` | `[]` | `circle` |
| | Main Night | `--chart-night` | `[6, 4]` | `rect` |
| | Compare Day | `--chart-compare` | `[2, 3]` | `triangle` |
| | Compare Night | `--chart-compare` | `[12, 4]` | `star` |
| UV and pollen | Main UV | `--chart-day` | `[]` | `circle` |
| | Alder, Birch, Grass | unchanged (0016) | unchanged | unchanged |
| | Compare UV | `--chart-compare` | `[16, 4]` | `crossRot` |

- Compare datasets set `borderColor`, `backgroundColor`, `pointBorderColor` and `pointBackgroundColor` all to `--chart-compare`.
- `star` and `crossRot` are stroked shapes in Chart.js, so they are thin at the normal size. For those two only, use `pointBorderWidth: 2` and the point radius plus 1 (4 where the others are 3; still 0 above 45 dates). `triangle` is filled and uses the normal radius.
- Keep the main city drawn on top where lines cross: give the main datasets `order: 0` and the compare datasets `order: 1` (Chart.js draws higher `order` first). The `data.datasets` array order stays as the spec says, so datasets 0 and 1 are still the main city.
- Tooltips use the dataset label as today, for example "Oslo · Day (12pm): 17.0°C".

### Legend

The HTML legend stays `aria-hidden`, in each `.chart-head`, wrapping under the title with the existing `gap: 4px 16px`. Without a compare city it is unchanged. With one, the main items show their prefixed labels and the compare items follow in dataset order. New glyph modifiers on `.legend-item` (same 26 × 10px `.legend-glyph`, 2px line in `::before`, marker in `::after`, both in `--chart-compare`, `border-radius: 0` on the marker):

- `.legend-compare-day`: line `repeating-linear-gradient(90deg, var(--chart-compare) 0 2px, transparent 2px 5px)`; marker an 8 × 7px triangle (`clip-path: polygon(50% 0, 100% 100%, 0 100%)`).
- `.legend-compare-night`: line `repeating-linear-gradient(90deg, var(--chart-compare) 0 12px, transparent 12px 16px)`; marker a 9 × 9px asterisk on a transparent box, made of four 2px gradient strokes: `linear-gradient(var(--chart-compare), var(--chart-compare)) center / 2px 100% no-repeat`, the same at `center / 100% 2px no-repeat`, and two diagonals `linear-gradient(45deg, transparent calc(50% - 1px), var(--chart-compare) calc(50% - 1px) calc(50% + 1px), transparent calc(50% + 1px))` and the same at `-45deg`.
- `.legend-compare-uv`: line `repeating-linear-gradient(90deg, var(--chart-compare) 0 16px, transparent 16px 20px)`; marker an 8 × 8px X, just the two diagonal gradients above.
- At 400px each legend wraps item by item. Items are `inline-flex` as today and never split inside; the row of items wraps.

### Difference tile

- `li.stat.stat-compare` in `#history-stats`, after the four temperature tiles and before `li.stat-air`. It spans the full row (`grid-column: 1 / -1`) at every width, like the air and UV tiles, so long city names have room. Same padding, 18px radius, border and shadow as every `.stat`.
- **Label:** "Difference", with the existing 16 × 2px label glyph in `--chart-compare` (`.stat-compare .stat-label::before { background: var(--chart-compare); }`).
- **Value:** `.stat-value` in `--text`, the whole string ("Oslo 3.1°C colder"). It wraps with the existing `overflow-wrap: anywhere`. "–" uses `.stat-value.stat-none` (`--muted`).
- **Caption:** `.stat-caption`, "On average over 4 shared readings" or "No shared readings in this period".
- Not focusable, no `title`.

## Imagery

None. The legend glyphs are CSS and the select reuses `assets/select-chevron.svg`.

## Motion

None. Charts keep `animation: false` and the picker has no transition, so nothing needs turning off under `prefers-reduced-motion`.

## States

- **Focus:** the select uses the existing `.history-field select:focus-visible` rule: border and 2px outline in `--focus`, offset 1px (5.56:1 light, 5.71:1 dark against `--surface`). Nothing else new is focusable.
- **Hover:** border turns `--text`, as on Period.
- **Disabled:** never; the field is `hidden` instead (spec decision 4).
- **Loading:** "Loading Oslo…" in `--muted` under the select; the select stays usable.
- **Error:** "Couldn't load Oslo's readings." in `--danger`; no compare lines; the tile shows "–".
- **Empty:** "No readings for Oslo in this period." in `--muted`; no compare lines; the tile shows "–" with "No shared readings in this period".
- **Forced colours:** lines and glyphs fall back to system colours; dashes and markers still tell them apart.
- **Dark mode:** token only. Charts read `--chart-compare` through `colors()` on every rebuild, so a scheme change rebuilds them with `#2dd4bf`.
