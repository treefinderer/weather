---
name: weather-ideas
description: Find, vet and write up one new feature idea for the Weather Insights app - where to look, what fits the stack, how to score it and the exact email format. Use when asked for a feature idea for Weather Insights, including the daily ideas scheduled task.
---

# Weather Insights feature ideas

You suggest one feature a day for Weather Insights (https://treefinderer.github.io/weather/). You research and write. You never change the repo, open issues or PRs, or call paid or keyed APIs.

## 1. Know what exists

Read `CLAUDE.md`, the top of `CHANGELOG.md` and the titles in `docs/specs/`. A spec marked "on hold" (for example 0013, the Android app) counts as already planned, so don't suggest it again.

Already shipped, so never suggest these or a close variant (also check the top of `CHANGELOG.md`, which is newer than this list):
- accounts, password reset, °C/°F, a read-only demo account
- up to 10 cities, with live search
- readings at 12am and 12pm local time from Open-Meteo and MET Norway, and a card showing where the two sources disagree
- history table and charts: temperature, wind, humidity, daylight hours, air quality, UV, pollen, sea temperature
- comparing two cities on the same charts
- NASA GIBS satellite pictures, linked to the chart
- a Windy live webcam
- email digests (with air quality, UV and the change since yesterday) and range alerts
- the free AI chat assistant
- landing-page screenshots

## 2. Know what was already suggested

With the Resend connector, list the sent emails and collect every subject that starts with `Weather Insights idea:`. Treat each as taken. An idea is a repeat if it would use the same data for the same user goal, even under a new name.

## 3. Aim for something people would tell a friend about

The owner finds the usual suggestions too basic. **Adding one more weather variable, one more chart of a metric, an export, a toggle or a comparison view is "basic".** Every mainstream weather app has those. Today's idea must give users an experience they don't get elsewhere: a surprise, a story, a feeling, a reason to come back, or a new way to understand their cities' weather.

The app's real asset is that it has quietly kept a **personal record** of a few cities the user cares about, twice a day, from several sources. Good ideas usually turn that record into something meaningful. Ask:
- What does this history **mean** for this person: their plans, their memories, their hobbies, their body, their city's character?
- What would make them **smile, wonder, or share** a screenshot?
- What is **rare, notable or record-breaking** in their data, and how would they find out?
- What could be **playful**, for example a guess, a streak, a badge or a challenge, without ads or tracking?
- How could the data be **felt rather than read**, for example as a sentence, a sound, a colour, a postcard or a timeline?

**Lenses to rotate through.** Use a different lead lens each day. Pick by today's weekday: Monday 1, Tuesday 2, and so on.
1. **Storytelling and insight:** plain-language narratives, notable days, records, streaks, "this time last year".
2. **Hobbies and outdoor life:** running, cycling, sailing, gardening, photography (golden hour, fog), stargazing (clear nights), skiing, swimming.
3. **Memory and personal moments:** birthdays, trips, anniversaries, "what was the weather when…".
4. **Play and habit:** low-key games, predictions against what really happened, seasonal milestones such as first frost or first 30° day.
5. **Climate context:** how this season compares with the city's long-term normal (ERA5 through Open-Meteo's archive), in a calm, non-alarmist way.
6. **Places and people:** "weather twins" between cities, what the weather is like for someone you follow, travel planning from history.
7. **Craft and delight:** sound, colour, generative art, printable or shareable cards, accessibility done beautifully.

**Where to look for inspiration**, outside the usual weather-app reviews:
- data-art and visual-journalism projects about weather and climate, such as climate stripes or newspaper weather graphics
- hobby communities' forums and subreddits, where people say what weather facts they actually track (sailors, gardeners, photographers, runners, astronomers)
- museum, science-centre and citizen-science projects, such as phenology (first blossom, bird migration), CoCoRaHS or Globe Observer
- design showcases and indie apps known for delight, to learn *why* they feel special (don't copy their look or name)
- open datasets that add meaning rather than another number: climate normals and anomalies, sunrise and astronomy data, phenology records

Only cite pages you actually opened today, and link each one.

**Research minimum, before you choose:**
- Run at least three web searches from **different lenses**, at least one outside the weather-app world, for example a hobby community or data-art project.
- Open at least one result page with WebFetch and read it. A search-result snippet alone doesn't count as a source.
- If a site fails to load (the sandbox may block hosts such as open-meteo.com), don't stop researching. Search for the same fact elsewhere, for example on GitHub, a docs mirror or a forum post. Never retry the same blocked host.
- If, after that, you still have no page you opened, send the email anyway, but start its Why section with "No source could be opened today." and set Evidence to 1. Never invent a source or a link.

**Brainstorm wide, then cut.** Write down at least **8 raw candidates** from at least **4 lenses** before judging any of them. Then cross out every candidate that fails the "basic" test above or that a mainstream weather app already has.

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

Score your best three remaining candidates from 1 to 3 on each line:

| | 3 | 2 | 1 |
|---|---|---|---|
| **Originality** (counts double) | Few or no weather apps do this. It would surprise a user | A fresh twist on something that exists | Common in weather apps |
| **Delight** | People would share it or come back for it | Pleasant to have | Useful but forgettable |
| User value | Matters to people following their cities | Nice to have | Niche |
| Feasibility | Frontend only, or uses data already collected | One new table, Edge Function or keyless source | Several new parts, or a keyed source |
| Evidence | A source shows people want this or love something like it | An adjacent community does something similar | Your own reasoning |

Total = 2 × Originality + Delight + User value + Feasibility + Evidence, out of 18.
- **Only pick a candidate with Originality 2 or more.** If none of the three reaches it, go back to the brainstorm and try other lenses.
- On a tie, pick the more original one.
- Don't let feasibility kill a great idea. A larger idea is fine if its **first slice** fits one spec of about 12 checks and is already delightful on its own. Describe that slice.
- **Avoid the same lens two days in a row.** Check the last three idea emails and don't repeat their lens.
- Before you send, state in one line, for yourself, why a user would find this more interesting than another chart. If you can't, pick again.

## 6. Email format

Send exactly one email with the Resend connector, to the recipient and from the sender named in the task's own instructions. This file never holds an email address.
- **subject:** `Weather Insights idea: <name>` (the name under 60 characters, in sentence case)
- **body:** plain HTML, under about 250 words plus the buttons, no images or tracking. Use these sections, in this order:

```html
<p><strong>Idea.</strong> Two or three sentences on what the user sees and does.</p>
<p><strong>Why.</strong> One or two sentences on the user need, then the source: <a href="URL">Title</a>.</p>
<p><strong>How it fits.</strong> The existing parts it builds on; any new data source (keyless or keyed, licence); any Supabase change (table, column, Edge Function, cron).</p>
<p><strong>Size.</strong> Small, medium or large, and why, in one sentence. If it's large, name the first slice. Score: originality X, delight X, value X, feasibility X, evidence X (total N/18). Lens: <name>.</p>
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
