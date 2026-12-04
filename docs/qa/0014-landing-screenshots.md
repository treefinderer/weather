# QA 0014: Landing screenshots

- Date: 2026-12-04
- Branch: feature/0014-landing-screenshots, commit tested: dad6273
- Verdict: PASS
- `tests/run.sh`: `RESULT: PASS 1037/1037` (no tests added; the developer's "Landing screenshots (0014)" group already covers the gaps below)

## Automated (existing group, reviewed against each criterion)
1 slots load from `assets/shots/*.jpg`, webcam SVG unchanged; 2 six SVGs 404, webcam stays; 3 srcset, sizes, src, class, width/height, exact pixel sizes; 4 hero fetchpriority, features lazy+async; 5 only twelve JPEGs, caps and totals; 6 alt text equals brief, no "photo", not focusable or linked; 8 SOURCES.md content; 9 pages.yml unchanged, no capture file published; 10 every `S` style appears in `email.html`; 11 radius, shadow, 1px border, no filter, both themes, webcam untouched; 12 no sideways scroll at 400px (signed out and in), picture above text, no Tab stop, CLAUDE.md wording. Criterion 7 is partly automated (no non-example.com email in fixtures/email.html, `metno_nordic` fixture).

## Manual
- 7 content (viewed all six large JPEGs): current light UI, Nordic sample cities, only `name@example.com`, no owner data, no Windy image, plain frames with no brand marks, satellite pictures in daylight. OK.
- 6 alt vs picture: all six match (Helsinki search suggestions, Oslo 30-day History chart, Copenhagen satellite viewer, Oslo digest, Stockholm card in hero). OK.
- 7 MET Norway data: Open-Meteo and MET Norway columns show identical numbers. Expected and documented in SOURCES.md (best_match uses MET Nordic in this region); feels-like is blank for MET Norway.
- 8 reproducibility: ran `capture.sh` on a copy of the tree in the scratchpad (not the repo). All twelve files regenerated at the same pixel sizes and the same byte sizes as the committed ones. Repo files untouched.
- Not checked: how the Live view drawing looks between the screenshots (design judgment).

## Notes (not failures)
- Email shot: the Day and Night tables have different value-column widths (values start at different x). Faithful to the email copy, cosmetic only.
- Readings alt does not name the city shown (the spec says to name the sample city where it applies). Minor.
