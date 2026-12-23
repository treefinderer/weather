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
