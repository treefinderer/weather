// Demo logic (spec 0017): the two read-only demo endpoints, their validation, the allow-listed reply shapes and the
// per-instance cache. No network or database access of its own: index.ts passes in read-only data calls (there is no
// write call in Deps at all), so logic_test.ts can drive every case with fixture rows.
// No reply contains a user id, an email, a profile, notification or alert data, user_cities.added_at or a raw column:
// every row is copied through an allow-list, whatever the data calls return.
// Spec 0022 adds sea surface temperature: one more optional read in each reply, like air quality.
// Specs 0023 and 0027 add the daily precipitation totals (history only) and sunshine totals (both replies), read like sea.

export const SITE_ORIGIN = "https://treefinderer.github.io";
export const LOCAL_ORIGIN = "http://localhost:8000";
export const MAX_CITIES = 10;
export const PAGE_SIZE = 1000;        // PostgREST's default row cap, as in History
export const MAX_PAGES = 10;          // a safety stop, as in History
export const MAX_DAYS = 366;          // History's MAX_DAYS
export const CACHE_MS = 10 * 60e3;    // data changes only twice a day
export const CACHE_MAX = 200;         // entries kept per instance; the oldest goes first
export const SIGN_SECONDS = 2 * 3600; // longer than any cache, so a cached reply never hands out an expired URL
export const CACHE_CONTROL = "public, max-age=600";

// The only columns that ever leave the function.
export const CITY_COLS = ["id", "name", "admin1", "country", "lat", "lon", "timezone",
  "webcam_status", "webcam_title", "webcam_page_url", "webcam_player_url"] as const;
export const READING_COLS = ["source", "slot", "local_date", "temperature_c", "feels_like_c", "humidity_pct", "wind_speed_ms",
  "precipitation_mm", "weather_code"] as const;
export const AIR_COLS = ["local_date", "slot", "european_aqi", "pm2_5_ugm3"] as const;
export const AIR_EXTRA_COLS = ["uv_index", "alder_pollen", "birch_pollen", "grass_pollen"] as const;
export const SEA_COLS = ["local_date", "slot", "sea_surface_temperature_c"] as const;
export const PRECIP_COLS = ["local_date", "precip_mm", "snow_cm"] as const;
export const SUN_COLS = ["local_date", "sunshine_s"] as const;
export const PIC_COLS = ["local_date", "slot", "layer", "bbox"] as const;

// deno-lint-ignore no-explicit-any
type Row = Record<string, any>;

// Rows as the data calls return them. city_id and storage_path are used here and never copied into a reply.
export interface PictureRow { city_id: number; local_date: string; slot: string; layer: string; bbox: number[] | null; storage_path: string }

// Read-only data access. Each call throws when the read fails; a table that doesn't exist yet (before its migration)
// throws an error whose code is PGRST205 or 42P01. Page calls return rows start..start+PAGE_SIZE-1.
export interface Deps {
  env(name: string): string | undefined;
  followedCities(userId: string): Promise<Row[]>;            // the user's cities in followed order, at most MAX_CITIES
  latestReadings(cityIds: number[]): Promise<Row[]>;
  latestAir(cityIds: number[]): Promise<Row[]>;
  latestPictures(cityIds: number[]): Promise<PictureRow[]>;
  latestSea(cityIds: number[]): Promise<Row[]>;
  latestSunshine(cityIds: number[]): Promise<Row[]>;
  readings(cityId: number, from: string, to: string, start: number): Promise<Row[]>;
  air(cityId: number, from: string, to: string, start: number): Promise<Row[]>;
  pictures(cityId: number, from: string, to: string, start: number): Promise<PictureRow[]>;
  sea(cityId: number, from: string, to: string, start: number): Promise<Row[]>;
  precip(cityId: number, from: string, to: string, start: number): Promise<Row[]>;
  sunshine(cityId: number, from: string, to: string, start: number): Promise<Row[]>;
  sign(paths: string[], seconds: number): Promise<Record<string, string>>;  // storage path -> signed URL
  cache?: Cache;
  now?: () => Date;
  log?: (...args: unknown[]) => void;
}

