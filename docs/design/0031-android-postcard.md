# 0031 Postcards in the Android app: design brief

For `docs/specs/0031-android-postcard.md`. The card is [0030](0030-postcard-from-a-past-day.md)'s and the screen is built from [0029](0029-android-parity.md)'s parts. Only additions and differences are here.

## Direction

The same paper card as on the website, on one of the app's ordinary quiet screens. The card is the only new thing to look at. The field sits right under it, because the user's line is at the bottom of the card: on an upright phone, the words appear just above where they are typed.

## 1. The Postcard screen

**Parts, top to bottom:** the usual bar with Back, the title, the preview, the picture note (only when there is one), the counter, the field, the result (only when there is one), the buttons.

- **Title:** "Postcard" under the bar (`ScreenTitle`), as on every other screen, not inside the bar.
- **Preview:** the whole card, 3:4, centred, 12dp corners, 1dp `outlineVariant` edge. The saved PNG has square corners and no edge.
- **Counter:** "0 / 80", `bodySmall`, muted, right-aligned **above** the field, so the keyboard can't cover it. No error colour at 80.
- **Field:** the shared `Field`, one line, "Your line (optional)", sentence capitals. The keyboard's Done closes the keyboard. It can be used while the card is being made.
- **Spacing:** title 16dp from the top; 12dp title to preview; 8dp to the picture note; 12dp to the counter; 4dp to the field; 12dp to the result; 16dp to the buttons.

### Sizes

"Visible height" is the window less the system bars and the app's bar. It **never** counts the keyboard, so the preview doesn't resize when that opens.

| Situation | Layout | Preview |
|---|---|---|
| Normal phone, upright | One column, up to 480dp | Column width, at most 400dp wide and half the window's height. On 360 × 800dp: 300 × 400dp, with the buttons on the first screen |
| Stacked (320dp / 200%) | One column | Column width (288 × 384dp), at most the visible height less 32dp. The page scrolls |
| Turned: window wider than high, **and** column width ÷ font scale at least 480dp | Two columns, up to 640dp in all, 24dp apart. Left: the preview, 16dp from the top. Right: title, picture note, counter, field, result, buttons | Visible height less 32dp, from 200 to 400dp high. About 160 × 213dp on a 360dp high window |
| Turned, large text | One column, as Stacked | As Stacked |

### With the keyboard open

- **Upright:** the page scrolls until the field stands just above the keyboard. Above it are the counter and the lower part of the card with its text. On 360 × 800dp that is about 300dp of card, at 320dp / 200% about 100dp.
- **Turned:** when the keyboard leaves under 200dp of the window, the app's bar gives way, as in Chat. The field's **typed text must be fully visible**; then, as far as there is room, its label and the counter. The card may be out of sight.
- The layout doesn't switch between one and two columns when the keyboard opens or closes.
- Closing the keyboard brings back the bar. Buttons are reached by scrolling, or by closing the keyboard. Pressing one closes it first.

## 2. Buttons

**"Make a postcard"** is an `OutlinedAction`, the last thing in the picture viewer: 12dp under the Older and Newer row, centred, full width up to 400dp, so it lines up with the picture. The same in Stacked. No icon. Disabled: the usual 45%.

**On the Postcard screen:** "Save image" first, `FilledAction`; then "Share…", `OutlinedAction`. Side by side from the left, 12dp apart, wrapping. In Stacked, one under the other at full width. No icons.

| State | Save image | Share… |
|---|---|---|
| First draw, or the card couldn't be made | Disabled, 45% | Disabled, 45% |
| Redraw after typing | Normal; a press uses the newest text | The same |
| Android's file screen is open | Can't be pressed twice | Can't be pressed |
| Writing the file | Busy: full colour, "Saving…" | Disabled, 45% |
| Making the file to share | Disabled, 45% | Busy: full colour, same words, can't be pressed |

A busy button keeps its focus, so `OutlinedAction` needs the `busy` that `FilledAction` has.

## 3. The card in the system font

Same 1200 × 1600 layout, sizes, colours and wrapping as 0030, except for what follows.

| Text | Website | App |
|---|---|---|
| Place | 700 | 700 |
| Temperature | 600 | **700** |
| "Day (12pm)", "Night (12am)", "Weather Insights" | 600 | **500** |
| Date, your line | 500 | 500 |
| Sky, wind, credits | 400 | 400 |

- **Why no 600:** older Android versions have no 600 and would pick 500 or 700 themselves. With 400, 500 and 700 the weights are the same from Android 8.0 to 17.
- **Android 8.0 and 8.1** can't ask for a weight by number: use the default typeface for 400, `sans-serif-medium` for 500, and the default typeface in bold for 700. From Android 9, ask by number.
- The phone's font size and "Bold text" settings don't change the card.

**Fixed baselines,** because fonts differ in height: place 1217, date 1262, Day 1321, Night 1365, your line 1422 and 1464, footer 1556. A row that shrinks keeps its baseline. Measured in Chrome (2026-12-31), the website's are 1216.8, 1262.0, 1321.2, 1365.2, 1421.6 and 1463.6, and 1556, so these are its own to the pixel. On Android 17 the same card's lines of text are at most 1px higher or lower than the website's.

