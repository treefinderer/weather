// Deno unit tests for logic.ts (spec 0002, checks 8 and 9; spec 0009, checks 2 to 5; spec 0015, checks 2 and 3; spec 0016, checks 2 and 3; spec 0022, checks 2 and 3; specs 0023 and 0027, checks 2 and 3). Run by hand (Deno isn't part of tests/run.sh):
//   deno test --allow-read supabase/functions/collect/logic_test.ts
import { assertEquals, assertThrows } from "jsr:@std/assert@1";
import {
  airQualityUrl, type CityDeps, collectCity, dailyPrecipUrl, distanceKm, dueSlot, isMissingTable, marineUrl, metUrl, parseAirQuality,
  parseDailyPrecip, parseMarine, parseMet, parseOpenMeteo, parseSunshine, passDate, PICTURE_LAYERS, pictureBox, picturePlan,
  pictureProblem, pictureUrl, precipDate, readingKey, sunshineDate, sunshineUrl
} from "./logic.ts";

const fixture = (name: string) =>
  JSON.parse(Deno.readTextFileSync(new URL("./fixtures/" + name, import.meta.url)));
const at = (iso: string) => new Date(iso);

// --- Check 8: dueSlot ---

Deno.test("dueSlot: Europe/Berlin 00:05 on the night the clocks go back is night of Oct 25", () => {
  assertEquals(dueSlot(at("2026-10-24T22:05:00Z"), "Europe/Berlin"), { slot: "night", localDate: "2026-10-25", catchUp: false });
});

Deno.test("dueSlot: Asia/Kolkata 12:35 is day of Oct 25", () => {
  assertEquals(dueSlot(at("2026-10-25T07:05:00Z"), "Asia/Kolkata"), { slot: "day", localDate: "2026-10-25", catchUp: false });
});

Deno.test("dueSlot: Asia/Kathmandu 00:50 is night", () => {
  assertEquals(dueSlot(at("2026-10-24T19:05:00Z"), "Asia/Kathmandu"), { slot: "night", localDate: "2026-10-25", catchUp: false });
});

Deno.test("dueSlot: America/New_York 14:05 is day catch-up, 15:05 is nothing", () => {
  assertEquals(dueSlot(at("2026-10-25T18:05:00Z"), "America/New_York"), { slot: "day", localDate: "2026-10-25", catchUp: true });
  assertEquals(dueSlot(at("2026-10-25T19:05:00Z"), "America/New_York"), null);
});

Deno.test("dueSlot: America/Santiago 01:05 on a day whose midnight is skipped is night of Sep 6", () => {
  assertEquals(dueSlot(at("2026-09-06T04:05:00Z"), "America/Santiago"), { slot: "night", localDate: "2026-09-06", catchUp: true });
});

Deno.test("dueSlot: hours outside both windows are nothing", () => {
  assertEquals(dueSlot(at("2026-10-25T03:05:00Z"), "UTC"), null);
  assertEquals(dueSlot(at("2026-10-25T11:05:00Z"), "UTC"), null);
  assertEquals(dueSlot(at("2026-10-25T23:05:00Z"), "UTC"), null);
});

Deno.test("dueSlot: an unknown time zone throws", () => {
  assertThrows(() => dueSlot(at("2026-10-25T00:05:00Z"), "Not/AZone"));
});

// --- Check 9: parsing ---

Deno.test("parseOpenMeteo maps current conditions and keeps the whole reply", () => {
  const body = fixture("open-meteo.json");
  const row = parseOpenMeteo(body);
  assertEquals(row, {
    observed_at: "2026-10-25T11:00:00.000Z",
    temperature_c: 14.3,
    feels_like_c: 12.1,
    humidity_pct: 72,
    wind_speed_ms: 4.2,
    precipitation_mm: 0.1,
    weather_code: "3",
    raw: body
  });
});

Deno.test("parseOpenMeteo throws when the temperature is missing", () => {
  assertThrows(() => parseOpenMeteo(fixture("open-meteo-no-temperature.json")));
  assertThrows(() => parseOpenMeteo({}));
});

Deno.test("parseMet uses the latest entry not after the run time and maps its fields", () => {
  const body = fixture("met-norway.json");
  const row = parseMet(body, at("2026-10-25T12:05:00Z"));
  const entry = body.properties.timeseries[1];
  assertEquals(row, {
    observed_at: "2026-10-25T12:00:00.000Z",
    temperature_c: 14.6,
    feels_like_c: null,
    humidity_pct: 73,
    wind_speed_ms: 4.4,
    precipitation_mm: 0.4,
    weather_code: "lightrain",
    raw: { meta: body.properties.meta, entry }
  });
  // raw holds only the chosen entry, not the timeseries.
  assertEquals("timeseries" in (row.raw as Record<string, unknown>), false);
  assertEquals(parseMet(body, at("2026-10-25T11:59:00Z")).observed_at, "2026-10-25T11:00:00.000Z");
});

Deno.test("parseMet without next_1_hours gives null precipitation and code", () => {
  const row = parseMet(fixture("met-norway-no-next-1-hours.json"), at("2026-10-25T11:05:00Z"));
  assertEquals(row.temperature_c, 13.8);
  assertEquals(row.precipitation_mm, null);
  assertEquals(row.weather_code, null);
  assertEquals(row.feels_like_c, null);
});