// --- Cache ---

export interface Cache { get(key: string, now: number): unknown; set(key: string, value: unknown, now: number): void }

// An in-memory cache of finished reply bodies, CACHE_MS per entry. Only successful, complete replies go in.
export function makeCache(ms = CACHE_MS, max = CACHE_MAX): Cache {
  const map = new Map<string, { at: number; value: unknown }>();
  return {
    get(key, now) {
      const hit = map.get(key);
      if (!hit) return undefined;
      if (now - hit.at >= ms) { map.delete(key); return undefined; }
      return hit.value;
    },
    set(key, value, now) {
      map.delete(key);
      map.set(key, { at: now, value });
      while (map.size > max) map.delete(map.keys().next().value!);
    }
  };
}

// --- Shapes ---

// A copy of row with only the listed keys that it has.
export function pick(row: Row | null | undefined, cols: readonly string[]): Row {
  const out: Row = {};
  if (!row || typeof row !== "object") return out;
  for (const k of cols) if (Object.prototype.hasOwnProperty.call(row, k)) out[k] = row[k];
  return out;
}
const airCols = (row: Row) => (AIR_EXTRA_COLS.some(k => k in row) ? [...AIR_COLS, ...AIR_EXTRA_COLS] : AIR_COLS);
const airOut = (row: Row) => pick(row, airCols(row));
const picOut = (p: PictureRow, urls: Record<string, string> | null) =>
  ({ ...pick(p, PIC_COLS), url: (urls && urls[p.storage_path]) || null });

// --- Dates ---

export function parseIso(s: string | null): Date | null {
  if (!s || !/^\d{4}-\d{2}-\d{2}$/.test(s)) return null;
  const d = new Date(Date.UTC(+s.slice(0, 4), +s.slice(5, 7) - 1, +s.slice(8, 10)));
  return d.toISOString().slice(0, 10) === s ? d : null;
}
export const span = (from: Date, to: Date) => Math.round((to.getTime() - from.getTime()) / 864e5) + 1;

// The history query { city, from, to }, null for the summary, or "bad" for anything else.
export function parseQuery(url: URL): { city: number; from: string; to: string } | null | "bad" {
  const p = url.searchParams;
  if (!p.has("city") && !p.has("from") && !p.has("to")) return null;
  const city = p.get("city") || "", from = p.get("from"), to = p.get("to");
  if (!/^\d{1,15}$/.test(city) || Number(city) <= 0) return "bad";
  const f = parseIso(from), t = parseIso(to);
  if (!f || !t || f > t || span(f, t) > MAX_DAYS) return "bad";
  return { city: Number(city), from: from!, to: to! };
}

// --- CORS (as in chat) ---

export function cors(origin: string | null, siteOrigin = SITE_ORIGIN): Record<string, string> {
  const allowed = origin === siteOrigin || origin === LOCAL_ORIGIN ? origin : siteOrigin;
  return {
    "Access-Control-Allow-Origin": allowed,
    "Access-Control-Allow-Methods": "GET, OPTIONS",
    "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin"
  };
}

// --- Loading ---

const message = (e: unknown) => (e instanceof Error ? e.message : String(e));

// True when a read failed only because the table or view doesn't exist yet (as in collect's isMissingTable).
export function isMissingTable(error: unknown): boolean {
  const code = error && typeof error === "object" ? (error as { code?: unknown }).code : undefined;
  return code === "PGRST205" || code === "42P01";
}

// Every page of one paged read, at most MAX_PAGES.
async function allPages<T>(fetchPage: (start: number) => Promise<T[]>): Promise<T[]> {
  const all: T[] = [];
  for (let p = 0; p < MAX_PAGES; p++) {
    const got = await fetchPage(p * PAGE_SIZE);
    const list = Array.isArray(got) ? got : [];
    all.push(...list);
    if (list.length < PAGE_SIZE) break;
  }
  return all;
}

