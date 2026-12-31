# 0029 Android parity: design brief

For `docs/specs/0029-android-parity.md`. It extends `docs/design/0013-android-app.md`: every token, type style, spacing, state, target and motion rule there still applies. Only additions and changes are here. Calculations and wording come from the website's code.

## Direction

History becomes a short list of named rows, like a phone's settings: each row shows its key number and opens to show its chart. You can read every kind of weather without opening anything, and open only what interests you. It keeps the website's calm grey page, white cards and plain numbers.

## 1. The structure, and why

| Question | Decision | Why |
|---|---|---|
| Where do up to 16 tiles go? | Only the four temperature tiles stay tiles. Every other tile becomes its section's **key number** (on the closed row) or a **fact** (inside the open section) | 16 tiles would be about 800dp of numbers before the first chart, far from the charts they describe |
| What order? | Tiles, then **Sun and air** (Daylight, Sunshine, Air quality, UV and pollen), then the rest in groups, then the table | The owner's three items come straight after the temperatures, on the first screen of a 360 × 800dp phone when signed in |
| What starts open? | Only "Day and night temperature" | Three open charts would push Air quality two screens down. Closed, all three numbers show together |
| Is that remembered? | Yes, on the phone: one set of open sections for all cities and periods. It survives a restart and sign-out | Someone who opens Air quality wants it open for the next city too |
| How do I jump? | A **Jump to** button in History's top bar, always visible | It works from the middle of a long page. A row of chips would hide some off the edge |
| How do I get back from a table row? | A **Back to …** button pinned at the bottom, and system Back does the same | It returns to the exact scroll position |
| Two axes, four lines? | Never. A second unit, or a comparison by day and night, gets a **second plot** under the first, with the same dates | Two plots of one or two lines stay readable at 320dp and 200% font, where two axes would leave about 120dp of plot |

### Sections

Hide a group's heading while it has no rows. A later phase only adds rows, so nothing already on the page moves to another group.

| Group | Sections in order | Phase |
|---|---|---|
| (tiles) | Day high, Night low, Day average, Night average; then Difference | Done; 2 |
| **Sun and air** | Daylight, Sunshine, Air quality, UV and pollen | 1 |
| **Temperature** | Day and night temperature; Satellite pictures; Weekly or Monthly averages; Source agreement | Done; 5; 2; 2 |
| **Rain, wind and sea** | Rain and snow, Wind, Humidity, Sea temperature | 1 |
| **Explore** | Week in a story, Good days, Which city was it? | 3 |
| **Daily readings** | The table. Always open | Done |

The website puts the story first. Here it is under Explore, because its text would push Daylight, Sunshine and Air quality off the first screen. Its closed row still shows the first sentence.

## 2. New colours

Add to `WxColors`. Ratios are against the card (`#FFFFFF`, `#1C1C1E`) unless the row says otherwise. Lines and marks need 3:1, text 4.5:1.

| Name | Website token | Light | Ratio | Dark | Ratio | Used for |
|---|---|---|---|---|---|---|
| `chartDaylight` | `--chart-daylight` | `#A16207` | 4.92 | `#FCD34D` | 11.8 | Daylight |
| `chartSunshine` | `--chart-sunshine` | `#4D7C0F` | 4.99 | `#84CC16` | 8.61 | Sunshine |
| `chartCompare` | `--chart-compare` | `#0F766E` | 5.47 | `#2DD4BF` | 9.25 | The second city |
| `chartGap` | `--chart-gap` | `#A21CAF` | 6.3 | `#E879F9` | 6.9 | Large source gaps, marked row's bar |
| `ok` | `--ok` | `#1E7A3A` | 5.38 | `#30D158` | 8.41 | Success text, grass pollen, right answer |
| `birch` | `--aqi-extremely-poor` | `#7D2181` | 8.73 | `#B87FD6` | 5.71 | Birch pollen |
| (existing) `chartNight` | | `#3B5BDB` | 5.67 | `#91A7FF` | 7.43 | Rain bars, alder pollen |
| (existing) `onSurface` | | `#1D1D1F` | 16.8 | `#F5F5F7` | 15.6 | Snow bars |
| `softFill` | `--option-hover`, `--pic-empty`, `--chat-bot-bg` | `#F5F5F7` | text 15.5, muted 4.66 | `#2C2C2E` | text 12.8, muted 5.42 | Marked row, picture frame, game card, assistant bubble |
| `pickFill` | `--pick-bg` | `#EEF4FD` | text 15.2, muted 4.59 | `#14304D` | text 12.4, muted 5.23 | The date the picture shows. No `primary` text on it |

On `softFill`, the `chartGap` bar is 5.8 light and 5.7 dark.

**Air quality bands** are a 10dp swatch with a 1dp ring (black 30% light, white 40% dark). The band name is always beside it as text.

| Band | Light | Ratio | Dark | Ratio |
|---|---|---|---|---|
| Good | `#0E8FA0` | 3.85 | `#50D8E6` | 9.97 |
| Fair | `#2F9A5C` | 3.56 | `#5CC98A` | 8.28 |
| Moderate | `#A88600` | 3.46 | `#E8C547` | 10.1 |
| Poor | `#D83A3A` | 4.58 | `#FF5C5C` | 5.62 |
| Very poor | `#960032` | 8.97 | `#E0457A` | 4.30 |
| Extremely poor | `#7D2181` | 8.73 | `#B87FD6` | 5.71 |

