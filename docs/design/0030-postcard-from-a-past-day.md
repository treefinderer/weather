# 0030 Postcard from a past day: design brief

Spec: `docs/specs/0030-postcard-from-a-past-day.md`. Precedents: `docs/design/0009-satellite-pictures.md` (picture frame, empty glyph, marker), `0028` (44px `.btn-secondary` override), `0012` (overlay panel, `--scrim`). No new SVG, font or image: the card reuses `assets/pic-marker.svg` and the geometry of `assets/pic-empty.svg`.

## Direction

A quiet keepsake: a paper card with the view from space on top and a few lines of handwriting-free, well-set type below, like the back and front of a postcard folded into one. Light mode is warm cream paper with near-black ink; dark mode is a warm charcoal card with off-white ink, so the PNG matches what the visitor sees. The dialog itself is plain Weather Insights chrome (surface, text, outlined pills) so the card is the only "new" thing on screen.

## Tokens

Three new tokens, added to `:root`, to `@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and to `:root[data-theme="dark"]`. `postcard.js` reads them with `getComputedStyle(document.documentElement)` at draw time (trim the value).

| Token | Light | Dark | Use on the card |
|---|---|---|---|
| `--postcard-paper` | `#fbf8f1` | `#1e1d1b` | Whole card background |
| `--postcard-ink` | `#1d1d1f` | `#f5f2eb` | Place, Day/Night values, your line |
| `--postcard-muted` | `#6b6760` | `#a8a49c` | Date, "Day (12pm)"/"Night (12am)" labels, footer, picture frame line, fallback panel (at 16% alpha) and glyph (100%) |

Contrast (WCAG relative luminance, sRGB):

| Pair | Light | Dark | Needs |
|---|---|---|---|
| `--postcard-ink` on `--postcard-paper` | 15.7:1 | 15.1:1 | 4.5:1 |
| `--postcard-muted` on `--postcard-paper` (date, labels, 22px footer) | 5.24:1 | 6.78:1 | 4.5:1 |
| Fallback glyph (`--postcard-muted`) on the panel (muted at 16% over paper: `#e4e1da` light, `#343330` dark) | 4.30:1 | 5.09:1 | 3:1 (graphic) |

