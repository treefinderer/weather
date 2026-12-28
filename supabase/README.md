# Supabase setup

`migrations/` holds the SQL schema and RLS policies, run in number order. `functions/` holds the Edge Functions.
No secret value belongs in this repository: secrets live only in Supabase Vault and Edge Function secrets.

## Spec 0002: cities and twice-daily collection (owner checklist)

**Before you start:** `migrations/0001_profiles.sql` (spec 0001) must already be applied. The 0002 migration
depends on it.

Do these once, after the 0002 branch is merged, in the Supabase dashboard for the project. Every step works in the
dashboard. The Supabase CLI is needed only if the dashboard editor in step 6 won't let you add the second file
(the CLI route is given there).

Replace `<project-ref>` with your project's ref, the part before `.supabase.co` in the project URL
(Project Settings → General, or the `supabaseUrl` in `config.js`).

### 1. Enable pg_cron and pg_net

Database → Extensions. Search `pg_cron` and switch it on (keep the suggested schema). Search `pg_net` and switch it
on (schema `extensions`). The migration also runs `create extension if not exists` for both, so this is a safety
step.

### 2. Generate the collector secret

In Terminal on your Mac:

```sh
openssl rand -hex 32
```

Copy the 64-character output. You paste it in steps 3 and 4, and nowhere else. Don't save it in any file in the repo.

### 3. Edge Function secret

Edge Functions → Secrets (on some dashboards: Project Settings → Edge Functions → Secrets). Add:

- Name: `COLLECT_SECRET`
- Value: the secret from step 2

Save.

### 4. Vault entries

SQL Editor → New query. Paste this, replace the two placeholders with your real values, and click Run:

```sql
select vault.create_secret('<secret from step 2>', 'collect_secret');
select vault.create_secret('https://<project-ref>.supabase.co', 'project_url');
```

