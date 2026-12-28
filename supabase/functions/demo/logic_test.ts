// Deno unit tests for logic.ts (spec 0017, checks 2 to 5; spec 0022, check 4; specs 0023 and 0027, check 4). Run by hand (Deno isn't part of tests/run.sh):
//   deno test --allow-read supabase/functions/demo/logic_test.ts
// The data calls are always fixtures: no test calls Supabase.
import { assert, assertEquals } from "jsr:@std/assert@1";
import { CACHE_CONTROL, type Deps, handle, makeCache, MAX_DAYS, PAGE_SIZE, type PictureRow, SIGN_SECONDS } from "./logic.ts";

const UID = "9f1c2d3e-4b5a-6c7d-8e9f-0a1b2c3d4e5f";
const EMAIL = "owner@example.com";
const NOW = new Date("2026-12-07T12:00:00Z");

// Fixture rows carrying every field that must never leave the function.
const SECRET = { user_id: UID, added_at: "2026-10-01T00:00:00Z", raw: { secret: true }, email: EMAIL, unit: "F",
  notify_enabled: true, alert_min: -5, observed_at: "2026-12-07T11:00:00Z", fetched_at: "2026-12-07T11:05:00Z" };
const CITY = (id: number, name: string) => ({ ...SECRET, id, name, admin1: "Region", country: "Norway", lat: 59.9, lon: 10.7,
  timezone: "Europe/Oslo", webcam_id: 77, webcam_status: "found", webcam_title: "Cam", webcam_page_url: "https://webcams.windy.com/webcams/77",
  webcam_player_url: "https://webcams.windy.com/webcams/public/player?webcamId=77", webcam_checked_at: "2026-12-01T00:00:00Z", webcam_failures: 0 });
const READING = (city_id: number, local_date: string, slot = "day", source = "open-meteo") => ({ ...SECRET, id: 1, city_id, source, slot,
  local_date, temperature_c: 3, feels_like_c: 1, humidity_pct: 80, wind_speed_ms: 4, precipitation_mm: 0, weather_code: "3" });
const AIR = (city_id: number, local_date: string, slot = "day") => ({ ...SECRET, id: 2, city_id, local_date, slot, european_aqi: 22,
  pm2_5_ugm3: 5.1, pm10_ugm3: 9, uv_index: 1, alder_pollen: 0, birch_pollen: 0, grass_pollen: 0 });
const PIC = (city_id: number, local_date: string, slot = "day"): PictureRow => ({ ...SECRET, id: 3, city_id, local_date, slot,
  layer: "VIIRS_SNPP_CorrectedReflectance_TrueColor", bbox: [59, 10, 61, 12], storage_path: city_id + "/" + local_date + "/" + slot + ".jpg",
  image_time: "2026-12-06", bytes: 1000 } as unknown as PictureRow);
const SEA = (city_id: number, local_date: string, slot = "day") => ({ ...SECRET, id: 4, city_id, local_date, slot,
  sea_surface_temperature_c: 18.6, wave_height_m: 0.5, grid_distance_km: 6.2 });
const PRECIP = (city_id: number, local_date: string) => ({ ...SECRET, id: 5, city_id, local_date, precip_mm: 18.2, rain_mm: 12.5, snow_cm: 4 });
const SUN = (city_id: number, local_date: string) => ({ ...SECRET, id: 6, city_id, local_date, sunshine_s: 12345 });

interface Opts {
  cities?: unknown[]; env?: Record<string, string>; failReadings?: boolean; seaError?: { code?: string; message: string };
  precipError?: { code?: string; message: string }; sunError?: { code?: string; message: string };
  history?: { readings?: unknown[]; air?: unknown[]; pictures?: PictureRow[]; sea?: unknown[]; precip?: unknown[]; sunshine?: unknown[] };
}

