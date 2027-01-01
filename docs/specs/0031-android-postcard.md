# 0031 Android app: postcard from a past day

**Status: built and released 2027-01-01 (approved by the owner 2026-12-31), with the [design brief](../design/0031-android-postcard.md).** Brings [spec 0030](0030-postcard-from-a-past-day.md) to the app. The "Rules for every phase" in [spec 0029](0029-android-parity.md) apply.

## Request

Owner, 2026-12-31:

> "add the postcards to the app too"

## Goal

In the app's History, the user turns the day shown under Satellite pictures into the same 1200 × 1600 PNG postcard as on the website, with an optional line of their own. They save it to the phone or share it through Android's share sheet, signed in or in the demo.

## Scope

**In**
- A "Make a postcard" button under Older and Newer, a Postcard screen, saving and sharing.
- Rows for both test suites in `tests/fixtures/android-parity.json`, and the "Android app" bullet in `CLAUDE.md`.

**Out**
- Everything 0030 leaves out, except the Android app itself.
- A new library, font file or permission, and any change to the website, `supabase/` or the workflows.
- Any request other than loading the picture as the app already does.
- Writing straight to the phone's gallery (see the owner decision).

## Behaviour

`postcard.js` decides the text, credits, layout, limits and fallback rules. Only what the app does its own way is written here.

### Opening
- The button acts on the viewer's step. The card shows that date's Day and Night, and that step's picture or else the date's other one.
- It is disabled while the period's pictures load for the first time. A double tap opens one postcard.
- The day, values, source, unit and picture are fixed at the tap. A History refresh behind the screen changes nothing.

### The screen
- **Decision: its own screen, not a dialog.** A dialog leaves too little room for the preview and the field with the keyboard open at 200% font.
- It has a bar with Back, the title "Postcard" under it, the preview, "Your line (optional)" with its counter, "Save image" and "Share…". Drawing messages show in the card's frame, the missing-picture note under the card, and save and share results above the buttons, so none replaces another. It scrolls, and the field stays above the keyboard.
- **Back** closes the keyboard first, then the screen, without asking. The line is dropped, and History is where it was, with focus on the button.
- **TalkBack** reads the card's text lines as the preview's description, and speaks messages when they appear.

### Your line
- At most 80 characters counted as the website counts them, never half an emoji. Pasted line breaks become spaces. The card redraws 150 ms after typing stops, without loading the picture again.
- It is kept in memory only: never in saved instance state, preferences, logs or a request. It reaches storage only as part of a picture the user saves or shares.
- **Rotation** and a light or dark change keep the line and the card, redrawn in the new colours.
- **If Android closes the app in the background,** the line is lost. The screen then says "This postcard is gone. Make it again from History." with a button back.

### Drawing
- Drawn off the main thread at the website's sizes and positions, except where the design brief differs for system fonts, whatever the phone's font size. "Making your postcard…" shows meanwhile, with Save and Share disabled.
- **Colours** are the website's three `--postcard-*` pairs, chosen by the phone's light or dark mode. A unit test compares them with `style.css`.
- **Font: the phone's system font,** as everywhere in the app. The website uses Inter, so letter shapes and line breaks differ a little between the two cards.
- **Memory:** a card takes about 7.7 MB and the 512 × 512 picture about 1 MB. At most two cards are in memory at once, and the PNG is made only on Save or Share. If memory runs out or drawing fails: "Couldn't make the postcard." with "Try again".

### Picture
- It comes through the session's own picture loader, under the same lasting name as in the viewer. A picture already on the phone therefore works offline and after its address has expired.
- The card needs a software bitmap at full size, not the copy scaled for the viewer.
- No address, an expired address with no copy, a decode failure or more than 10 seconds gives the website's fallback card and message.
- A reply for a postcard that was closed is ignored.
- Sign-out, a session that ends and Exit demo close the screen and stop the drawing. Nothing may be written afterwards.

### Save
- **Decision: Android's own "create document" screen.** It needs no permission and works the same from Android 8.0 to 17; writing to the gallery needs a storage permission before Android 10.
- **What the user sees:** the system's file screen with the name filled in, such as `postcard-oslo-2025-12-03.png`. They choose a folder and tap Save. The app returns with "Postcard saved." Whether the gallery lists it depends on the folder and the phone.
- Cancelling shows nothing. A failure deletes the unfinished file and shows "Couldn't save the postcard. Try again."
- If Android closed the app while that screen was open, the empty file is deleted and the "postcard is gone" text shows.
- A saved postcard is the user's own. The app never deletes it, also not at sign-out.

