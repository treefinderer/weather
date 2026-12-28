# 0028 Which city was it?: design brief

Spec: `docs/specs/0028-which-city-was-it.md`. Precedents: `docs/design/0025-good-days-hobbies.md` (card inside `.history-charts`), `0021` (Source agreement day buttons and row highlight), `0007` (History cards). No new colour token, SVG, font or image. The right and wrong marks are text glyphs.

## Direction

A quiet quiz card that looks like the other History cards: the reading sits in a small, tinted block like a flash card, with the city buttons as a row of outlined pills under it. The reveal uses the existing green `--ok` and red `--danger`, always with a glyph and words, so it reads the same without colour. Nothing jumps or flashes. The feedback is the marked buttons and one sentence.

## Tokens

No new tokens. Every token below already exists on `:root` and in both dark blocks (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). Everything sits on `--surface` (`#ffffff` light, `#1c1c1e` dark) unless stated otherwise.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Title, intro line, reading values, result sentence | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| Reading labels, score line, left-out note, empty line | `--muted` | `#6e6e73` | 5.07:1 | `#a1a1a6` | 6.6:1 | 4.5:1 |
| Reading labels on the reading block (`--option-hover`) | `--muted` | `#6e6e73` | 4.66:1 on `#f5f5f7` | `#a1a1a6` | 5.4:1 on `#2c2c2e` | 4.5:1 |
| Reading values on the reading block | `--text` | `#1d1d1f` | 15.4:1 | `#f5f5f7` | 13.4:1 | 4.5:1 |
| Answer button text and border, Next, Play again, row link | `--accent` | `#0066cc` | 5.56:1 | `#2997ff` | 5.65:1 | 4.5:1 |
| Right-answer border and check glyph | `--ok` | `#1e7a3a` | 5.39:1 | `#30d158` | 8.41:1 | 3:1 |
| Wrong-pick border and cross glyph | `--danger` | `#b3261e` | 6.54:1 | `#ff6961` | 6.03:1 | 3:1 |
| Marked button label (after answer) | `--text` | `#1d1d1f` | 16.8:1 | `#f5f5f7` | 15.6:1 | 4.5:1 |
| Unmarked button after answer: label / border | `--muted` / `--hairline` | 5.07:1 / decorative | | 6.6:1 / decorative | | 4.5:1 |
| Reading block background | `--option-hover` | `#f5f5f7` | | `#2c2c2e` | | n/a |
| Answer button hover fill (existing `.btn-secondary` hover) | `--badge-bg` | `#e8e8ed` | accent 4.56:1 | `#2c2c2e` | accent 4.58:1 | 4.5:1 |
| Focus ring | `--focus` | `#0066cc` | 5.56:1 | `#2997ff` | 5.65:1 | 3:1 |
| Card | `--surface`, `--card-line` (existing `.chart-card`) | | | | | n/a |

Acceptance 12 checks the answer button's `color` and `border-color` equal `--accent`: that holds before an answer (the state the test reads). Use the tokens directly, with no opacity, so computed values match exactly.

## Type

Inter with the existing `--font` stack (`"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, Roboto, "Helvetica Neue", Arial, "Noto Sans", sans-serif`). No new font.

| Style | Uses | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|---|
| Card title | `#screen-history .chart-card h3` (existing) | 19px | 21px | 600 | 1.25 | -0.01em |
| Intro / loading line | `#history-guess-reading` p | 17px | 17px | 400 `--text` | 1.45 | 0 |
| Reading date and slot ("Oct 3 · Day (12pm)") | `.guess-when` | 17px | 17px | 600 `--text`, `tabular-nums` | 1.35 | 0 |
| Reading value | `.guess-values dd` | 17px | 20px | 600 `--text`, `tabular-nums` | 1.25 | -0.01em |
| Reading label ("Temperature", "Wind", "Humidity", "Sky") | `.guess-values dt` | 13px | 13px | 500 `--muted` | 1.3 | 0 |
| Answer buttons | `#history-guess-answers .btn-secondary` | 15px | 15px | 500 | 1.2 | 0 |
| Button number ("1" … "9", "0") | `.guess-key` | 13px | 13px | 600, `tabular-nums` | 1 | 0 |
| Result sentence | `#history-guess-result` | 17px | 17px | 600 `--text` | 1.4 | 0 |
| Row link | `.link` (existing) | 15px | 15px | 400 `--accent` | 1.4 | 0 |
| Score line | `#history-guess-score` | 14px | 14px | 400 `--muted`, `tabular-nums` | 1.43 | 0 |
| Left-out note | `.hint` (existing) | 14px | 14px | 400 `--muted` | 1.43 | 0 |
| Empty line | `.chart-empty` (existing) | 15px | 15px | 400 `--muted` | 1.4 | 0 |

