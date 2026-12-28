// Pure collector logic (spec 0002): slot selection, source URLs, and parsing each source's reply into a row.
// Spec 0009 adds the satellite picture plan: the GIBS layers, the box around a city, the GetMap URL and the reply check.
// Spec 0015 adds air quality (URL, parser, the missing-table check) and collectCity, the per-city weather and air step.
// Spec 0016 adds the UV index and alder, birch and grass pollen to the same air request and row.
// Spec 0022 adds sea surface temperature from the Open-Meteo Marine API, a third step in collectCity.
// Specs 0023 and 0027 add the finished day's precipitation and sunshine totals at the 12am run, two more steps in
// collectCity that share one daily request when both are due.
// No network or database access here (collectCity gets both through injected functions), so logic_test.ts can check
// it against the recorded fixtures.

export type Slot = "day" | "night";
export type Source = "open-meteo" | "met-norway";

export interface Due {
  slot: Slot;
  localDate: string; // YYYY-MM-DD, the city's calendar date at run time
  catchUp: boolean; // true in the second and third hour of the window
}

export interface Reading {
  observed_at: string; // ISO time the source gives for these values
  temperature_c: number;
  feels_like_c: number | null;
  humidity_pct: number | null;
  wind_speed_ms: number | null;
  precipitation_mm: number | null;
  weather_code: string | null;
  raw: unknown;
}

// Local hours 0-2 are the night window and 12-14 the day window; the first hour is the normal reading.
const WINDOW_HOURS = 3;

// Which slot is due for a city at this run time, or null when its local hour is outside both windows.
// Throws a RangeError for an unknown IANA time zone.
export function dueSlot(nowUtc: Date, timezone: string): Due | null {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: timezone, hourCycle: "h23",
    year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit"
  }).formatToParts(nowUtc);
  const part = (type: string) => (parts.find(p => p.type === type) || { value: "" }).value;
  const hour = Number(part("hour")) % 24;
  const localDate = `${part("year")}-${part("month")}-${part("day")}`;
  if (hour < WINDOW_HOURS) return { slot: "night", localDate, catchUp: hour !== 0 };
  if (hour >= 12 && hour < 12 + WINDOW_HOURS) return { slot: "day", localDate, catchUp: hour !== 12 };
  return null;
}

// --- URLs ---

export function openMeteoUrl(lat: number, lon: number): string {
  return "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon +
    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,precipitation,weather_code" +
    "&wind_speed_unit=ms&timezone=UTC";
}

// MET Norway rejects coordinates with more than 4 decimals.
const round4 = (n: number) => Math.round(n * 1e4) / 1e4;
export function metUrl(lat: number, lon: number): string {
  return "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=" + round4(lat) + "&lon=" + round4(lon);
}

// Open-Meteo Air Quality (spec 0015), keyless, CC BY 4.0, from Copernicus CAMS data. Outside Europe it falls back to
// the global CAMS model, and european_aqi is still given there (checked on 2026-12-04 for New York, Tokyo and São Paulo).
// Pollen comes from the European model only: outside Europe the API returns it as null (checked on 2026-12-07 for New York).
export function airQualityUrl(lat: number, lon: number): string {
  return "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=" + lat + "&longitude=" + lon +
    "&current=european_aqi,pm2_5,pm10,uv_index,alder_pollen,birch_pollen,grass_pollen&timezone=UTC";
}

// Open-Meteo Marine (spec 0022), keyless, CC BY 4.0. `current` gives both variables (checked on 2026-12-14). The default
// cell_selection is "sea": a coastal city snaps to the nearest sea cell (Barcelona 11 km, Odesa 12 km away), while
// inland cities get a land cell with null values (Madrid, Geneva, Dallas, Kyiv, Houston).
export function marineUrl(lat: number, lon: number): string {
  return "https://marine-api.open-meteo.com/v1/marine?latitude=" + lat + "&longitude=" + lon +
    "&current=sea_surface_temperature,wave_height&timezone=UTC";
}

