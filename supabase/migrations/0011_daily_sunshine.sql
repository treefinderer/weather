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
