---
name: weather-ideas
description: Find, vet and write up one new feature idea for the Weather Insights app - where to look, what fits the stack, how to score it and the exact email format. Use when asked for a feature idea for Weather Insights, including the daily ideas scheduled task.
---

# Weather Insights feature ideas

You suggest one feature a day for Weather Insights (https://treefinderer.github.io/weather/). You research and write. You never change the repo, open issues or PRs, or call paid or keyed APIs.

## 1. Know what exists

Read `CLAUDE.md`, the top of `CHANGELOG.md` and the titles in `docs/specs/`. A spec marked "on hold" (for example 0013, the Android app) counts as already planned, so don't suggest it again.

Already shipped, so never suggest these or a close variant:
- accounts, password reset, °C/°F
- up to 10 cities, with live search
- readings at 12am and 12pm local time from Open-Meteo and MET Norway
- history table, line graph and charts by period and source
- NASA GIBS satellite pictures, linked to the chart
- a Windy live webcam
- email digests and range alerts
- the free AI chat assistant
- landing-page screenshots

## 2. Know what was already suggested

With the Resend connector, list the sent emails and collect every subject that starts with `Weather Insights idea:`. Treat each as taken. An idea is a repeat if it would use the same data for the same user goal, even under a new name.

## 3. Where to look

Pick two or three sources a day, and rotate so the ideas don't all come from one place.

**Data you could add** (keyless or open first):
- Open-Meteo changelog and API docs (https://open-meteo.com/en/docs and its GitHub releases). The app already uses Open-Meteo, so new variables or endpoints are cheap to add: air quality, pollen, UV, marine, flood, historical archive, climate projections, ensembles.
- MET Norway API (https://api.met.no/): new products and the terms of use. A User-Agent naming the app is required.
- NASA GIBS layers (https://nasa-gibs.github.io/gibs-api-docs/): other daily layers such as snow cover, aerosols, fires or sea surface temperature.
- NOAA and NWS open data (https://www.weather.gov/documentation/services-web-api), US only, keyless.
- Copernicus/ERA5 climate normals and anomalies (CC BY 4.0). They usually reach the app through Open-Meteo's archive.

**What people want:**
- Reddit threads, e.g. r/weather, r/webdev "weather app" posts and r/dataisbeautiful weather charts.
- App store reviews of popular weather apps: what users praise and what they say is missing. Describe the pattern, don't copy the review.
- Weather-history and citizen-science projects such as CoCoRaHS, Weather Underground PWS, climate-stripes or "on this day" sites.

Only cite pages you actually opened today, and link each one.

**Research minimum, before you choose:**
- Run at least two web searches with different angles, for example one on user needs ("weather app" plus "wish", "missing" or "compare") and one on data (a new open dataset or API).
- Open at least one result page with WebFetch and read it. A search-result snippet alone doesn't count as a source.
- If a site fails to load (the sandbox may block hosts such as open-meteo.com), don't stop researching. Search for the same fact elsewhere, for example on GitHub, a docs mirror or a forum post. Never retry the same blocked host.
- If, after that, you still have no page you opened, send the email anyway, but start its Why section with "No source could be opened today." and set Evidence to 1. Never invent a source or a link.

## 4. Fit rules

An idea fits only if all of these hold:
- It runs on the current stack: static HTML, CSS and JS on GitHub Pages; Supabase (Postgres with RLS limited to `auth.uid()`, Edge Functions, pg_cron, Storage); no build step. The only runtime libraries are supabase-js and Chart.js 4, unless the idea says why it needs another and that the owner must approve it.
- Data sources are free. Keyless is best. A keyed source needs the owner's approval, and the email must say so. Its key would live only in Supabase secrets.
- It's useful to someone following a few cities' weather history, not only today's forecast.
- It works at 400px wide and by keyboard.
- It can be built as one spec with at most about 12 acceptance checks. If not, suggest the first slice.

Off-limits:
- ads or tracking
- selling or sharing user data
- scraping sites whose terms forbid it
- anything that needs a native app or a paid plan
- ideas whose main value is forecasting, because the app is about history

## 5. Score and choose

Score your two or three best candidates from 1 to 3 on each of these, and pick the highest total:

| | 3 | 2 | 1 |
|---|---|---|---|
| User value | Clear daily use | Nice to have | Novelty |
| Effort | Frontend only, or one new column | New Edge Function or table | Several new parts |
| Data reuse | Uses data already collected | One new keyless source | Keyed source or a big new dataset |
| Evidence | A source shows people asking for it | Similar apps do it | Your own guess |

## 6. Email format

Send exactly one email with the Resend connector, to the recipient and from the sender named in the task's own instructions. This file never holds an email address.
- **subject:** `Weather Insights idea: <name>` (the name under 60 characters, in sentence case)
- **body:** plain HTML, under about 250 words plus the buttons, no images or tracking. Use these sections, in this order:

```html
<p><strong>Idea.</strong> Two or three sentences on what the user sees and does.</p>
<p><strong>Why.</strong> One or two sentences on the user need, then the source: <a href="URL">Title</a>.</p>
<p><strong>How it fits.</strong> The existing parts it builds on; any new data source (keyless or keyed, licence); any Supabase change (table, column, Edge Function, cron).</p>
<p><strong>Size.</strong> Small, medium or large, and why, in one sentence. Score: value X, effort X, reuse X, evidence X.</p>
<p><strong>First step.</strong> One line the owner could paste to start a spec, e.g. "Write a spec for …".</p>
<p><strong>Build it?</strong></p>
<table role="presentation" cellspacing="0" cellpadding="0"><tr>
  <td style="background:#1a7f37;border-radius:6px;padding:10px 18px"><a href="YES_URL" style="color:#ffffff;text-decoration:none;font-weight:bold">Yes, build it</a></td>
  <td style="width:12px"></td>
  <td style="background:#6e7781;border-radius:6px;padding:10px 18px"><a href="NO_URL" style="color:#ffffff;text-decoration:none;font-weight:bold">No, skip it</a></td>
</tr></table>
<p style="font-size:12px;color:#6e7781">Each button opens a pre-filled GitHub issue. Press "Submit new issue" to confirm. Yes starts the automatic build.</p>
```

**The two buttons.** Both are links to GitHub's new-issue page for `treefinderer/weather`, built like this:

- `YES_URL` = `https://github.com/treefinderer/weather/issues/new?title=<T>&body=<B>` with title `Build: <name>`
- `NO_URL` = the same, with title `Declined: <name>` and body `Declined from the daily idea email.`

`<name>` is exactly the name in the email subject. Percent-encode title and body (spaces as `%20`, new lines as `%0A`). The Yes body is plain Markdown that the build agent will read as the brief, so make it complete but short (under about 1,500 characters before encoding):

```
<!-- weather-idea -->
## Idea
<the Idea section as plain text>
## Why
<the Why section, with its source links>
## How it fits
<the How it fits section>
## Size
<size and score>
```

Never put an email address, token or secret in either link.

Before sending, check that the Why section links at least one page you opened today, or says that none could be opened. Add a last line, in small print, listing any hosts that failed to load, so the owner can allow them in the cloud environment's network settings.

If the Resend connector is missing or the send fails, don't try any other way to send. End the run with the full email text and the error, so the run log shows it.