// Signs the pictures' files in one call; null when it fails (the pictures then have no URL).
async function signAll(deps: Deps, rows: PictureRow[], log: (...a: unknown[]) => void): Promise<Record<string, string> | null> {
  const paths = rows.map(p => p.storage_path).filter(p => typeof p === "string" && p);
  if (!paths.length) return {};
  try {
    return (await deps.sign(paths, SIGN_SECONDS)) || {};
  } catch (e) {
    log("demo: signing failed:", message(e));
    return null;
  }
}

// The demo user's cities, allow-listed, in followed order, at most MAX_CITIES, one entry per id.
async function cities(deps: Deps, userId: string, cache: Cache, now: number): Promise<Row[]> {
  const hit = cache.get("cities", now) as Row[] | undefined;
  if (hit) return hit;
  const seen = new Set<number>();
  const list: Row[] = [];
  for (const r of (await deps.followedCities(userId)) || []) {
    const id = Number(r && r.id);
    if (!Number.isSafeInteger(id) || seen.has(id)) continue;
    seen.add(id);
    list.push({ ...pick(r, CITY_COLS), id });
    if (list.length >= MAX_CITIES) break;
  }
  cache.set("cities", list, now);
  return list;
}

// The summary body and whether it is complete (no optional part failed), so it may be cached.
async function summary(deps: Deps, list: Row[], log: (...a: unknown[]) => void): Promise<{ body: Row; complete: boolean }> {
  const ids = list.map(c => c.id as number);
  let complete = true;
  const optional = async <T>(what: string, fn: () => Promise<T[]>): Promise<T[] | null> => {
    try { return (await fn()) || []; } catch (e) { complete = false; log("demo: " + what + " failed:", message(e)); return null; }
  };
  // Sea (spec 0022) and sunshine (0027): a missing table is the same as no rows and keeps the reply cacheable.
  const noTable = (e: unknown): Row[] => { if (isMissingTable(e)) return []; throw e; };
  const [readings, air, pics, sea, sun] = await Promise.all([deps.latestReadings(ids), optional("latest air", () => deps.latestAir(ids)),
    optional("latest pictures", () => deps.latestPictures(ids)), optional("latest sea", () => deps.latestSea(ids).catch(noTable)),
    optional("latest sunshine", () => deps.latestSunshine(ids).catch(noTable))]);
  const picRows = (pics || []).filter(p => p && ids.includes(Number(p.city_id)) && p.storage_path);
  const urls = await signAll(deps, picRows, log);
  if (!urls) complete = false;
  const out = list.map(c => {
    const airRow = air ? air.find(a => a && Number(a.city_id) === c.id) : undefined;
    const pic = picRows.find(p => Number(p.city_id) === c.id);
    const seaRow = sea ? sea.find(r => r && Number(r.city_id) === c.id) : undefined;
    const sunRow = sun ? sun.find(r => r && Number(r.city_id) === c.id) : undefined;
    return {
      ...c,
      readings: (readings || []).filter(r => r && Number(r.city_id) === c.id).map(r => pick(r, READING_COLS)),
      // undefined (left out) when the air read failed, null when the city has no air row yet
      air: air ? (airRow ? airOut(airRow) : null) : undefined,
      picture: pic ? picOut(pic, urls) : null,
      // undefined (left out) when the sea read failed, null when the city has no sea value
      sea: sea ? (seaRow ? pick(seaRow, SEA_COLS) : null) : undefined,
      // the same rule as sea: undefined when the read failed, null when the city has no sunshine row
      sunshine: sun ? (sunRow ? pick(sunRow, SUN_COLS) : null) : undefined
    };
  });
  return { body: { cities: out }, complete };
}

