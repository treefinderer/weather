-- 0015 air quality history: one Open-Meteo Air Quality reading per city, local date and slot, shared by every
-- follower of the city. Run after 0006_chat_usage.sql. The collect Edge Function writes the rows with the service
-- role at the same 12am and 12pm runs as the weather readings; signed-in users can read only the rows of the cities
-- they follow. A missing row means "not recorded". There is one source, so unlike readings there is no source column.

-- --- Table ---

-- European AQI has no unit; PM2.5 and PM10 are in µg/m³. Each value is nullable, because the API can leave one out
-- for a place. raw keeps only the reply's current block.
create table public.air_quality (
  id bigint generated always as identity primary key,
  city_id bigint not null references public.cities (id),
  local_date date not null,
  slot text not null check (slot in ('day', 'night')),
  observed_at timestamptz not null,
  fetched_at timestamptz not null default now(),
  european_aqi real check (european_aqi is null or european_aqi >= 0),
  pm2_5_ugm3 real check (pm2_5_ugm3 is null or pm2_5_ugm3 >= 0),
  pm10_ugm3 real check (pm10_ugm3 is null or pm10_ugm3 >= 0),
  raw jsonb,
  unique (city_id, local_date, slot)
);

-- The newest row per city. On the same date, day (12pm) is newer than night (12am).
-- security_invoker applies the caller's RLS on air_quality.
create view public.latest_air_quality with (security_invoker = true) as
  select distinct on (city_id) *
  from public.air_quality
  order by city_id, local_date desc, (slot = 'day') desc;

-- --- Row Level Security ---
-- Read-only for followers. No write policies: only the collector writes, with the service role.

alter table public.air_quality enable row level security;

revoke all on public.air_quality, public.latest_air_quality from anon;
revoke insert, update, delete, truncate on public.air_quality from authenticated;

create policy "air_quality_select_followed" on public.air_quality
  for select to authenticated using (exists (
    select 1 from public.user_cities uc where uc.city_id = air_quality.city_id and uc.user_id = (select auth.uid())
  ));
