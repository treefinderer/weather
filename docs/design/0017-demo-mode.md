# 0017 Demo mode: design brief

Spec: `docs/specs/0017-demo-mode.md`. No new SVG, font, motion or colour token.

## Direction

The demo should feel like the real app, with one calm, clearly labelled strip above it. It is not a separate "preview" skin. The Landing hero gets a quiet second pill next to "Get started". In demo mode one white card banner with a blue edge sits above Your cities and History, and everything that would write anything is simply not there.

## Tokens

There are no new tokens. Every colour below already exists on `:root` and in both dark overrides (`@media (prefers-color-scheme: dark) :root:not([data-theme="light"])` and `:root[data-theme="dark"]`). Ratios use the WCAG formula.

| Use | Token | Light | Ratio | Dark | Ratio | Needs |
|---|---|---|---|---|---|---|
| Hero "Demo" text and border, on `--band` | `--accent` | `#0066cc` on #fff | 5.57:1 | `#2997ff` on #000 | 6.96:1 | 4.5:1 |
| Hero "Demo" hover fill | `--badge-bg` (text stays `--accent`) | `#e8e8ed` | 4.56:1 | `#2c2c2e` | 4.62:1 | 4.5:1 |
| "Demo isn't available" message, on `--band` | `--text` | `#1d1d1f` on #fff | 16.8:1 | `#f5f5f7` on #000 | 19.3:1 | 4.5:1 |
| Banner fill | `--surface` | `#ffffff` | n/a | `#1c1c1e` | n/a | n/a |
| Banner border (dark only shows) | `--card-line` | transparent | n/a | `#38383a` | n/a | decorative |
| Banner left edge, 4px | `--accent` | `#0066cc` on #fff | 5.57:1 | `#2997ff` on #1c1c1e | 5.64:1 | 3:1 |
| Banner text | `--text` | on #fff | 16.8:1 | on #1c1c1e | 15.6:1 | 4.5:1 |
| "Sign up" button | `--on-accent` on `--btn-bg` | #fff on `#0071e3` | 4.70:1 | same | 4.70:1 | 4.5:1 |
| "Exit demo" text and border, on the banner | `--accent` | on #fff | 5.57:1 | on #1c1c1e | 5.64:1 | 4.5:1 |
| "Exit demo" hover fill | `--badge-bg` | `#e8e8ed` | 4.56:1 | `#2c2c2e` | 4.62:1 | 4.5:1 |
| Unit toggle, unselected label | `--text` on `--seg-track` | on `#e8e8ed` | 13.6:1 | on `#1c1c1e` | 15.6:1 | 4.5:1 |
| Unit toggle, selected label | `--on-accent` on `--btn-bg` | | 4.70:1 | | 4.70:1 | 4.5:1 |
| Unit toggle track outline | `--border` | `#86868b` on #fff | 3.63:1 | `#7c7c80` on #1c1c1e | 4.1:1 | 3:1 |
| Focus ring | `--focus` | `#0066cc` on #fff | 5.57:1 | `#2997ff` on #1c1c1e / #000 | 5.64:1 / 6.96:1 | 3:1 |

- Don't tint the banner with `--option-active`. In dark mode `#2997ff` on `#14304d` is only 4.46:1, which fails for the 15px "Exit demo" text.
- Don't use `--danger` for the unavailable message. It is a friendly "try later", not an error the visitor caused.

## Type

Inter with the existing `--font` stack. Phone and desktop sizes are the same unless a clamp is named.

| Style | Size | Weight | Line height | Letter spacing |
|---|---|---|---|---|
| Hero "Demo" button | 17px (like `.btn`) | 500 | 1.2 | 0 |
| Unavailable message | `clamp(17px, 0.3vw + 16px, 19px)`, like `.hero-sub` actions text | 400 | 1.45 | 0 |
| Banner text | 17px | 600 | 1.35 | -0.01em |
| Banner buttons (Sign up, Exit demo) | 15px | 500 | 1.2 | 0 |
| Unit toggle labels | uses `.segmented label` (15px) | 600 | 1 | 0 |

## Layout

### Landing hero: the Demo button

- **Markup place:** inside the existing `.hero-actions.when-out` in the hero (not the closing band), in this order: "Get started" (`.btn`), **"Demo"**, "Sign in" (`.chevron-link`). That is also the Tab order. The closing band keeps only "Get started".
- **Style:** `class="btn-secondary btn-demo"`, an outlined pill the same size as "Get started": `display: inline-block; width: auto; min-height: 44px; padding: 12px 22px; font-size: 17px`, 1px `--accent` border, `--accent` text, transparent fill. So the row reads as primary pill, outlined pill, text link.
- **Loading:** the label changes to "Loading the demo…" and the button gets `disabled` (the existing 0.45 opacity, `cursor: progress` instead of `default`). The pill grows to fit; the row may rewrap, which is fine.
- **Desktop:** all three sit on one centred line with the existing 28px gap.
- **At 400px** (hero content about 356px): "Get started" (about 140px) and "Demo" (about 92px) share the first line; "Sign in" wraps to a centred second line, 16px below (the existing row gap). No sideways scroll.
- **Unavailable message:** `<p class="msg demo-msg" id="demo-msg" role="status" aria-live="polite">` placed right after the `.hero-actions.when-out` block inside `.hero-text`. `margin: 20px auto 0; max-width: 30em; text-align: center; color: var(--text)`, type as above. Text: "The demo isn't available right now. Please try again later." It is empty otherwise, so `.msg:empty` keeps it at zero height. Clear it when Demo is pressed again. The hero image keeps its 56px top margin below whatever is last.