Deno.test("parseMet throws when the temperature is missing or no entry is due", () => {
  assertThrows(() => parseMet(fixture("met-norway-no-temperature.json"), at("2026-10-25T11:05:00Z")));
  assertThrows(() => parseMet(fixture("met-norway.json"), at("2026-10-25T10:05:00Z")));
  assertThrows(() => parseMet({}, at("2026-10-25T11:05:00Z")));
});

Deno.test("metUrl rounds coordinates to 4 decimals", () => {
  assertEquals(metUrl(48.856613, 2.352222), "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=48.8566&lon=2.3522");
});

// --- Spec 0009: satellite pictures ---

const near = (actual: number, expected: number, what: string) => {
  if (Math.abs(actual - expected) > 0.01) throw new Error(what + ": " + actual + " is not within 0.01 of " + expected);
};

Deno.test("pictureBox: lat 60, lon 10.75 is 58.65-61.35 by 8.05-13.45", () => {
  const b = pictureBox(60, 10.75);
  near(b.minLat, 58.65, "minLat");
  near(b.maxLat, 61.35, "maxLat");
  near(b.minLon, 8.05, "minLon");
  near(b.maxLon, 13.45, "maxLon");
});

Deno.test("pictureBox: a city at lon 179.5 is shifted inward, not wrapped", () => {
  const b = pictureBox(-16.5, 179.5);
  assertEquals(b.maxLon <= 180, true);
  assertEquals(b.minLon < 179.5 && b.minLon >= -180, true);
  const w = pictureBox(-16.5, -179.5);
  assertEquals(w.minLon >= -180, true);
});

Deno.test("pictureBox: latitudes are clamped at the poles and the width is capped at 40 degrees", () => {
  const b = pictureBox(89.5, 0);
  assertEquals(b.maxLat, 90);
  assertEquals(b.maxLon - b.minLon <= 40, true);
  assertEquals(pictureBox(-90, 0).minLat, -90);
});

Deno.test("pictureUrl is a keyless GIBS WMS 1.3.0 GetMap at 512 x 512 JPEG", () => {
  const url = new URL(pictureUrl([PICTURE_LAYERS.night.layer, "Coastlines_15m"], pictureBox(60, 10.75), "2026-10-25"));
  assertEquals(url.origin + url.pathname, "https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi");
  const q = url.searchParams;
  assertEquals(q.get("SERVICE"), "WMS");
  assertEquals(q.get("REQUEST"), "GetMap");
  assertEquals(q.get("VERSION"), "1.3.0");
  assertEquals(q.get("CRS"), "EPSG:4326");
  assertEquals(q.get("WIDTH"), "512");
  assertEquals(q.get("HEIGHT"), "512");
  assertEquals(q.get("FORMAT"), "image/jpeg");
  assertEquals(q.get("LAYERS"), "VIIRS_NOAA20_Brightness_Temp_BandI5_Night,Coastlines_15m");
  assertEquals(q.get("TIME"), "2026-10-25");
  assertEquals(q.get("BBOX"), "58.6525,8.0551,61.3475,13.4449");
  assertEquals([...q.keys()].some(k => /key|token|login/i.test(k)), false);
});

Deno.test("passDate: the polar orbiter's GIBS day, shifted near the date line", () => {
  assertEquals(passDate("2026-10-25", 10.75, 13.5), "2026-10-25");
  assertEquals(passDate("2026-10-25", 10.75, 1.5), "2026-10-25");
  assertEquals(passDate("2026-10-25", 179.5, 1.5), "2026-10-24");
  assertEquals(passDate("2026-10-25", -170, 13.5), "2026-10-26");
});

Deno.test("picturePlan: a night-window run plans the previous date's day and night pictures", () => {
  const plan = picturePlan(3143244, 59.91, 10.75, { slot: "night", localDate: "2026-10-26", catchUp: false });
  assertEquals(plan.map(p => [p.slot, p.localDate, p.layer, p.time, p.path]), [
    ["day", "2026-10-25", "VIIRS_NOAA20_CorrectedReflectance_TrueColor", "2026-10-25", "3143244/2026-10-25/day.jpg"],
    ["night", "2026-10-25", "VIIRS_NOAA20_Brightness_Temp_BandI5_Night", "2026-10-25", "3143244/2026-10-25/night.jpg"]
  ]);
  // The first of the month steps back into the previous month.
  assertEquals(picturePlan(1, 0, 0, { slot: "night", localDate: "2026-11-01", catchUp: true })[0].localDate, "2026-10-31");
});

Deno.test("picturePlan: the day window plans nothing", () => {
  assertEquals(picturePlan(1, 60, 10.75, { slot: "day", localDate: "2026-10-25", catchUp: false }), []);
});

Deno.test("pictureProblem: accepts a JPEG of 4 KB or more", () => {
  const jpeg = new Uint8Array(5000);
  jpeg[0] = 0xff; jpeg[1] = 0xd8;
  assertEquals(pictureProblem("image/jpeg", jpeg), null);
  assertEquals(pictureProblem("image/jpeg; charset=binary", jpeg), null);
});

Deno.test("pictureProblem: rejects GIBS's XML error, a blank JPEG and a missing content type", () => {
  const xml = Deno.readFileSync(new URL("./fixtures/gibs-error.xml", import.meta.url));
  const blank = Deno.readFileSync(new URL("./fixtures/gibs-blank.jpg", import.meta.url));
  assertEquals(typeof pictureProblem("text/xml; charset=UTF-8", xml), "string");
  assertEquals(typeof pictureProblem("image/jpeg", xml), "string");
  assertEquals(typeof pictureProblem("image/jpeg", blank), "string");
  assertEquals(typeof pictureProblem(null, blank), "string");
});