### Share
- **Decision: `ACTION_SEND` through AndroidX core's `FileProvider`.** AndroidX core is already in the build through the app's libraries, so nothing is added.
- The provider isn't exported and covers only the cache folder `postcards/`. It can't be inside `pictures/`, where the picture store takes the first folder it finds as its own.
- The share has one `image/png` file and the website's title ("Oslo, Wednesday, Dec 3, 2025") as its subject, with no other text. Read access goes with that share only.
- Each share gets a new random subfolder, so an app that received an earlier postcard can't read a later one.
- **When the file is deleted:** not right after sharing, because the other app may still be reading it. It goes at the next Share, when the app is opened afresh, and at sign-out, session end or Exit demo. At most one is kept.
- "Opened afresh" means a new app screen, not a process start: Android can start the process just to hand over the file.
- Closing the share sheet shows nothing. If the file can't be made: "Couldn't share. Use Save image instead."

### Differences from the website
- A screen instead of a dialog, "Save image" instead of "Download PNG", and the system font, in three weights and with smaller minimum text sizes so that long names and credits fit.
- Share is always offered; the website hides it where the browser can't share files.
- When the list of pictures couldn't be read, the message is "The satellite picture couldn't be added." The website says there is none for the day.

### Testing
- The fixture gets a `postcard` part: rows, date, slot, source, unit and typed line, with the output of `Wx.postcard.lines` and `Wx.postcard.fileName`. Each side starts from the rows, so choosing values and picture is checked too.
- It covers three sources, both units, a missing temperature, wind and sky, a date with only a picture, no picture, control characters, an emoji at the 80-character cut, two cities with one name, and accented, non-Latin and empty file names.
- Agents use demo mode and fakes only, on Android 17, 12 and 8.0.

## Settled in the design brief

1. The screen at 320dp and 200% font, with the keyboard open, and in landscape: preview size, and what stays visible while typing.
2. Button order, emphasis and wrapping, and the place of "Make a postcard" under Older and Newer.
3. How the four text weights map to the system font, including Android 8.0, which has fewer.
4. Where the messages and "Try again" sit, and the look of the "postcard is gone" state.
5. Whether the card needs any change from 0030's layout for wider system fonts.

## Acceptance criteria

1. **Builds and rules:** `./gradlew testDebugUnitTest lintDebug assembleDebug` exits 0 and `tests/run.sh` prints `RESULT: PASS`. `INTERNET` is the only permission, and no library, published website file, `supabase/` file or workflow changes.
2. **Same text:** both suites pass on the fixture's `postcard` part, covering every case under Testing.
3. **Right day:** after choosing a step, the card has that date, source and unit, and the step's picture or the date's other one. A later History refresh doesn't change it.
4. **The image:** the PNG is 1200 × 1600. Its paper colour is `#fbf8f1` in light and `#1e1d1b` in dark, and the unit test against `style.css` passes.
5. **Fallback:** no picture, no address, a failed load, an undecodable file and a 10-second wait each give a card without the NASA credit and with the right message, and Save and Share work.
6. **Your line:** the 81st character isn't accepted. The line survives rotation, is empty on the next postcard, and is absent from saved instance state, preferences and every request.
7. **Save:** the file screen opens with the right name and type, and the chosen file is a valid PNG. Cancel shows nothing, and a failed write leaves no file and shows its message.
8. **Share:** one share has one readable `image/png` file, the title and no other text. The provider isn't exported and refuses a path outside `postcards/`.
9. **Clean-up:** the shared file is still there after returning from the share sheet. It is gone after the next Share, a fresh open, sign-out and Exit demo. A saved postcard stays.
10. **Interruptions:** signing out while drawing or making the file leaves no file and no crash. After the app was closed in the background, the "postcard is gone" text shows and no empty file remains.
11. **Access:** on Android 17, 12 and 8.0, a postcard is made, saved and shared in the demo. Everything works by keyboard and TalkBack, and at 320dp with 200% font nothing is cut off. Back returns to the same place in History.
12. **Owner's phone check, before the merge:** the owner makes a postcard, saves it, finds it, shares it to one app, and finds it matches the website's apart from the font. The result is recorded in `docs/qa/0031-android-postcard.md`.

## Owner decision

**Where "Save image" puts the postcard (owner, 2026-12-31):** Android's file screen, on every version. The user chooses the folder each time. Saving straight into the gallery was the alternative and is out.