## Layout

### Placement

`section.chart-card#history-guess-card`, last in `.history-charts`, after `#history-sun-card` (Sunshine, spec 0027, which follows Daylight). At 900px and up, add `#history-guess-card` to the existing `grid-column: 1 / -1` list so it is full width like Daylight. Card padding is the existing `.chart-card` (20px 24px 24px, 16px at 734px and below). There's no legend. Wrap the `h3` in `.chart-head` for the same 16px below it as the other cards.

### Inside the card, top to bottom

1. **`#history-guess-reading`** (the reading block), `max-width: 640px`.
   - **Before play, loading, too few cities:** a plain `p` with the spec's line in 17px `--text`, no tinted block. The Play button (`#history-guess-play`, `.btn-secondary`) sits 12px below: `display: inline-flex`, width auto, at least 44px tall, `padding: 0 20px`, 15px text.
   - **Card dealt:** a block with `--option-hover` background, `border-radius: 12px`, `padding: 16px 20px` (14px 16px at 734px and below). Inside:
     - `p.guess-when`: date and slot, for example "Oct 3 · Day (12pm)", with 12px below.
     - `dl.guess-values`: four label and value pairs in a grid, `grid-template-columns: repeat(4, minmax(0, 1fr))`, gap 12px 16px, `margin: 0`. Each pair stacks the `dt` label over the `dd` value with 4px between, `dd { margin: 0 }`. At 734px and below, two columns (Temperature, Wind / Humidity, Sky). A missing value shows "–" in the value style. Sky words wrap with `overflow-wrap: anywhere`.
2. **`#history-guess-answers`** (`role="group"`), 16px above, a flex row with `flex-wrap: wrap`, gap 8px, `max-width: 100%`. Hidden before play and while loading.
   - Each answer is a `button.btn-secondary` with a card-specific override, because `.btn-secondary` is only 32px tall by default: `display: inline-flex; align-items: center; gap: 8px; min-height: 44px; padding: 0 16px; font-size: 15px; max-width: 100%;`. The label may wrap (`white-space: normal; overflow-wrap: anywhere; text-align: left`), so a long city name never forces sideways scroll. The button grows taller instead.
   - Content: `span.guess-key` (the number), the city name, then (after answering) the mark. The key is a 20 × 20 px circle, `border-radius: 50%`, 1px `currentColor` border, centred text, `flex: none`, `aria-hidden="true"`. The number is a visual cue for keyboard users. The button's name is the city, plus the mark text after answering.
   - Order: followed-list order, numbered 1 to 9, then 0.
3. **`#history-guess-result`** (`aria-live="polite"`), 16px above, empty until an answer (`margin: 16px 0 0`, collapses when empty or use `hidden`). It holds the sentence ("Right, it was Lisbon." or "Not quite, it was Lisbon."), a space, then the row link "Show Oct 3 in Lisbon's table" (`.link`, 15px, 400) inline. At 734px and below the link may wrap onto its own line.
   - At "Round over", the same paragraph holds "Round over: 7 of 10 right." in the same 600 style.
