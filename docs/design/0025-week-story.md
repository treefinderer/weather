# 0025 Week in a story: design brief

Spec: `docs/specs/0025-week-story.md`. Precedents: `docs/design/0007-history-redesign.md`, `0021-source-agreement.md`. No new colour token, font, image or SVG.

## Direction

A short, calm paragraph that reads like a note from a friend who kept the logbook, sitting at the top of History before the numbers start. The card has the same surface, radius and shadow as the chart cards, but no chart: just a title, the week's dates, three or four sentences at a comfortable reading size, and two quiet week buttons. The day phrases are plain underlined links in the accent colour, so the story still reads as prose, and following one lands on the same magenta-barred table row that Source agreement (0021) uses, so "this day" always looks the same.

## Tokens

No new tokens. Every colour below already has a light value and both dark overrides (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). Ratios use the WCAG formula.

| Use | Token | Light | On | Ratio | Dark | On | Ratio | Needs |
|---|---|---|---|---|---|---|---|---|
| Card background | `--surface` | `#ffffff` | page `--bg` | – | `#1c1c1e` | `--bg` #000 | – | – |
| Card edge | `--card-line` | transparent (shadow `--shadow` instead) | – | – | `#38383a` | – | – | – |
| Title, story text | `--text` | `#1d1d1f` | `--surface` | 16.8:1 | `#f5f5f7` | `--surface` | 15.6:1 | 4.5:1 |
| Range, hint, "Not enough readings…" text | `--muted` | `#6e6e73` | `--surface` | 5.07:1 | `#a1a1a6` | `--surface` | 6.6:1 | 4.5:1 |
| Fact buttons (text and underline) | `--accent` | `#0066cc` | `--surface` | 5.6:1 | `#2997ff` | `--surface` | 5.6:1 | 4.5:1 |
| Week buttons text and outline | `--accent` | `#0066cc` | `--surface` | 5.6:1 | `#2997ff` | `--surface` | 5.6:1 | 4.5:1 |
| Week buttons on hover | `--accent` on `--badge-bg` | `#0066cc` on `#e8e8ed` | – | 4.6:1 | `#2997ff` on `#2c2c2e` | – | 4.6:1 | 4.5:1 |
| Focus ring | `--focus` | `#0066cc` | `--surface` | 5.6:1 | `#2997ff` | `--surface` | 5.6:1 | 3:1 |
| Target row (unchanged, from 0021) | `--option-hover`, `--chart-gap` bar | see 0021 | – | 5.8:1 bar | see 0021 | – | 5.7:1 bar | 3:1 |

Disabled week buttons use the existing `.btn-secondary:disabled` (opacity 0.45); WCAG exempts inactive controls from contrast, and the state is also exposed by the `disabled` attribute.

## Type

No new font: Inter through the existing `--font` stack (`"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, Roboto, "Helvetica Neue", Arial, "Noto Sans", sans-serif`).

| Style | Uses | Size (400px → desktop) | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|
| "Week in a story" title | add `#history-story-title` to the `#screen-history .chart-card h3` rule | 19px → 21px (same clamp) | 600 | 1.25 | -0.01em |
| Range "Oct 21 – Oct 27" | new rule | 14px | 500 | 1.35 | 0, `tabular-nums` |
| Story text | new rule | 16px → 17px (`clamp(16px, 0.25vw + 15px, 17px)`) | 400 | 1.55 | -0.01em (body) |
| Fact buttons | inherit everything from the story text | same as text | inherit (400) | inherit | inherit |
| "Not enough readings…" | story text with `.is-empty` | 15px | 400 | 1.4 | 0 (matches `.chart-empty`) |
| Previous / Next week | `.btn-secondary` | 14px | 500 | 1.2 | 0 |
| Hint | `.hint` | 14px | 400 | 1.43 | 0 |

Fact buttons keep the same weight as the text around them; the accent colour plus underline marks them, so the sentence's rhythm doesn't jump.

## Layout

### Placement and spacing against the other History cards

- `section.story-card#history-story` is the first child of `#history-content`, above `ul#history-stats` (the period tiles), then `.history-charts`, then the table card.
- Gap from the story card to the tiles: `margin-bottom: 16px` (desktop), `12px` at 734px and below. This matches the 16px / 12px gaps the tiles and chart grid already use, so the story card reads as part of the same stack rather than a header.
- Full width of `#history-content`, `min-width: 0`.

### Card

- Looks like a chart card: give `.story-card` the same declarations as `.chart-card` (`padding: 20px 24px 24px`, `background: var(--surface)`, `border: 1px solid var(--card-line)`, `border-radius: 18px`, `box-shadow: 0 4px 24px var(--shadow)`), and add it to the phone rule that sets `padding: 16px`. Simplest is to add `.story-card` to the two existing selectors.
- Order inside, top to bottom:
  1. `h3#history-story-title` (`tabindex="-1"`), `margin: 0`.
  2. `div#history-story-live` (no styles of its own, `min-width: 0`), holding:
     - `p#history-story-range`: `margin: 4px 0 12px`, `color: var(--muted)`. It sits right under the title like a dateline.
     - `p#history-story-text`: `margin: 0`, `max-width: 40em` (about 680px at 17px, a comfortable line length on wide screens), `color: var(--text)`, `overflow-wrap: anywhere`.
  3. A row for the two week buttons, `.story-nav` (a `div` wrapping `#history-story-prev` and `#history-story-next`): `display: flex`, `flex-wrap: wrap`, `gap: 8px`, `margin-top: 16px`, left-aligned. Previous comes first, Next second, so visual order equals Tab order. If the developer prefers not to add a wrapper, the same can be done with the buttons as `display: inline-flex` and an 8px left margin on Next; the wrapper is cleaner.
  4. `p#history-story-hint.hint`: `margin: 12px 0 0`. When its text is empty it takes no space: `#history-story-hint:empty { display: none; }` (or set `hidden`).
  5. `p#history-story-desc.visually-hidden` (existing class).