Existing tokens used by the dialog and button (ratios on `--surface`, from `0028`): `--text` 16.8:1 / 15.6:1, `--muted` 5.07:1 / 6.6:1, `--accent` (button text and border) 5.56:1 / 5.65:1, `--danger` (share error) 6.54:1 / 6.03:1, `--focus` ring 5.56:1 / 5.65:1. Backdrop: `rgba(0, 0, 0, 0.45)` as a literal (older Chrome doesn't pass custom properties into `::backdrop`).

## Type

Inter from the existing Google Fonts link (400, 500, 600, 700 already loaded), via the `--font` stack: `"Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, Roboto, "Helvetica Neue", Arial, "Noto Sans", sans-serif`. On the canvas, build `ctx.font` as `"<weight> <size>px " + value of --font`, after `document.fonts.ready` (a `document.fonts.load()` for each weight below is a harmless extra). Canvas sizes are in card pixels (1200 × 1600) and don't change with the viewport.

**Card (canvas)**

| Style | Size | Weight | Line height | Colour | Notes |
|---|---|---|---|---|---|
| Place ("Oslo, Oslo, Norway") | 46px | 700 | 54px | ink | letter spacing -0.01em (or none if `ctx.letterSpacing` is missing); one line, shrink to 36px to fit, then ellipsis |
| Date ("Wednesday, Dec 3, 2025") | 30px | 500 | 38px | muted | one line |
| Slot label ("Day (12pm)", "Night (12am)") | 34px | 600 | 44px | muted | at x = 56 |
| Slot values ("14°C · Partly cloudy · Wind 12 km/h") | 34px | 400, temperature 600 | 44px | ink | starts at x = 300 (column), `tabular-nums` not available on canvas, fine; shrink to 28px to fit 844px, then ellipsis |
| Your line | 32px | 500 | 42px | ink | wraps at word gaps to 1088px, at most 2 lines, ellipsis at the end of line 2 if needed |
| Footer left "Weather Insights" | 22px | 600 | 28px | muted | left aligned |
| Footer right credits | 22px | 400 | 28px | muted | right aligned, "Weather: Open-Meteo · Imagery: NASA GIBS / EOSDIS" (imagery part only when drawn) |

A missing slot draws as label + "–" in the value column (the `lines()` text is "Night (12am) · –").

**Dialog (HTML)**

| Style | Phone (~400px) | Desktop | Weight | Line height | Letter spacing |
|---|---|---|---|---|---|
| `#postcard-title` | 21px | 24px | 600 | 1.25 | -0.01em |
| Field label | 15px | 15px | 500 `--text` | 1.35 | 0 |
| Field input | 17px | 17px | 400 `--text` | 1.3 | 0 |
| `#postcard-count` | 13px | 13px | 400 `--muted`, `tabular-nums` | 1.4 | 0 |
| `#postcard-note` | 14px | 14px | 500 `--muted` (error: `--danger`) | 1.43 | 0 |
| Buttons | 15px | 15px | 500 | 1.2 | 0 |

## Layout

### "Make a postcard" button

`#history-postcard`, the last child of `#history-pic-card`, after `.pic-nav`. `margin-top: 12px`, `display: flex; align-items: center; justify-content: center; width: 100%; max-width: 480px` (lines up with the picture and nav), `min-height: 44px; padding: 0 20px; font-size: 15px`. Same at 400px: a full-width pill under Older / label / Newer.

### Dialog

- `#postcard-dialog`: `width: min(520px, calc(100vw - 32px))`, `max-width: none`, `max-height: calc(100vh - 32px)` then `max-height: calc(100dvh - 32px)`, `overflow-y: auto`, `overscroll-behavior: contain`, `padding: 24px` (16px at 734px and below), `margin: auto` (native centring), `border: 1px solid var(--card-line)`, `border-radius: 20px`, `background: var(--surface)`, `color: var(--text)`, `box-shadow: 0 20px 60px rgba(0, 0, 0, 0.18)` (light) / none needed in dark since `--card-line` shows. `box-sizing: border-box`.
- Top to bottom:
  1. `h2#postcard-title`, `margin: 0 0 16px`.
  2. The preview `canvas#postcard-canvas`: `display: block; width: auto; height: auto; max-width: 100%; max-height: 56vh; max-height: 56dvh; margin: 0 auto; border-radius: 12px; box-shadow: 0 0 0 1px var(--hairline)`. Width and height stay `auto` so the 3:4 shape holds under both limits.
  3. The field, 20px above: label (6px below it), then the input with the existing `.history-field input` look (`min-height: 44px; padding: 10px 14px; border: 1px solid var(--border); border-radius: 12px; background: var(--surface)`), `width: 100%`. `#postcard-count` right aligned, 6px under the input.
  4. `#postcard-note`, `margin: 12px 0 0`, `overflow-wrap: anywhere`, `display: none` when empty.
  5. Button row, 16px above: `display: flex; flex-wrap: wrap; gap: 8px`. Each button: `.btn-secondary` with `display: inline-flex; align-items: center; min-height: 44px; padding: 0 20px; font-size: 15px`. Order Download PNG, Share…, Close; Close takes `margin-left: auto` on desktop so it sits at the right.
- **At about 400px:** dialog 368px wide, inner 336px. Preview ≤ 336 × 448px, or less on a short screen (56dvh). Buttons wrap: Download and Share on one line, Close may drop to the next; at 734px and below drop Close's `margin-left: auto`. Nothing has `white-space: nowrap` or a fixed width over 336px, so the page and dialog never scroll sideways; only the dialog scrolls vertically.

### The card (1200 × 1600, light and dark identical except colours)

All in card pixels; margins 56px left, right and top.
1. **Paper:** fill the whole canvas with `--postcard-paper`.
2. **Picture area:** square 1088 × 1088 at (56, 56), clipped to a 20px corner radius. Draw the picture with "cover" fit (centre crop if not square). Then the city marker: `assets/pic-marker.svg` at 72 × 72, centred on `Wx.pic.spot(row.bbox, city)` mapped into the square; skip it if the spot is null. Over the edge, a 2px inside stroke of `--postcard-muted` at 35% alpha (the same idea as `.pic-frame::after`).
3. **Fallback panel** (no picture): same square and radius, filled with `--postcard-muted` at `globalAlpha = 0.16`, then the glyph centred at 160 × 160 in `--postcard-muted` at full alpha. Draw the glyph with canvas paths copying `assets/pic-empty.svg` scaled 5× (globe circle r 9, equator line, ellipse rx 4 ry 9, stroke 2 → 10px, round caps; the satellite's three rounded rects rotated 45° about (25, 7)). No text on the panel; the dialog note explains.
4. **Text block** (left aligned at x = 56, tops given):
   - Place at y 1180.
   - Date at y 1238.
   - Day row at y 1294, Night row at y 1338 (label at x 56, values at x 300).
   - Your line at y 1396, up to two lines (to 1480). Omitted when empty; nothing moves up to fill.
5. **Footer:** a 2px rule in `--postcard-muted` at 30% alpha from x 56 to 1144 at y 1512. Footer text baseline at y 1556: "Weather Insights" left at x 56, credits right aligned at x 1144. If the two would overlap (they don't at 22px with the longest credit, about 600px), shrink the credits to 20px.

Dark card: same geometry, dark token values; the satellite picture and marker are unchanged.

## Imagery

No new assets.
- `assets/pic-marker.svg` (existing, white with a dark halo, reads on any picture in both modes) is drawn on the canvas from a same-origin `Image`; it doesn't taint the canvas.
- The fallback glyph is drawn as paths in `--postcard-muted`, so it follows dark mode without a dark file.
- The canvas's `aria-label` carries the card text; nothing else needs alt text.

## Motion

- Dialog open: `#postcard-dialog[open] { animation: wx-chat-pop 160ms ease-out; }` and `::backdrop` `wx-fade 160ms`, both inside the existing `@media (prefers-reduced-motion: no-preference)` block, so reduced motion gets none. No close animation.
- Card redraws (typing) are instant; no fade on the preview.

## States

**`#history-postcard`**
- Default: outlined `--accent` pill. Hover: `--badge-bg` fill (existing).
- Focus: global `:focus-visible` ring, 2px `--focus`, 3px offset.
- Disabled (no selection, drawing, dialog open): existing `opacity: 0.45; cursor: default`.
- Hidden with `#history-content` (loading, error, empty period, city gone).

**Dialog**
- Input: hover border `--text`, focus border `--focus` plus the ring with `outline-offset: 1px` (as `.history-field input`). At 80 characters the counter stays `--muted` (the `maxlength` stops typing; no error colour).
- Buttons: ring with `outline-offset: 2px` so neighbouring rings in the 8px gap don't touch. Download and Share disabled while drawing (opacity 0.45). Share stays `hidden` until supported.
- Canvas: not focusable, no ring.
- Note: "Making your postcard…" and the two picture messages in `--muted`; "Couldn't share. Use Download instead." in `--danger` (add a class such as `.is-error`; the words carry the meaning).
- Empty card: no picture gives the fallback panel; missing values show "–".

**Forced colours** (`@media (forced-colors: active)`): the dialog gets `border: 1px solid CanvasText`. The PNG is unaffected (it's an image).