The URL has no trailing slash. Then clear the editor (don't save this query, because it holds the secret).
Check that both exist (this shows names only):

```sql
select name from vault.secrets where name in ('collect_secret', 'project_url');
```

To change a value later: `select vault.update_secret(id, '<new value>') from vault.secrets where name = 'collect_secret';`

### 5. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0002_cities_readings.sql` and click Run.
It creates the `cities`, `user_cities` and `readings` tables, their RLS policies, the `latest_readings` view, the
`follow_city` function, the 10-city trigger, and the hourly `collect` cron job (its own marked section at the end
of the file). It succeeds even if the function isn't deployed yet: cron calls just fail until step 6 is done.

### 6. Deploy the collect function

**Dashboard:** Edge Functions → Deploy a new function → Via Editor.

1. Name it `collect` (exactly, because the cron job calls `/functions/v1/collect`).
2. Replace the sample `index.ts` with the contents of `supabase/functions/collect/index.ts`.
3. Add a file named `logic.ts` next to it (the "+" / Add file button in the editor's file list) with the contents of
   `supabase/functions/collect/logic.ts`. Leave out `logic_test.ts` and `fixtures/`. They're only for the tests.
4. Click Deploy function.
5. Open the function → Details (or Settings). Turn **off** "Enforce JWT verification" (it may read "Verify JWT
   with legacy secret") and save. The function checks `x-collect-secret` itself. With JWT verification on, every
   cron call is rejected.

`SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` are provided to the function by Supabase automatically. Don't add them.

**CLI (only if the editor can't add `logic.ts`):** from the repo folder in Terminal:

```sh
npx supabase login
npx supabase functions deploy collect --no-verify-jwt --project-ref <project-ref> --use-api
```

`--use-api` bundles on Supabase's side, so Docker isn't needed.

### 7. Check it works

1. **Rejects without the secret** (should print `HTTP/2 401`):
   ```sh
   curl -s -o /dev/null -w 'HTTP/2 %{http_code}\n' -X POST https://<project-ref>.supabase.co/functions/v1/collect
   ```
   And with a wrong secret (also 401):
   ```sh
   curl -s -o /dev/null -w 'HTTP/2 %{http_code}\n' -X POST -H 'x-collect-secret: wrong' https://<project-ref>.supabase.co/functions/v1/collect
   ```
2. **Runs with the secret.** Paste the secret only into your terminal, not into a file. A secret typed into a
   command ends up in your shell history, so read it from a hidden prompt instead (paste it, press Return):
   ```sh
   read -s COLLECT_SECRET
   curl -s -X POST -H "x-collect-secret: $COLLECT_SECRET" https://<project-ref>.supabase.co/functions/v1/collect
   unset COLLECT_SECRET
   ```
   (Or type the secret inline but start the line with a space. Bash skips such lines when `HISTCONTROL=ignorespace`
   is set; in zsh, the macOS default, run `setopt HIST_IGNORE_SPACE` first.)
   It prints something like `{"due":0,"inserted":0,"skipped":0,"failed":[]}`. `due` counts (city, source) pairs whose
   local 12am or 12pm window is open right now. It is 0 when no followed city is in its window.
3. **Cron job.** Integrations → Cron (or Database → Cron Jobs) lists `collect` with schedule `5 * * * *`. After the next
   minute 5 of an hour, its history shows a succeeded run. In SQL:
   ```sql
   select status, return_message, start_time from cron.job_run_details
   where jobid = (select jobid from cron.job where jobname = 'collect')
   order by start_time desc limit 5;

   -- The function's replies to the cron calls (pg_net keeps them for a few hours):
   select status_code, content, created from net._http_response order by created desc limit 5;
   ```
4. **Function logs.** Edge Functions → collect → Logs (or Invocations) shows 200 replies at minute 5 of each hour.
5. **Readings.** After a followed city's local 12am or 12pm hour:
   ```sql
   select c.name, r.source, r.slot, r.local_date, r.temperature_c, r.observed_at, r.fetched_at
   from readings r join cities c on c.id = r.city_id
   order by r.fetched_at desc limit 20;
   ```
   Each city, slot and local date has at most one row per source.

### Collector unit tests (run by hand)

They need [Deno](https://deno.com) (`brew install deno`) and aren't part of `tests/run.sh`:

```sh
deno test --allow-read supabase/functions/collect/logic_test.ts
```

## Spec 0004: email notifications (owner checklist)

**Before you start:** the 0001 and 0002 migrations must be applied, and the 0002 Vault entries `project_url` and
`collect_secret` and the Edge Function secret `COLLECT_SECRET` must exist. The notify cron job reuses them.

Do these once, after the 0004 branch is merged. Everything works in the browser: the Resend website and the
Supabase dashboard. No Terminal is needed except for the optional curl checks in step 8. Replace `<project-ref>` as
in the 0002 steps.

### 1. Resend account and API key

1. Go to https://resend.com and sign up with **your own email address** (the one you sign in to the Weather app
   with). Until a domain is added (step 9), Resend delivers only to this address.
2. Confirm the address from the email Resend sends.
3. In Resend: **API Keys → Create API Key**. Name it `weather-notify`, permission **Sending access**, domain
   **All domains**. Click Add.
4. Copy the key (it starts with `re_`). Resend shows it only once. You paste it in step 3 and nowhere else. Don't
   save it in any file in the repo.

### 2. Generate the unsubscribe secret

Supabase → SQL Editor → New query. Paste this and click Run:

```sql
select encode(extensions.gen_random_bytes(32), 'hex') as unsubscribe_secret;
```

Copy the 64-character result. You paste it in step 3. Then clear the editor (don't save this query).
Changing this secret later makes every unsubscribe link already sent stop working, so set it once.

### 3. Edge Function secrets

Edge Functions → Secrets (on some dashboards: Project Settings → Edge Functions → Secrets). Add each one and save:

| Name | Value | Needed |
|---|---|---|
| `RESEND_API_KEY` | the `re_…` key from step 1 | yes |
| `UNSUBSCRIBE_SECRET` | the secret from step 2 | yes |
| `EMAIL_FROM` | `Weather <onboarding@resend.dev>` (the default; change it in step 9) | no |
| `APP_URL` | `https://treefinderer.github.io/weather/` (the default) | no |
| `NOTIFY_DAILY_CAP` | `100` (the default: emails per 24 hours, Resend's free tier) | no |

`COLLECT_SECRET` already exists from 0002. Don't add it again. `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` are
provided automatically.

### 4. Vault allowlist

SQL Editor → New query. Replace the placeholder with your own email address and click Run:

```sql
select vault.create_secret('<your email address>', 'notify_allowlist');
```

Only addresses on this list get emails and see the Notifications controls in Settings. Everyone else sees "Email
notifications aren't available for your account yet". A missing or empty entry allows nobody. Several addresses
are separated by commas (`a@example.com, b@example.com`); case doesn't matter.

To change it later:

```sql
select vault.update_secret(id, '<new list>') from vault.secrets where name = 'notify_allowlist';
```

### 5. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0003_notifications.sql` and click Run.
It creates the `notification_settings`, `alert_rules` and `notification_log` tables with their RLS policies, the
20-alert trigger, the `notify_allowed()` check used by Settings, the helper functions the notify function calls, and
the hourly `notify` cron job (its own marked section at the end of the file). It succeeds before the functions are
deployed: cron calls just fail until step 6 is done.

### 6. Deploy the notify function

Edge Functions → Deploy a new function → Via Editor.

1. Name it `notify` (exactly, because the cron job calls `/functions/v1/notify`).
2. Replace the sample `index.ts` with the contents of `supabase/functions/notify/index.ts`.
3. Add a file named `logic.ts` next to it with the contents of `supabase/functions/notify/logic.ts`. Leave out
   `logic_test.ts` and `fixtures/`.
4. Click Deploy function.
5. Open the function → Details (or Settings). Turn **off** "Enforce JWT verification" and save. The function checks
   `x-collect-secret` itself.

### 7. Deploy the unsubscribe function

Edge Functions → Deploy a new function → Via Editor.

1. Name it `unsubscribe` (exactly, because the app and the email headers call `/functions/v1/unsubscribe`).
2. Replace the sample `index.ts` with the contents of `supabase/functions/unsubscribe/index.ts`. It is a single file.
3. Click Deploy function.
4. Turn **off** "Enforce JWT verification" and save. The function is public on purpose: it acts only on a POST with
   a validly signed token, and its replies contain no user data.

**CLI alternative** (only if the editor won't work), from the repo folder:

```sh
npx supabase functions deploy notify --no-verify-jwt --project-ref <project-ref> --use-api
npx supabase functions deploy unsubscribe --no-verify-jwt --project-ref <project-ref> --use-api
```

### 8. Check it works

1. **Cron job.** In SQL:
   ```sql
   select jobname, schedule from cron.job where jobname in ('collect', 'notify');
   ```
   It lists `notify` with `20 * * * *`.
2. **Allowlist.** Sign in to the app with your address → Settings. "Email notifications" shows its controls, not the
   "aren't available" notice.
3. **First email.** In Settings, turn on "Send me email notifications" and "Daily digest", set the send time to the
   current hour, keep your timezone, and click Save notifications. Then run the function by hand, either:
   - **SQL Editor** (no Terminal), which makes the same call as the cron job:
     ```sql
     select net.http_post(
       url := (select decrypted_secret from vault.decrypted_secrets where name = 'project_url') || '/functions/v1/notify',
       headers := jsonb_build_object('Content-Type', 'application/json',
         'x-collect-secret', (select decrypted_secret from vault.decrypted_secrets where name = 'collect_secret')),
       body := '{}'::jsonb, timeout_milliseconds := 120000);
     ```
     A few seconds later, read the reply:
     ```sql
     select status_code, content, created from net._http_response order by created desc limit 1;
     ```
   - or **Terminal**, as in the 0002 checks (`read -s COLLECT_SECRET`, then
     `curl -s -X POST -H "x-collect-secret: $COLLECT_SECRET" https://<project-ref>.supabase.co/functions/v1/notify`).

   The reply looks like `{"due":1,"sent":1,"failed":0,"skipped":0,"deferred":0}`, and the digest arrives in your
   inbox (check the spam folder the first time).
4. **No second send.** Run it again. The reply shows `"sent":0`, and the log has one `sent` row:
   ```sql
   select kind, period_key, status, attempts, last_error, sent_at from notification_log order by created_at desc limit 5;
   ```
5. **Rejects without the secret** (prints `HTTP/2 401`):
   ```sh
   curl -s -o /dev/null -w 'HTTP/2 %{http_code}\n' -X POST https://<project-ref>.supabase.co/functions/v1/notify
   ```
6. **Unsubscribe.** Click Unsubscribe in the email. The app says "Email notifications are off." Then:
   ```sql
   select enabled from notification_settings;
   ```
   shows `false`. Turn notifications on again in Settings if you want to keep getting emails.
7. **Logs.** Edge Functions → notify → Logs shows a 200 at minute 20 of each hour. A failed send is logged with
   its reason (for example Resend's 403 for an address that isn't yours while there is no domain), and the log row
   has `status = 'failed'` with `last_error`.

### 9. Later: add a domain

When you want to email other users:

1. Resend → **Domains → Add Domain**. Enter a domain you own (a subdomain such as `mail.example.com` is fine).
2. Add the DNS records Resend lists (SPF/MX and DKIM `TXT` records) at your domain's DNS provider. Wait until Resend
   shows the domain as **Verified**.
3. Supabase → Edge Functions → Secrets: set `EMAIL_FROM` to an address on that domain, for example
   `Weather <weather@mail.example.com>`. No code change or redeploy is needed.
4. Open the allowlist to everyone:
   ```sql
   select vault.update_secret(id, '*') from vault.secrets where name = 'notify_allowlist';
   ```
5. Optionally raise `NOTIFY_DAILY_CAP` if your Resend plan allows more than 100 emails a day.

### Notify unit tests (run by hand)

They need [Deno](https://deno.com) (`brew install deno`) and aren't part of `tests/run.sh`:

```sh
deno test --allow-read supabase/functions/notify/logic_test.ts
```

## Spec 0009: satellite pictures (owner checklist)

**Before you start:** the 0002 migration must be applied and the `collect` function deployed and running (0002 steps
1 to 7). Spec 0009 needs no new secret: NASA GIBS is keyless.

Do these once, after the 0009 branch is merged, in the Supabase dashboard. Replace `<project-ref>` as in the 0002
steps.

### 1. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0004_city_pictures.sql` and click Run.
It creates the `city_pictures` table with its RLS policy, the `latest_pictures` view, the private `city-pictures`
Storage bucket, and the Storage read policy `city_pictures_read_followed`.

### 2. Check the bucket

Storage → Buckets lists `city-pictures`, marked **Private** (not Public). Storage → Policies shows
`city_pictures_read_followed` under `objects` (select, authenticated). In SQL:

```sql
select id, public, file_size_limit, allowed_mime_types from storage.buckets where id = 'city-pictures';
select policyname, cmd, roles from pg_policies where schemaname = 'storage' and policyname = 'city_pictures_read_followed';
```

The first query shows `public = false`. Don't switch the bucket to Public: it would reveal which cities users follow.

### 3. Redeploy the collect function

Edge Functions → collect → Code (or Edit). Replace `index.ts` with the new `supabase/functions/collect/index.ts` and
`logic.ts` with the new `supabase/functions/collect/logic.ts`, then click Deploy. Leave out `logic_test.ts` and
`fixtures/`. Afterwards, check that "Enforce JWT verification" is still **off** in the function's Details.

**CLI alternative:** `npx supabase functions deploy collect --no-verify-jwt --project-ref <project-ref> --use-api`

### 4. Check it works

1. **Reply shape.** Run the function by hand as in the 0002 checks (step 7.2). The reply now also has
   `pictures_due`, `pictures_inserted` and `pictures_skipped`. They're 0 unless a followed city is in its local 12am
   to 3am window: pictures are fetched only then, for the previous local date.
2. **Pictures.** The morning after the merge (once each followed city has passed its local midnight):
   ```sql
   select c.name, p.local_date, p.slot, p.layer, p.image_time, p.bytes, p.fetched_at
   from city_pictures p join cities c on c.id = p.city_id
   order by p.fetched_at desc limit 20;
   ```
   Each city has at most one row per date and slot. Storage → `city-pictures` holds the files as
   `<city id>/<date>/day.jpg` and `night.jpg`.
3. **Failures.** A picture that couldn't be fetched (GIBS down, a blank area, polar night) appears in the reply's
   `failed` list with `"source":"gibs"`, and the collect logs show the reason. Readings are stored as usual. The
   next hourly run in the same window tries again; after the window the picture is skipped for good.
4. **The app.** Sign in: each city card shows its newest picture, or "No satellite picture yet" until the first one
   arrives. History shows the "Satellite pictures" card beside the temperature chart.

### Storage budget

Every picture is kept (owner decision, 2026-11-01). One picture is about 15 to 80 KB, two a day per city, so roughly
40 MB per city per year; a city followed by several users counts once. Revisit when Storage → Usage passes about 70%
of the plan.

## Spec 0010: live webcam (owner checklist)

**Before you start:** the 0002 migration must be applied, and the Vault entries `project_url` and `collect_secret`
and the Edge Function secret `COLLECT_SECRET` must exist (0002 steps 2 to 4). The `webcams` function reuses them, so
no new Vault entry is needed. It needs one new Edge Function secret: the Windy key.

Do these once, after the 0010 branch is merged, in the Supabase dashboard. Replace `<project-ref>` as in the 0002
steps.

### 1. Create the Windy Webcams API key

Sign in at https://api.windy.com/keys and create a key for the **Webcams API** (the free tier is enough). Leave the
page open: you paste the key in step 2, and nowhere else. Don't paste it in chat, an issue, a commit or any file in
the repo. A new key can take a few minutes before Windy accepts it.

### 2. Edge Function secret

Edge Functions → Secrets (on some dashboards: Project Settings → Edge Functions → Secrets). Add:

- Name: `WINDY_API_KEY`
- Value: the key from step 1

Save. (CLI alternative, typed by you in Terminal: `npx supabase secrets set WINDY_API_KEY=... --project-ref <project-ref>`,
starting the line with a space so it stays out of your shell history, as in 0002 step 7.2.)

### 3. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0005_city_webcams.sql` and click Run.
It adds the `webcam_*` columns to `cities` (no new table, no image column), keeps RLS on and users without write
access to `cities`, and schedules the hourly `webcams` cron job (its own marked section at the end of the file).
It succeeds even if the function isn't deployed yet: cron calls just fail until step 4 is done.

### 4. Deploy the webcams function

**Dashboard:** Edge Functions → Deploy a new function → Via Editor.

1. Name it `webcams` (exactly, because the cron job calls `/functions/v1/webcams`).
2. Replace the sample `index.ts` with the contents of `supabase/functions/webcams/index.ts`.
3. Add a file named `logic.ts` with the contents of `supabase/functions/webcams/logic.ts`. Leave out `logic_test.ts`
   and `fixtures/`.
4. Click Deploy function.
5. Open the function → Details. Turn **off** "Enforce JWT verification" and save. The function checks
   `x-collect-secret` itself.

**CLI alternative:** `npx supabase functions deploy webcams --no-verify-jwt --project-ref <project-ref> --use-api`

### 5. Check the cron schedule

Integrations → Cron (or Database → Cron Jobs) lists `webcams` with schedule `35 * * * *` (minute 35 of every UTC
hour; `collect` runs at minute 5 and `notify` at 20). In SQL:

```sql
select jobname, schedule, active from cron.job where jobname in ('collect', 'notify', 'webcams');
```

### 6. Check it works

1. **Rejects without the secret** (should print `HTTP/2 401`):
   ```sh
   curl -s -o /dev/null -w 'HTTP/2 %{http_code}\n' -X POST https://<project-ref>.supabase.co/functions/v1/webcams
   ```
2. **Runs with the secret** (read it from a hidden prompt, as in 0002 step 7.2):
   ```sh
   read -s COLLECT_SECRET
   curl -s -X POST -H "x-collect-secret: $COLLECT_SECRET" https://<project-ref>.supabase.co/functions/v1/webcams
   unset COLLECT_SECRET
   ```
   It prints something like `{"due":3,"found":2,"none":1,"failed":[]}`. A second run right after prints `"due":0`:
   each city is looked up once, then again after 7 days, or sooner after a failure (retry after 1 hour, growing to
   24 hours). `{"error":"WINDY_API_KEY is not set"}` with HTTP 500 means step 2 is missing; nothing was written.
   A failure such as `"HTTP 401"` in `failed` usually means the key is wrong or not active yet.
3. **Stored cameras:**
   ```sql
   select name, webcam_status, webcam_id, webcam_title, webcam_player_url, webcam_checked_at, webcam_next_try_at, webcam_failures
   from cities order by webcam_checked_at desc nulls last;
   ```
4. **The app.** Sign in: a city with a camera shows "Live view" at the bottom of its card, with the camera name and
   the Windy credit; a city without one shows "No webcam nearby".
5. **Does the player URL expire?** (Spec 0010 asks for this check with a real key.) Note one city's
   `webcam_player_url` from step 3, and open it in a browser right away, then again the next day. Windy documents
   that *image* URLs expire after about 10 minutes on the free tier; the player URLs in its documentation carry no
   token. If the player still loads the next day, nothing more is needed. If it shows an error or a 401, tell the
   orchestrator: the spec says to stop there rather than build a per-view proxy.

### Webcam unit tests (run by hand)

They need [Deno](https://deno.com) (`brew install deno`) and aren't part of `tests/run.sh`. No test calls the real
Windy API:

```sh
deno test --allow-read supabase/functions/webcams/logic_test.ts
```

### Request budget

About one Windy request per followed city per week, plus retries after failures (at most one per city per hour,
backing off to one a day). Each run looks up at most 10 cities.

## Spec 0012: chat assistant (owner checklist)

The `chat` function answers questions from the chat button through Cloudflare Workers AI
(`@cf/meta/llama-3.1-8b-instruct-fp8`, free tier only). It needs three new Edge Function secrets and the 0006
migration. Until all of them exist and the function is deployed, the chat panel just says the assistant is
unavailable; the rest of the site is unaffected.

Do these once, after the 0012 branch is merged. Replace `<project-ref>` as in the 0002 steps. Never paste the
Account ID, the API token or the salt in chat, an issue, a commit or any file in the repo.

### 1. Create a free Cloudflare account

Sign up at https://dash.cloudflare.com/sign-up (the free Workers plan is enough; no card is needed). Don't upgrade to
Workers Paid: on the free plan, requests past the 10,000 neurons a day just fail, and nothing is charged.

### 2. Find the Account ID

Dashboard → **Workers AI** → **Use REST API**. Copy the **Account ID** shown there (it is also on the account home
page, under the account name). Keep it for step 5.

### 3. Create an API token

On the same **Use REST API** page, click **Create a Workers AI API Token**, review it and click **Create API Token**,
then **Copy API Token**. If you create a custom token instead (My Profile → API Tokens), give it exactly two
permissions: **Workers AI – Read** and **Workers AI – Edit**, for this account only. The token is shown once; keep it
for step 5.

### 4. Generate the salt

In Terminal:

```sh
openssl rand -hex 32
```

It prints 64 hex characters. This is `CHAT_SALT`: visitors' daily limits use a SHA-256 of the salt plus their IP, so
no IP is stored. Changing the salt later just resets visitors' counts for the day.

### 5. Edge Function secrets

Edge Functions → Secrets (on some dashboards: Project Settings → Edge Functions → Secrets). Add, in the dashboard:

- `CF_ACCOUNT_ID`: the Account ID from step 2
- `CF_API_TOKEN`: the token from step 3
- `CHAT_SALT`: the value from step 4

Optional:

- `CHAT_GLOBAL_DAILY_LIMIT`: the site-wide questions per UTC day (default 400, see "Neuron budget" below).
- `CHAT_VISITOR_DAILY_LIMIT`: how many of those visitors who aren't signed in may use per UTC day (default 150). Once it
  is reached, visitors see "The assistant is busy today", while signed-in users keep asking up to the global cap, so a
  flood of anonymous questions can't lock everyone out.
- `CHAT_MODEL`: see step 8.5.

If any of the three is missing, the function replies 503 `{"error":"unavailable"}` and counts nothing.

### 6. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0006_chat_usage.sql` and click Run. It
creates `chat_usage` (key, UTC day, count; no IP, message or reply column) with RLS on and no policies, and the
`chat_take` / `chat_refund` functions, which only the service role may run.

### 7. Deploy the chat function

**Dashboard:** Edge Functions → Deploy a new function → Via Editor.

1. Name it `chat` (exactly, because the page calls `/functions/v1/chat`).
2. Replace the sample `index.ts` with the contents of `supabase/functions/chat/index.ts`.
3. Add a file named `logic.ts` with the contents of `supabase/functions/chat/logic.ts`. Leave out `logic_test.ts` and
   `fixtures/`.
4. Click Deploy function.
5. Open the function → Details. Turn **off** "Enforce JWT verification" and save. Visitors call it without signing in;
   the function checks a signed-in user's token itself.

**CLI alternative:** `npx supabase functions deploy chat --no-verify-jwt --project-ref <project-ref> --use-api`

### 8. Check it works

1. **Status call** (counts nothing, calls no AI; should print `{"remaining":5,"resets_at":"..."}`):
   ```sh
   curl -s -X POST -H 'Content-Type: application/json' -d '{"messages":[]}' https://<project-ref>.supabase.co/functions/v1/chat
   ```
   `{"error":"unavailable"}` with HTTP 503 means a secret from step 5 is missing.
2. **Bad request** (should print `{"error":"bad_request"}`):
   ```sh
   curl -s -X POST -H 'Content-Type: application/json' -d '{"messages":[{"role":"system","content":"x"}]}' https://<project-ref>.supabase.co/functions/v1/chat
   ```
3. **The app.** Open the site, click the round button at the bottom right, and ask "What does this site do?". A reply
   appears and the counter drops to "4 questions left today". Sign in and ask about one of your cities. "The assistant
   is unavailable right now" usually means the token or Account ID is wrong: check the function's logs (they show only
   status codes, error kinds and token counts, never messages or IPs).
4. **Client IP header** (the visitor limit depends on it). Edge Functions → `chat` → Logs. After the first call since
   the deploy, find the line `chat: ip headers present: ...`. It lists header names only, never addresses. It should
   include `cf-connecting-ip` or `x-forwarded-for`. If it says `none`, every visitor shares one daily limit; tell the
   orchestrator. (The function uses `cf-connecting-ip` when present, else the last `x-forwarded-for` entry, the one the
   platform's proxy adds, because earlier entries can be set by the caller.)
5. **Optional, model override:** the default model is now `@cf/meta/llama-3.1-8b-instruct-fp8`, so `CHAT_MODEL` is
   optional. An existing `CHAT_MODEL` secret with that same value can be kept or deleted. If the model is later
   retired (the function's logs show `HTTP 4xx` for the Workers AI call, and the app says "unavailable"), set
   `CHAT_MODEL` to another model from the Workers AI catalog (https://developers.cloudflare.com/workers-ai/models/) in
   Edge Functions → Secrets, and retest. No redeploy or code change is needed. An unset or malformed value falls back
   to `@cf/meta/llama-3.1-8b-instruct-fp8`.
6. **No access for users** (in the SQL Editor, should fail with "permission denied"):
   ```sql
   set role authenticated; select * from public.chat_usage; reset role;
   ```
7. **Counts:** `select * from chat_usage order by day desc, key;` shows one row per user id or hashed visitor, plus a
   `global` row and a `visitors` row. Rows older than 7 days are deleted (at most once an hour, after a reply).

### Chat unit tests (run by hand)

They need [Deno](https://deno.com) (`brew install deno`) and aren't part of `tests/run.sh`. No test calls Cloudflare:

```sh
deno test --allow-read supabase/functions/chat/logic_test.ts
```

### Neuron budget

The free allowance is 10,000 neurons per UTC day. Cloudflare's pricing page lists this model at 4,119 neurons per
million input tokens and 34,868 per million output tokens. A signed-in question with the full ~6,000-character data
block is roughly 2,000 input tokens and up to 300 output tokens, so about 8 to 19 neurons; a visitor question is less.
The function logs `prompt_tokens`, `completion_tokens` and an estimated `neurons_est` for each call, so you can tune
`CHAT_GLOBAL_DAILY_LIMIT` from real numbers. Past the allowance, questions fail with "unavailable" and are refunded.

## Spec 0015: air quality (owner checklist)

**Before you start:** the 0002 migration must be applied and the `collect` function deployed and running (0002 steps
1 to 7). Spec 0015 needs no new secret and no new cron job: Open-Meteo Air Quality is keyless, and the existing hourly
`collect` job does the work.

Do these in order, after the 0015 branch is merged, in the Supabase dashboard. The site works before, between and
after them, and so does the redeployed collector if step 2 happens first (it then skips air quality quietly).

### 1. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0007_air_quality.sql` and click Run.
It creates the `air_quality` table with its RLS policy `air_quality_select_followed` and the `latest_air_quality`
view.

### 2. Redeploy the collect function

Edge Functions → collect → Code (or Edit). Replace `index.ts` with the new `supabase/functions/collect/index.ts` and
`logic.ts` with the new `supabase/functions/collect/logic.ts`, then click Deploy. Leave out `logic_test.ts` and
`fixtures/`. Afterwards, check that "Enforce JWT verification" is still **off** in the function's Details.

**CLI alternative:** `npx supabase functions deploy collect --no-verify-jwt --project-ref <project-ref> --use-api`

### 3. Secrets and cron

None. Nothing to add.

### 4. RLS checks

SQL Editor. Run each block on its own. Replace `<uid>` with your user id (Authentication → Users) and `<city>` with
one of your followed city ids.

```sql
-- a) anon can't read: each select must fail with "permission denied"
begin; set local role anon; select count(*) from public.air_quality; rollback;
begin; set local role anon; select count(*) from public.latest_air_quality; rollback;
-- b) a signed-in user sees only followed cities: must return 0
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
select count(*) from public.air_quality a
  where not exists (select 1 from public.user_cities uc where uc.city_id = a.city_id and uc.user_id = '<uid>');
rollback;
-- c) writes are rejected: each statement, in its own block, must fail with "permission denied"
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
insert into public.air_quality (city_id, local_date, slot, observed_at) values (<city>, current_date, 'day', now());
rollback;
-- repeat c) with:  update public.air_quality set european_aqi = 1;   and:  delete from public.air_quality;
```

Check b) after air rows exist for a city you don't follow, or have a second account follow another city first.

### 5. Check it works

1. **Reply shape.** Run the function by hand as in the 0002 checks (step 7.2). The reply now also has `air_due`,
   `air_inserted` and `air_skipped` (`air_due = air_inserted + air_skipped +` air failures). They're 0 unless a
   followed city is in its local 12am or 12pm window.
2. **Rows.** After the next 12am or 12pm local run for a followed city:
   ```sql
   select c.name, a.local_date, a.slot, a.european_aqi, a.pm2_5_ugm3, a.pm10_ugm3, a.fetched_at
   from air_quality a join cities c on c.id = a.city_id
   order by a.fetched_at desc limit 5;
   ```
   Each city has at most one row per date and slot, and the collect reply has `air_inserted` > 0.
3. **Failures.** An air request that failed appears in the reply's `failed` list with `"source":"air-quality"`, and
   the collect logs show the reason. Weather readings and pictures are stored as usual, and the next hourly run in the
   same window tries again. Before step 1, the air step is skipped with no request and no `failed` entry.
4. **The app.** Sign in: each city card shows "Air quality: not recorded yet" until its first row, then a line such
   as "Air quality: 32 · Fair · PM2.5 8.4 µg/m³". History adds AQI and PM2.5 columns, an "Air quality (European AQI)"
   chart and an "Air quality peak" tile.

### Request budget

One extra Open-Meteo request per due city per slot, so 2 per city per day, about 20 a day for 10 cities. That is far
inside Open-Meteo's free limit. `european_aqi` is returned worldwide: outside Europe the API falls back to the global
CAMS model (checked for New York, Tokyo and São Paulo on 2026-12-04).

### Collector unit tests (run by hand)

The air quality tests are in the same file as the other collector tests (see "Collector unit tests" under 0002):

```sh
deno test --allow-read supabase/functions/collect/logic_test.ts
```

## Spec 0016: UV and pollen (owner checklist)

**Before you start:** the 0015 steps above must be done (the `air_quality` table exists and `collect` writes it).
Spec 0016 needs no new secret and no new cron job. The UV index and alder, birch and grass pollen come from the same
keyless Open-Meteo Air Quality request, and are stored as four nullable columns on the same `air_quality` rows.

Do these in order, after the 0016 branch is merged, in the Supabase dashboard. The site works before, between and
after them: until step 1 it shows the 0015 air display unchanged.

### 1. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0008_uv_pollen.sql` and click Run. It adds
`uv_index`, `alder_pollen`, `birch_pollen` and `grass_pollen` (all `real`, nullable, `>= 0`) to `air_quality`, and
recreates `latest_air_quality` with `security_invoker` so the view includes them. Existing rows keep null.

### 2. Check the migration

1. `select uv_index, birch_pollen from public.latest_air_quality limit 1;` runs without error.
2. Re-run the 0015 RLS checks (0015 step 4, a to c). They must give the same results.

### 3. Redeploy the collect function

This must come **after** step 1. Edge Functions → collect → Code. Replace `logic.ts` with the new
`supabase/functions/collect/logic.ts`, leave `index.ts` as it is, then click Deploy. Afterwards, check that "Enforce
JWT verification" is still **off**.

**Rollback:** if `collect` was deployed before the migration, its air inserts are rejected (weather readings are still
stored). Either run the migration at once, or redeploy the previous `logic.ts` (from `main`) until you can.

### 4. Secrets

None. The API stays keyless.

### 5. Cron

No change. The existing hourly `collect` job does the work.

### 6. Check collection

After the next 12pm local run for a followed city:

```sql
select local_date, slot, uv_index, alder_pollen, birch_pollen, grass_pollen from air_quality order by fetched_at desc limit 5;
```

UV shows for every city. Pollen may be 0 or null, especially in winter. Outside Europe the API returns pollen as null
(checked for New York on 2026-12-07), so the app shows no pollen there.

### 7. Resume the build

If the build stopped for these steps, in a Claude Code session paste
`Approve spec 0016 from branch spec/0016-uv-pollen-history and build it`.

### Collector unit tests (run by hand)

```sh
deno test --allow-read supabase/functions/collect/logic_test.ts
```

## Spec 0017: demo (owner checklist)

The `demo` function lets signed-out visitors press **Demo** on Landing and browse your cities and History, read-only.
It is GET only, uses the service role server-side, and has no write path. It reads the account named by the
`DEMO_USER_ID` secret and replies with allow-listed columns only: never a user id, email, profile, notification or
alert data, `added_at` or a `raw` column. Replies are cached for 10 minutes per instance; picture URLs are signed for
2 hours. The browser has no demo login.

The frontend works before step 3: until the function is deployed, the Demo button shows "The demo isn't available
right now". Replace `<project-ref>` as in the 0002 steps and `<anon-key>` with the project's anon key (the one in
`config.js`). Never paste your user id in chat, an issue, a commit or any file in the repo.

### 1. Find your user id

Authentication → Users → your treefinderer account → copy the **UID**.

### 2. Edge Function secret

Edge Functions → Secrets (on some dashboards: Project Settings → Edge Functions → Secrets). Add `DEMO_USER_ID` with
the UID from step 1. Without it the function replies 503 `{"error":"unavailable"}` and reads nothing.

### 3. Deploy the demo function

**Dashboard:** Edge Functions → Deploy a new function → Via Editor.

1. Name it `demo` (exactly, because the page calls `/functions/v1/demo`).
2. Replace the sample `index.ts` with the contents of `supabase/functions/demo/index.ts`.
3. Add a file named `logic.ts` with the contents of `supabase/functions/demo/logic.ts`. Leave out `logic_test.ts`.
4. Click Deploy function.
5. Open the function → Details. Turn **off** "Enforce JWT verification" and save. Visitors call it with the anon key
   only.

**CLI alternative:** `npx supabase functions deploy demo --no-verify-jwt --project-ref <project-ref> --use-api`

### 4. Check it works

1. **Summary** (lists your cities, each with readings, air quality and a signed picture URL):
   ```sh
   curl -s -H "apikey: <anon-key>" https://<project-ref>.supabase.co/functions/v1/demo
   ```
   Search the output for your UID, your email, `user_id`, `added_at` and `raw`: there must be no match.
   ```sh
   curl -s -H "apikey: <anon-key>" https://<project-ref>.supabase.co/functions/v1/demo | grep -c -e '<your-uid>' -e '<your-email>' -e user_id -e added_at -e '"raw"'
   ```
   should print `0`.
2. **A city you don't follow** (should print `404`):
   ```sh
   curl -s -o /dev/null -w '%{http_code}\n' -H "apikey: <anon-key>" "https://<project-ref>.supabase.co/functions/v1/demo?city=999999999&from=2026-11-01&to=2026-11-30"
   ```
3. **No writes accepted** (should print `405`):
   ```sh
   curl -s -o /dev/null -w '%{http_code}\n' -X POST -H "apikey: <anon-key>" https://<project-ref>.supabase.co/functions/v1/demo
   ```
4. **The app.** Open the site signed out, press **Demo**: Your cities shows your cities under the demo banner, and
   History works for each. Settings, Sign out, the city search, Remove and the chat button are not there.

### 5. Migration, cron

None. No new table, migration or cron job.

### Abuse and rollback

There is no per-IP limit (owner decision): the endpoint is read-only, capped at 10 cities or 366 days for one city,
and repeats within 10 minutes are served from memory. If invocation counts ever climb, delete the `demo` function
(Edge Functions → demo → Delete); the Demo button then shows its "not available" message.

### Demo unit tests (run by hand)

They need [Deno](https://deno.com) (`brew install deno`) and aren't part of `tests/run.sh`. No test calls Supabase:

```sh
deno test --allow-read supabase/functions/demo/logic_test.ts
```

## Spec 0019: digest refresh (owner checklist)

The daily and weekly digest emails now show air quality, UV (Day slot only) and pollen (only when there is some) with
the same bands as the site, the temperature change from the same slot the day before, and a **View history** link per
city. Only the `notify` function changes: no migration, secret or cron job. If `air_quality` or its 0016 columns are
missing, `notify` logs one line and sends the weather-only email as before. Subjects are unchanged.

### 1. Redeploy notify

Edge Functions → notify → Code. Replace `logic.ts` and `index.ts` with the new files from `supabase/functions/notify/`,
then click Deploy. Don't add `logic_test.ts` or `fixtures/`.

### 2. Settings that stay as they are

JWT verification stays **off**. Secrets, cron and migrations don't change.

### 3. Trigger a test digest

1. In the app's Settings, turn on Daily and Weekly, set the weekly day to today and the send time to the current hour,
   then Save.
2. If today's digest was already sent, delete its log rows in the SQL editor (use today's date in your timezone):
   ```sql
   delete from notification_log where kind in ('daily', 'weekly') and period_key = '<today YYYY-MM-DD>';
   ```
3. Run the function now (or wait for minute 20 of the hour):
   ```sh
   curl -X POST "https://<project-ref>.supabase.co/functions/v1/notify" -H "x-collect-secret: <COLLECT_SECRET>"
   ```

### 4. What to check

- The reply shows `"sent": 2`.
- The daily email has the Air quality line, UV on the Day slot only, the temperature change (for example
  `14.2 °C (+3° vs. 27 Oct)`), Pollen only if there is some, and a View history link that opens that city's History
  after sign-in.
- The weekly email has the Air quality peak and Highest UV rows.
- The plain-text version ("Show original" in your mail app) has the same lines.
- Subjects are unchanged.
- Running the curl again sends nothing new.

### Digest unit tests (run by hand)

```sh
deno test --allow-read supabase/functions/notify/logic_test.ts
```

`fixtures/bands.json` is also checked against the site's bands by `tests/run.sh`; change it together with the band
tables in `common.js` and `notify/logic.ts`.

## Spec 0022: sea temperature (owner checklist)

Coastal city cards show the latest sea surface temperature, and History adds a "Sea temperature" chart and tile. The
data comes from the keyless Open-Meteo Marine API, called only by `collect`, and is stored in `sea_temperature` (one
row per city, date and slot; a null temperature means "not coastal"). No new secret and no new cron job.

**You only run the migration and its RLS checks (steps 1 and 2). Claude deploys `collect` and `demo` with the CLI
afterwards (step 3).** The order matters:

1. The frontend is released first. Before the migration every sea element stays hidden.
2. You run migration 0009 and its RLS checks.
3. Claude deploys `collect`, then `demo`. `collect` must not be deployed before the migration (it would only skip the
   sea step quietly, but the order keeps the logs clean).

### 1. Run the migration

SQL Editor → New query. Paste the whole contents of `supabase/migrations/0009_sea_temperature.sql` and click Run. It
creates the `sea_temperature` table with its RLS policy `sea_temperature_select_followed` and the
`latest_sea_temperature` view (newest row per city with a temperature, `security_invoker = true`).

### 2. RLS checks

SQL Editor. Run each block on its own. Replace `<uid>` with your user id (Authentication → Users) and `<city>` with one
of your followed city ids.

```sql
-- a) anon can't read: each select must fail with "permission denied"
begin; set local role anon; select count(*) from public.sea_temperature; rollback;
begin; set local role anon; select count(*) from public.latest_sea_temperature; rollback;
-- b) writes are rejected: each block must fail with "permission denied"
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
insert into public.sea_temperature (city_id, local_date, slot, observed_at) values (<city>, current_date, 'day', now());
rollback;
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
update public.sea_temperature set sea_surface_temperature_c = 1;
rollback;
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
delete from public.sea_temperature;
rollback;
```

Then tell Claude the migration has run.

### 3. Claude deploys collect and demo

From the owner's Mac, after step 1:

```sh
supabase functions deploy collect --use-api --remote=fwgrmuchypcbhjzrifml --yes
supabase functions deploy demo --use-api --remote=fwgrmuchypcbhjzrifml --yes
```

JWT verification stays off (`supabase/config.toml`), and `DEMO_USER_ID` is unchanged. Check the demo:
`curl -s "<project URL>/functions/v1/demo" -H "apikey: <anon key>"` (public values from `common.js`). Every city has a
`sea` key, `null` until it has a sea row. The reply may be cached for up to 10 minutes after the deploy.

### 4. Secrets and cron

None. The Marine API is keyless, and the existing hourly `collect` job does the work.

### 5. Check collection

After each city's next 12am or 12pm local run (up to 12 hours away; calling `collect` by hand fills only due slots):

```sql
select c.name, s.local_date, s.slot, s.sea_surface_temperature_c, s.grid_distance_km
from sea_temperature s join cities c on c.id = s.city_id
order by s.fetched_at desc limit 10;
```

Coastal cities have a value and inland ones null. The collect reply has `sea_due`, `sea_inserted` and `sea_skipped`
(`sea_due = sea_inserted + sea_skipped +` marine failures), and a failed Marine request is in `failed` with
`"source":"marine"`; weather, air quality and pictures are stored as usual.

### 6. Check that a user sees only followed cities

Once step 5 shows rows for a city you don't follow (have a second account follow another city first), this must
return 0:

```sql
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
select count(*) from public.sea_temperature s
  where not exists (select 1 from public.user_cities uc where uc.city_id = s.city_id and uc.user_id = '<uid>');
rollback;
```

### Coastal cut-off

`SEA_MAX_KM` in `collect/logic.ts` is 25 km (15 km until 2026-12-23). Measured on 2026-12-14 with the API's default `cell_selection=sea`:
Lisbon 6.2, Barcelona 11.2, Sydney 7.6, Bergen 2.5, Gold Coast 3.7, Odesa 11.9 km with a value; Madrid, Geneva,
Houston, Dallas and Kyiv got a land cell with no value; Rome, about 25 km inland, snapped to a sea cell 21.9 km away.

Measured again on 2026-12-23: Bergen 2.7, Lisbon 6.6, Sydney 7.8, Odesa 10.5, Barcelona 11.6, Gold Coast 19.6 and Rome
20.6 km with a value; Madrid, Houston and Kyiv with none. Gold Coast's cell had moved (cause unknown), so the 15 km limit
stored it as not coastal. At 25 km, Rome and places a similar distance inland show the nearest sea's temperature, which
the owner accepts.

### Request budget

One extra Open-Meteo request per due city per slot, inland cities included, so 2 per city per day. It runs in parallel
with that city's weather and air requests, with the same 10-second timeout.

### Unit tests (run by hand)

```sh
cd supabase/functions/collect && NO_COLOR=1 deno check index.ts && deno test --allow-read logic_test.ts
cd supabase/functions/demo && NO_COLOR=1 deno check index.ts && deno test --allow-read logic_test.ts
```

## Spec 0023: daily rain and snow (owner checklist)

History adds a "Rain and snow" chart and three tiles from each finished day's totals. The data comes from the keyless
Open-Meteo forecast API, called only by `collect` at the 12am run, and is stored in `daily_precip` (one row per city and
local date). Built together with spec 0027 (sunshine, below); the two migrations are independent and can run in either
order. No new secret and no new cron job.

**You only run the migration and the SQL checks (steps 1, 2, 5 and 6). Claude deploys `collect` and `demo` with the CLI
(step 3).** The order matters:

1. The frontend is released first. Before the migration every rain and snow element stays hidden.
2. You run migration 0010 (and 0011, spec 0027) and the RLS checks, then tell Claude.
3. Claude deploys `collect`, then `demo`, once for both specs. Neither is deployed before the migrations. If one ran
   early anyway, it would only skip the missing table quietly.

### 1. Run the migration

SQL Editor → New query. Paste this (the whole contents of `supabase/migrations/0010_daily_precip.sql`) and click Run:

```sql
-- 0023 daily rain and snow totals: one Open-Meteo daily total per city and finished local date, shared by every
-- follower of the city. Run after 0009_sea_temperature.sql and before deploying the new collect function. The collect
-- Edge Function writes the rows with the service role at the 12am run, for the previous local date; signed-in users
-- can read only the rows of the cities they follow. A missing row means "not recorded".

-- --- Table ---

-- local_date is a calendar day in the city's own time zone. precip_mm is all precipitation (rain, showers and melted
-- snow), rain_mm is rain plus showers (stored only) and snow_cm is snowfall. raw keeps only that day's precipitation
-- entries from the reply's daily block, their units and the time zone. There is no slot: one row per city and day.
create table public.daily_precip (
  id bigint generated always as identity primary key,
  city_id bigint not null references public.cities (id),
  local_date date not null,
  fetched_at timestamptz not null default now(),
  precip_mm real not null check (precip_mm >= 0),
  rain_mm real check (rain_mm is null or rain_mm >= 0),
  snow_cm real check (snow_cm is null or snow_cm >= 0),
  raw jsonb,
  unique (city_id, local_date)
);

-- --- Row Level Security ---
-- Read-only for followers. No write policies: only the collector writes, with the service role.

alter table public.daily_precip enable row level security;

revoke all on public.daily_precip from anon;
revoke insert, update, delete, truncate on public.daily_precip from authenticated;
grant select on public.daily_precip to authenticated;
grant select, insert on public.daily_precip to service_role;

create policy "daily_precip_select_followed" on public.daily_precip
  for select to authenticated using (exists (
    select 1 from public.user_cities uc where uc.city_id = daily_precip.city_id and uc.user_id = (select auth.uid())
  ));
```

### 2. RLS checks

SQL Editor. Run each block on its own. Replace `<uid>` with your user id (Authentication → Users) and `<city>` with one
of your followed city ids.

```sql
-- a) anon can't read: this must fail with "permission denied"
begin; set local role anon; select count(*) from public.daily_precip; rollback;
-- b) writes are rejected: each block must fail with "permission denied"
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
insert into public.daily_precip (city_id, local_date, precip_mm) values (<city>, current_date, 0);
rollback;
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
update public.daily_precip set precip_mm = 1;
rollback;
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
delete from public.daily_precip;
rollback;
```

Then tell Claude the migration has run.

### 3. Claude deploys collect and demo

From the owner's Mac, after step 1 (and after spec 0027's migration, so one deploy covers both):

```sh
supabase functions deploy collect --use-api --remote=fwgrmuchypcbhjzrifml --yes
curl -s -o /dev/null -w "%{http_code}" -X POST "<project URL>/functions/v1/collect"
supabase functions deploy demo --use-api --remote=fwgrmuchypcbhjzrifml --yes
curl -s "<project URL>/functions/v1/demo?city=<id>&from=<date>&to=<date>" -H "apikey: <anon key>"
```

JWT verification stays off (`supabase/config.toml`). The first curl sends no secret and must print `401`, which shows the
new code boots; on a 500 or a boot error, roll back by redeploying `collect` from the previous `main` commit. The second
must have a `precip` key (the reply may be cached for up to 10 minutes). After the next hourly run (minute 5 UTC) the
collect reply has `precip_due`, `precip_inserted` and `precip_skipped`, and the logs show no new error.

### 4. Secrets and cron

None. The API is keyless, and the existing hourly `collect` job does the work at each city's 12am window.

### 5. Check collection

After each city's next 12am local run (up to 24 hours away):

```sql
select c.name, p.local_date, p.precip_mm, p.rain_mm, p.snow_cm
from daily_precip p join cities c on c.id = p.city_id
order by p.fetched_at desc limit 10;
```

It shows one row per city, for its previous date. `precip_due = precip_inserted + precip_skipped +` precip failures, and a
failure is in `failed` with `"source":"precip"`. It is retried at 1am and 2am local time; after that the day stays
missing, because nothing backfills it.

### 6. Check that a user sees only followed cities

Once step 5 shows rows:

```sql
-- a) positive: your followed cities' rows are visible. Must be more than 0.
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
select count(*) from public.daily_precip;
rollback;
-- b) negative: rows of cities you don't follow are hidden. Must return 0.
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
select count(*) from public.daily_precip t
  where not exists (select 1 from public.user_cities uc where uc.city_id = t.city_id and uc.user_id = '<uid>');
rollback;
```

If you follow every city that has rows, block b) can't fail and proves nothing. Run this instead, as a user who follows
no city (an id that isn't in Authentication → Users). It must return 0 although rows exist:

```sql
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-000000000000","role":"authenticated"}', true);
select count(*) from public.daily_precip;
rollback;
```

### Request form and budget

`collect` asks `https://api.open-meteo.com/v1/forecast` with `start_date` and `end_date` both set to the finished date and
`timezone` set to the city's zone. A live check on 2026-12-23 (Oslo, New York and Tokyo) confirmed that it accepts past
dates. When a city needs both the rain and the sunshine row, one request carries both specs' variables, so it is 1 extra
request per city per day. When only one row is missing, the request asks only for that one. Each step parses and stores
its own part, so bad data in one never blocks the other; a failed shared request is listed once per step.

### Unit tests (run by hand)

```sh
cd supabase/functions/collect && NO_COLOR=1 deno check index.ts && deno test --allow-read logic_test.ts
cd supabase/functions/demo && NO_COLOR=1 deno check index.ts && deno test --allow-read logic_test.ts
```

## Spec 0027: sunshine (owner checklist)

City cards show yesterday's sunshine, and History adds a "Sunshine" chart and tiles. The data is Open-Meteo's daily
`sunshine_duration`, called only by `collect` at the 12am run, and is stored in `daily_sunshine` (one row per city and
local date, in seconds; 0 is a real value). No new secret and no new cron job. The order of work is the same as for spec
0023 above: frontend first, then your migration, then Claude's deploy.

### 1. Run the migration

SQL Editor → New query. Paste this (the whole contents of `supabase/migrations/0011_daily_sunshine.sql`) and click Run.
It doesn't depend on 0010.

```sql
-- 0027 sunshine hours history: one Open-Meteo sunshine total per city and finished local date, shared by every follower
-- of the city. Independent of 0010_daily_precip.sql: the two can run in either order. Run it before deploying the new
-- collect function. The collect Edge Function writes the rows with the service role at the 12am run, for the previous
-- local date; signed-in users can read only the rows of the cities they follow. A missing row means "not recorded".

-- --- Table ---

-- local_date is a calendar day in the city's own time zone. sunshine_s is in seconds, 0 on an overcast or polar-night
-- day; the upper limit is a 25-hour day (the clocks go back). raw keeps only that day's sunshine entry from the
-- reply's daily block, its unit and the time zone. There is no slot: one row per city and day.
create table public.daily_sunshine (
  id bigint generated always as identity primary key,
  city_id bigint not null references public.cities (id),
  local_date date not null,
  fetched_at timestamptz not null default now(),
  sunshine_s real not null check (sunshine_s between 0 and 90000),
  raw jsonb,
  unique (city_id, local_date)
);

-- The newest row per city, for the city card. security_invoker applies the caller's RLS on daily_sunshine.
create view public.latest_sunshine with (security_invoker = true) as
  select distinct on (city_id) *
  from public.daily_sunshine
  order by city_id, local_date desc;

-- --- Row Level Security ---
-- Read-only for followers. No write policies: only the collector writes, with the service role.

alter table public.daily_sunshine enable row level security;

revoke all on public.daily_sunshine, public.latest_sunshine from anon;
revoke insert, update, delete, truncate on public.daily_sunshine from authenticated;
grant select on public.daily_sunshine, public.latest_sunshine to authenticated;
grant select, insert on public.daily_sunshine to service_role;
grant select on public.latest_sunshine to service_role;

create policy "daily_sunshine_select_followed" on public.daily_sunshine
  for select to authenticated using (exists (
    select 1 from public.user_cities uc where uc.city_id = daily_sunshine.city_id and uc.user_id = (select auth.uid())
  ));
```

### 2. RLS checks

SQL Editor. Run each block on its own. Replace `<uid>` with your user id (Authentication → Users) and `<city>` with one
of your followed city ids.

```sql
-- a) anon can't read: each select must fail with "permission denied"
begin; set local role anon; select count(*) from public.daily_sunshine; rollback;
begin; set local role anon; select count(*) from public.latest_sunshine; rollback;
-- b) writes are rejected: each block must fail with "permission denied"
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
insert into public.daily_sunshine (city_id, local_date, sunshine_s) values (<city>, current_date, 0);
rollback;
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
update public.daily_sunshine set sunshine_s = 1;
rollback;
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
delete from public.daily_sunshine;
rollback;
```

Then tell Claude the migration has run.

### 3. Claude deploys collect and demo

The same deploy and checks as spec 0023 step 3. For sunshine, also check that
`curl -s "<project URL>/functions/v1/demo" -H "apikey: <anon key>"` (public values from `common.js`) returns a `sunshine`
key for every city, `null` until it has a row, and that the history query has a `sunshine` key. After the next hourly run
the collect reply has `sun_due`, `sun_inserted` and `sun_skipped`.

### 4. Secrets and cron

None. The API is keyless, and the existing hourly `collect` job does the work at each city's 12am window.

### 5. Check collection

After each city's next 12am local run (up to 24 hours away):

```sql
select c.name, s.local_date, s.sunshine_s / 3600.0 as hours
from daily_sunshine s join cities c on c.id = s.city_id
order by s.fetched_at desc limit 10;
```

It shows one row per city, for its previous date. `sun_due = sun_inserted + sun_skipped +` sunshine failures, and a
failure is in `failed` with `"source":"sunshine"`, retried at 1am and 2am local time.

### 6. Check that a user sees only followed cities

Once step 5 shows rows:

```sql
-- a) positive: your followed cities' rows are visible. Must be more than 0.
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
select count(*) from public.daily_sunshine;
rollback;
-- b) negative: rows of cities you don't follow are hidden. Must return 0.
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"<uid>","role":"authenticated"}', true);
select count(*) from public.daily_sunshine t
  where not exists (select 1 from public.user_cities uc where uc.city_id = t.city_id and uc.user_id = '<uid>');
rollback;
```

If you follow every city that has rows, block b) can't fail and proves nothing. Run this instead, as a user who follows
no city (an id that isn't in Authentication → Users). It must return 0 although rows exist:

```sql
begin; set local role authenticated;
select set_config('request.jwt.claims', '{"sub":"00000000-0000-0000-0000-000000000000","role":"authenticated"}', true);
select count(*) from public.daily_sunshine;
rollback;
```

### Unit tests (run by hand)

The same two commands as spec 0023.