// Open-Meteo's daily totals for one finished date (specs 0023 and 0027), summed over the calendar day in the city's own
// time zone. The forecast endpoint accepts a past start_date/end_date (checked live on 2026-12-23).
export const PRECIP_VARS = ["precipitation_sum", "rain_sum", "showers_sum", "snowfall_sum"] as const;
export const SUNSHINE_VARS = ["sunshine_duration"] as const;
export function dailyUrl(vars: readonly string[], lat: number, lon: number, timezone: string, date: string): string {
  return "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon + "&daily=" + vars.join(",") +
    "&timezone=" + encodeURIComponent(timezone) + "&start_date=" + date + "&end_date=" + date;
}
export const dailyPrecipUrl = (lat: number, lon: number, timezone: string, date: string) =>
  dailyUrl(PRECIP_VARS, lat, lon, timezone, date);
export const sunshineUrl = (lat: number, lon: number, timezone: string, date: string) =>
  dailyUrl(SUNSHINE_VARS, lat, lon, timezone, date);

// MET Norway's terms ask for a User-Agent naming the app and a contact.
export const MET_USER_AGENT = "weather-history/1.0 (https://treefinderer.github.io/weather/; https://github.com/treefinderer/weather)";

// --- Parsing ---

// deno-lint-ignore no-explicit-any
type Json = any;

const num = (v: unknown): number | null => (typeof v === "number" && Number.isFinite(v) ? v : null);

// An ISO time as UTC. Open-Meteo with timezone=UTC sends "2026-10-25T12:00" with no offset.
function utcTime(v: unknown): string {
  if (typeof v !== "string" || !v) throw new Error("missing time");
  const d = new Date(/(Z|[+-]\d\d:?\d\d)$/i.test(v) ? v : v + "Z");
  if (isNaN(d.getTime())) throw new Error("bad time: " + v);
  return d.toISOString();
}

// Current conditions from Open-Meteo. Throws when the temperature is missing, so no partial row is written.
export function parseOpenMeteo(body: Json): Reading {
  const cur = body && body.current;
  const temperature = num(cur && cur.temperature_2m);
  if (temperature === null) throw new Error("open-meteo: no temperature");
  const code = num(cur.weather_code);
  return {
    observed_at: utcTime(cur.time),
    temperature_c: temperature,
    feels_like_c: num(cur.apparent_temperature),
    humidity_pct: num(cur.relative_humidity_2m),
    wind_speed_ms: num(cur.wind_speed_10m),
    precipitation_mm: num(cur.precipitation),
    weather_code: code === null ? null : String(code),
    raw: body
  };
}

// The MET Norway timeseries entry with the latest time not after the run time (normally the first entry).
// Throws when there is none or it has no temperature. MET gives no feels-like, so it stays null.
export function parseMet(body: Json, nowUtc: Date): Reading {
  const props = body && body.properties;
  const series: Json[] = props && Array.isArray(props.timeseries) ? props.timeseries : [];
  let entry: Json = null;
  let entryTime = -Infinity;
  for (const e of series) {
    const t = e && typeof e.time === "string" ? Date.parse(e.time) : NaN;
    if (!isNaN(t) && t <= nowUtc.getTime() && t > entryTime) { entry = e; entryTime = t; }
  }
  if (!entry) throw new Error("met-norway: no entry at or before the run time");
  const details = entry.data && entry.data.instant && entry.data.instant.details;
  const temperature = num(details && details.air_temperature);
  if (temperature === null) throw new Error("met-norway: no temperature");
  const next = entry.data.next_1_hours;
  const symbol = next && next.summary && next.summary.symbol_code;
  return {
    observed_at: utcTime(entry.time),
    temperature_c: temperature,
    feels_like_c: null,
    humidity_pct: num(details.relative_humidity),
    wind_speed_ms: num(details.wind_speed),
    precipitation_mm: num(next && next.details && next.details.precipitation_amount),
    weather_code: typeof symbol === "string" && symbol ? symbol : null,
    // Only the chosen entry and the meta block, not the full 9-day forecast.
    raw: { meta: props.meta === undefined ? null : props.meta, entry }
  };
}

// --- Air quality (spec 0015) ---