4. **Next / Play again**, 12px above: `#history-guess-next` (and "Play again") as `.btn-secondary` with the same 44px override, `padding: 0 20px`, left aligned, width auto. Hidden until an answer.
5. **`#history-guess-score`**, 16px above, `margin-bottom: 0`, for example "Card 3 of 10 · Streak 4 · Best 9". Hidden before the first deal.
6. **`p.hint#history-guess-left`**, the existing `.hint` 6px above, `max-width: 60em`, `overflow-wrap: anywhere`. Hidden unless a city is left out.
7. **`p.chart-empty#history-guess-empty`**, sitting where the reading block would be, with 12px below it before the Play button. When it shows, the answers, result, Next and score are hidden. Play stays (it retries).

### Reveal states (on the answer buttons)

Each button keeps its size, so nothing shifts. All answer buttons get `disabled`. Inside this group, override the global disabled `opacity: 0.45` with `opacity: 1`, then style each state:

| Button | Border | Label colour | Added content |
|---|---|---|---|
| Right answer | 2px solid `--ok`, padding cut by 1px so the size holds | `--text` | `span.guess-mark` "✓" in `--ok`, 600, `aria-hidden="true"`, then visible text "(right answer)" in `--text`, 400 |
| Wrong pick | 2px solid `--danger`, same padding cut | `--text` | "✗" in `--danger`, `aria-hidden="true"`, then "(your pick)" |
| Others | 1px solid `--hairline` | `--muted` | none |

The key circle takes the label colour. The glyphs are plain Unicode (U+2713, U+2717) in the font stack, not SVG. Shape, words and border weight carry the meaning as well as colour.

### At about 400px

Screen and card padding are 16px each, so the inner width is about 336px.
- The reading grid is 2 × 2, with values at 17px.
- Answer buttons wrap: two or three short names per line. With 10 cities, expect four or five lines of 44px buttons with 8px gaps (about 250px). A very long name takes a whole line and wraps inside its button.
- After an answer, "(right answer)" makes the button longer. It moves to the next line if needed, never sideways.
- No answer button gets `white-space: nowrap`, and the card keeps its existing `min-width: 0`, so `scrollWidth` stays at the viewport width.

## Imagery

None. The marks are Unicode glyphs and the key circle is a CSS border. Dark mode changes only token values.

## Motion

- Answer buttons keep the existing `.btn-secondary` hover background, with no transition added.
- The reveal is instant: no flip, slide or colour fade. The next card swaps in instantly.
- If the developer adds a transition (for example border colour, 120ms `ease`), the existing global `@media (prefers-reduced-motion: reduce)` rule removes it. No extra rule is needed.

## States

**Play button**
- Default: outlined `--accent` pill, 44px tall.
- Hover: `--badge-bg` fill (existing).
- Focus: the global `:focus-visible` ring, 2px `--focus` with a 3px offset.
- Disabled (loading): existing `opacity: 0.45`, `cursor: default`. The loading line above says why.

**Answer buttons (roving `tabindex`)**
- Default and hover: as Play.
- Focus: 2px `--focus` outline with a 2px offset (`#history-guess-answers .btn-secondary:focus-visible { outline-offset: 2px; }`), so rings on neighbours in the 8px gap don't touch. The arrow keys move the ring, and only one button has `tabindex="0"`.
- Disabled after answering: see *Reveal states* (opacity 1, not faded). No hover change, thanks to the existing `:not(:disabled)` hover rule.

**Next / Play again:** as Play. It takes focus after an answer or at the end of a round, so its ring shows.

**Row link:** the existing `.link` look and `.link:focus-visible` (4px radius ring).

**Error:** a city that couldn't load isn't shown as an error on the card. It appears in the left-out note in `--muted`, with no red text.

**Empty:** "Follow at least 2 cities to play." or "Needs readings from at least 2 of your cities in this period." in `.chart-empty` (`--muted`, 15px).

**Hidden:** the whole card is `hidden` while History loads, on a readings error, for an empty period, when the city is gone, and while the followed list is loading or has failed. Without Chart.js, the card still shows.

**Forced colours** (`@media (forced-colors: active)`): right answer border `Highlight`, wrong pick border `CanvasText` with `border-style: dashed`, others `GrayText`. The glyphs and words still carry the result.
