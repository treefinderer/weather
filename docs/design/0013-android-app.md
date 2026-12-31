# 0013 Android app: design brief

For `docs/specs/0013-android-app.md`. Kotlin, Jetpack Compose, Material 3, phones on Android 8.0+. Where this brief and the spec disagree, the spec wins.

## Direction

The website's calm look, made of native Android parts: a neutral grey page, white rounded cards, large plain numbers, one blue for actions, orange for day and blue for night. Material 3 supplies the behaviour (ripples, menus, back gesture, text scaling). The website's tokens supply the colour, so it reads as Weather Insights and not as a stock Material app.

## 1. Tokens

### Colour roles

Build one light and one dark `ColorScheme` with exactly these values. **Never use dynamic (wallpaper) colour.** Follow the system theme; there is no in-app switch. Set `surfaceTint` to transparent so cards don't pick up a blue tint.

| Material role | Website token | Light | Dark | Used for |
|---|---|---|---|---|
| `background` | `--bg` | `#F5F5F7` | `#000000` | Page |
| `onBackground`, `onSurface` | `--text` | `#1D1D1F` | `#F5F5F7` | Main text, icons |
| `surface`, `surfaceContainerLowest`, `surfaceContainerLow` | `--surface` | `#FFFFFF` | `#1C1C1E` | Cards, field fill |
| `surfaceContainer`, `surfaceContainerHigh` | `--surface` / `--badge-bg` | `#FFFFFF` | `#2C2C2E` | Menus only |
| `surfaceVariant`, `surfaceContainerHighest` | `--badge-bg` | `#E8E8ED` | `#2C2C2E` | Pressed fill, never behind muted text |
| `onSurfaceVariant` | `--muted` | `#6E6E73` | `#A1A1A6` | Secondary text, field labels |
| `primary`, `tertiary` | `--accent` | `#0066CC` | `#2997FF` | Text buttons, links, outlined buttons, focus, progress |
| `onPrimary`, `onTertiary` | n/a | `#FFFFFF` | `#000000` | On `primary`, if ever used as a fill |
| `primaryContainer`, `secondaryContainer` | `--btn-bg` | `#0071E3` | `#0071E3` | Filled button, selected source |
| `onPrimaryContainer`, `onSecondaryContainer` | `--on-accent` | `#FFFFFF` | `#FFFFFF` | Text on those |
| `outline` | `--border` | `#86868B` | `#7C7C80` | Field, segment edges |
| `outlineVariant` | `--hairline` | `#D2D2D7` | `#38383A` | Dividers, dark card edge |
| `error` | `--danger` | `#B3261E` | `#FF6961` | Error text, field error edge |
| `onError` | n/a | `#FFFFFF` | `#000000` | On `error`, if ever used as a fill |

Material's default filled button uses `primary`. Override it to `primaryContainer` / `onPrimaryContainer`: white on the dark `primary` is only 3.0:1.

Colours outside Material's roles, in a small `WxColors` class:

| Name | Website token | Light | Dark |
|---|---|---|---|
| `topBar` | `--header-solid` | `#FFFFFF` | `#161617` |
| `chartDay` | `--chart-day` | `#C2410C` | `#FFA94D` |
| `chartNight` | `--chart-night` | `#3B5BDB` | `#91A7FF` |
| `chartGrid` | `--chart-grid` | `#E5E5EA` | `#38383A` |
| `chartText` | `--chart-text` | `#6E6E73` | `#A1A1A6` |
| `segTrack` | `--seg-track` | `#E8E8ED` | `#1C1C1E` |

### Contrast (WCAG 2.x)