export interface AirReading {
  observed_at: string;
  european_aqi: number | null;
  pm2_5_ugm3: number | null;
  pm10_ugm3: number | null;
  uv_index: number | null; // spec 0016, no unit
  alder_pollen: number | null; // spec 0016, grains/m³
  birch_pollen: number | null;
  grass_pollen: number | null;
  raw: unknown; // the reply's current block only
}

// Current air quality from Open-Meteo. Values the API leaves out are null. Throws when both the AQI and PM2.5 are
// missing, so no empty row is written and a catch-up hour retries. UV and pollen never decide it (spec 0016).
export function parseAirQuality(body: Json): AirReading {
  const cur = body && body.current;
  const aqi = num(cur && cur.european_aqi);
  const pm25 = num(cur && cur.pm2_5);
  if (aqi === null && pm25 === null) throw new Error("air-quality: no AQI and no PM2.5");
  return {
    observed_at: utcTime(cur.time), european_aqi: aqi, pm2_5_ugm3: pm25, pm10_ugm3: num(cur.pm10),
    uv_index: num(cur.uv_index), alder_pollen: num(cur.alder_pollen), birch_pollen: num(cur.birch_pollen),
    grass_pollen: num(cur.grass_pollen), raw: cur
  };
}

// --- Sea temperature (spec 0022) ---

export interface SeaReading {
  observed_at: string;
  sea_surface_temperature_c: number | null; // null: not coastal (no value, or the grid cell is too far away)
  wave_height_m: number | null; // stored only
  grid_distance_km: number | null;
  raw: unknown; // the current block or the chosen hourly entry, plus the grid cell's latitude and longitude
}

// The farthest grid cell that still counts as the city's sea. It was 15 until 2026-12-23, when the API began giving
// Gold Coast a cell 19.6 km away (3.7 on 2026-12-14). The owner accepts the tradeoff: Rome (about 21 km from its cell)
// and places a similar distance inland show the nearest sea's temperature.
export const SEA_MAX_KM = 25;

// Great-circle distance in km.
export function distanceKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const rad = Math.PI / 180;
  const dLat = (lat2 - lat1) * rad, dLon = (lon2 - lon1) * rad;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin(dLon / 2) ** 2;
  return 2 * 6371 * Math.asin(Math.min(1, Math.sqrt(a)));
}

// Sea surface temperature from a Marine reply: the current block, or for the hourly form the entry at the run's UTC
// hour. Throws only for a broken reply (no current block or time, or no hourly entry at that hour), so a catch-up hour
// retries. An inland reply (null value, or a grid cell more than SEA_MAX_KM away) gives a row of nulls, which still
// marks the slot as done.
export function parseMarine(body: Json, city: { lat: number; lon: number }, nowUtc: Date): SeaReading {
  let block: Json;
  if (body && body.current && typeof body.current === "object") {
    block = body.current;
  } else if (body && body.hourly && Array.isArray(body.hourly.time)) {
    const hour = new Date(nowUtc.getTime());
    hour.setUTCMinutes(0, 0, 0);
    const i = body.hourly.time.findIndex((t: unknown) => typeof t === "string" && Date.parse(utcTime(t)) === hour.getTime());
    if (i < 0) throw new Error("marine: no hourly entry at " + hour.toISOString());
    const at = (k: string) => (Array.isArray(body.hourly[k]) ? body.hourly[k][i] : null);
    block = { time: body.hourly.time[i], sea_surface_temperature: at("sea_surface_temperature"), wave_height: at("wave_height") };
  } else {
    throw new Error("marine: no current block");
  }
  const observed = utcTime(block.time);
  const lat = num(body.latitude), lon = num(body.longitude);
  const km = lat === null || lon === null ? null : Math.round(distanceKm(city.lat, city.lon, lat, lon) * 10) / 10;
  let sst = num(block.sea_surface_temperature);
  if (sst !== null && (sst < -5 || sst > 45)) sst = null;
  const wave = num(block.wave_height);
  const coastal = sst !== null && km !== null && km <= SEA_MAX_KM;
  return {
    observed_at: observed,
    sea_surface_temperature_c: coastal ? sst : null,
    wave_height_m: coastal && wave !== null && wave >= 0 ? wave : null,
    grid_distance_km: km,
    raw: { latitude: body.latitude ?? null, longitude: body.longitude ?? null, ...block }
  };
}

