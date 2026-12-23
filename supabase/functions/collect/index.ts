// Collector Edge Function (spec 0002). pg_cron calls it at minute 5 of every UTC hour with the x-collect-secret
// header. For each followed city whose local hour is in the 12am or 12pm window, it fetches the sources that
// have no row yet for that slot and stores one reading per source. Deploy with JWT verification off.
// Spec 0009: in the night window it then stores the previous date's day and night satellite pictures from NASA GIBS,
// once per city and shared by every follower. A picture failure never blocks or undoes a reading.
// Spec 0015: at the same runs it also stores one Open-Meteo air quality row per city and slot (collectCity in logic.ts).
// Before the 0007 migration has run, the air step is skipped quietly.
// Spec 0022: the same for sea surface temperature from Open-Meteo Marine, skipped quietly before migration 0009.
// Specs 0023 and 0027: at the 12am run it also stores the finished day's precipitation and sunshine totals, one row per
// city and date in each table. Each is skipped quietly before its migration (0010, 0011).
import { createClient } from "npm:@supabase/supabase-js@2.45.4";
import {
  type AirState, type City, collectCity, dueSlot, type Failure, type InsertResult, isMissingTable, MET_USER_AGENT,
  PICTURE_BUCKET, PICTURE_OVERLAY, pictureProblem, picturePlan, pictureUrl, precipDate, readingKey,
  sunshineDate, type Due, type PicturePlan
} from "./logic.ts";

const FETCH_TIMEOUT_MS = 10000;
const PICTURE_TIMEOUT_MS = 15000;
const CITIES_AT_A_TIME = 5;

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

// Compares two strings in time that doesn't depend on where they first differ.
function sameSecret(a: string, b: string): boolean {
  const x = new TextEncoder().encode(a), y = new TextEncoder().encode(b);
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] ?? 0) ^ (y[i] ?? 0);
  return diff === 0;
}

async function getJson(url: string, headers: Record<string, string> = {}): Promise<unknown> {
  const res = await fetch(url, { headers, signal: AbortSignal.timeout(FETCH_TIMEOUT_MS) });
  if (!res.ok) {
    await res.body?.cancel();
    throw new Error("HTTP " + res.status);
  }
  return await res.json();
}

// One GetMap request. Throws on a network error, the timeout, a non-2xx status, or a reply that isn't a usable JPEG.
async function getPicture(url: string, signal: AbortSignal): Promise<Uint8Array> {
  const res = await fetch(url, { headers: { "User-Agent": MET_USER_AGENT }, signal });
  if (!res.ok) {
    await res.body?.cancel();
    throw new Error("HTTP " + res.status);
  }
  const body = new Uint8Array(await res.arrayBuffer());
  const problem = pictureProblem(res.headers.get("content-type"), body);
  if (problem) throw new Error(problem);
  return body;
}

// The base layer alone first: a blank reply is small only without the overlay (coastlines drawn on black are bigger
// than the blank limit). Then base plus overlay, which is what is stored; if only that request fails, the base is kept.
async function fetchPicture(plan: PicturePlan): Promise<Uint8Array> {
  const signal = AbortSignal.timeout(PICTURE_TIMEOUT_MS);
  const base = await getPicture(pictureUrl([plan.layer], plan.box, plan.time), signal);
  try {
    return await getPicture(pictureUrl([plan.layer, PICTURE_OVERLAY], plan.box, plan.time), signal);
  } catch (e) {
    console.error("collect: overlay failed for " + plan.path + ", keeping the base layer:", message(e));
    return base;
  }
}

const picKey = (cityId: number, localDate: string, slot: string) => [cityId, localDate, slot].join("|");
const message = (e: unknown) => (e instanceof Error ? e.message : String(e));