- **Week buttons:** `.btn-secondary` (accent outline pill), `min-height: 44px`, `padding: 0 18px`, `display: inline-flex`, `align-items: center`, `white-space: nowrap`. Labels exactly "Previous week" and "Next week", no arrow glyphs (keeps the accessible name clean).
- **Fact buttons** (`button.story-fact`): look exactly like the existing `.link`:
  - `display: inline`; `padding: 0`; `margin: 0`; `border: 0`; `background: none`; `font: inherit`; `line-height: inherit`; `letter-spacing: inherit`; `color: var(--accent)`; `text-align: inherit`; `vertical-align: baseline`; `cursor: pointer`.
  - `text-decoration: underline`, `text-underline-offset: 3px`, `text-decoration-thickness: 1px`.
  - `white-space: normal` and `max-width: 100%`, so a long phrase such as "the night into Wednesday" can wrap at 400px if it lands at the end of a line (some engines still render a button as inline-block; with `max-width: 100%` it then drops to the next line instead of overflowing).
  - Inline text links are exempt from the 24px target-size rule; at 1.55 line height each phrase is still about 26px tall.
- **Story text with a fact at the start of a sentence:** the engine capitalises the phrase ("The night into Wednesday…"); no CSS `text-transform`.

### At about 400px

- Content width: 400 − 32 (screen padding) − 2 (border) − 32 (card padding) = about 334px.
- Title on one line, range under it, the story wraps over about 7–9 lines at 16px. No `max-width` effect at this size.
- "Previous week" (about 128px) and "Next week" (about 104px) fit on one row with the 8px gap; if a larger text setting makes them wider, they wrap to two rows, each left-aligned, never shrinking below their label.
- The hint wraps under them. The page has no sideways scroll; nothing in the card has a fixed width.

### Table-row target

Unchanged from 0021: `showDay(date)` reuses `tr.is-agree-target` (`--option-hover` background, 700-weight date, 4px `--chart-gap` bar), scrolled to the centre. No new row style, so a fact link and a Source agreement day button land on the same-looking row.

## Imagery

None. No SVG, icon or illustration; the card is text only. Nothing changes in dark mode beyond the tokens.

## Motion

None new. The text and range swap instantly on Previous / Next (no fade, so the `aria-live` announcement and the visible text change together). Buttons keep the global 150ms colour transition. `showDay` scrolls with `behavior: 'smooth'` only under `prefers-reduced-motion: no-preference`, otherwise `'auto'`, as in 0021.

## States

- **Story (normal):** title, range, three or four sentences with one or two underlined fact buttons, the two week buttons, no hint (Next disabled on the newest week).
- **Not enough readings:** `#history-story-text` gets class `is-empty` and shows "Not enough readings to tell this week's story yet (N of 7 days recorded)." in `--muted`, 15px / 1.4, no fact buttons. The range stays visible above it in its usual style, so the reader still knows which week this is. Week buttons and hint behave as usual. Remove `is-empty` when a full story is shown.
- **Hint:** when shown, "Choose a longer period to read older weeks." in `.hint` style 12px under the week buttons. Empty hint takes no space.
- **Hidden card:** the card lives in `#history-content`, so it disappears with it while loading, on error, when the city is gone, and in "No readings in this period". No separate empty card.
- **Focus:**
  - Fact buttons: global `:focus-visible` ring (2px `--focus`), but tighter for inline text: `outline-offset: 2px` and `border-radius: 4px`, as `.link:focus-visible`. The ring follows the phrase; if the phrase wraps, the ring wraps with it.
  - Week buttons: global ring, offset 3px, following the pill.
  - Title (`tabindex="-1"`): focused only by script as a fallback; the global rule hides its outline, which is fine because it is not a Tab stop.
  - Table date cell after `showDay`: as 0021, the row highlight is the cue.
- **Hover:** fact buttons thicken the underline to 2px (as `.link:hover`), colour unchanged. Week buttons use the `.btn-secondary` hover (`--badge-bg` fill). No hover on disabled buttons (existing `:not(:disabled)`).
- **Active / pressed:** no pressed style; fact buttons don't stay selected after use.
- **Disabled:** Next on the newest week, Previous on the oldest loaded week: `.btn-secondary:disabled` (opacity 0.45, default cursor). Focus moves to the other week button per the spec, so a disabled button never holds the ring.
- **Error:** none of its own; History's existing error state covers it.
- **Dark mode:** tokens only (table above). The underline keeps the fact buttons distinct without relying on colour.
- **Forced colours:** add `@media (forced-colors: active) { .story-fact { color: LinkText; } }` so the facts read as links rather than as buttons' `ButtonText`; the underline remains. Week buttons get system button colours as today.
