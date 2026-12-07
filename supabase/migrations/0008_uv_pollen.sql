-- 0016 UV and pollen history: four nullable columns on the 0015 air_quality rows, filled by the collect Edge Function
-- from the same Open-Meteo Air Quality request. Run after 0007_air_quality.sql and before redeploying collect.
-- Existing rows keep null. RLS and the 0015 policies on air_quality stay as they are.

-- The UV index has no unit; pollen is in grains/m³. Open-Meteo gives pollen only for Europe (null elsewhere).
alter table public.air_quality
  add column uv_index real check (uv_index is null or uv_index >= 0),
  add column alder_pollen real check (alder_pollen is null or alder_pollen >= 0),
  add column birch_pollen real check (birch_pollen is null or birch_pollen >= 0),
  add column grass_pollen real check (grass_pollen is null or grass_pollen >= 0);

-- A view's * is fixed when it is created, so recreate the 0015 view with the same query to pick up the new columns.
-- New columns are appended at the end, which create or replace view allows.
create or replace view public.latest_air_quality with (security_invoker = true) as
  select distinct on (city_id) *
  from public.air_quality
  order by city_id, local_date desc, (slot = 'day') desc;

revoke all on public.latest_air_quality from anon;