// --- Spec 0015: air quality ---

Deno.test("parseAirQuality maps the AQI, PM2.5 and PM10 with a UTC time and keeps only the current block", () => {
  const body = fixture("open-meteo-air.json");
  assertEquals(parseAirQuality(body), {
    observed_at: "2026-12-04T22:00:00.000Z",
    european_aqi: 53,
    pm2_5_ugm3: 26.2,
    pm10_ugm3: 33.2,
    uv_index: 1.35,
    alder_pollen: 4.2,
    birch_pollen: 18.6,
    grass_pollen: 0.9,
    raw: body.current
  });
});

Deno.test("parseAirQuality: a non-European city (Tokyo) still has european_aqi", () => {
  const row = parseAirQuality(fixture("open-meteo-air-tokyo.json"));
  assertEquals(row.european_aqi, 73);
  assertEquals(row.pm2_5_ugm3, 75.4);
});

Deno.test("parseAirQuality throws with no AQI and no PM2.5, and keeps whichever one is present", () => {
  assertThrows(() => parseAirQuality(fixture("open-meteo-air-empty.json")));
  assertThrows(() => parseAirQuality({}));
  const pmOnly = fixture("open-meteo-air.json");
  pmOnly.current.european_aqi = null;
  assertEquals(parseAirQuality(pmOnly).european_aqi, null);
  assertEquals(parseAirQuality(pmOnly).pm2_5_ugm3, 26.2);
});

Deno.test("airQualityUrl asks for the AQI, PM, UV and pollen in UTC, with no key", () => {
  const url = new URL(airQualityUrl(48.8566, 2.3522));
  assertEquals(url.origin + url.pathname, "https://air-quality-api.open-meteo.com/v1/air-quality");
  assertEquals(url.searchParams.get("current"), "european_aqi,pm2_5,pm10,uv_index,alder_pollen,birch_pollen,grass_pollen");
  assertEquals(url.searchParams.get("timezone"), "UTC");
  assertEquals(url.searchParams.get("latitude"), "48.8566");
  assertEquals([...url.searchParams.keys()].some(k => /key|token/i.test(k)), false);
});

Deno.test("isMissingTable is true for PGRST205 and 42P01 only", () => {
  assertEquals(isMissingTable({ code: "PGRST205", message: "Could not find the table" }), true);
  assertEquals(isMissingTable({ code: "42P01" }), true);
  assertEquals(isMissingTable({ code: "42501" }), false);
  assertEquals(isMissingTable({ code: "PGRST301" }), false);
  assertEquals(isMissingTable(null), false);
  assertEquals(isMissingTable(new Error("network")), false);
});

// collectCity with injected deps: no network or database.
const CITY = { id: 2988507, lat: 48.8566, lon: 2.3522, timezone: "Europe/Paris" };
const DUE = { slot: "day" as const, localDate: "2026-10-25", catchUp: false };
const NOW = at("2026-10-25T12:05:00Z");
const isAirUrl = (url: string) => url.startsWith("https://air-quality-api.open-meteo.com/");
const isMarineUrl = (url: string) => url.startsWith("https://marine-api.open-meteo.com/");
const isDailyUrl = (url: string) => url.startsWith("https://api.open-meteo.com/") && url.includes("&daily=");

// One daily reply with both steps' variables, as the shared request gets it.
function dailyBody() {
  const body = fixture("open-meteo-daily.json"), sun = fixture("open-meteo-sunshine.json");
  Object.assign(body.daily, { sunshine_duration: sun.daily.sunshine_duration });
  Object.assign(body.daily_units, { sunshine_duration: "s" });
  return body;
}

function fakeDeps(over: Partial<CityDeps> = {}) {
  const urls: string[] = [];
  const readings: Record<string, unknown>[] = [];
  const airs: Record<string, unknown>[] = [];
  const seas: Record<string, unknown>[] = [];
  const precips: Record<string, unknown>[] = [];
  const suns: Record<string, unknown>[] = [];
  const deps: CityDeps = {
    now: NOW,
    existing: new Set<string>(),
    air: "absent",
    sea: "absent",
    precip: "absent",
    sunshine: "absent",
    getJson: (url: string) => {
      urls.push(url);
      if (isAirUrl(url)) return Promise.resolve(fixture("open-meteo-air.json"));
      if (isMarineUrl(url)) return Promise.resolve(fixture("open-meteo-marine.json"));
      if (url.startsWith("https://api.met.no/")) return Promise.resolve(fixture("met-norway.json"));
      if (isDailyUrl(url)) return Promise.resolve(dailyBody());
      return Promise.resolve(fixture("open-meteo.json"));
    },
    insertReading: (row) => { readings.push(row); return Promise.resolve("inserted" as const); },
    insertAir: (row) => { airs.push(row); return Promise.resolve("inserted" as const); },
    insertSea: (row) => { seas.push(row); return Promise.resolve("inserted" as const); },
    insertPrecip: (row) => { precips.push(row); return Promise.resolve("inserted" as const); },
    insertSunshine: (row) => { suns.push(row); return Promise.resolve("inserted" as const); },
    ...over
  };
  return { deps, urls, readings, airs, seas, precips, suns };
}