## 3. Shared parts

### Group and section row

- **Group heading:** `titleMedium` in `onSurfaceVariant` on the page, 20dp above, 8dp below. A TalkBack heading.
- **Group:** one 18dp card holding its rows, with a 1dp `outlineVariant` line between them.
- **Closed row:** 64dp min, 12dp sides, 10dp top and bottom. Line 1: name (`titleMedium`) left, key number (`titleMedium`, tabular) right. Line 2: caption (`bodySmall`, muted). A 20dp chevron on the right, centred. The whole row is the button.
- **If name and key number don't fit on one line, or in Stacked,** the key number goes on its own line under the name, left-aligned. Everything wraps.
- **Open:** the row stays as the header with its chevron up. The content follows with 12dp sides, 4dp above and 16dp below, 12dp between parts, growing over 150ms.
- **Order inside:** note, facts, legend, plots, readout, then any buttons.
- **Fact:** label left (`bodyMedium`, muted); value right (`bodyLarge`, 500), with its date under it (`bodySmall`, muted), right-aligned. 8dp between facts. Stacked puts the value under the label. The key number isn't repeated as a fact.
- **TalkBack:** the row is one stop and a heading: "Air quality. 42 Fair. Peak, Dec 14, Night (12am)", "button", expanded or collapsed. Each fact is one stop.

### Row states

| State | Closed row shows | Open section adds |
|---|---|---|
| Loading | "Loading…" as the caption, no number. It can already open | Room for the plot, empty |
| Failed | The website's message as the caption, in `error` | The same message. The page's Refresh retries it |
| Loaded, no values | "–" and the website's empty message as the caption | The message, no plot |
| Partly recorded | The number, and "2 of 29 days recorded" for daily totals | Gaps in the plot |
| Not offered | No row (table below) | |

A late or failed section never covers or delays the others. The Sea temperature row appears only once a sea value has loaded, or the read failed, because an inland city has none. It is last in its group, so nothing above it moves.

### Jump to

- A text button "Jump to" with a small down arrow, in History's top bar before Refresh. It shows once History has content. If it doesn't fit on one line, show a list icon named "Jump to".
- It opens a bottom sheet titled "Jump to": "Period and source" first, then every section on the page under its group heading, name left and key number right, 48dp min rows, then "Daily readings". The sheet scrolls and closes with Back, a tap outside or Escape.
- Choosing one closes the sheet, opens that section (and remembers it as open), scrolls its header to 8dp under the top bar and moves focus to it. The scroll takes 250ms. It is instant when animations are off or a screen reader is on, because TalkBack answers a moving page with a scroll of its own, which would stop the jump.

### Back to a card (from phase 2)

- After a control opens a table row, an outlined button with `surface` fill and a 3dp shadow is pinned 16dp above the bottom edge, centred: "Back to Source agreement" (or the section it came from). It wraps at large text. The page gets the same extra space at its end, so nothing stays covered.
- **With a screen reader on**, the same button isn't pinned: it stands in the marked row, right under its date, so it is the next stop after the row. Pinned, it would be the last stop on the page.
- Pressing it, or system Back **while it shows**, returns to the earlier scroll position and puts focus on the control that was used. The next Back leaves History as usual.
- It goes away when used, or when the period, source, compared city or table page changes, or after another jump.
- **Keyboard:** what gets focus scrolls clear of this button and of the system's navigation bar.
- **Marked row:** the row opens, with `softFill`, a 4dp `chartGap` bar on its left edge and its date in 700. Focus moves to the row. It stays marked after going back, until one of the changes above or the next mark.

### One chart component

Build it once, in phase 1, to take **one to four plots that share dates and one guide line**, each with one or two series (three for pollen).

- 0013's rules for gaps, line widths, markers, X axis, guide line, selecting, keyboard and the readout apply to every chart. Each chart keeps its own selected date.
- **Plot heights:** temperature 240dp. A single plot 180dp. Two plots 140dp each. More than two 110dp each. In a window under 480dp tall, take 40dp off each.
- **Plot label:** when there are two or more plots, or the axis needs a unit, `bodySmall` 500 text above the plot, left: "Precipitation, mm". Axis labels are then plain numbers. Dates show only under the last plot. 12dp between plots.
- **Y axis:** at most 6 steps. Charts said to start at 0 always do.
- **Dates:** Daylight, Sunshine and Rain and snow use every date of the period. The others use the table's dates.
- **Readout:** the date, then one line per series with its real sample, using the website's tooltip text (section 4). Missing values say "Not recorded" on Sunshine and for Precipitation, and "–" elsewhere. Snowfall has no line on a day without a value, as in the website's tooltip.
- **TalkBack:** one stop per chart, not per plot, speaking the website's summary sentence, with "Next date" and "Previous date".
- **Drawn only near the screen:** draw a chart when it is within one screen height of the visible area. Until then keep an empty box of exactly its height, so nothing jumps. A closed section makes no chart at all.
- **1 to 3 recorded days:** the axis still covers the whole period, so the points sit where they belong. Markers grow to 8dp. A lone point has no line or fill, only a 1dp stem down to the axis. The newest recorded day is already selected, so the readout shows a number and not an empty hint. A period of 1 date centres its point or bar, with one date label.
- **Bars:** from 0, 2dp top corners up to 31 dates. Width is 75% of a day's space, at most 28dp and at least 1.5dp. A recorded 0 is a 2dp tick on the axis, so it differs from a day that is missing.