| Pair | Light | Dark | Needs |
|---|---|---|---|
| Text on page | 15.5 | 19.3 | 4.5 |
| Text on card | 16.8 | 15.6 | 4.5 |
| Muted text on page | 4.66 | 8.16 | 4.5 |
| Muted text, chart text on card | 5.07 | 6.61 | 4.5 |
| Accent text on page | 5.11 | 6.96 | 4.5 |
| Accent text on card | 5.57 | 5.64 | 4.5 |
| White on filled button or selected source | 4.70 | 4.70 | 4.5 |
| Text on unselected source | 13.8 | 15.6 | 4.5 |
| Error text on page | 6.0 | 7.45 | 4.5 |
| Error text on card | 6.5 | 6.0 | 4.5 |
| Field edge on page / card | 3.3 / 3.6 | 5.05 / 4.1 | 3 |
| **Day line** on card | 5.18 | 8.94 | 3 |
| **Night line** on card | 5.67 | 7.43 | 3 |
| Focus ring on page / card | 5.11 / 5.57 | 6.96 / 5.64 | 3 |

Muted text on `surfaceVariant` is only 4.15 in light, so don't pair them. Grid lines and hairlines are decorative.

### Type

System font (`FontFamily.Default`), sizes in `sp`, weights 400, 500 and 700 only (the website's 600 isn't reliable in Roboto). Use tabular figures (`fontFeatureSettings = "tnum"`) for every number that changes. Never cap font scaling.

| Style | Size / line | Weight | Tracking | Used for |
|---|---|---|---|---|
| `displaySmall` | 44 / 48 | 500 | -1sp | City card temperature |
| `headlineMedium` | 28 / 34 | 700 | -0.25sp | Screen title |
| `headlineSmall` | 28 / 32 | 500 | -0.25sp | Tile value |
| `titleLarge` | 20 / 26 | 700 | 0 | City name, card title |
| `titleMedium` | 17 / 22 | 500 | 0 | Condition, demo banner, bar wordmark |
| `bodyLarge` | 16 / 24 | 400 | 0 | Body, status lines, field input |
| `bodyMedium` | 14 / 20 | 400 | 0 | Captions, helper text, table values (dates 500) |
| `bodySmall` | 13 / 18 | 400 | 0 | Tile caption, legend, table header (500) |
| `labelLarge` | 15 / 20 | 500 | 0 | Buttons |
| `labelMedium` | 14 / 18 | 500 | 0 | Tile label, source option |
| `labelSmall` | 12 / 16 | 400 | 0 | Chart axis |

### Spacing and shape

- **Spacing scale:** 4, 8, 12, 16, 24, 32dp. Screen side padding 16dp, plus the system bar and cutout insets. Card padding 16dp (chart and table cards 12dp). Gap between cards 12dp.
- **Content column:** full width up to 640dp, then centred. Sign in is at most 480dp.
- **Shapes:** fields and menus 12dp, cards 18dp, city cards 22dp, buttons and the source control fully round.
- **Card edge:** light has a 1dp shadow and no border. Dark has no shadow and a 1dp `outlineVariant` border.
- **Buttons:** min height 48dp, side padding 20dp. Filled (primary action), outlined (`primary` text and 1dp edge) and text. Labels may wrap.

### One rule for small screens and large text

Compute once per screen: `fit = content column width in dp ÷ font scale`.

- **Regular** when `fit ≥ 328` (a 360dp phone at 100% font is exactly 328).
- **Stacked** when `fit < 328` (320dp at any font size, 360dp above 100%, and so on).
- **Wide** when `fit ≥ 600` (landscape): the same as Regular, but the tiles are 4 across.

Heights are always minimums. No text has a fixed height, a one-line limit or an ellipsis. Every screen is one vertical scroll, so a short landscape window works.

## 2. Navigation

Four screens and no bottom bar or drawer.

| Screen | Top bar, left | Top bar, right | System back |
|---|---|---|---|
| Sign in | no top bar | n/a | Leaves the app |
| Your cities | Logo 28dp + "Weather Insights" | Refresh, More | Leaves the app. In the demo: exits the demo to Sign in |
| History | Back arrow | Refresh, More | Your cities, at the same scroll position |
| About | Back arrow | nothing | The screen it was opened from |