**For wider fonts,** which some phones use:
- **Values column:** starts at x 300, or 24px after the wider of the two labels if that is further right. Both rows start at the same x.
- **Values:** shrink from 34px to **24px** (website 28px) before they are cut.
- **Credits:** shrink from 22px to **16px** (website 20px) before they are cut, so NASA's credit stays whole.
- **Place and your line:** no change. Place shrinks to 36px and is then cut; your line takes two lines and is then cut.
- Everything is left-aligned, also in right-to-left languages. Only the credits are right-aligned, as on the website.

## 4. Messages

| Message | Where | Look |
|---|---|---|
| "Making your postcard…" | Centred in the preview's frame, first draw only | Ring, then `bodyMedium`, muted. The frame is `surface` with the same edge |
| "Couldn't make the postcard." | The same place, 12dp above an outlined "Try again" | `ErrorText`, centred. The frame grows if large text needs it |
| "No satellite picture for this day, so the postcard has none." / "The satellite picture couldn't be added." | Picture note under the preview (turned: under the title). Stays as long as the card | `bodyMedium`, muted |
| "Postcard saved." | Result, directly above the buttons | `Outcome`, `ok` |
| "Couldn't save the postcard. Try again." / "Couldn't share. Use Save image instead." | Result | `Outcome`, `error`; scrolls into view |

- The result goes when the line changes, or when Save or Share is pressed again.
- "Try again" shows the "Making your postcard…" state. If it was focused, focus goes to the title.
- During later redraws the old card stays until the new one is ready, with no message and no fade.

**"Postcard is gone":** the same bar and title, then "This postcard is gone. Make it again from History." (`StatusText`) and, 16dp below, an outlined "Back to History". No frame, field, icon or error colour, because nothing the user did went wrong.

## 5. TalkBack and focus

- **On opening,** focus goes to the title, not the field: the keyboard would cover the card before it was seen.
- **Order, in both layouts:** Back, "Postcard" (the only heading), preview, picture note, counter, field, result, Save image, Share…. Turned, the title still comes before the preview.
- **Preview:** one image, described by the card's text lines joined by ". ", as on the website. It isn't live, so typing doesn't read the card out. During the first draw, the frame's message takes its place.
- **Counter:** "12 of 80 characters". Not live.
- **Spoken by itself:** "Making your postcard…", the picture note, "Postcard saved." (polite); the errors (assertive).
- **After the file screen:** focus is on Save image again. "Postcard saved." appears only once the app's window is in use again, or TalkBack may talk over it. After cancelling, nothing is said. After the share sheet, focus is on Share….
- **Back and "Back to History":** History at its old place, focus on "Make a postcard".
- **Keyboard:** the usual focus rings. Nothing focused is behind the bars or the keyboard. Enter in the field works as Done.

## 6. Colours, icons and motion

**Card:** the three `--postcard-*` pairs and ratios of 0030. **Screen:** existing colours only. On the page itself (`#F5F5F7`, `#000000`), text needs 4.5:1:

| Colour | Light | Dark |
|---|---|---|
| `ok` | 4.9 | 10.4 |
| `error` | 6.0 | 7.4 |
| Muted | 4.66 | 8.1 |
| `primary` (outlined buttons, focus ring) | 5.1 | 7.0 |

White on Save image is 4.70 in both. On `surface`, inside the frame, 0029's ratios apply. The cream paper is almost as light as the page, so the preview needs its edge.

**Images:** no new artwork. `ic_picture` (in the card's muted colour, 160px) and `ic_pic_marker` (72px) are drawn on the card. Buttons and messages have no icons.

**Motion:** nothing beyond what the app's screens already do.

## 7. Screenshot checklist

On demo data or fakes, light and dark, unless a version is named:

1. History: "Make a postcard" under Older and Newer, at 360dp and at 320dp / 200%; also disabled.
2. Postcard at 360 × 800dp: the whole card and both buttons without scrolling.
3. 320dp / 200%: top and bottom of the page, nothing cut, buttons stacked.
4. Turned, at 100% and 200%.
5. Keyboard open with a line typed: 360dp, 320dp / 200%, and turned. The typed text is fully visible in all three; upright, the counter and the line on the card are too.
6. Making, couldn't make, both picture notes, saved, both errors, and "gone", also at 320dp / 200%.
7. The PNG from Android 17, 12 and 8.0 beside the website's for the same day: with and without a picture, longest place name, longest sky text, 80 characters, emoji, a missing reading, both sources' credits.
8. The PNG once more with a wide system font, and at 200% with "Bold text" on: the layout holds and the NASA credit is whole.
9. One pass with TalkBack and one with a keyboard, as in section 5.

## 8. Wording this brief adds

- "Back to History", the button on the "gone" screen.
- "12 of 80 characters", for TalkBack only.

"Saving…" is already in the app. All other words are the website's or the spec's.