// --- Daily totals (specs 0023 and 0027) ---

// The date whose totals a run stores: the day before for the night slot, nothing for the day slot.
function finishedDate(due: Due): string | null {
  if (due.slot !== "night") return null;
  const [y, m, d] = due.localDate.split("-").map(Number);
  return new Date(Date.UTC(y, m - 1, d - 1)).toISOString().slice(0, 10);
}
export const precipDate = finishedDate;
export const sunshineDate = finishedDate;

// The asked variables' values on date, and what to keep as raw: only those entries, their units and the time zone.
// Throws when the reply has no daily block or no entry for date.
function dailyEntry(body: Json, date: string, vars: readonly string[], what: string) {
  const daily = body && body.daily;
  if (!daily || !Array.isArray(daily.time)) throw new Error(what + ": no daily block");
  const i = daily.time.indexOf(date);
  if (i < 0) throw new Error(what + ": no entry for " + date);
  const values: Record<string, unknown> = {};
  const units: Record<string, unknown> = {};
  for (const k of vars) {
    values[k] = Array.isArray(daily[k]) ? daily[k][i] ?? null : null;
    units[k] = (body.daily_units && body.daily_units[k]) ?? null;
  }
  return { values, raw: { timezone: body.timezone ?? null, daily_units: units, daily: { time: date, ...values } } };
}

export interface PrecipTotal {
  precip_mm: number; // rain, showers and melted snow
  rain_mm: number | null; // rain plus showers, stored only
  snow_cm: number | null;
  raw: unknown;
}

// The precipitation totals of date. Throws when the total is missing or negative, so a catch-up hour retries.
export function parseDailyPrecip(body: Json, date: string): PrecipTotal {
  const { values, raw } = dailyEntry(body, date, PRECIP_VARS, "precip");
  const amount = (k: string) => { const n = num(values[k]); return n !== null && n >= 0 ? n : null; };
  const total = amount("precipitation_sum");
  if (total === null) throw new Error("precip: no precipitation total for " + date);
  const rain = amount("rain_sum"), showers = amount("showers_sum");
  return {
    precip_mm: total,
    rain_mm: rain === null && showers === null ? null : Math.round(((rain ?? 0) + (showers ?? 0)) * 100) / 100,
    snow_cm: amount("snowfall_sum"),
    raw
  };
}

export interface SunshineTotal {
  sunshine_s: number; // seconds; 0 is a real value (overcast or polar night)
  raw: unknown;
}

// A 25-hour day, when the clocks go back.
const MAX_SUNSHINE_S = 90000;

// The sunshine total of date. Throws when it is missing or out of range, so a catch-up hour retries.
export function parseSunshine(body: Json, date: string): SunshineTotal {
  const { values, raw } = dailyEntry(body, date, SUNSHINE_VARS, "sunshine");
  const s = num(values.sunshine_duration);
  if (s === null || s < 0 || s > MAX_SUNSHINE_S) throw new Error("sunshine: no usable total for " + date);
  return { sunshine_s: s, raw };
}

// True when a Supabase error means the table or view doesn't exist yet (the migration hasn't run). PostgREST answers
// PGRST205 for a table missing from its schema cache; Postgres's own undefined_table is 42P01.
export function isMissingTable(error: unknown): boolean {
  const code = error && typeof error === "object" ? (error as { code?: unknown }).code : undefined;
  return code === "PGRST205" || code === "42P01";
}

// --- One city's run: weather readings, air quality (spec 0015), sea temperature (spec 0022) and daily totals (0023, 0027) ---

export interface City { id: number; lat: number; lon: number; timezone: string }
// source names the step. "precip" and "sunshine" ask the same host as the "open-meteo" weather reading.
export interface Failure {
  city_id: number;
  source: Source | "gibs" | "air-quality" | "marine" | "precip" | "sunshine" | null;
  slot?: Slot;
  error: string;
}

