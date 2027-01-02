# QA 0032: page policy

**Result: PASS.** Rule under test: the scripts from outside the site need `integrity`, and `index.html` lists the sources the page may load from.

- Date: 2027-01-01. Commit tested: `1ed22f8`, branch `feature/0032-page-policy`.
- `tests/run.sh`: `RESULT: PASS 4719/4719`, on an export of that commit. No checks added: the group "Page policy" and the run-wide check for blocked sources cover the rule.
- Two mutations on scratch copies, each `RESULT: FAIL 4696/4719`: a script that sets a `style` attribute on click, and one that sends a beacon to an unlisted host on click.

## Checks

| Check | Result |
|---|---|
| 7, fingerprints | PASS. Both tags have the exact hashes and `crossorigin="anonymous"`. In Chrome, with one character of the supabase-js hash changed, the script was refused and the page showed that accounts are unavailable. The hashes were compared with npm and jsDelivr before this run, not again here |
| 8, policy | PASS. The exact source list is checked, with nothing unsafe. The updated checks name the new values |
| 9, real page | PASS in Chrome for the screens below. The owner's signed-in check is still to come |

## Chrome, at 400px and 1280px

Real CDN scripts. No policy violation and no sideways scroll on any screen.

- **Live public demo:** Landing, demo cities and pictures, live webcam, History charts, picture steps, postcard preview and download (a 1200 x 1600 PNG), Compare, the game, exit demo. Only the demo reply and its pictures came from the live project.
- **Signed in, faked replies:** sign-in, History, postcard, Settings with email settings and a new alert, chat, sign-out. The browser could not resolve the live project's host.
- **Email links, made-up tokens:** confirmation, password reset, expired link, unsubscribe (accepted and refused).
- **Keyboard only:** opening the demo, sign-in, Settings and alert, chat, password reset.
- **Console:** no page errors. The only errors came from the two intended refusals (the made-up bad unsubscribe token and the changed hash). One Canvas2D performance warning from `postcard.js`.

## Not tested

- Safari, Firefox (not installed) and real phones.
- The owner's own signed-in check after release: sign in, search for and add a city, History, a picture, Settings.
- City search and adding a city in this pass.
- The chat on the live project, and any real sign-in, sign-up or email.
- Playback inside Windy's player: only that its frame loads.
- Dark mode in this pass.