// Deps over fixtures, counting every data call. There is no write call to count: Deps has none.
function deps(opts: Opts = {}) {
  const calls: string[] = [];
  const env: Record<string, string> = opts.env ?? { DEMO_USER_ID: UID };
  const hist = opts.history || {};
  const pageOf = <T>(rows: T[], start: number) => rows.slice(start, start + PAGE_SIZE);
  const fail = (e: { code?: string; message: string }) => Promise.reject(Object.assign(new Error(e.message), { code: e.code }));
  const d: Deps = {
    env: n => env[n],
    followedCities: (u) => { calls.push("cities:" + u); return Promise.resolve((opts.cities ?? [CITY(2, "Oslo"), CITY(1, "Bergen")]) as never); },
    latestReadings: (ids) => {
      calls.push("latestReadings");
      if (opts.failReadings) return Promise.reject(new Error("boom"));
      return Promise.resolve(ids.flatMap(id => [READING(id, "2026-12-07"), READING(id, "2026-12-07", "night", "met-norway")]));
    },
    latestAir: (ids) => { calls.push("latestAir"); return Promise.resolve(ids.map(id => AIR(id, "2026-12-07"))); },
    latestPictures: (ids) => { calls.push("latestPictures"); return Promise.resolve(ids.map(id => PIC(id, "2026-12-06"))); },
    latestSea: (ids) => {
      calls.push("latestSea");
      if (opts.seaError) return Promise.reject(Object.assign(new Error(opts.seaError.message), { code: opts.seaError.code }));
      return Promise.resolve(ids.filter(id => id === 2).map(id => SEA(id, "2026-12-07")));
    },
    latestSunshine: (ids) => {
      calls.push("latestSunshine");
      return opts.sunError ? fail(opts.sunError) : Promise.resolve(ids.filter(id => id === 2).map(id => SUN(id, "2026-12-06")));
    },
    readings: (_id, _f, _t, start) => { calls.push("readings:" + start); return Promise.resolve(pageOf((hist.readings ?? []) as never[], start)); },
    air: (_id, _f, _t, start) => { calls.push("air:" + start); return Promise.resolve(pageOf((hist.air ?? []) as never[], start)); },
    pictures: (_id, _f, _t, start) => { calls.push("pictures:" + start); return Promise.resolve(pageOf(hist.pictures ?? [], start)); },
    sea: (_id, _f, _t, start) => {
      calls.push("sea:" + start);
      if (opts.seaError) return Promise.reject(Object.assign(new Error(opts.seaError.message), { code: opts.seaError.code }));
      return Promise.resolve(pageOf((hist.sea ?? []) as never[], start));
    },
    precip: (_id, _f, _t, start) => {
      calls.push("precip:" + start);
      return opts.precipError ? fail(opts.precipError) : Promise.resolve(pageOf((hist.precip ?? []) as never[], start));
    },
    sunshine: (_id, _f, _t, start) => {
      calls.push("sunshine:" + start);
      return opts.sunError ? fail(opts.sunError) : Promise.resolve(pageOf((hist.sunshine ?? []) as never[], start));
    },
    sign: (paths, seconds) => {
      calls.push("sign:" + seconds);
      return Promise.resolve(Object.fromEntries(paths.map(p => [p, "https://ref.supabase.co/storage/v1/object/sign/city-pictures/" + p + "?token=t"])));
    },
    cache: makeCache(),
    now: () => NOW
  };
  return { d, calls };
}

async function call(d: Deps, query = "", method = "GET") {
  const res = await handle(new Request("http://localhost/demo" + query, { method, headers: { origin: "https://treefinderer.github.io" } }), d);
  const text = await res.text();
  return { res, text, body: text ? JSON.parse(text) : null };
}
const FORBIDDEN_KEYS = ["user_id", "added_at", "raw", "email", "unit", "notify_enabled", "alert_min", "observed_at", "fetched_at",
  "storage_path", "city_id", "pm10_ugm3", "wave_height_m", "grid_distance_km", "rain_mm", "webcam_id", "webcam_checked_at", "webcam_failures", "image_time", "bytes"];
function assertClean(text: string) {
  for (const k of FORBIDDEN_KEYS) assert(!text.includes('"' + k + '"'), "reply has key " + k);
  assert(!text.includes(UID), "reply has the user id");
  assert(!text.includes(EMAIL), "reply has the email");
  assert(!text.includes("secret"), "reply has the raw column");
}

// --- Check 2: read-only ---

Deno.test("GET summary succeeds", async () => {
  const { d } = deps();
  const { res } = await call(d);
  assertEquals(res.status, 200);
});

for (const method of ["POST", "PUT", "PATCH", "DELETE", "HEAD"]) {
  Deno.test(method + " returns 405 without touching the data calls", async () => {
    const { d, calls } = deps();
    const { res } = await call(d, method === "HEAD" ? "" : "?city=1&from=2026-11-01&to=2026-11-30", method);
    assertEquals(res.status, 405);
    assertEquals(calls, []);
  });
}

Deno.test("OPTIONS returns 204 with GET-only CORS headers and no data call", async () => {
  const { d, calls } = deps();
  const { res } = await call(d, "", "OPTIONS");
  assertEquals(res.status, 204);
  assertEquals(res.headers.get("Access-Control-Allow-Methods"), "GET, OPTIONS");
  assertEquals(res.headers.get("Access-Control-Allow-Origin"), "https://treefinderer.github.io");
  assertEquals(calls, []);
});