// What the collector knows about the city's air row for the due slot. "unknown": the existence read failed for
// another reason, so fetch anyway (the insert ignores duplicates). "no-table": the migration hasn't run, so skip.
export type AirState = "present" | "absent" | "unknown" | "no-table";
// An insert either stores the row or finds one already there (ignored duplicate); any other problem throws.
export type InsertResult = "inserted" | "duplicate";

export interface CityDeps {
  now: Date;
  existing: ReadonlySet<string>; // readingKey()s of the readings already stored
  air: AirState;
  sea: AirState; // spec 0022, the same four states for the city's sea row
  precip: AirState; // spec 0023, the same four states for the finished day's precipitation row
  sunshine: AirState; // spec 0027, the same for its sunshine row
  getJson: (url: string, headers?: Record<string, string>) => Promise<unknown>;
  insertReading: (row: Record<string, unknown>) => Promise<InsertResult>;
  insertAir: (row: Record<string, unknown>) => Promise<InsertResult>;
  insertSea: (row: Record<string, unknown>) => Promise<InsertResult>;
  insertPrecip: (row: Record<string, unknown>) => Promise<InsertResult>;
  insertSunshine: (row: Record<string, unknown>) => Promise<InsertResult>;
}

export interface CityResult {
  pairs: number; inserted: number; skipped: number;
  air_due: number; air_inserted: number; air_skipped: number;
  sea_due: number; sea_inserted: number; sea_skipped: number;
  precip_due: number; precip_inserted: number; precip_skipped: number;
  sun_due: number; sun_inserted: number; sun_skipped: number;
  failed: Failure[];
}

export const SOURCES: Source[] = ["open-meteo", "met-norway"];
export const readingKey = (cityId: number, source: string, localDate: string, slot: string) =>
  [cityId, source, localDate, slot].join("|");

const errorText = (e: unknown) => (e instanceof Error ? e.message : String(e));

