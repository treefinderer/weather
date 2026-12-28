// Demo Edge Function (spec 0017), called by the browser's Demo button (not by cron). Deploy with JWT verification off:
// visitors call it with the anon key only. GET only: it returns the cities, latest and period readings, air quality,
// sea temperature (spec 0022), daily precipitation and sunshine totals (specs 0023 and 0027) and signed satellite
// picture URLs of the account named by the DEMO_USER_ID secret, read-only. It never writes:
// there is no insert, update, delete, upsert, RPC or upload anywhere in this function.
// DEMO_USER_ID exists only as an Edge Function secret and never appears in a reply. The service role is needed because
// visitors have no session (RLS would show them nothing); every query names its columns, never *.
import { createClient } from "npm:@supabase/supabase-js@2.45.4";
import {
  AIR_COLS, AIR_EXTRA_COLS, CITY_COLS, handle, PAGE_SIZE, type PictureRow, PRECIP_COLS, READING_COLS, SEA_COLS, SUN_COLS
} from "./logic.ts";

const BUCKET = "city-pictures";
const cols = (list: readonly string[], extra = "") => list.join(", ") + extra;
const CITIES = "city_id, cities(" + cols(CITY_COLS) + ")";
const READINGS = cols(READING_COLS, ", city_id");
const PICTURES = "city_id, local_date, slot, layer, bbox, storage_path";
const SEA = cols(SEA_COLS, ", city_id");
const PRECIP = cols(PRECIP_COLS, ", city_id");
const SUN = cols(SUN_COLS, ", city_id");

let client: ReturnType<typeof createClient> | null = null;
const db = () => client ??= createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false, autoRefreshToken: false }
});

// deno-lint-ignore no-explicit-any
type Row = Record<string, any>;
// The error keeps its code, so logic.ts can tell a missing table (before a migration) from other failures.
function must(res: { data: unknown; error: { message: string; code?: string } | null }): Row[] {
  if (res.error) throw Object.assign(new Error(res.error.message), { code: res.error.code });
  return (res.data || []) as Row[];
}

// Before the 0008 migration the UV and pollen columns don't exist, so an air query runs once more without them.
let noExtra = false;
const missingColumn = (e: { code?: string; message?: string } | null) =>
  !!e && (e.code === "42703" || e.code === "PGRST204" || /column .* does not exist/i.test(e.message || ""));
// deno-lint-ignore no-explicit-any
async function airSelect(run: (columns: string) => PromiseLike<{ data: unknown; error: any }>): Promise<Row[]> {
  if (!noExtra) {
    const res = await run(cols(AIR_COLS, ", " + cols(AIR_EXTRA_COLS) + ", city_id"));
    if (!missingColumn(res.error)) return must(res);
    noExtra = true;
  }
  return must(await run(cols(AIR_COLS, ", city_id")));
}

Deno.serve((req) => handle(req, {
  env: (name) => Deno.env.get(name),

  async followedCities(userId) {
    const rows = must(await db().from("user_cities").select(CITIES).eq("user_id", userId)
      .order("added_at", { ascending: true }).limit(10));
    return rows.map(r => r.cities).filter(Boolean);
  },
  async latestReadings(ids) {
    return must(await db().from("latest_readings").select(READINGS).in("city_id", ids).limit(PAGE_SIZE));
  },
  latestAir(ids) {
    return airSelect(c => db().from("latest_air_quality").select(c).in("city_id", ids).limit(PAGE_SIZE));
  },
  async latestPictures(ids) {
    return must(await db().from("latest_pictures").select(PICTURES).in("city_id", ids).limit(PAGE_SIZE)) as PictureRow[];
  },
  async latestSea(ids) {
    return must(await db().from("latest_sea_temperature").select(SEA).in("city_id", ids).limit(PAGE_SIZE));
  },
  async latestSunshine(ids) {
    return must(await db().from("latest_sunshine").select(SUN).in("city_id", ids).limit(PAGE_SIZE));
  },

  // History's queries, paged the same way (a total order, so pages can't overlap).
  async readings(id, from, to, start) {
    return must(await db().from("readings").select(READINGS).eq("city_id", id).gte("local_date", from).lte("local_date", to)
      .order("local_date", { ascending: false }).order("source", { ascending: true }).order("slot", { ascending: true })
      .range(start, start + PAGE_SIZE - 1));
  },
  air(id, from, to, start) {
    return airSelect(c => db().from("air_quality").select(c).eq("city_id", id).gte("local_date", from).lte("local_date", to)
      .order("local_date", { ascending: false }).order("slot", { ascending: true }).range(start, start + PAGE_SIZE - 1));
  },
  async pictures(id, from, to, start) {
    return must(await db().from("city_pictures").select(PICTURES).eq("city_id", id).gte("local_date", from).lte("local_date", to)
      .order("local_date", { ascending: true }).order("slot", { ascending: true }).range(start, start + PAGE_SIZE - 1)) as PictureRow[];
  },
  async sea(id, from, to, start) {
    return must(await db().from("sea_temperature").select(SEA).eq("city_id", id).gte("local_date", from).lte("local_date", to)
      .order("local_date", { ascending: false }).order("slot", { ascending: true }).range(start, start + PAGE_SIZE - 1));
  },
  async precip(id, from, to, start) {
    return must(await db().from("daily_precip").select(PRECIP).eq("city_id", id).gte("local_date", from).lte("local_date", to)
      .order("local_date", { ascending: false }).range(start, start + PAGE_SIZE - 1));
  },
  async sunshine(id, from, to, start) {
    return must(await db().from("daily_sunshine").select(SUN).eq("city_id", id).gte("local_date", from).lte("local_date", to)
      .order("local_date", { ascending: false }).range(start, start + PAGE_SIZE - 1));
  },

  async sign(paths, seconds) {
    const res = await db().storage.from(BUCKET).createSignedUrls(paths, seconds);
    if (res.error || !Array.isArray(res.data)) throw new Error((res.error && res.error.message) || "no signed URLs");
    const urls: Record<string, string> = {};
    res.data.forEach(d => { if (d && d.path && d.signedUrl && !d.error) urls[d.path] = d.signedUrl; });
    return urls;
  },

  // Only error messages reach here, never the user id or a reply body.
  log: (...args) => console.error(...args)
}));