Deno.serve(async (req) => {
  const secret = Deno.env.get("COLLECT_SECRET") || "";
  const given = req.headers.get("x-collect-secret") || "";
  if (!secret || !given || !sameSecret(given, secret)) return json({ error: "unauthorized" }, 401);

  // The service role bypasses RLS; Supabase provides both values to every function.
  const db = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
    auth: { persistSession: false, autoRefreshToken: false }
  });
  const now = new Date();
  const failed: Failure[] = [];

  // Only cities that at least one user follows right now.
  const list = await db.from("cities").select("id, lat, lon, timezone, user_cities!inner(city_id)");
  if (list.error) {
    console.error("collect: can't read the city list", list.error);
    return json({ error: "can't read the city list" }, 500);
  }

  const due: { city: City; slot: Due }[] = [];
  for (const c of (list.data || []) as City[]) {
    try {
      const slot = dueSlot(now, c.timezone);
      if (slot) due.push({ city: { id: c.id, lat: c.lat, lon: c.lon, timezone: c.timezone }, slot });
    } catch (e) {
      failed.push({ city_id: c.id, source: null, error: "bad timezone: " + message(e) });
    }
  }

  // Rows that already exist for the due slots. If this read fails, fetch anyway: the insert ignores duplicates.
  const existing = new Set<string>();
  if (due.length) {
    const ids = due.map(d => d.city.id);
    const dates = [...new Set(due.map(d => d.slot.localDate))];
    const have = await db.from("readings").select("city_id, source, local_date, slot").in("city_id", ids).in("local_date", dates);
    if (have.error) console.error("collect: can't read existing readings", have.error);
    for (const r of have.data || []) existing.add(readingKey(r.city_id, r.source, r.local_date, r.slot));
  }

  // Air quality (spec 0015) and sea temperature (spec 0022) rows that already exist for the due slots, keyed like
  // pictures by city, date and slot. A missing table means the migration hasn't run: skip that step entirely.
  // Any other failed read means fetch anyway.
  async function slotStates(table: string): Promise<(city: City, slot: Due) => AirState> {
    const have = new Set<string>();
    let read: "ok" | "no-table" | "failed" = "ok";
    if (due.length) {
      const ids = due.map(d => d.city.id);
      const dates = [...new Set(due.map(d => d.slot.localDate))];
      const res = await db.from(table).select("city_id, local_date, slot").in("city_id", ids).in("local_date", dates);
      if (res.error) {
        read = isMissingTable(res.error) ? "no-table" : "failed";
        if (read === "failed") console.error("collect: can't read existing " + table, res.error);
      }
      for (const r of res.data || []) have.add(picKey(r.city_id, r.local_date, r.slot));
    }
    return (city, slot) =>
      read === "no-table" ? "no-table"
        : have.has(picKey(city.id, slot.localDate, slot.slot)) ? "present"
        : read === "failed" ? "unknown" : "absent";
  }
  const [airState, seaState] = await Promise.all([slotStates("air_quality"), slotStates("sea_temperature")]);

  // Daily totals (specs 0023 and 0027) that already exist for the night-due cities' finished dates, read the same way.
  async function dailyStates(table: string, dateOf: (due: Due) => string | null): Promise<(city: City, slot: Due) => AirState> {
    const have = new Set<string>();
    let read: "ok" | "no-table" | "failed" = "ok";
    const nights = due.filter(d => dateOf(d.slot));
    if (nights.length) {
      const ids = nights.map(d => d.city.id);
      const dates = [...new Set(nights.map(d => dateOf(d.slot)!))];
      const res = await db.from(table).select("city_id, local_date").in("city_id", ids).in("local_date", dates);
      if (res.error) {
        read = isMissingTable(res.error) ? "no-table" : "failed";
        if (read === "failed") console.error("collect: can't read existing " + table, res.error);
      }
      for (const r of res.data || []) have.add(r.city_id + "|" + r.local_date);
    }
    return (city, slot) =>
      read === "no-table" ? "no-table"
        : have.has(city.id + "|" + dateOf(slot)) ? "present"
        : read === "failed" ? "unknown" : "absent";
  }
  const [precipState, sunshineState] = await Promise.all([
    dailyStates("daily_precip", precipDate), dailyStates("daily_sunshine", sunshineDate)
  ]);

  // Pictures that already exist for the night-window cities, read the same way (a failed read means fetch anyway).
  const plans = new Map<number, PicturePlan[]>();
  for (const d of due) plans.set(d.city.id, picturePlan(d.city.id, d.city.lat, d.city.lon, d.slot));
  const havePics = new Set<string>();
  const planned = [...plans.values()].flat();
  if (planned.length) {
    const ids = [...new Set([...plans.keys()].filter(id => plans.get(id)!.length))];
    const dates = [...new Set(planned.map(p => p.localDate))];
    const have = await db.from("city_pictures").select("city_id, local_date, slot").in("city_id", ids).in("local_date", dates);
    if (have.error) console.error("collect: can't read existing pictures", have.error);
    for (const r of have.data || []) havePics.add(picKey(r.city_id, r.local_date, r.slot));
  }

  // due, inserted and skipped count (city, source) pairs: due = inserted + skipped + source failures.
  // The picture counts are separate: pictures_due = pictures_inserted + pictures_skipped + picture failures.
  // So are the air counts: air_due = air_inserted + air_skipped + air failures, and the sea, precip
  // and sun counts likewise.
  let pairs = 0, inserted = 0, skipped = 0;
  let airDue = 0, airInserted = 0, airSkipped = 0;
  let seaDue = 0, seaInserted = 0, seaSkipped = 0;
  let precipDue = 0, precipInserted = 0, precipSkipped = 0;
  let sunDue = 0, sunInserted = 0, sunSkipped = 0;
  let picsDue = 0, picsInserted = 0, picsSkipped = 0;

  // Uploads first, then the row. An object left by an earlier run whose row insert failed counts as already there,
  // and the row insert ignores duplicates, so overlapping runs can't make a second picture.
  async function storePicture(city: City, plan: PicturePlan) {
    picsDue++;
    if (havePics.has(picKey(city.id, plan.localDate, plan.slot))) { picsSkipped++; return; }
    try {
      const bytes = await fetchPicture(plan);
      const up = await db.storage.from(PICTURE_BUCKET).upload(plan.path, bytes, { contentType: "image/jpeg", upsert: false });
      // Storage answers "The resource already exists" when the object is there.
      if (up.error && !/already exists|duplicate/i.test(up.error.message)) throw new Error("upload: " + up.error.message);
      const b = plan.box;
      const res = await db.from("city_pictures")
        .upsert({ city_id: city.id, local_date: plan.localDate, slot: plan.slot, layer: plan.layer, image_time: plan.time,
          bbox: [b.minLat, b.minLon, b.maxLat, b.maxLon], storage_path: plan.path, bytes: bytes.length },
          { onConflict: "city_id,local_date,slot", ignoreDuplicates: true })
        .select("id");
      if (res.error) throw new Error("insert: " + res.error.message);
      if (res.data && res.data.length) picsInserted++; else picsSkipped++;
    } catch (e) {
      console.error("collect: city " + city.id + " picture " + plan.localDate + " " + plan.slot + " failed:", message(e));
      failed.push({ city_id: city.id, source: "gibs", slot: plan.slot, error: plan.localDate + ": " + message(e) });
    }
  }

  // An upsert that ignores duplicates: a returned id means the row was stored, none means it was already there.
  async function insertRow(table: string, onConflict: string, row: Record<string, unknown>): Promise<InsertResult> {
    const res = await db.from(table).upsert(row, { onConflict, ignoreDuplicates: true }).select("id");
    if (res.error) throw new Error("insert: " + res.error.message);
    return res.data && res.data.length ? "inserted" : "duplicate";
  }

  async function runCity({ city, slot }: { city: City; slot: Due }) {
    const r = await collectCity(city, slot, {
      now, existing, air: airState(city, slot), sea: seaState(city, slot),
      precip: precipState(city, slot), sunshine: sunshineState(city, slot), getJson,
      insertReading: row => insertRow("readings", "city_id,source,local_date,slot", row),
      insertAir: row => insertRow("air_quality", "city_id,local_date,slot", row),
      insertSea: row => insertRow("sea_temperature", "city_id,local_date,slot", row),
      insertPrecip: row => insertRow("daily_precip", "city_id,local_date", row),
      insertSunshine: row => insertRow("daily_sunshine", "city_id,local_date", row)
    });
    pairs += r.pairs; inserted += r.inserted; skipped += r.skipped;
    airDue += r.air_due; airInserted += r.air_inserted; airSkipped += r.air_skipped;
    seaDue += r.sea_due; seaInserted += r.sea_inserted; seaSkipped += r.sea_skipped;
    precipDue += r.precip_due; precipInserted += r.precip_inserted; precipSkipped += r.precip_skipped;
    sunDue += r.sun_due; sunInserted += r.sun_inserted; sunSkipped += r.sun_skipped;
    for (const f of r.failed) {
      console.error("collect: city " + city.id + " " + f.source + " failed:", f.error);
      failed.push(f);
    }
    // Pictures come after the city's readings, each in its own try/catch.
    await Promise.all((plans.get(city.id) || []).map(plan => storePicture(city, plan)));
  }

  for (let i = 0; i < due.length; i += CITIES_AT_A_TIME) {
    await Promise.all(due.slice(i, i + CITIES_AT_A_TIME).map(runCity));
  }

  return json({
    due: pairs, inserted, skipped, pictures_due: picsDue, pictures_inserted: picsInserted, pictures_skipped: picsSkipped,
    air_due: airDue, air_inserted: airInserted, air_skipped: airSkipped,
    sea_due: seaDue, sea_inserted: seaInserted, sea_skipped: seaSkipped,
    precip_due: precipDue, precip_inserted: precipInserted, precip_skipped: precipSkipped,
    sun_due: sunDue, sun_inserted: sunInserted, sun_skipped: sunSkipped, failed
  });
});