- **More menu:** "About", then "Sign out". In the demo, "Exit demo" replaces "Sign out". Neither asks for confirmation.
- **Exit demo** is also a button in the demo banner. **About** is a text button at the bottom of Sign in.
- **Top bar:** 64dp, `topBar` fill running up behind the status bar, 1dp `outlineVariant` line below, pinned. It holds no screen title, because a title would clip at 200% font. The title is the first thing in the content. If the wordmark doesn't fit on one line beside the icons, hide it and keep the logo.
- Signing in, signing out and entering or leaving the demo clear the back stack.
- Status and navigation bar icons are dark in light theme and light in dark theme.

## 3. Screens

Wireframes are about 360dp wide.

### Starting up

`background` fill with the logo at 56dp and a 24dp progress ring 24dp under it, centred. The spoken text is "Loading". Use the same logo and colour for the Android 12+ splash screen, so the two blend. It goes to Your cities or Sign in, never through Sign in.

### Sign in

```
+--------------------------------------+
|                [logo]                |  56dp, 48dp from top
|           Weather Insights           |  title, centred
|                                      |
| [ Email                            ] |
| [ Password                         ] |
|  Email or password is incorrect.     |  error, only when needed
| (             Sign in              ) |  filled
| (      Explore a demo account      ) |  outlined
| ------------------------------------ |
|  Opens the website. To create an     |
|  account, choose Get started. To     |
|  reset your password, choose Sign    |
|  in, then Forgot password?           |
|  Create account     Forgot password? |  text buttons, wrap if needed
|                 About                |
+--------------------------------------+
```

- No card. Fields are full-width `OutlinedTextField`s with a `surface` fill and Material's own label. 12dp between fields, 16dp before the button, 12dp between buttons, 24dp around the line.
- Email uses the email keyboard, Next, and autofill. Password uses Done, which submits, and autofill.
- **Error:** `bodyMedium`, 500, `error` colour, directly above "Sign in", scrolled into view above the keyboard. "Please sign in again." uses the same place. Wrong details and empty fields also turn the field edge `error`, and focus moves to the first field to fix. On touch, any error except an empty field closes the keyboard instead, to make room for the message.
- **Signing in:** the button keeps its full colour, reads "Signing in…" and can't be pressed. The other buttons are disabled too.
- **Opening the demo:** its button reads "Loading the demo…" and is disabled. "The demo isn't available right now. Please try again later." appears directly under it in the error style.

### Your cities

```
+--------------------------------------+
| [logo] Weather Insights     (R)  (:) |
+--------------------------------------+
| |You're exploring a demo account.  | |  demo only
| |It's read-only.     ( Exit demo ) | |
|                                      |
| Your cities                          |
| +----------------------------------+ |
| | Oslo, Oslo, Norway             > | |
| | Europe/Oslo                      | |
| |                                  | |
| | -2°C   [icon] Partly cloudy      | |
| | Average of Open-Meteo and MET    | |
| | Norway · Day (12pm), Dec 29      | |
| +----------------------------------+ |
| +----------------------------------+ |
| | Lisbon, Portugal               > | |
| | Europe/Lisbon                    | |
| | No readings yet. First reading   | |
| | at 12am/12pm local time.         | |
| +----------------------------------+ |
+--------------------------------------+
```

- **City card:** the whole card is one button with a ripple. Name `titleLarge`, time zone `bodyMedium` muted 4dp below, a 20dp muted chevron at the top right. 12dp lower, the temperature and the condition (32dp icon, 8dp gap, label) sit in a row that wraps, with 16dp between them. The caption is 8dp below, `bodyMedium` muted.
- No condition: leave out the icon and label. No temperature: "–" in muted.
- **Demo banner:** the first item in the scroll on Your cities and on History, not pinned. A card with a 4dp `primary` strip on its left edge. The text is `titleMedium`, and "Exit demo" is outlined and wraps under the text when needed.