## 4. Phase 1: all the weather data

### History, 360dp, first screen signed in and further down

```
+--------------------------------------+
| <-            Jump to v     (R)  (:) |
+--------------------------------------+
| Oslo, Oslo, Norway                   |
| Europe/Oslo                          |
| [ Period: Last 30 days           v ] |
| ( Average | Open-Meteo | MET Norway )|
| +---------------+  +---------------+ |
| | Day high  4°C |  | Night low     | |  the 2 x 2 tiles,
| +---------------+  +---------------+ |  unchanged from 0013
| +---------------+  +---------------+ |
| | Day average   |  | Night average | |
| +---------------+  +---------------+ |
| Sun and air                          |
| +----------------------------------+ |
| | Daylight                 5h 56m v| |
| | Dec 30, +1 min 24 s since Dec 29 | |
| | -------------------------------- | |
| | Sunshine                  4.1 h v| |
| | Sunshine total · 2 of 29 days    | |
| | recorded                         | |
| | -------------------------------- | |
| | Air quality            # 42 Fair v| |  # is the swatch
| | Peak · Dec 14, Night (12am)      | |
| | -------------------------------- | |
| | UV and pollen          UV 1 · Low v| |
| | Peak · Dec 4                     | |
| +----------------------------------+ |
| Temperature                          |
| +----------------------------------+ |
| | Day and night temperature       ^| |  open at first
| |   (legend, chart, readout)       | |
| +----------------------------------+ |
| Rain, wind and sea                   |
| +----------------------------------+ |
| | Rain and snow            12.4 mm v| |
| | Total precipitation · 2 of 29    | |
| | days recorded                    | |
| | -------------------------------- | |
| | Wind                     31 km/h v| |
| | Windiest · Dec 14, Day (12pm)    | |
| | -------------------------------- | |
| | Humidity                     97% v| |
| | Most humid · Dec 3, Night (12am) | |
| | -------------------------------- | |
| | Sea temperature              9°C v| |  coastal cities only
| | High · Dec 2, Day (12pm)         | |
| +----------------------------------+ |
| Daily readings (table, note, pager)  |
+--------------------------------------+
```

With the demo banner on top, Daylight and Sunshine still start on the first screen and Air quality is a short scroll away.

### An open section, few days recorded

```
| Sunshine                     4.1 h ^ |
| Sunshine total · 2 of 29 days        |
| recorded                             |
| Hours of bright sun each day,        |
| estimated by Open-Meteo. Not the     |
| same as daylight. A day's total is   |
| added just after midnight in the     |
| city.                                |
| Sunshine is from Open-Meteo for      |
| every source.                        |
| Sunniest day                   3.9 h |
|                               Dec 28 |
| Greyest day                    0.2 h |
|                               Dec 29 |
| -o- Sunshine                         |
| 4h ................................. |
| 2h .............................o... |  two joined points at the
| 0h ______________________________o_  |  right, the rest empty
|    Dec 1                     Dec 30  |
| Dec 29   -o- Sunshine 0.2 h          |  already selected
```

### Sections

Captions join the website's tile label or date with " · ". Formats and rounding are the website's.

| Section | Key number | Caption | Facts when open | Text at the top |
|---|---|---|---|---|
| Daylight | "5h 56m", the period's last day | "Dec 30, +1 min 24 s since Dec 29", with the website's "(sun doesn't set)" or "(sun doesn't rise)" | none | The website's summary line, in full |
| Sunshine | Sunshine total | "Sunshine total · 2 of 29 days recorded" | Sunniest day, Greyest day; or Every day, "Same every recorded day" | The website's note, then "Sunshine is from Open-Meteo for every source." |
| Air quality | Swatch, AQI, band | "Peak · Dec 14, Night (12am)" | none | "Air quality is from Open-Meteo for every source." |
| UV and pollen | "UV 1 · Low"; without UV, the first pollen type | "Peak · Dec 4", then a line per pollen type: "Birch 240 · High" | Each type with its date | none |
| Rain and snow | Total precipitation | "Total precipitation · 2 of 29 days recorded", then "Snow 4 cm" on its own line if any | Wettest day (or "–", "No rain or snow"); Dry days, "1 of 2", "Days with no rain or snow" | The website's hint |
| Wind | Windiest value | "Windiest · Dec 14, Day (12pm)" | none | none |
| Humidity | Most humid value | "Most humid · Dec 3, Night (12am)" | Driest, with date and slot | none |
| Sea temperature | High | "High · Dec 2, Day (12pm)" | Low, with date and slot | "Sea temperature is from Open-Meteo Marine for every source." |
| Day and night temperature | none | "Day high 4°C · Night low -11°C" | none | With Average chosen: "Average of the sources available for each reading." |