// Stores the due slot's missing readings (one per source) and its air quality row, each in its own try/catch, so
// one failure never blocks or undoes another. pairs = inserted + skipped + source failures, and
// air_due = air_inserted + air_skipped + air failures; with no air table nothing is requested or counted for air.
// The sea step (spec 0022) follows the air rules with its own counts and "marine" failures.
// So do the precipitation and sunshine steps (specs 0023 and 0027), which run only when a finished day is due.
export async function collectCity(city: City, due: Due, deps: CityDeps): Promise<CityResult> {
  const out: CityResult = { pairs: 0, inserted: 0, skipped: 0, air_due: 0, air_inserted: 0, air_skipped: 0,
    sea_due: 0, sea_inserted: 0, sea_skipped: 0, precip_due: 0, precip_inserted: 0, precip_skipped: 0,
    sun_due: 0, sun_inserted: 0, sun_skipped: 0, failed: [] };

  const weather = SOURCES.map(async (source) => {
    out.pairs++;
    if (deps.existing.has(readingKey(city.id, source, due.localDate, due.slot))) { out.skipped++; return; }
    try {
      const reading = source === "open-meteo"
        ? parseOpenMeteo(await deps.getJson(openMeteoUrl(city.lat, city.lon)))
        : parseMet(await deps.getJson(metUrl(city.lat, city.lon), { "User-Agent": MET_USER_AGENT }), deps.now);
      const res = await deps.insertReading({ city_id: city.id, source, slot: due.slot, local_date: due.localDate, ...reading });
      if (res === "inserted") out.inserted++; else out.skipped++;
    } catch (e) {
      out.failed.push({ city_id: city.id, source, error: errorText(e) });
    }
  });

  const air = (async () => {
    if (deps.air === "no-table") return;
    out.air_due++;
    if (deps.air === "present") { out.air_skipped++; return; }
    try {
      const row = parseAirQuality(await deps.getJson(airQualityUrl(city.lat, city.lon)));
      const res = await deps.insertAir({ city_id: city.id, local_date: due.localDate, slot: due.slot, ...row });
      if (res === "inserted") out.air_inserted++; else out.air_skipped++;
    } catch (e) {
      out.failed.push({ city_id: city.id, source: "air-quality", slot: due.slot, error: errorText(e) });
    }
  })();

  const sea = (async () => {
    if (deps.sea === "no-table") return;
    out.sea_due++;
    if (deps.sea === "present") { out.sea_skipped++; return; }
    try {
      const row = parseMarine(await deps.getJson(marineUrl(city.lat, city.lon)), city, deps.now);
      const res = await deps.insertSea({ city_id: city.id, local_date: due.localDate, slot: due.slot, ...row });
      if (res === "inserted") out.sea_inserted++; else out.sea_skipped++;
    } catch (e) {
      out.failed.push({ city_id: city.id, source: "marine", slot: due.slot, error: errorText(e) });
    }
  })();

  // When both daily steps need a request they share one reply; each still parses and stores its own part of it.
  const toFetch = (state: AirState) => state === "absent" || state === "unknown";
  const bothDaily = toFetch(deps.precip) && toFetch(deps.sunshine);
  let shared: Promise<unknown> | null = null;
  const getDaily = (vars: readonly string[], date: string) => {
    if (!bothDaily) return deps.getJson(dailyUrl(vars, city.lat, city.lon, city.timezone, date));
    return shared ??= deps.getJson(dailyUrl([...PRECIP_VARS, ...SUNSHINE_VARS], city.lat, city.lon, city.timezone, date));
  };

  const precip = (async () => {
    const date = precipDate(due);
    if (!date || deps.precip === "no-table") return;
    out.precip_due++;
    if (deps.precip === "present") { out.precip_skipped++; return; }
    try {
      const row = parseDailyPrecip(await getDaily(PRECIP_VARS, date), date);
      const res = await deps.insertPrecip({ city_id: city.id, local_date: date, ...row });
      if (res === "inserted") out.precip_inserted++; else out.precip_skipped++;
    } catch (e) {
      out.failed.push({ city_id: city.id, source: "precip", slot: due.slot, error: errorText(e) });
    }
  })();

  const sunshine = (async () => {
    const date = sunshineDate(due);
    if (!date || deps.sunshine === "no-table") return;
    out.sun_due++;
    if (deps.sunshine === "present") { out.sun_skipped++; return; }
    try {
      const row = parseSunshine(await getDaily(SUNSHINE_VARS, date), date);
      const res = await deps.insertSunshine({ city_id: city.id, local_date: date, ...row });
      if (res === "inserted") out.sun_inserted++; else out.sun_skipped++;
    } catch (e) {
      out.failed.push({ city_id: city.id, source: "sunshine", slot: due.slot, error: errorText(e) });
    }
  })();

  await Promise.all([...weather, air, sea, precip, sunshine]);
  return out;
}

// --- Satellite pictures (spec 0009) ---

// NASA GIBS WMS, keyless and public domain. Layer names were checked against GetCapabilities on 2026-11-02.
// Both layers are daily global mosaics from the NOAA-20 polar orbiter, which passes about 1:30pm and 1:30am local
// solar time. GIBS has no global sub-daily infrared layer (its geostationary layers leave out Europe, Africa and
// western Asia), so the night picture also comes from the polar orbiter: the infrared pass of the night of date D.
export const GIBS_WMS = "https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi";
export const PICTURE_LAYERS: Record<Slot, { layer: string; passHour: number }> = {
  day: { layer: "VIIRS_NOAA20_CorrectedReflectance_TrueColor", passHour: 13.5 },
  night: { layer: "VIIRS_NOAA20_Brightness_Temp_BandI5_Night", passHour: 1.5 }
};
// Coastlines, drawn on top so the area is recognisable (GIBS's Reference_Features_15m borders barely show at this
// scale). It has no time dimension.
export const PICTURE_OVERLAY = "Coastlines_15m";
export const PICTURE_SIZE = 512;
// GIBS answers a time or place with no data with a blank JPEG of about 2 KB (more with the overlay drawn on it).
export const MIN_PICTURE_BYTES = 4096;
export const PICTURE_BUCKET = "city-pictures";