### History

```
+--------------------------------------+
| <-                          (R)  (:) |
+--------------------------------------+
| Oslo, Oslo, Norway                   |  title, wraps
| Europe/Oslo                          |
|                                      |
| [ Period: Last 30 days           v ] |
| ( Average | Open-Meteo | MET Norway )|
|                                      |
| +---------------+  +---------------+ |
| | -- Day high   |  | - - Night low | |
| | 4°C           |  | -11°C         | |
| | Dec 8         |  | Dec 21        | |
| +---------------+  +---------------+ |
| | -- Day average|  | - - Night     | |
| | -1°C          |  | average  -5°C | |
| | 30 days       |  | 30 days       | |
| +---------------+  +---------------+ |
| +----------------------------------+ |
| | Day and night temperature        | |
| | -o- Day (12pm)  -#- Night (12am) | |
| |  5° ............................ | |
| |  0° ..../\.....__/\............. | |
| | -5° ___/..\___/....\_   _/\_____ | |
| |-10° ............................ | |
| |     Nov 30      Dec 14    Dec 29 | |
| | Tap the chart to see a date.     | |
| +----------------------------------+ |
| +----------------------------------+ |
| | Daily readings                   | |
| |          Day (12pm) Night (12am) | |
| | Dec 29        -2°C        -6°C ^ | |
| |  Feels like   -6°C       -10°C   | |
| |  Humidity       81%         88%  | |
| |  Wind        12 km/h      9 km/h | |
| |  Precipitation 0.4 mm      0 mm  | |
| |  Conditions    Snow      Cloudy  | |
| | -------------------------------- | |
| | Dec 28        -1°C        -4°C v | |
| | Dec 27           –        -3°C v | |
| | ...                              | |
| +----------------------------------+ |
| Precipitation is the short-term      |
| amount at the reading time, not a    |
| daily total.                         |
| (Newer)   Days 1–30 of 30   (Older)  |
+--------------------------------------+
```

Section 4 has the details.

### About

```
+--------------------------------------+
| <-                                   |
+--------------------------------------+
| About                                |
| +----------------------------------+ |
| | Weather data from Open-Meteo and | |
| | MET Norway. Weather Insights     | |
| | records past readings; it        | |
| | doesn't forecast.                | |
| |                                  | |
| | Average is calculated by this    | |
| | app.                             | |
| | -------------------------------- | |
| | Open-Meteo                       | |
| | MET Norway                       | |
| | CC BY 4.0                        | |
| +----------------------------------+ |
+--------------------------------------+
```

The three links are separate full-width rows, 48dp min, `primary` and underlined, and they open in the browser: `https://open-meteo.com/`, `https://api.met.no/`, `https://creativecommons.org/licenses/by/4.0/` (the website's links). Links inside the sentence would be too small to tap.

### States

| State | Your cities | History |
|---|---|---|
| **Loading**, nothing to show yet | Title, then a 24dp ring and "Loading your cities…" | Title and controls stay usable. "Loading history…" with a ring takes the place of the content |
| **Error**, nothing to show | "Can't load your cities. Check your connection and try again." and an outlined "Try again" | "Couldn't load the history. Check your connection and try again." and "Try again", under the controls |
| **Empty** | The partly cloudy day icon at 72dp, "No cities yet. Add cities on the website." and a filled "Open the website", centred | "No readings in this period. Readings are recorded at 12am and 12pm local time." under the controls. No tiles, chart or table |
| **Gone** | n/a | "This city is no longer in your list." under the title, with no controls |
| **Refreshing** | The content stays. A 2dp progress line sits under the top bar and Refresh is disabled | Same |
| **Refresh failed** (offline) | The content stays. The error text and "Try again" show in a card above the title, until a refresh works | Same |

- Status text is `bodyLarge` muted on the page, with no card, 24dp above and below. Errors use the `error` colour.
- The refresh error is part of the page, not a snackbar, so it doesn't vanish before it is read.
- Changing the **period** replaces the old content with the loading state, so old numbers never sit under a new period. Changing only the **source** redraws at once from the loaded rows.
- After a refresh that works, keep the scroll position, period, source and table page (if that page still exists).

## 4. History on a phone

### Controls

Directly on the page, with no card. Title, time zone (4dp under), 16dp gap, Period, 12dp gap, Source, 16dp gap, content.

- **Period:** Material's exposed dropdown, full width, label "Period", `surface` fill. Options: "Last 7 days", "Last 30 days", "Last 90 days", "Last 12 months". The value may wrap.
- **Source, Regular and Wide:** a single-choice segmented control, full width, three equal parts, 48dp min, `segTrack` fill, 1dp `outline` edge. The selected part is `secondaryContainer` with white text. Turn off Material's checkmark (it doesn't fit), and give each part 8dp side padding.
- **Source, Stacked:** a "Source" label, then a card with three 48dp radio rows, full width.