- The three "for every source" sentences sit in their own sections and not under Source. There they would take about 120dp and push the owner's items off the first screen, and the section is where someone wonders why the number didn't change.
- The row is named "Air quality", because "Air quality (European AQI)" doesn't fit beside its number. The plot label says "European AQI".

### Charts

| Chart | Plots and marks | Axis | Readout line | Not offered when |
|---|---|---|---|---|
| Daylight | Solid `chartDaylight` line, 2.5dp, no markers. Shortest day a 12dp diamond, Longest day a 12dp triangle, each with a 2dp card-colour ring. No marks if every day is equal | 0 to 24, step 6, "6h" | "Daylight 5h 56m", and "Shortest day" or "Longest day" on those dates | The city has no latitude |
| Sunshine | Solid `chartSunshine` line, 2dp, round markers, 16% fill down to 0 | From 0, at least to 4, "2h" | "Sunshine 4.1 h" | The table is missing |
| Air quality | 0013's Day and Night lines | "European AQI". From 0, at least to 60, on band edges: step 20 up to 120, 40 up to 240, then 100 | "Day (12pm) 32 Fair" with its swatch | The air read failed because its table is missing |
| UV and pollen | Plot 1, UV: `chartDay`, solid, round. Plot 2, only if any pollen: Alder `chartNight`, dotted, square; Birch `birch`, dashed, triangle; Grass `ok`, dash-dot, diamond | UV from 0, at least to 6, step 2. Pollen from 0, "grains/m³" | "UV (12pm) 1 Low", "Birch 240 grains/m³ High" | The air read failed, or has no UV fields |
| Rain and snow | Plot 1: solid `chartNight` bars. Plot 2, only if any day has 0.1 cm of snow or more: `onSurface` bars | "Precipitation, mm" (in), at least to 5 mm or 0.2 in. "Snowfall, cm" (in), at least to 2 cm or 1 in | "Precipitation 8.2 mm", "Snowfall 4 cm" | The table is missing |
| Wind | 0013's Day and Night lines | "km/h" or "mph", from 0 | "Day (12pm) 18 km/h" | never |
| Humidity | 0013's Day and Night lines | 0 to 100, step 20, "20%" | "Day (12pm) 81%" | never |
| Sea temperature | 0013's dashes, but 2dp lines and **hollow** markers | "8°". Never less than 4°C or 7°F from top to bottom, so a steady sea looks steady | "Day (12pm) 9°C" | Inland, or nothing recorded |

Empty and failed messages are the website's: "No air quality index recorded for this period.", "No UV or pollen recorded for this period.", "No wind readings for this source in this period.", "No humidity readings for this source in this period.", the "No daily totals yet…" and "No sunshine totals yet…" texts, "Rain and snow totals couldn't be loaded.", "Sunshine couldn't be loaded.", "Sea temperature couldn't be loaded.", "Air quality couldn't be loaded.". A failed air read shows its message on the Air quality row, and UV and pollen has no row.

### Table

- An open date adds "AQI" ("32 Fair" with its swatch) and "PM2.5" ("8.4 µg/m³") after Conditions, day beside night. If the number and band don't fit in the column, the band goes under the number.
- When the air read failed, both show "–".
- A date with only an air row shows "–" for its temperatures but **does** open. This changes 0013, where a date without readings doesn't.

### City card

```
+----------------------------------+
| Lisbon, Portugal               > |
| Europe/Lisbon                    |
|                                  |
| 14°C   [icon] Partly cloudy      |
| Average of Open-Meteo and MET    |
| Norway · Day (12pm), Dec 30      |
|                                  |
| Air quality: # 32 · Fair         |
| UV 2 · Low                       |
| Sunshine yesterday: 3.4 h        |
| Sea: 16°C                        |
| -------------------------------- |
|          Show details v          |
+----------------------------------+
  opened, under the line:
| PM2.5                  8.4 µg/m³ |
|               Open-Meteo  MET N. |  "MET Norway" in full
| Day (12pm)        Dec 30  Dec 30 |
| Temperature         14°C    13°C |
| Feels like          13°C    12°C |
| Humidity             70%     74% |
| Wind             12 km/h  9 km/h |
| Precipitation       0 mm    0 mm |
| Night (12am)      ... the same   |
|          Hide details ^          |
```

- **Two controls.** Everything above the line is still one button that opens History. "Show details" is a separate full-width text button, 48dp.
- **Extras:** `bodyMedium`, numbers 500, labels muted, 12dp under the caption, 4dp apart. They flow: short items share a line with 16dp between them ("Sunshine yesterday: 3.4 h   Sea: 16°C"), and an item never breaks inside. Order: air quality, UV and pollen, sunshine, sea. The usual card is about 280dp tall, so two fit on a phone.
- **Behind Show details:** PM2.5 and the readings from each source now, the satellite picture and Live view in phase 5, and Remove in phase 4 (always last). Pictures there also load only when asked for.
- **Dates that differ:** if the air or sea value is from another date or slot than the caption, its own "Night (12am), Dec 29" follows in `bodySmall`, muted.
- **Missing:** no air row yet: "Air quality: not recorded yet". No UV or pollen, no sunshine row, inland, or a failed read: nothing. A source without a reading: "No reading yet" in its column. A city without readings keeps 0013's text, then any extras it has, and has no "Show details" when nothing would be inside.
- **Details grid:** in the 296dp interior, label 96dp and two columns of 96dp with 4dp gaps, values right-aligned. Stacked lists each source under its own name, one label and value per line.
- Open details survive rotation and coming back from History, but not a restart.
- **TalkBack:** the card reads name, time zone, temperature, condition, caption, then the extras in order. Then "Show details, Lisbon", expanded or collapsed. Each detail row is one stop: "Humidity. Open-Meteo 70%. MET Norway 74%".