export interface Box { minLat: number; minLon: number; maxLat: number; maxLon: number }

export interface PicturePlan {
  slot: Slot;
  localDate: string; // the date the picture is stored under
  layer: string;
  time: string; // the TIME asked of GIBS, a UTC date
  box: Box;
  path: string; // object name in the bucket
}

const HALF_KM = 150;
const KM_PER_DEG_LAT = 111.32;
const MAX_HALF_LON = 20;

// About 300 x 300 km centred on the city. Latitudes are clamped to +-90; a box that would cross +-180 longitude is
// shifted inward rather than wrapped, so the city is then off centre.
export function pictureBox(lat: number, lon: number): Box {
  const halfLat = HALF_KM / KM_PER_DEG_LAT;
  const cos = Math.cos(lat * Math.PI / 180);
  const halfLon = cos > 0 ? Math.min(halfLat / cos, MAX_HALF_LON) : MAX_HALF_LON;
  let minLon = lon - halfLon, maxLon = lon + halfLon;
  if (maxLon > 180) { minLon -= maxLon - 180; maxLon = 180; }
  if (minLon < -180) { maxLon += -180 - minLon; minLon = -180; }
  return {
    minLat: round4(Math.max(-90, lat - halfLat)), minLon: round4(minLon),
    maxLat: round4(Math.min(90, lat + halfLat)), maxLon: round4(maxLon)
  };
}

// The GIBS day (a UTC date) that holds the polar orbiter's pass near passHour local solar time on localDate.
// For most places that is localDate itself; near the date line the pass falls on the UTC day before or after.
export function passDate(localDate: string, lon: number, passHour: number): string {
  const [y, m, d] = localDate.split("-").map(Number);
  const ms = Date.UTC(y, m - 1, d) + (passHour - lon / 15) * 3600e3;
  return new Date(ms).toISOString().slice(0, 10);
}

// WMS 1.3.0 GetMap. With EPSG:4326, BBOX is minLat,minLon,maxLat,maxLon. No key or login.
export function pictureUrl(layers: string[], box: Box, time: string): string {
  return GIBS_WMS + "?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0" +
    "&LAYERS=" + layers.join(",") + "&STYLES=" +
    "&CRS=EPSG:4326&BBOX=" + [box.minLat, box.minLon, box.maxLat, box.maxLon].join(",") +
    "&WIDTH=" + PICTURE_SIZE + "&HEIGHT=" + PICTURE_SIZE + "&FORMAT=image/jpeg&TIME=" + time;
}

export const picturePath = (cityId: number, localDate: string, slot: Slot) => cityId + "/" + localDate + "/" + slot + ".jpg";

// The pictures to fetch for a city at this run: only in the night window, both slots of the previous local date,
// because GIBS publishes each pass a few hours after it happens. Other runs fetch nothing.
export function picturePlan(cityId: number, lat: number, lon: number, due: Due): PicturePlan[] {
  if (due.slot !== "night") return [];
  const [y, m, d] = due.localDate.split("-").map(Number);
  const date = new Date(Date.UTC(y, m - 1, d - 1)).toISOString().slice(0, 10);
  const box = pictureBox(lat, lon);
  return (["day", "night"] as Slot[]).map(slot => ({
    slot, localDate: date, layer: PICTURE_LAYERS[slot].layer, time: passDate(date, lon, PICTURE_LAYERS[slot].passHour),
    box, path: picturePath(cityId, date, slot)
  }));
}

// Why a GIBS reply can't be stored, or null when it's a usable JPEG. GIBS sends XML errors with status 200.
export function pictureProblem(contentType: string | null, body: Uint8Array): string | null {
  const type = (contentType || "").split(";")[0].trim().toLowerCase();
  if (type !== "image/jpeg") return "not a JPEG: " + (type || "no content type");
  if (body.length < 2 || body[0] !== 0xff || body[1] !== 0xd8) return "not a JPEG: bad header";
  if (body.length < MIN_PICTURE_BYTES) return "blank picture (" + body.length + " bytes)";
  return null;
}