### Tiles

- Order: Day high, Night low, Day average, Night average. Regular is 2 × 2, Stacked is one column, Wide is 4 across. 12dp gap, equal heights within a row.
- Each tile is a card: label (muted, may wrap), value, caption. The label starts with a 16dp line sample, solid `chartDay` or dashed `chartNight`, which ties the tile to its line.
- No value: "–" in muted and no caption.

### Chart

One card: title "Day and night temperature", legend, plot, then the readout.

| | Day (12pm) | Night (12am) |
|---|---|---|
| Line | Solid `chartDay` | Dashed `chartNight`, 6dp on, 4dp off |
| Marker | Filled circle, 6dp across | Filled square, 6dp across |

The dash and marker carry the difference without colour. The legend draws a real 26 × 10dp sample of each with `bodySmall` text, and wraps.

- **Plot height:** 240dp, or 200dp when the window is under 480dp tall. Axis text is added outside that height, so larger text never squeezes the plot.
- **Dates:** the table's dates, oldest on the left, evenly spaced.
- **Line width:** 2.5dp up to 45 dates, 2dp up to 120, 1.5dp above. Straight segments, no smoothing, no fill.
- **Markers:** on every value up to 45 dates. Above that, only on a value with no neighbour on either side, which would otherwise be invisible.
- **Gaps:** a missing value breaks the line. Never join across it, and never draw it as zero. Restart the dash pattern after a gap.
- **Y axis:** 4 to 6 round steps (1, 2, 5, 10 or 20) covering both lines, labels like "5°", 1dp `chartGrid` lines, no axis line. The label column is as wide as its widest label plus 8dp. If all values are equal, show 2° either side.
- **X axis:** the first and last dates always (first left-aligned, last right-aligned), plus evenly spaced dates that fit with 16dp between labels. Never rotated or overlapping. No vertical grid.
- **Selecting:** a tap, or a sideways drag, picks the nearest date. A vertical drag still scrolls the page. The date gets a 1dp dashed `onSurface` guide line, and its markers grow to 12dp across with a 2dp `onSurface` ring. Tapping the selected date again, or changing period or source, clears it.
- **Readout,** under the plot: "Tap the chart to see a date." in muted until something is picked. Then "Dec 14" (500), "Day (12pm) -1°C" and "Night (12am) -4°C", each with its line sample, wrapping. Missing is "–". The values are the table's text for that date, so chart and table always agree. Keep room for the readout so the page doesn't jump. A floating bubble is not used: it would clip at 200% font.

### Readings table

**One form: a list of dates that open.** A closed row shows the date and both temperatures. An open row adds feels like, humidity, wind, precipitation and conditions, day beside night. A closed page of 31 dates is about 1,500dp tall; fully open it would be about 6,000dp.