Deno.test("collectCity: an air failure still stores both readings and lists one air-quality failure", async () => {
  const f = fakeDeps();
  const inner = f.deps.getJson;
  f.deps.getJson = (url, headers) => isAirUrl(url) ? Promise.reject(new Error("HTTP 503")) : inner(url, headers);
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.readings.length, 2);
  assertEquals(r.inserted, 2);
  assertEquals(r.failed.length, 1);
  assertEquals(r.failed[0].source, "air-quality");
  assertEquals(r.failed[0].city_id, CITY.id);
  assertEquals([r.air_due, r.air_inserted, r.air_skipped], [1, 0, 0]);
});

Deno.test("collectCity: with no air table, no air request is made and nothing is counted or listed for air", async () => {
  const f = fakeDeps({ air: "no-table" });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.some(isAirUrl), false);
  assertEquals([r.air_due, r.air_inserted, r.air_skipped], [0, 0, 0]);
  assertEquals(r.failed, []);
  assertEquals(r.inserted, 2);
});

Deno.test("collectCity: with the air row present, no air request is made and air_skipped is 1", async () => {
  const f = fakeDeps({ air: "present" });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.some(isAirUrl), false);
  assertEquals([r.air_due, r.air_inserted, r.air_skipped], [1, 0, 1]);
});

Deno.test("collectCity: with the air row absent, one air request is made and air_inserted is 1", async () => {
  const f = fakeDeps({ air: "absent" });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.filter(isAirUrl).length, 1);
  assertEquals([r.air_due, r.air_inserted, r.air_skipped], [1, 1, 0]);
  assertEquals(f.airs[0], {
    city_id: CITY.id, local_date: "2026-10-25", slot: "day",
    observed_at: "2026-12-04T22:00:00.000Z", european_aqi: 53, pm2_5_ugm3: 26.2, pm10_ugm3: 33.2,
    uv_index: 1.35, alder_pollen: 4.2, birch_pollen: 18.6, grass_pollen: 0.9,
    raw: fixture("open-meteo-air.json").current
  });
  assertEquals(r.failed, []);
});

Deno.test("collectCity: an unknown air state fetches anyway and a duplicate insert counts as skipped", async () => {
  const f = fakeDeps({ air: "unknown", insertAir: () => Promise.resolve("duplicate" as const) });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.filter(isAirUrl).length, 1);
  assertEquals([r.air_due, r.air_inserted, r.air_skipped], [1, 0, 1]);
});

Deno.test("collectCity: weather behaves as before (existing rows skipped, MET gets the User-Agent, failures listed)", async () => {
  const headers: (Record<string, string> | undefined)[] = [];
  const f = fakeDeps({ existing: new Set([readingKey(CITY.id, "open-meteo", DUE.localDate, DUE.slot)]) });
  const inner = f.deps.getJson;
  f.deps.getJson = (url, h) => { if (url.startsWith("https://api.met.no/")) headers.push(h); return inner(url, h); };
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals([r.pairs, r.inserted, r.skipped], [2, 1, 1]);
  assertEquals(f.urls.some(u => u.startsWith("https://api.open-meteo.com/")), false);
  assertEquals(typeof headers[0]?.["User-Agent"], "string");
  assertEquals(f.readings[0].source, "met-norway");
  assertEquals(f.readings[0].local_date, "2026-10-25");

  const g = fakeDeps({ insertReading: () => Promise.reject(new Error("insert: boom")) });
  const s = await collectCity(CITY, DUE, g.deps);
  assertEquals(s.failed.map(x => x.source).sort(), ["met-norway", "open-meteo"]);
  assertEquals(s.air_inserted, 1);
});

// --- Spec 0016: UV and pollen ---

Deno.test("parseAirQuality: a European city gives the UV index and all three pollen values", () => {
  const row = parseAirQuality(fixture("open-meteo-air.json"));
  assertEquals([row.uv_index, row.alder_pollen, row.birch_pollen, row.grass_pollen], [1.35, 4.2, 18.6, 0.9]);
});

// Outside Europe the live API returns pollen as null (New York, checked on 2026-12-07), which the fixture records.
Deno.test("parseAirQuality: a non-European city (Tokyo) gives the UV index and null pollen", () => {
  const row = parseAirQuality(fixture("open-meteo-air-tokyo.json"));
  assertEquals(row.uv_index, 0.05);
  assertEquals([row.alder_pollen, row.birch_pollen, row.grass_pollen], [null, null, null]);
  const zero = fixture("open-meteo-air-tokyo.json");
  Object.assign(zero.current, { alder_pollen: 0, birch_pollen: 0, grass_pollen: 0 });
  assertEquals(parseAirQuality(zero).birch_pollen, 0);
});

Deno.test("parseAirQuality: missing UV and pollen fields are null", () => {
  const body = fixture("open-meteo-air.json");
  for (const k of ["uv_index", "alder_pollen", "birch_pollen", "grass_pollen"]) delete body.current[k];
  const row = parseAirQuality(body);
  assertEquals([row.uv_index, row.alder_pollen, row.birch_pollen, row.grass_pollen], [null, null, null, null]);
});

Deno.test("parseAirQuality: UV and pollen without the AQI and PM2.5 still throw", () => {
  const body = fixture("open-meteo-air-empty.json");
  Object.assign(body.current, { uv_index: 3, alder_pollen: 1, birch_pollen: 20, grass_pollen: 5 });
  assertThrows(() => parseAirQuality(body));
});

