# QA 0015 Air quality history

- Date: 2026-12-04
- Branch `feature/0015-air-quality-history`, commit tested: f899c84 plus the QA test additions.
- `tests/run.sh`: `RESULT: PASS 1134/1134`
- Verdict: PASS

## Criteria map
| # | Covered by |
|---|------------|
| 1 | Migration text checks in the "Air quality (0015)" group. The SQL checks in Backend step 5 are owner-only. |
| 2, 3 | Deno tests in `supabase/functions/collect/logic_test.ts`. **Not run: no Deno here.** The suite only checks that the file exists. |
| 4 | Band checks, including edge values and `null`. |
| 5 | Card line: full, older-row caption, no row, PM2.5 only, AQI only, new city (`loadAir`), failed query. |
| 6 | Missing table (`PGRST205` and `42P01`) on cards and History. |
| 7 | History table, `data-slot`, selection outline, source radios, hint, air-only date, °F. |
| 8 | Chart `aria-label`, the tile, ties, PM2.5-only. |
| 9 | Other error, and a new request when the same period is reopened. |
| 10 | Tokens in all three CSS blocks, `aria-hidden` swatches next to label text, and computed style in both themes (added by QA). |
| 11 | Footer credit, no frontend reference to the API, no cron job or secret in the migration. |
| 12 | No sideways scroll at 400px on both views. |

## Added by QA
- **Period with air rows but no weather readings:** the spec says air-only dates appear in the table, so the table, tile and chart show, and the empty state does not. With neither readings nor air rows, the empty state shows. Both are tested. Behaviour matches the spec.
- **Non-missing-table air error:** the chart card and the peak tile are hidden, and only the message and "–" cells show (the brief's orchestrator decision).
- **Token resolution:** `getComputedStyle` gives six hex colours in light and in dark (`data-theme`), and the two sets differ.

## Owner-only checks
- Run migration 0007 and the RLS SQL in `supabase/README.md` (anon denied, 0 rows from unfollowed cities, writes denied).
- A live collector run after 12am or 12pm: `air_quality` has rows and `air_inserted` > 0.
- Run the Deno tests by hand.

## Manual
None. The prefers-color-scheme media block was checked in text only. The `data-theme="dark"` override was checked by computed style.

## Failures
None.