- The newest date on each page starts open, which shows that rows open. Any number can be open. Open rows survive rotation and reset with a new page, period or source.
- Row: 48dp min, the whole row is the button, 1dp `chartGrid` line between dates. The chevron points down when closed and up when open.
- A date with no readings shows "–" for both, has no chevron and doesn't open.
- **Regular and Wide:** columns in a 304dp card interior at 360dp are label 88, gap 4, Day 94, gap 4, Night 94, chevron 20. Extra width goes to Day and Night equally. Values are right-aligned, labels left-aligned and muted. The header "Day (12pm)" / "Night (12am)" sits once at the top. The longest words, "Precipitation" and "Thunderstorm", fit; two-word conditions may wrap.
- **Stacked,** with no header row:

```
| Dec 29                             ^ |
| Day (12pm)                      -2°C |
| Night (12am)                    -6°C |
|   Day (12pm)                         |
|   Feels like                    -6°C |
|   Humidity                       81% |
|   ... then the same for Night (12am) |
```

  If a label and its value don't fit on one line, the value goes on the next line, right-aligned. Nothing scrolls sideways.
- The precipitation note is `bodyMedium` muted, under the card.
- **Pager:** outlined "Newer" and "Older" with the count between them. Stacked puts the count on its own line above the two buttons. Newer is disabled on the first page and Older on the last. After a page change, scroll to "Daily readings".

## 5. Weather icons and other icons

Reuse all nine `assets/wx-*.svg` files, with their fixed colours. They already pass on white and on `#1C1C1E`, so there is no dark version and no tint.

| Website file | Drawable | Condition labels |
|---|---|---|
| `wx-clear-day`, `wx-clear-night` | `wx_clear_day`, `wx_clear_night` | Clear, Mostly clear |
| `wx-partly-cloudy-day`, `wx-partly-cloudy-night` | `wx_partly_cloudy_day`, `wx_partly_cloudy_night` | Partly cloudy |
| `wx-cloudy` | `wx_cloudy` | Cloudy |
| `wx-fog` | `wx_fog` | Fog |
| `wx-rain` | `wx_rain` | Rain, Drizzle |
| `wx-snow` | `wx_snow` | Snow, Sleet |
| `wx-thunderstorm` | `wx_thunderstorm` | Thunderstorm |

Day or night follows the headline reading's slot. An unknown condition has no icon. Icons appear only on city cards and in the empty state, and are silent in TalkBack because the label is beside them.