Deno.test("collectCity: the air row carries UV and pollen, and an air failure still stores both readings", async () => {
  const f = fakeDeps({ air: "absent" });
  await collectCity(CITY, DUE, f.deps);
  const row = f.airs[0];
  assertEquals([row.uv_index, row.alder_pollen, row.birch_pollen, row.grass_pollen], [1.35, 4.2, 18.6, 0.9]);

  const g = fakeDeps({ air: "absent" });
  const inner = g.deps.getJson;
  g.deps.getJson = (url, headers) => isAirUrl(url) ? Promise.reject(new Error("HTTP 503")) : inner(url, headers);
  const r = await collectCity(CITY, DUE, g.deps);
  assertEquals(g.readings.length, 2);
  assertEquals(g.airs.length, 0);
  assertEquals(r.failed.map(x => x.source), ["air-quality"]);
});

// --- Spec 0022: sea temperature ---

const LISBON = { lat: 38.7223, lon: -9.1393 };
const MADRID = { lat: 40.4168, lon: -3.7038 };
const ROME = { lat: 41.9028, lon: 12.4964 };
const TIVOLI = { lat: 41.9637, lon: 12.7981 };
const RUN = at("2026-12-14T18:35:00Z");

Deno.test("marineUrl asks for SST and wave height in UTC, with no key", () => {
  const url = marineUrl(38.7223, -9.1393);
  assertEquals(url.startsWith("https://marine-api.open-meteo.com/v1/marine?latitude=38.7223&longitude=-9.1393"), true);
  assertEquals(url.includes("current=sea_surface_temperature,wave_height"), true);
  assertEquals(url.includes("timezone=UTC"), true);
  assertEquals(/key|token/i.test(url), false);
});

Deno.test("distanceKm: Lisbon to its grid cell is about 6.2 km", () => {
  assertEquals(Math.round(distanceKm(38.7223, -9.1393, 38.708336, -9.208328) * 10) / 10, 6.2);
});

Deno.test("parseMarine: a coastal city (Lisbon) gives the SST, wave height, a short distance and a UTC time", () => {
  const body = fixture("open-meteo-marine.json");
  const row = parseMarine(body, LISBON, RUN);
  assertEquals(row.sea_surface_temperature_c, 15.3);
  assertEquals(row.wave_height_m, 0.5);
  assertEquals(row.grid_distance_km, 6.2);
  assertEquals(row.grid_distance_km! < 25, true);
  assertEquals(row.observed_at, "2026-12-14T18:30:00.000Z");
  assertEquals(row.raw, { latitude: body.latitude, longitude: body.longitude, ...body.current });
});

Deno.test("parseMarine: an inland city (Madrid) with null SST gives a null row without throwing", () => {
  const row = parseMarine(fixture("open-meteo-marine-null.json"), MADRID, RUN);
  assertEquals([row.sea_surface_temperature_c, row.wave_height_m], [null, null]);
  assertEquals(row.observed_at, "2026-12-14T18:30:00.000Z");
});

// On 2026-12-23 the API gave Gold Coast a sea cell 19.6 km away, which the earlier 15 km limit stored as not coastal.
Deno.test("parseMarine: Gold Coast, 19.6 km from its grid cell, keeps its SST and wave height", () => {
  const body = {
    latitude: -28.041668, longitude: 153.62502,
    current: { time: "2026-12-23T02:00", interval: 900, sea_surface_temperature: 24.4, wave_height: 1.2 }
  };
  const row = parseMarine(body, { lat: -28.00029, lon: 153.43088 }, at("2026-12-23T02:05:00Z"));
  assertEquals([row.sea_surface_temperature_c, row.wave_height_m, row.grid_distance_km], [24.4, 1.2, 19.6]);
});

// Rome is about 25 km inland; the API snaps it to a sea cell 21.9 km away, within SEA_MAX_KM (accepted by the owner).
Deno.test("parseMarine: Rome, 21.9 km from its grid cell, keeps its SST and wave height", () => {
  const rome = parseMarine(fixture("open-meteo-marine-far.json"), ROME, RUN);
  assertEquals([rome.sea_surface_temperature_c, rome.wave_height_m, rome.grid_distance_km], [15.7, 0.48, 21.9]);
});

Deno.test("parseMarine: a value from a grid cell over SEA_MAX_KM away (Tivoli) gives nulls without throwing", () => {
  const tivoli = parseMarine(fixture("open-meteo-marine-far.json"), TIVOLI, RUN);
  assertEquals([tivoli.sea_surface_temperature_c, tivoli.wave_height_m], [null, null]);
  assertEquals(tivoli.grid_distance_km! > 25, true);
});

Deno.test("parseMarine throws with no current block or no time", () => {
  const body = fixture("open-meteo-marine.json");
  assertThrows(() => parseMarine({ latitude: body.latitude, longitude: body.longitude }, LISBON, RUN));
  assertThrows(() => parseMarine(null, LISBON, RUN));
  delete body.current.time;
  assertThrows(() => parseMarine(body, LISBON, RUN));
});