async function historyBody(deps: Deps, q: { city: number; from: string; to: string }, log: (...a: unknown[]) => void) {
  let complete = true;
  // Sea (spec 0022), precip (0023) and sunshine (0027): [] before the table's migration, null when the read failed.
  const optional = (what: string, fetchPage: (start: number) => Promise<Row[]>) => allPages(fetchPage).catch(e => {
    if (isMissingTable(e)) return [] as Row[];
    complete = false; log("demo: " + what + " failed:", message(e)); return null;
  });
  const [readings, air, pics, sea, precip, sunshine] = await Promise.all([
    allPages(start => deps.readings(q.city, q.from, q.to, start)),
    allPages(start => deps.air(q.city, q.from, q.to, start)).catch(e => { complete = false; log("demo: air failed:", message(e)); return null; }),
    allPages(start => deps.pictures(q.city, q.from, q.to, start)).catch(e => { complete = false; log("demo: pictures failed:", message(e)); return [] as PictureRow[]; }),
    optional("sea", start => deps.sea(q.city, q.from, q.to, start)),
    optional("precip", start => deps.precip(q.city, q.from, q.to, start)),
    optional("sunshine", start => deps.sunshine(q.city, q.from, q.to, start))
  ]);
  const inRange = (r: Row) => r && typeof r.local_date === "string" && r.local_date >= q.from && r.local_date <= q.to;
  const picRows = (pics || []).filter(p => inRange(p) && p.storage_path);
  const urls = await signAll(deps, picRows, log);
  if (!urls) complete = false;
  return {
    body: {
      readings: readings.filter(inRange).map(r => pick(r, READING_COLS)),
      // null when the air read failed (the page then says air quality couldn't be loaded)
      air: air ? air.filter(inRange).map(airOut) : null,
      pictures: picRows.map(p => picOut(p, urls)),
      // null when the sea read failed (the page then says sea temperature couldn't be loaded)
      sea: sea ? sea.filter(inRange).map(r => pick(r, SEA_COLS)) : null,
      precip: precip ? precip.filter(inRange).map(r => pick(r, PRECIP_COLS)) : null,
      sunshine: sunshine ? sunshine.filter(inRange).map(r => pick(r, SUN_COLS)) : null
    },
    complete
  };
}

// --- The request ---

const defaultCache = makeCache();

// OPTIONS 204; any method but GET 405 (no data call); 503 without DEMO_USER_ID; 400 for a bad history query; 404 for a
// city the demo user doesn't follow; 502 when a required read fails; else 200 with Cache-Control and the allow-listed body.
export async function handle(req: Request, deps: Deps): Promise<Response> {
  const headers = cors(req.headers.get("origin"), deps.env("SITE_ORIGIN") || SITE_ORIGIN);
  const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
    status, headers: { ...headers, "Content-Type": "application/json", ...(status === 200 ? { "Cache-Control": CACHE_CONTROL } : {}) }
  });
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers });
  if (req.method !== "GET") return json({ error: "method_not_allowed" }, 405);

  let parsed: ReturnType<typeof parseQuery>;
  try { parsed = parseQuery(new URL(req.url)); } catch { parsed = "bad"; }
  if (parsed === "bad") return json({ error: "bad_request" }, 400);
  const q = parsed;
  const userId = (deps.env("DEMO_USER_ID") || "").trim();
  if (!userId) return json({ error: "unavailable" }, 503);

  const log = deps.log || (() => {});
  const cache = deps.cache || defaultCache;
  const now = (deps.now ? deps.now() : new Date()).getTime();
  const key = q ? "history|" + q.city + "|" + q.from + "|" + q.to : "summary";
  const hit = cache.get(key, now);
  if (hit) return json(hit);

  try {
    const list = await cities(deps, userId, cache, now);
    if (!q) {
      if (!list.length) return json({ error: "unavailable" }, 503);
      const { body, complete } = await summary(deps, list, log);
      if (complete) cache.set(key, body, now);
      return json(body);
    }
    if (!list.some(c => c.id === q.city)) return json({ error: "not_found" }, 404);
    const { body, complete } = await historyBody(deps, q, log);
    if (complete) cache.set(key, body, now);
    return json(body);
  } catch (e) {
    log("demo: read failed:", message(e));
    return json({ error: "unavailable" }, 502);
  }
}