### Demo banner

- **Element:** one shared banner, not one per screen: `<section class="demo-banner" id="demo-banner" aria-labelledby="demo-banner-text" hidden>`, placed in `main` right after `#unsubscribe` and before the screens. It shows while demo mode is on and Your cities or History is the visible screen. A labelled `section` is a region landmark, which meets the spec.
- **Content, in DOM and Tab order:**
  1. `<p id="demo-banner-text" class="demo-banner-text">Demo — sign up to track your own cities</p>` (exact text, real em dash with spaces).
  2. `<div class="demo-banner-actions">` holding:
     - "Sign up": `<button type="button" class="btn">`, inline: `width: auto; min-height: 44px; padding: 0 20px; font-size: 15px`.
     - "Exit demo": `<button type="button" class="btn-secondary">`, `min-height: 44px; padding: 0 18px; font-size: 15px`.
     - Unit toggle: `<fieldset class="demo-unit">` with a `.visually-hidden` legend "Temperature unit" and the existing `.segmented` radios (`name="demo-unit"`, "°C" checked first, "°F"). Override the width to 120px; keep the 44px height. No save message, nothing else.
- **Box:** `background: var(--surface); border: 1px solid var(--card-line); border-left: 4px solid var(--accent); border-radius: 18px; box-shadow: 0 4px 24px var(--shadow); padding: 16px 20px`.
- **Width and place:** desktop `width: calc(100% - 44px); max-width: 936px; margin: 24px auto 0`, so its edges line up with the screen content (980px minus 2 × 22px padding). The screen below keeps its own 40px top padding. At 734px and below, `width: calc(100% - 32px); margin-top: 16px; padding: 16px`, matching the 16px phone screen padding.
- **Inside:** `display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px 24px`. Text is `flex: 1 1 260px; min-width: 0; margin: 0; overflow-wrap: anywhere`. Actions are `display: flex; flex-wrap: wrap; align-items: center; gap: 12px`.
- **At 400px** (banner content about 312px): the text takes the full first line (it may wrap to two lines). The actions go below it: "Sign up" and "Exit demo" on one line (about 92px + 104px), and the unit toggle either fits on the same line or wraps left-aligned to its own line. No sideways scroll.
- **Not sticky.** The header is already sticky (52px+); a second sticky bar would cover about a third of a phone screen. The banner scrolls away with the page. "Sign in" stays in the sticky header for a quick exit route.

### Hidden controls

Use the `hidden` attribute (or don't render the element at all), never opacity or `visibility`, so nothing is left in the layout or the Tab order. `[hidden] { display: none !important; }` already exists.

- **Header:** `#account` (email, Settings, Sign out) hidden; `#header-signin` shown. The topbar row already uses `space-between`, so "Sign in" sits at the right with no gap.
- **Your cities:** hide `#cities-count`, `#city-search`, `#cities-limit`, `#cities-empty-art`, `#cities-retry`. Set `#cities-status` empty (or hidden) once the cards are drawn. The existing rule `#cities-title { margin-bottom: 32px }` then gives the heading the right gap above the first card, the same as when the count is hidden today. Empty `.msg` paragraphs already collapse.
- **City cards:** don't render the Remove button in demo, rather than hiding it. `.city-head` is a flex row, so the title block simply has the row to itself.
- **Chat:** the launcher and panel get `hidden`. The footer keeps its 104px bottom padding; leave it, it is harmless and avoids a jump on exit.
- **History:** nothing in it is hidden by demo. "Back to cities" returns to the demo list.

## Imagery

None. The spec asks for no new SVG. The banner has no icon; the blue left edge is CSS.

## Motion

None new. The buttons and toggle keep the existing 150ms colour transitions, which are colour only. The banner appears and disappears without animation.

## States

- **Focus:** the global `:focus-visible` ring (2px `--focus`, 3px offset) on the Demo, Sign up and Exit demo buttons; the toggle uses the existing `.segmented label:has(input:focus-visible)` ring. On entering demo, focus goes to `#cities-title`; on Exit demo, to `#landing-title` (both have `tabindex="-1"`, no ring).
- **Hover:** Demo and Exit demo fill with `--badge-bg`; Sign up goes to `--btn-bg-hover`; an unselected toggle half fills with `--seg-hover`. All existing rules.
- **Disabled:** only the Demo button while loading ("Loading the demo…", 0.45 opacity, `cursor: progress`).
- **Error:** the unavailable message under the hero actions, button re-enabled, label back to "Demo". Errors inside the demo reuse History's and the card's existing messages and "Picture unavailable" state; nothing new is drawn.
- **Empty:** none special. A summary with no cities counts as unavailable, so the empty-state art never shows in demo.
- **Dark mode:** tokens only; the banner's shadow becomes the `--card-line` border, as on the city cards.