Deno.test("parseMarine: the hourly form uses the entry at the run's UTC hour, and throws when there is none", () => {
  const row = parseMarine(fixture("open-meteo-marine-hourly.json"), LISBON, at("2026-12-14T12:05:00Z"));
  assertEquals(row.sea_surface_temperature_c, 15.3);
  assertEquals(row.wave_height_m, 0.56);
  assertEquals(row.observed_at, "2026-12-14T12:00:00.000Z");
  assertThrows(() => parseMarine(fixture("open-meteo-marine-hourly.json"), LISBON, at("2026-12-14T18:05:00Z")));
  assertThrows(() => parseMarine({ hourly: {} }, LISBON, at("2026-12-14T12:05:00Z")));
});

Deno.test("parseMarine: an SST outside -5 to 45 is stored as null", () => {
  const body = fixture("open-meteo-marine.json");
  body.current.sea_surface_temperature = 99;
  assertEquals(parseMarine(body, LISBON, RUN).sea_surface_temperature_c, null);
});

Deno.test("collectCity: a marine failure still stores both readings and the air row, and lists one marine failure", async () => {
  const f = fakeDeps();
  const inner = f.deps.getJson;
  f.deps.getJson = (url, headers) => isMarineUrl(url) ? Promise.reject(new Error("HTTP 503")) : inner(url, headers);
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.readings.length, 2);
  assertEquals(f.airs.length, 1);
  assertEquals(r.failed.map(x => x.source), ["marine"]);
  assertEquals([r.sea_due, r.sea_inserted, r.sea_skipped], [1, 0, 0]);
});

Deno.test("collectCity: with no sea table, no marine request is made and nothing is counted for sea", async () => {
  const f = fakeDeps({ sea: "no-table" });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.some(isMarineUrl), false);
  assertEquals([r.sea_due, r.sea_inserted, r.sea_skipped], [0, 0, 0]);
  assertEquals(r.failed, []);
  assertEquals([r.inserted, r.air_inserted], [2, 1]);
});

Deno.test("collectCity: with the sea row present, no marine request is made and sea_skipped is 1", async () => {
  const f = fakeDeps({ sea: "present" });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.some(isMarineUrl), false);
  assertEquals([r.sea_due, r.sea_inserted, r.sea_skipped], [1, 0, 1]);
});

Deno.test("collectCity: with the sea row absent and an inland reply, a null row is inserted", async () => {
  const f = fakeDeps({ sea: "absent" });
  const inner = f.deps.getJson;
  const marine: string[] = [];
  f.deps.getJson = (url, headers) => {
    if (!isMarineUrl(url)) return inner(url, headers);
    marine.push(url);
    return Promise.resolve(fixture("open-meteo-marine-null.json"));
  };
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(marine.length, 1);
  assertEquals([r.sea_due, r.sea_inserted, r.sea_skipped], [1, 1, 0]);
  assertEquals(f.seas[0].city_id, CITY.id);
  assertEquals([f.seas[0].local_date, f.seas[0].slot], ["2026-10-25", "day"]);
  assertEquals([f.seas[0].sea_surface_temperature_c, f.seas[0].wave_height_m], [null, null]);
  assertEquals(r.failed, []);
});

Deno.test("collectCity: an unknown sea state fetches anyway and a duplicate insert counts as skipped", async () => {
  const f = fakeDeps({ sea: "unknown", insertSea: () => Promise.reject(new Error("insert: boom")) });
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.filter(isMarineUrl).length, 1);
  assertEquals(r.failed.map(x => x.source), ["marine"]);
  assertEquals(f.readings.length, 2);
  const g = fakeDeps({ sea: "unknown", insertSea: () => Promise.resolve("duplicate" as const) });
  const s = await collectCity(CITY, DUE, g.deps);
  assertEquals([s.sea_due, s.sea_inserted, s.sea_skipped], [1, 0, 1]);
});

// --- Specs 0023 and 0027: daily precipitation and sunshine totals ---

const NIGHT = { slot: "night" as const, localDate: "2026-12-15", catchUp: false };
const PRECIP_DAILY = "&daily=precipitation_sum,rain_sum,showers_sum,snowfall_sum";

Deno.test("precipDate and sunshineDate: the day before for night (across a month and a year), nothing for day", () => {
  for (const dateOf of [precipDate, sunshineDate]) {
    assertEquals(dateOf(NIGHT), "2026-12-14");
    assertEquals(dateOf({ ...NIGHT, catchUp: true }), "2026-12-14");
    assertEquals(dateOf({ ...NIGHT, localDate: "2027-01-01" }), "2026-12-31");
    assertEquals(dateOf({ ...NIGHT, localDate: "2028-03-01" }), "2028-02-29");
    assertEquals(dateOf({ ...NIGHT, slot: "day" }), null);
  }
});

Deno.test("dailyPrecipUrl and sunshineUrl ask for their variables, the encoded time zone and one date, with no key", () => {
  assertEquals(dailyPrecipUrl(40.71, -74.01, "America/New_York", "2026-12-14"),
    "https://api.open-meteo.com/v1/forecast?latitude=40.71&longitude=-74.01" + PRECIP_DAILY +
    "&timezone=America%2FNew_York&start_date=2026-12-14&end_date=2026-12-14");
  assertEquals(sunshineUrl(59.91, 10.75, "Europe/Oslo", "2026-12-14"),
    "https://api.open-meteo.com/v1/forecast?latitude=59.91&longitude=10.75&daily=sunshine_duration" +
    "&timezone=Europe%2FOslo&start_date=2026-12-14&end_date=2026-12-14");
});