Deno.test("Deps has no write call: every key is a read, sign, env, cache, clock or log", () => {
  const { d } = deps();
  const allowed = ["env", "followedCities", "latestReadings", "latestAir", "latestPictures", "latestSea", "latestSunshine", "readings", "air", "pictures", "sea",
    "precip", "sunshine", "sign", "cache", "now"];
  assertEquals(Object.keys(d).filter(k => !allowed.includes(k)), []);
});

Deno.test("index.ts names no write method and never selects *; logic.ts has no database client", async () => {
  const read = async (f: string) => (await Deno.readTextFile(new URL(f, import.meta.url)))
    .split("\n").filter(l => !l.trim().startsWith("//")).join("\n");
  const index = await read("./index.ts"), logic = await read("./logic.ts");
  assert(!/\.(insert|update|upsert|delete|rpc|upload|remove|move|copy)\(/.test(index), "index.ts names a write method");
  assert(!/select\(\s*["'`]\s*\*/.test(index), "index.ts selects *");
  assert(!/createClient|supabase-js/.test(logic), "logic.ts makes its own client");
});

Deno.test("without DEMO_USER_ID: 503 and no data call", async () => {
  const { d, calls } = deps({ env: {} });
  const { res, body } = await call(d);
  assertEquals(res.status, 503);
  assertEquals(body, { error: "unavailable" });
  assertEquals(calls, []);
});

// --- Check 3: allow-listed output ---

Deno.test("summary: demo cities in followed order with only allow-listed fields", async () => {
  const { d, calls } = deps();
  const { text, body } = await call(d);
  assertClean(text);
  assertEquals(body.cities.map((c: { name: string }) => c.name), ["Oslo", "Bergen"]);
  assertEquals(Object.keys(body.cities[0]).sort(), ["admin1", "air", "country", "id", "lat", "lon", "name", "picture", "readings", "sea", "sunshine", "timezone",
    "webcam_page_url", "webcam_player_url", "webcam_status", "webcam_title"].sort());
  assertEquals(body.cities[0].readings.length, 2);
  assertEquals(body.cities[0].air.uv_index, 1);
  assert(body.cities[0].picture.url.startsWith("https://"));
  assert(calls.includes("cities:" + UID));
  assert(calls.includes("sign:" + SIGN_SECONDS));
});

Deno.test("summary keeps at most 10 cities, one per id", async () => {
  const many = Array.from({ length: 12 }, (_, i) => CITY(i + 1, "C" + (i + 1)));
  const { d } = deps({ cities: [CITY(1, "C1"), ...many] });
  const { body } = await call(d);
  assertEquals(body.cities.length, 10);
  assertEquals(body.cities[1].name, "C2");
});

Deno.test("summary with no cities is 503 (the page shows the demo as unavailable)", async () => {
  const { d } = deps({ cities: [] });
  assertEquals((await call(d)).res.status, 503);
});

Deno.test("history: only allow-listed fields", async () => {
  const { d } = deps({ history: { readings: [READING(2, "2026-11-10")], air: [AIR(2, "2026-11-10")], pictures: [PIC(2, "2026-11-10")] } });
  const { res, text, body } = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assertEquals(res.status, 200);
  assertClean(text);
  assertEquals(Object.keys(body.readings[0]).sort(), ["feels_like_c", "humidity_pct", "local_date", "precipitation_mm", "slot", "source",
    "temperature_c", "weather_code", "wind_speed_ms"]);
  assertEquals(Object.keys(body.pictures[0]).sort(), ["bbox", "layer", "local_date", "slot", "url"]);
});

Deno.test("a failed required read is 502 with no detail", async () => {
  const { d } = deps({ failReadings: true });
  const { res, text } = await call(d);
  assertEquals(res.status, 502);
  assert(!text.includes("boom"));
});

// --- Check 4: history limits ---

Deno.test("history for a city the demo user doesn't follow is 404 with no detail", async () => {
  const { d, calls } = deps();
  const { res, body } = await call(d, "?city=999999999&from=2026-11-01&to=2026-11-30");
  assertEquals(res.status, 404);
  assertEquals(body, { error: "not_found" });
  assert(!calls.some(c => c.startsWith("readings")));
});

for (const [name, q] of [
  ["a bad date", "?city=2&from=2026-02-30&to=2026-03-01"],
  ["a missing date", "?city=2&from=2026-11-01"],
  ["from after to", "?city=2&from=2026-11-30&to=2026-11-01"],
  ["a span over 366 days", "?city=2&from=2025-01-01&to=2026-01-02"],
  ["a non-numeric city", "?city=abc&from=2026-11-01&to=2026-11-30"]
]) {
  Deno.test("history with " + name + " is 400 and reads nothing", async () => {
    const { d, calls } = deps();
    assertEquals((await call(d, q)).res.status, 400);
    assertEquals(calls, []);
  });
}

Deno.test("history allows exactly 366 days", async () => {
  const { d } = deps();
  const { res } = await call(d, "?city=2&from=2025-01-01&to=2026-01-01");
  assertEquals(MAX_DAYS, 366);
  assertEquals(res.status, 200);
});

Deno.test("history returns readings, air and signed pictures for that period only", async () => {
  const { d } = deps({ history: {
    readings: [READING(2, "2026-11-10"), READING(2, "2026-12-01")],
    air: [AIR(2, "2026-11-10"), AIR(2, "2026-10-31")],
    pictures: [PIC(2, "2026-11-10"), PIC(2, "2026-12-02")]
  } });
  const { body } = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assertEquals(body.readings.map((r: { local_date: string }) => r.local_date), ["2026-11-10"]);
  assertEquals(body.air.map((r: { local_date: string }) => r.local_date), ["2026-11-10"]);
  assertEquals(body.pictures.length, 1);
  assert(body.pictures[0].url.includes("2/2026-11-10/day.jpg"));
});

Deno.test("history pages readings like History (a full page asks for the next)", async () => {
  const rows = Array.from({ length: PAGE_SIZE + 5 }, () => READING(2, "2026-11-10"));
  const { d, calls } = deps({ history: { readings: rows } });
  const { body } = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assertEquals(calls.filter(c => c.startsWith("readings:")), ["readings:0", "readings:" + PAGE_SIZE]);
  assertEquals(body.readings.length, PAGE_SIZE + 5);
});

// --- Check 5: caching ---

Deno.test("two identical summary requests within 10 minutes call the data once; both have Cache-Control", async () => {
  const { d, calls } = deps();
  const a = await call(d);
  const before = calls.length;
  const b = await call(d);
  assertEquals(calls.length, before);
  assertEquals(a.text, b.text);
  assertEquals(a.res.headers.get("Cache-Control"), CACHE_CONTROL);
  assertEquals(b.res.headers.get("Cache-Control"), "public, max-age=600");
});

Deno.test("two identical history requests call the data once; another period calls again", async () => {
  const { d, calls } = deps({ history: { readings: [READING(2, "2026-11-10")] } });
  await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  const n = calls.length;
  const again = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assertEquals(calls.length, n);
  assertEquals(again.res.headers.get("Cache-Control"), CACHE_CONTROL);
  await call(d, "?city=2&from=2026-10-01&to=2026-11-30");
  assert(calls.length > n);
});

Deno.test("after 10 minutes the data is read again", async () => {
  const { d, calls } = deps();
  let now = NOW.getTime();
  d.now = () => new Date(now);
  await call(d);
  const n = calls.length;
  now += 10 * 60e3;
  await call(d);
  assert(calls.length > n);
});

Deno.test("errors are not cached and carry no Cache-Control", async () => {
  const { d, calls } = deps({ failReadings: true });
  const a = await call(d);
  assertEquals(a.res.headers.get("Cache-Control"), null);
  const n = calls.length;
  await call(d);
  assert(calls.length > n);
});

// --- Spec 0022, check 4: sea temperature ---

Deno.test("summary: sea is the allow-listed latest row, or null for a city without one", async () => {
  const { d } = deps();
  const { text, body } = await call(d);
  assertClean(text);
  assertEquals(body.cities[0].sea, { local_date: "2026-12-07", slot: "day", sea_surface_temperature_c: 18.6 });
  assertEquals(body.cities[1].sea, null);
});

Deno.test("history: sea has only local_date, slot and the SST, for that period only", async () => {
  const { d } = deps({ history: { sea: [SEA(2, "2026-11-10"), SEA(2, "2026-10-31")] } });
  const { text, body } = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assertClean(text);
  assertEquals(body.sea, [{ local_date: "2026-11-10", slot: "day", sea_surface_temperature_c: 18.6 }]);
});

Deno.test("a missing sea table gives sea null per city and an empty history list, and both replies are cached", async () => {
  for (const code of ["PGRST205", "42P01"]) {
    const { d, calls } = deps({ seaError: { code, message: "relation does not exist" } });
    const a = await call(d);
    assertEquals(a.res.status, 200);
    assertEquals(a.body.cities.map((c: { sea: unknown }) => c.sea), [null, null]);
    const h = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
    assertEquals(h.body.sea, []);
    const n = calls.length;
    await call(d);
    await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
    assertEquals(calls.length, n);
  }
});

Deno.test("any other sea error leaves sea out of the summary, sets it to null in history, and nothing is cached", async () => {
  const logged: unknown[][] = [];
  const { d, calls } = deps({ seaError: { code: "57014", message: "timeout" } });
  d.log = (...a) => { logged.push(a); };
  const a = await call(d);
  assertEquals(a.res.status, 200);
  assertEquals("sea" in a.body.cities[0], false);
  assertEquals(a.body.cities[0].readings.length, 2);
  const h = await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assertEquals(h.body.sea, null);
  assert(logged.some(l => String(l[0]).includes("sea")));
  const n = calls.length;
  await call(d);
  await call(d, "?city=2&from=2026-11-01&to=2026-11-30");
  assert(calls.length > n + 2);
});

// --- Specs 0023 and 0027, check 4: daily precipitation and sunshine totals ---

const NOV = "?city=2&from=2026-11-01&to=2026-11-30";

Deno.test("history: precip and sunshine have only their allow-listed columns, for that period only", async () => {
  const { d } = deps({ history: {
    precip: [PRECIP(2, "2026-11-10"), PRECIP(2, "2026-10-31")], sunshine: [SUN(2, "2026-11-10"), SUN(2, "2026-12-01")]
  } });
  const { text, body } = await call(d, NOV);
  assertClean(text);
  assertEquals(body.precip, [{ local_date: "2026-11-10", precip_mm: 18.2, snow_cm: 4 }]);
  assertEquals(body.sunshine, [{ local_date: "2026-11-10", sunshine_s: 12345 }]);
});

Deno.test("summary: sunshine is the allow-listed latest row, or null for a city without one, and there is no precip", async () => {
  const { d } = deps();
  const { text, body } = await call(d);
  assertClean(text);
  assertEquals(body.cities[0].sunshine, { local_date: "2026-12-06", sunshine_s: 12345 });
  assertEquals(body.cities[1].sunshine, null);
  assert(!text.includes("precip_mm") && !("precip" in body.cities[0]));
});

Deno.test("missing daily tables give empty history lists and null sunshine per city, and both replies are cached", async () => {
  for (const code of ["PGRST205", "42P01"]) {
    const missing = { code, message: "relation does not exist" };
    const { d, calls } = deps({ precipError: missing, sunError: missing });
    const a = await call(d);
    assertEquals(a.res.status, 200);
    assertEquals(a.body.cities.map((c: { sunshine: unknown }) => c.sunshine), [null, null]);
    const h = await call(d, NOV);
    assertEquals([h.body.precip, h.body.sunshine], [[], []]);
    const n = calls.length;
    await call(d);
    await call(d, NOV);
    assertEquals(calls.length, n);
  }
});

Deno.test("any other precip error gives precip null and an uncached history; sunshine and the summary are unaffected", async () => {
  const logged: unknown[][] = [];
  const { d, calls } = deps({ precipError: { code: "57014", message: "timeout" }, history: { sunshine: [SUN(2, "2026-11-10")] } });
  d.log = (...a) => { logged.push(a); };
  const h = await call(d, NOV);
  assertEquals(h.res.status, 200);
  assertEquals(h.body.precip, null);
  assertEquals(h.body.sunshine.length, 1);
  assertEquals(logged, [["demo: precip failed:", "timeout"]]);
  await call(d, NOV);
  assertEquals(calls.filter(c => c === "precip:0").length, 2);
  await call(d);
  await call(d);
  assertEquals(calls.filter(c => c === "latestReadings").length, 1);
});

Deno.test("any other sunshine error leaves it out of the summary, sets it to null in history, and nothing is cached", async () => {
  const logged: unknown[][] = [];
  const { d, calls } = deps({ sunError: { code: "57014", message: "timeout" }, history: { precip: [PRECIP(2, "2026-11-10")] } });
  d.log = (...a) => { logged.push(a); };
  const a = await call(d);
  assertEquals(a.res.status, 200);
  assertEquals("sunshine" in a.body.cities[0], false);
  assertEquals(a.body.cities[0].sea.sea_surface_temperature_c, 18.6);
  const h = await call(d, NOV);
  assertEquals(h.body.sunshine, null);
  assertEquals(h.body.precip.length, 1);
  assertEquals(logged, [["demo: latest sunshine failed:", "timeout"], ["demo: sunshine failed:", "timeout"]]);
  await call(d);
  await call(d, NOV);
  assertEquals(calls.filter(c => c === "latestSunshine").length, 2);
  assertEquals(calls.filter(c => c === "sunshine:0").length, 2);
});