### About

Add the website's two paragraphs, "Air quality from Open-Meteo (CC BY 4.0), using Copernicus Atmosphere Monitoring Service data." and "Sea temperature from Open-Meteo Marine (CC BY 4.0), generated using E.U. Copernicus Marine Service information.", and link rows "Copernicus Atmosphere Monitoring Service" and "E.U. Copernicus Marine Service".

### Welcome (added 2026-12-30)

The website's front page at phone width, in native parts. One vertical scroll.

- **Top bar:** logo and "Weather Insights" left, text button "Sign in" right, always visible. In Stacked, the wordmark hides as in 0013.
- **Hero,** on `surface`, centred: "Weather, remembered." (40 / 44sp, 700, may wrap), the website's sentence (`bodyLarge`, muted), filled "Get started" with "Opens the website." under it (`bodySmall`, muted), outlined "Explore a demo account", then the hero picture. A demo error shows under its button.
- **Feature sections,** alternating `background` and `surface` bands, 40dp above and below: eyebrow (`labelLarge`, `primary`), title (26 / 32sp, 700), text (`bodyLarge`, muted), credit links where the website has them, badge, 20dp, picture. On narrow screens both the app and the website put the text above the picture (owner, 2026-12-31). All centred, as on the website.
- **Pictures:** full content width at their own shape (hero 15:8, others 4:3), 18dp corners, 1dp `outlineVariant` edge in dark. They keep their colours in dark mode. TalkBack reads the website's alt text; the webcam drawing is silent.
- **Badge:** "On the website for now", `bodySmall` 500, `onSurface` on `surfaceVariant`, fully round. The Email section shows this one badge until phase 6, then the website's.
- **How it works** has the website's three numbered steps, one under another. **Closing:** logo, title, text, filled "Get started", text buttons "Sign in" and "About".
- **Wide:** picture and text side by side. No parallax, fades or moving pictures.
- **Headings** for TalkBack: hero title, each section title, "How it works", closing title.
- **Sign in** keeps its form, gains a Back arrow, and loses the demo button and About.
- **New wording:** "Opens the website.", "On the website for now".

## 5. Phase 2: ranges and comparing

- **Custom range:** a fifth Period option. Choosing it opens, under Period, the label "Custom range (local dates)", read-only fields "From" and "To" side by side (Stacked: one above the other) and an outlined "Apply". A field opens the system date picker, with days after today in the city disabled. The website's four messages show above Apply in the error style, and the old content stays until Apply succeeds. After that, Period reads "Custom range" and the fields stay.
- **Compare with:** a dropdown under Source, "None" first, then full city names. Under it in `bodySmall`: "Loading Oslo…", "No readings for Oslo in this period." or, in `error`, "Couldn't load Oslo's readings.". The three owner's rows still start on the first screen of a 360 × 800dp phone.
- **Difference:** a fifth tile, full width under the four, with a `chartCompare` sample and the website's text ("Oslo 1.4°C warmer"). It wraps.
- **Closed rows** keep showing the main city only. Sunshine and Rain and snow add the website's compare line directly under the caption, closed and open, and in the row's spoken text: "Oslo 12.3 mm · 5 of 6 days".

**Comparing without colour.** The plot label or line sample always names the city or slot in words.

| Chart | Plots when comparing |
|---|---|
| Temperature, Wind, Humidity, Air quality | Two plots with the same scale, labelled "Day (12pm)" and "Night (12am)". Main city: its 0013 colour, dash and marker. Second city: `chartCompare`, **dotted with triangles** in both plots |
| Daylight, Sunshine | One plot. Second city dotted `chartCompare`, with triangles on Sunshine. Marks and fill stay with the main city |
| UV and pollen | The UV plot adds the second city, dotted with triangles. Pollen stays the main city's |
| Rain and snow | One plot per city with the same scale, main city first, each labelled "Oslo · Precipitation, mm". Snow the same way. The second city's bars are `chartCompare` |
| Sea, averages, source agreement | Not compared, as on the website |

Legend and readout name each line as the website does: "Lisbon · Day (12pm)", "Oslo · Day (12pm)", and on Sunshine "Oslo · Sunshine", as in the website's tooltip (its legend says only "Oslo"). A plot that has both a slot and a unit joins them: "Day (12pm), km/h". Two cities with the same name get their country or region, as on the website, and a second city's daylight shows before its readings arrive, because it needs only its latitude.