Converting (Android Studio's Vector Asset tool, or by hand) into `res/drawable/`:

- Size 32dp, viewport 32 × 32. Drop `<title>`.
- Circles and nested transforms become paths and `<group>`s with the same translate and scale. Keep stroke widths as written, since the group scales them.
- `wx-snow` uses `<use href="#flake">`, which vector drawables don't have. Write the flake path three times, in groups moved to (10.5, 21.6), (21.5, 21.6) and (16, 27).
- Compare each result with the SVG at 32dp and 72dp.
- `assets/logo.svg` becomes `ic_logo` the same way. Its gradient runs corner to corner, (0, 0) to (32, 32).

Back arrow (mirrored automatically), Refresh, More, and the chevrons come from Google's Material Symbols (Apache 2.0), copied in as vector drawables, 24dp, tinted `onSurface` or `onSurfaceVariant`. No icon library is needed.

## 6. Launcher icon

Sources, each a 108 × 108 viewport that matches 108dp:

| Source in `docs/design/0013/` | Drawable |
|---|---|
| `ic_launcher_foreground.svg` | Sun, white trend line and end dot, transparent behind |
| `ic_launcher_background.svg` | Full-bleed blue gradient, `#3D8BFF` to `#2449C9` |
| `ic_launcher_monochrome.svg` | The same shapes in one solid colour, for Android 13 themed icons |

- It is the drawing in `assets/logo.svg` at 2.4×, without the rounded square, because Android cuts the outline itself. The furthest painted edge is 31.8dp from the centre, inside the 33dp radius of the 66dp safe zone.
- The gradient runs from (18, 18) to (90, 90), the visible area, so the blues match the logo.
- Android 8.0+ always supports adaptive icons, so no PNG versions are needed. Use the same icon for `android:icon` and `android:roundIcon`.
- App label: "Weather Insights".

## 7. Accessibility and motion

- **Headings:** the screen title, "Day and night temperature" and "Daily readings".
- **Reading order** is top to bottom as drawn: top bar, demo banner, refresh error, title, content. On Sign in: title, Email, Password, error, Sign in, demo, website line, Create account, Forgot password?, About.
- **One stop each:**
  - City card: name, time zone, temperature, condition, caption; "button".
  - Tile: "Day high, 4°C, Dec 8".
  - Table row: "Dec 29. Day (12pm) -2°C. Night (12am) -6°C", with expanded or collapsed. In an open row, each field is one stop: "Feels like. Day -6°C. Night -10°C".
- A missing value is spoken as "no reading", not as a dash.
- **Chart:** one stop whose description is exactly the website's summary sentence. It has custom actions "Next date" and "Previous date", and the readout is a polite live region. The legend, axis text and line samples are silent.
- **Icon buttons:** "Back", "Refresh", "More options". The logo in the bar is "Weather Insights". Decorative icons have no description.
- **Live regions:** errors are assertive. Loading text, the readout and "Days 1–31 of 90" are polite.
- **Focus on opening a screen** goes to its title. After a page change, it goes to "Daily readings".
- **Keyboard:** every control shows a 2dp `primary` ring, 2dp outside its edge, as well as Material's own state. On the chart, Left and Right move by a date, Home and End jump to the ends, Escape clears. Tab leaves it.
- **Targets:** 48 × 48dp minimum, including the menu rows, links and radio rows.
- **Motion:** Material's ripple, screen change and menu only. An opening table row grows over 150ms. Numbers and chart lines never animate. When the system's animations are off (animator duration scale 0), rows open instantly, screens switch without sliding, and the progress ring and line become still; the loading text carries the meaning.
- **Disabled** controls are drawn at 45% opacity, except "Signing in…", which stays fully readable.

## 8. Checking screenshots

Take each screen in light and dark at 360dp / 100%, 320dp / 200%, and landscape. Demo or fake data only.

1. The page is grey with white cards (light), or black with dark grey cards (dark). Nothing takes a wallpaper colour.
2. Filled buttons and the selected source are the same blue in both themes, with white text.
3. Sign in shows the spec's wording and order. The error sits directly above "Sign in".
4. A city card shows name, time zone, large temperature, the right day or night icon, and the caption.
5. At 360dp / 100%, all three sources fit on one line each and the tiles are 2 × 2.
6. In a greyscale copy, the day and night lines can still be told apart at 30 dates and at 12 months.
7. A gap in the data is a gap in the line. A lone value still shows a marker.
8. Tapping the chart shows the guide line and readout, and its values equal the table's row for that date.
9. The newest table row is open and the rest closed. "Thunderstorm" and "Precipitation" aren't broken mid-word.
10. At 320dp / 200%: the Stacked layout is used, no text is cut, overlapped or shortened, and nothing moves sideways.
11. Loading, error, empty, gone, refreshing and refresh-failed match the States table.
12. The demo banner is on Your cities and History, and the More menu says "Exit demo".
13. The launcher icon is uncropped as a circle and as a rounded square. The themed version on Android 13+ shows the sun, line and dot.

## Wording this brief adds

The spec doesn't give text for these, so approving the brief approves them:

- "You're exploring a demo account. It's read-only."
- "Open the website" (the no-cities button)
- "Tap the chart to see a date."
- "Average is calculated by this app."

These come from the website: "Loading the demo…", "Day and night temperature", "Daily readings" and the precipitation note.