Deno.test("parseDailyPrecip maps the total, rain plus showers and snow, and keeps only its own entries as raw", () => {
  assertEquals(parseDailyPrecip(dailyBody(), "2026-12-14"), {
    precip_mm: 18.2, rain_mm: 12.5, snow_cm: 4,
    raw: {
      timezone: "America/New_York",
      daily_units: { precipitation_sum: "mm", rain_sum: "mm", showers_sum: "mm", snowfall_sum: "cm" },
      daily: { time: "2026-12-14", precipitation_sum: 18.2, rain_sum: 11.4, showers_sum: 1.1, snowfall_sum: 4 }
    }
  });
  const dry = parseDailyPrecip(fixture("open-meteo-daily-dry.json"), "2026-12-14");
  assertEquals([dry.precip_mm, dry.rain_mm, dry.snow_cm], [0, 0, 0]);
});

Deno.test("parseDailyPrecip reads the entry of the asked date, not the first one", () => {
  const body = fixture("open-meteo-daily.json");
  body.daily = { time: ["2026-12-13", "2026-12-14"], precipitation_sum: [9, 2.5], rain_sum: [9, 2.5], showers_sum: [0, 0], snowfall_sum: [0, 0] };
  assertEquals(parseDailyPrecip(body, "2026-12-14").precip_mm, 2.5);
});

Deno.test("parseDailyPrecip throws without a daily block, the date, or a usable total", () => {
  assertThrows(() => parseDailyPrecip(fixture("open-meteo-daily-null.json"), "2026-12-14"));
  assertThrows(() => parseDailyPrecip(fixture("open-meteo-daily.json"), "2026-12-13"));
  assertThrows(() => parseDailyPrecip(fixture("open-meteo.json"), "2026-12-14"));
  assertThrows(() => parseDailyPrecip(null, "2026-12-14"));
  const body = fixture("open-meteo-daily.json");
  body.daily.precipitation_sum = [-1];
  assertThrows(() => parseDailyPrecip(body, "2026-12-14"));
  delete body.daily.precipitation_sum;
  assertThrows(() => parseDailyPrecip(body, "2026-12-14"));
});

Deno.test("parseDailyPrecip: missing or negative rain and snow are null, and one rain part alone is kept", () => {
  const body = fixture("open-meteo-daily.json");
  delete body.daily.showers_sum;
  body.daily.snowfall_sum = [-0.1];
  const one = parseDailyPrecip(body, "2026-12-14");
  assertEquals([one.precip_mm, one.rain_mm, one.snow_cm], [18.2, 11.4, null]);
  body.daily.rain_sum = [-2];
  assertEquals(parseDailyPrecip(body, "2026-12-14").rain_mm, null);
});

Deno.test("parseSunshine returns the seconds of the asked date, 0 included, and keeps only its own entry as raw", () => {
  assertEquals(parseSunshine(fixture("open-meteo-sunshine.json"), "2026-12-14"), {
    sunshine_s: 12345.67,
    raw: { timezone: "Europe/Oslo", daily_units: { sunshine_duration: "s" }, daily: { time: "2026-12-14", sunshine_duration: 12345.67 } }
  });
  assertEquals(parseSunshine(fixture("open-meteo-sunshine-zero.json"), "2026-12-14").sunshine_s, 0);
});

Deno.test("parseSunshine throws without a daily block, the date, or a value from 0 to 90000", () => {
  assertThrows(() => parseSunshine(fixture("open-meteo-sunshine-null.json"), "2026-12-14"));
  assertThrows(() => parseSunshine(fixture("open-meteo-sunshine.json"), "2026-12-13"));
  assertThrows(() => parseSunshine(fixture("open-meteo-daily.json"), "2026-12-14"));
  assertThrows(() => parseSunshine({}, "2026-12-14"));
  const body = fixture("open-meteo-sunshine.json");
  for (const bad of [-1, 90001, "3600", NaN]) {
    body.daily.sunshine_duration = [bad];
    assertThrows(() => parseSunshine(body, "2026-12-14"));
  }
  body.daily.sunshine_duration = [90000];
  assertEquals(parseSunshine(body, "2026-12-14").sunshine_s, 90000);
});

Deno.test("collectCity: a night run stores both daily totals for the previous date from one shared request", async () => {
  const f = fakeDeps();
  const r = await collectCity(CITY, NIGHT, f.deps);
  assertEquals(f.urls.filter(isDailyUrl), ["https://api.open-meteo.com/v1/forecast?latitude=48.8566&longitude=2.3522" +
    PRECIP_DAILY + ",sunshine_duration&timezone=Europe%2FParis&start_date=2026-12-14&end_date=2026-12-14"]);
  assertEquals(f.precips.length, 1);
  assertEquals(f.suns.length, 1);
  const { raw: _p, ...precip } = f.precips[0], { raw: _s, ...sun } = f.suns[0];
  assertEquals(precip, { city_id: CITY.id, local_date: "2026-12-14", precip_mm: 18.2, rain_mm: 12.5, snow_cm: 4 });
  assertEquals(sun, { city_id: CITY.id, local_date: "2026-12-14", sunshine_s: 12345.67 });
  assertEquals([r.precip_due, r.precip_inserted, r.precip_skipped], [1, 1, 0]);
  assertEquals([r.sun_due, r.sun_inserted, r.sun_skipped], [1, 1, 0]);
  assertEquals([r.inserted, r.air_inserted, r.sea_inserted], [2, 1, 1]);
  assertEquals(r.failed, []);
});