- **Averages:** a section "Weekly averages" or "Monthly averages", only for periods over 31 days. Caption "Day and night temperature", no key number. The same lines as the temperature chart, markers always shown, labels as the website's ("Week of Oct 5"), and the readout "12.3°C".
- **Source agreement:** key number "Average gap", caption "Average gap · 2 days over 3°C", or "Average gap · No day over 3°C". Open: the website's hint; facts Largest gap and Warmer source; legend; one plot with a 1.5dp `chartText` line at 0, axis "+2°" and "−2°"; and 12dp `chartGap` diamonds with a card-colour ring on large days, down to 8dp with a thinner ring where neighbours would cover each other. Then "Days over 3°C" (a heading) and a wrapping row of outlined 48dp buttons, "◆ Oct 24 · 3.6°C", the 10 newest, then "Show all 14". Each has the TalkBack hint "Double-tap to show this day in the table". The readout doesn't name the diamond: the website's tooltip leaves it out too. Tapping the chart only selects a date; the buttons jump, so a tap never throws you down the page.
- No large day, or no paired reading: the website's two messages.

## 6. Phase 3: story, good days and the game

**Week in a story.** Closed: the first sentence as the caption. Open: the week's dates (`bodySmall`, muted), the story in `bodyLarge` with its date facts in 500, then one outlined button per fact date, "Show Dec 24 in the table", because words inside a sentence are too small to tap. Two facts on one date share a button. Then "Previous week" and "Next week", disabled at the ends, and the website's hint. The text is a polite live region.

**Good days.** Closed: "12 of 28", caption "Good running days". Open:

```
| Activity                             |
| (Run) ( Cycle ) ( Washing line )     |  one choice, wraps;
| ( Starry night )                     |  Stacked: radio rows
| Lisbon gave you 12 good running days |
| in this period, out of 28 with       |
| readings.                            |
| # Good   o Not good   . No reading   |
| ##o##o.##oo##o##..#o###oo#           |  strip, wraps
| [ < ]     Dec 14 · 3 of 12     [ > ] |
| ( Show Dec 14 in the table )         |
| How we count                       v |
```

- **Strip:** one square per date, oldest first: 20dp with 4dp gaps up to 45 dates, 10dp with 2dp gaps above, so 365 days take about 190dp. Good is a filled `chartDay` square, not good a hollow 2dp `outline` square, no reading a 3dp `outline` dot. The website's first and last dates sit under it.
- **Reaching a day:** the squares aren't buttons. A tap or sideways drag picks the **nearest good day**, which gets a 2dp `onSurface` ring. The two 48dp arrows, "Previous good day" and "Next good day", step through them, so any day can be reached exactly. The newest is picked at first. Positions count from the oldest, as the strip runs, so the newest of 12 is "12 of 12". Halfway between two good days, a tap picks the newer.
- **TalkBack** skips the strip, whose summary is the sentence, and uses the arrows. The date between them is a polite live region: "Dec 14, good running day, 3 of 12". Keyboard: Left, Right, Home and End work on either arrow.
- No good days: no arrows and no button. Not enough readings: the website's message only.
- The chosen activity is remembered. "How we count" opens the website's rules.

**Which city was it?** Closed: the website's intro, then "Streak 3 · Best 7" once played. Open: the intro and "Play". A card is a `softFill` 14dp block with the date and slot, and the four values in two columns (Stacked: one). Under it, answers are outlined, full-width 48dp buttons with 8dp between them, two across in Regular when there are more than five cities. No number keys on the phone.
- **Answered:** right is a 2dp `ok` edge, a check and "(right answer)"; a wrong pick is a 2dp `error` edge, a cross and "(your pick)"; the others go muted. Then the website's sentence, "Show Dec 14 in Oslo's table", and "Next" or "See score". Focus moves to the sentence. Then come the score line and any "Left out" note.
- If the answer is another city, its button opens **that city's History on top**. It has the same period and source and no comparison. Back returns to the round, still in progress, with focus on the button.
- Loading, too few cities, no readings and "Play again" are as on the website.

## 7. Phase 4: cities and account

**More menu:** "Settings", "About", "Sign out". Settings is there because it is used rarely, and the bar has no room beside "Jump to". In the demo there is no Settings; the demo banner gets a two-part °C / °F control beside "Exit demo", wrapping under it.

**Your cities.** "3 of 10 cities" (`bodyMedium`, muted) under the title, then a field-shaped button "Search for a city" with a search icon.
- At 10 cities the button gives way to "You can follow up to 10 cities. Remove one to add another." Empty: "No cities yet. Search for a city to add it." with the same button.
- **Search screen:** Back arrow, the field with the keyboard up, results below. Each result is a 56dp row: name, then region and country in muted, wrapping. Right side: "Added" or "Adding…", in muted. While one is being added, no other can be chosen.
- When the tenth city is added, the limit text takes the place of the field here too.
- After adding: "Added Oslo." in `ok`, the field clears and you can add another. Back shows the new card. Errors show under the field with the website's messages. The number of suggestions is spoken politely.
- **Remove:** a text button in `error` at the end of the card's details. A card without readings has "Show details" for it too. It opens a dialog:

```
| Remove Oslo?                     |
| Its range alerts are deleted     |
| too. You can add the city again  |
| later.                           |
|              ( Cancel ) (Remove) |
```

  "Remove" is in `error`. Focus starts on Cancel, and Back or a tap outside cancels. While it runs, the card's button reads "Removing…". After it, "Removed Oslo." shows in `ok` under the title and focus goes to the next card. On failure the website's message stands above the button.

**Settings screen:** title; "Signed in as" with the email (wraps); "Temperature unit" with °C / °F, 48dp, "Saved" or the error under it; then rows "Email notifications" (phase 6) and "Change password", each opening its own screen, so no form shares a page with another. Changing the unit redraws every number without reloading.

**Forms.** Create an account, Forgot password and Change password look like Sign in: Back arrow, title, fields, helper text under the first new password, message directly above the filled button, up to 480dp wide. New password fields have a "Show password" eye button. Titles, labels, messages and busy labels are the website's.
- **Sign in** loses the "Opens the website…" paragraph and its line. "Please confirm your email first." is followed by an outlined "Resend confirmation email".
- **Success** replaces the form with the message in `ok`. For the reset it is followed by "The link opens the website, where you choose a new password."

**On another screen.** Leaving a screen doesn't stop what it sent. The outcome then shows in a card under whichever screen is open, which gets that much shorter, so nothing is covered. It waits while the keyboard leaves too little room for both. It has a "Close" cross, and goes when that screen is left. An outcome that couldn't be checked also stays on its own screen.

**Writing states, for phases 4 and 6**

| State | What shows |
|---|---|
| Busy | The button keeps full colour, says what is happening ("Adding…", "Saving…", "Deleting…") and can't be pressed. Fields are locked |
| Known failure | The website's message, assertive. Typed values stay, except passwords the website clears |
| Unknown outcome, for a list or setting | "The connection was lost. Checking whether that worked…" with a ring, then the normal success or failure message |
| The check also failed | "Couldn't check whether that worked. Try again when you're online." and "Try again", which checks before anything is sent |
| Unknown outcome, create account | The website's connection message, then "Your account may already exist. Check your email before you try again." |
| Unknown outcome, change password | The website's connection message, then "Your password may have changed. Try both the next time you sign in." |

## 8. Phase 5: pictures and webcam

- **Frame:** square, 14dp corners, `softFill`, up to 400dp wide. The 24dp marker (`assets/pic-marker.svg` as a drawable) sits on the city. Loading: empty frame. None or failed: a 32dp picture icon and the website's message, muted. The caption is below in `bodySmall`. The same frame is used on cards and in History. In dark mode pictures aren't dimmed.
- **City card details,** after the readings: the picture and caption, then the webcam.
- **Satellite pictures** in History sits right under the temperature chart. Closed: "Night (12am), Dec 29" as its caption. Open: the frame, caption, then "Older" and "Newer" with the date and slot between them (polite; Stacked puts it above). At the ends a button is disabled.
- **Linked to the chart:** from this phase the temperature chart always has a selected point, starting at the website's default. A tap picks the nearest point, day **or** night. Only that marker gets the ring, and its readout value is 700. With the section open, one line under the readout says "Satellite pictures" as a button that scrolls to it.
- **Linked to the table:** opening a row selects its date and keeps the slot when it can. The selected row has `pickFill` and a 3dp `onSurface` bar. When its date has a picture, the open row ends with a "Show picture" button, which opens the section and brings up "Back to Daily readings". If a row is both selected and marked, it keeps `softFill` and shows both bars side by side.
- **Live view:** an outlined button, "Live view", becoming "Hide live view". The player is a 16:9 box with a 1dp edge and 14dp corners. Only one player is open at a time. Under it are 48dp link rows: the camera's name, then "Webcams provided by" with "windy.com" and "add new webcam". Loading shows a ring. Failure shows "Picture unavailable" in the box, and the links stay. If the player can't work in the app at all, the button opens the camera's page in the browser and has an "opens in browser" icon. No camera: "No webcam nearby".
- **About:** "Imagery: NASA GIBS / EOSDIS", the Windy credit and "Source code on GitHub".

## 9. Phase 6: email settings and chat

**Email notifications screen,** from Settings. A switch row "Send me email notifications". Then, disabled while it is off: "Send time" and "Timezone" dropdowns (the timezone list is a full screen with a filter field), the hint and "Use this device's timezone"; switch rows "Daily digest" and "Weekly digest", with "Day" under the second; "Cities in digests" as checkbox rows; and a filled "Save notifications". Unsaved changes ask before Back: "Leave without saving?", "Stay", "Leave".

**Range alerts,** a heading on the same screen: one row per alert with the website's text and a "Delete" text button in `error`, then "Add an alert".
- Add an alert opens its own screen with the website's six fields, one per line, and "Add alert". Min and Max use the number keyboard with a minus key. Errors sit under their field.
- Delete asks: "Delete this alert?", the alert's text, "Cancel", "Delete". Busy: "Deleting…".
- At 20 alerts, the website's limit message replaces "Add an alert".
- Loading, failed, not available and no cities use the website's texts.

