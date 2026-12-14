-- 0022 sea temperature history: one Open-Meteo Marine reading per city, local date and slot, shared by every follower
-- of the city. Run after 0008_uv_pollen.sql and before deploying the new collect function. The collect Edge Function
-- writes the rows with the service role at the same 12am and 12pm runs as the weather readings; signed-in users can
-- read only the rows of the cities they follow. A row with a null temperature means "not coastal" for that slot
-- (no value, or the grid cell the API used is too far from the city); a missing row means "not recorded".

-- --- Table ---

-- Sea surface temperature in °C, wave height in m (stored only), and the distance from the city to the API's grid cell
-- in km. raw keeps only the reply's current block (or the chosen hourly entry) plus the grid cell's latitude/longitude.
create table public.sea_temperature (
  id bigint generated always as identity primary key,
  city_id bigint not null references public.cities (id),
  local_date date not null,
  slot text not null check (slot in ('day', 'night')),
  observed_at timestamptz not null,
  fetched_at timestamptz not null default now(),
  sea_surface_temperature_c real check (sea_surface_temperature_c is null or sea_surface_temperature_c between -5 and 45),
  wave_height_m real check (wave_height_m is null or wave_height_m >= 0),
  grid_distance_km real check (grid_distance_km is null or grid_distance_km >= 0),
  raw jsonb,
  unique (city_id, local_date, slot)
);

-- The newest row per city that has a temperature. On the same date, day (12pm) is newer than night (12am).
-- Inland cities have no row here. security_invoker applies the caller's RLS on sea_temperature.
create view public.latest_sea_temperature with (security_invoker = true) as
  select distinct on (city_id) *
  from public.sea_temperature
  where sea_surface_temperature_c is not null
  order by city_id, local_date desc, (slot = 'day') desc;

-- --- Row Level Security ---
-- Read-only for followers. No write policies: only the collector writes, with the service role.

alter table public.sea_temperature enable row level security;

revoke all on public.sea_temperature, public.latest_sea_temperature from anon;
revoke insert, update, delete, truncate on public.sea_temperature from authenticated;

create policy "sea_temperature_select_followed" on public.sea_temperature
  for select to authenticated using (exists (
    select 1 from public.user_cities uc where uc.city_id = sea_temperature.city_id and uc.user_id = (select auth.uid())
  ));