Deno.test("collectCity: a day run makes no daily request and counts nothing for it", async () => {
  const f = fakeDeps();
  const r = await collectCity(CITY, DUE, f.deps);
  assertEquals(f.urls.some(isDailyUrl), false);
  assertEquals([r.precip_due, r.precip_inserted, r.precip_skipped, r.sun_due, r.sun_inserted, r.sun_skipped], [0, 0, 0, 0, 0, 0]);
  assertEquals([f.precips.length, f.suns.length], [0, 0]);
});

// Each step alone (the other one's row is present or its table is missing) sends its own smaller request.
for (const other of ["present", "no-table"] as const) {
  Deno.test("collectCity: with the other daily table " + other + ", a failed request lists only the step that made it", async () => {
    for (const step of ["precip", "sunshine"] as const) {
      const f = fakeDeps(step === "precip" ? { sunshine: other } : { precip: other });
      const own = step === "precip" ? dailyPrecipUrl : sunshineUrl;
      const url = own(CITY.lat, CITY.lon, CITY.timezone, "2026-12-14");
      const inner = f.deps.getJson;
      const asked: string[] = [];
      f.deps.getJson = (u, h) => { if (!isDailyUrl(u)) return inner(u, h); asked.push(u); return Promise.reject(new Error("HTTP 503")); };
      const r = await collectCity(CITY, NIGHT, f.deps);
      assertEquals(asked, [url]);
      assertEquals(r.failed, [{ city_id: CITY.id, source: step, slot: "night", error: "HTTP 503" }]);
      assertEquals([f.readings.length, f.airs.length, f.seas.length], [2, 1, 1]);
    }
  });
}

Deno.test("collectCity: a failed shared request lists one failure per daily step and still stores everything else", async () => {
  const f = fakeDeps();
  const inner = f.deps.getJson;
  f.deps.getJson = (url, h) => isDailyUrl(url) ? Promise.reject(new Error("HTTP 503")) : inner(url, h);
  const r = await collectCity(CITY, NIGHT, f.deps);
  assertEquals(r.failed.map(x => x.source).sort(), ["precip", "sunshine"]);
  assertEquals([f.readings.length, f.airs.length, f.seas.length], [2, 1, 1]);
  assertEquals([r.precip_due, r.precip_inserted, r.precip_skipped, r.sun_due, r.sun_inserted, r.sun_skipped], [1, 0, 0, 1, 0, 0]);
});

Deno.test("collectCity: bad data or a failed insert in one daily step doesn't stop the other", async () => {
  const withBody = (change: (daily: Record<string, unknown>) => void, over: Partial<CityDeps> = {}) => {
    const f = fakeDeps(over);
    const inner = f.deps.getJson;
    const body = dailyBody();
    change(body.daily);
    f.deps.getJson = (url, h) => isDailyUrl(url) ? Promise.resolve(body) : inner(url, h);
    return f;
  };
  const noSun = withBody(d => { d.sunshine_duration = [null]; });
  assertEquals((await collectCity(CITY, NIGHT, noSun.deps)).failed.map(x => x.source), ["sunshine"]);
  assertEquals([noSun.precips.length, noSun.suns.length], [1, 0]);
  const noRain = withBody(d => { d.precipitation_sum = [null]; });
  assertEquals((await collectCity(CITY, NIGHT, noRain.deps)).failed.map(x => x.source), ["precip"]);
  assertEquals([noRain.precips.length, noRain.suns.length], [0, 1]);
  const noInsert = withBody(() => {}, { insertPrecip: () => Promise.reject(new Error("insert: boom")) });
  assertEquals((await collectCity(CITY, NIGHT, noInsert.deps)).failed.map(x => x.source), ["precip"]);
  assertEquals(noInsert.suns.length, 1);
});

Deno.test("collectCity: with no daily tables nothing is requested or counted; with both rows present both are skipped", async () => {
  const f = fakeDeps({ precip: "no-table", sunshine: "no-table" });
  const r = await collectCity(CITY, NIGHT, f.deps);
  assertEquals(f.urls.some(isDailyUrl), false);
  assertEquals([r.precip_due, r.precip_inserted, r.precip_skipped, r.sun_due, r.sun_inserted, r.sun_skipped], [0, 0, 0, 0, 0, 0]);
  assertEquals(r.failed, []);
  assertEquals([r.inserted, r.air_inserted, r.sea_inserted], [2, 1, 1]);

  const g = fakeDeps({ precip: "present", sunshine: "present" });
  const s = await collectCity(CITY, NIGHT, g.deps);
  assertEquals(g.urls.some(isDailyUrl), false);
  assertEquals([s.precip_due, s.precip_inserted, s.precip_skipped, s.sun_due, s.sun_inserted, s.sun_skipped], [1, 0, 1, 1, 0, 1]);
});

Deno.test("collectCity: unknown daily states fetch anyway and duplicate inserts count as skipped", async () => {
  const duplicate = () => Promise.resolve("duplicate" as const);
  const f = fakeDeps({ precip: "unknown", sunshine: "unknown", insertPrecip: duplicate, insertSunshine: duplicate });
  const r = await collectCity(CITY, NIGHT, f.deps);
  assertEquals(f.urls.filter(isDailyUrl).length, 1);
  assertEquals([r.precip_due, r.precip_inserted, r.precip_skipped, r.sun_due, r.sun_inserted, r.sun_skipped], [1, 0, 1, 1, 0, 1]);
});