**Chat** opens from the More menu, first item "Ask Weather Insights", and from a text button at the end of Sign in. The website's floating button isn't used: on a phone it would cover table numbers and the "Back to" button.
- It is a full screen, not a sheet, so the keyboard and TalkBack behave. Back arrow, title, messages, then the input pinned above the keyboard: field "Ask a question" and a filled "Send". Under them: questions left, "Answers are AI-generated and may be wrong.", and the Cloudflare and Llama credit.
- Your bubbles are on the right, white on `primaryContainer` (4.70). Assistant bubbles are on the left on `softFill`. Notices add a 3dp `error` bar. At most 85% wide, 18dp corners. TalkBack says "You:" or "Assistant:" first. New replies are polite.
- "Thinking…" while waiting. At the limit or when busy, the field and Send are disabled and the website's message says when to return. Leaving the screen keeps the conversation; signing in or out clears it.
- With text over 130%, "Send" is an arrow button that TalkBack still calls "Send". When the keyboard leaves under 200dp, the top bar gives its room to the field, and in any cramped window the lines under the field move up under the title, so the newest message stays in sight.

Neither appears in the demo.

## 10. Icons

No new artwork. From Material Symbols, as in 0013: list, search, arrow drop down, visibility and visibility off, image, open in new, check, close, chevron left and right. `assets/pic-marker.svg` becomes a drawable in phase 5.

## 11. Screenshot checklist

Every phase: light and dark at 360dp / 100%, 320dp / 200%, and landscape; a greyscale copy of each new chart; no sideways scroll, cut text or overlap; and one pass with TalkBack and one with a keyboard.

**Phase 1**
1. Signed in at 360 × 800dp: Daylight, Sunshine and Air quality rows, with numbers, are on the first screen. In the demo, Daylight and Sunshine are.
2. First run: only the temperature section is open. After opening Air quality and restarting, it is still open, for another city too.
3. "Jump to" lists every section with its number. Choosing Humidity opens it with its header under the bar.
4. Every chart open, at 30 days and 12 months. Rain and snow, and UV and pollen, show separate plots and never two axes.
5. Sunshine and Rain with 1, 2 and 3 recorded days, and a recorded 0 beside a missing day.
6. Loading, failed, empty, inland, polar day and polar night, and a snowless period.
7. City card: closed with every extra, inland, missing data, an air date that differs, and details open. The closed card is about 280dp.
8. The table shows AQI and PM2.5, and an air-only date opens.

**Phase 2**
9. Custom range with each of the four messages.
10. Comparing: day and night in separate plots, both cities told apart in greyscale, at 30 days and 12 months.
11. A large-gap day on another table page: marked row, "Back to Source agreement", and the same position after Back.

**Phase 3**
12. Story with two facts and with too few readings. Good days at 30 and 365 days, with a picked day and with none.
13. Game: a card with 2 and with 10 cities, right, wrong, score, and back from another city's table with the round kept.

**Phase 4**
14. Search with results, none, failed, added, and at the limit. The Remove dialog. Each writing state in the table.
15. Settings, the three forms with an error and success, and the demo banner with °C / °F.

**Phase 5**
16. Card details and viewer: loaded, loading, none, failed. The same date is on the chart, picture and table.
17. Live view open, loading, failed, and the browser fallback.

**Phase 6**
18. Email settings on, off, not available and with unsaved changes. The alert form with errors, the Delete dialog and the 20 limit.
19. Chat: greeting signed in and out, thinking, reply, limit, unavailable, with the keyboard open at 320dp / 200%.

## 12. Wording this brief adds

Approving the brief approves these. Everything else is the website's text, sometimes with its label and date joined by " · ".

- **Phase 1:** "Jump to", "Period and source", "Sun and air", "Temperature" (as a group name), "Rain, wind and sea", "Loading…", "Peak" (short for "Air quality peak" and "UV and pollen peak"), "Show details", "Hide details", and "Air quality" as a section name.
- **Phase 2:** "Back to Source agreement" (and each other section's name), the date fields' "Nov 30, 2026" and, for TalkBack only, "choose a date" and "show this day in the table".
- **Phase 3:** "Explore", "Show Dec 24 in the table", "Good running days" (and the other activities), "12 of 28", "3 of 12", "Previous good day", "Next good day".
- **Phase 4:** "Remove Oslo?", "Its range alerts are deleted too. You can add the city again later.", "Cancel", "Removing…", "Signed in as", "Show password", "Hide password", "The link opens the website, where you choose a new password.", "The connection was lost. Checking whether that worked…", "Couldn't check whether that worked. Try again when you're online.", "Your account may already exist. Check your email before you try again.", "Your password may have changed. Try both the next time you sign in.", and, where the website leaves an empty field to the browser, "Enter your email address." and "Enter your current password." In About: "City search from Open-Meteo, using GeoNames data (CC BY 4.0)."
- **Phase 5:** "Show picture".
- **Phase 6:** "Leave without saving?", "Stay", "Leave", "Delete this alert?", "Deleting…", "Adding…", in the timezone list "Search timezones" and "No timezones found.", and under it "This device's timezone (GMT+05:00) can't be used here. Choose one from the list." and "Your saved timezone (Mars/Base) isn't recognized, and this device's timezone (GMT+05:00) can't be used here. Choose one from the list."
