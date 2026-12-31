// Weather history: one city's daily day and night readings for a chosen period and source, as a table, a temperature
// graph, period averages and summary tiles, in the user's unit (specs 0003 and 0007), with a satellite picture viewer linked
// to the graph and the table (spec 0009), air quality columns, chart and peak tile (spec 0015), and a UV and pollen
// chart and peak tile from the same air rows (spec 0016), and a second followed city drawn over the first with a
// Difference tile (spec 0018), a Daylight chart worked out from the cities' latitudes (spec 0020), and a Source agreement
// card of Open-Meteo minus MET Norway with links from its large-gap days to the table (spec 0021, Wx.sourceGaps), and a
// sea temperature chart and high/low tile for coastal cities (spec 0022), and Wind and Humidity charts and tiles (spec 0024),
// and a Rain and snow chart with its tiles (spec 0023) and a Sunshine chart with its tiles (spec 0027) from daily totals.
// Publishes Wx.historyView, Wx.historyValue, Wx.historyShowDay and a wx-history-render event for goodday.js (spec 0025)
// and story.js (spec 0026), and Wx.historyCities, Wx.historyRowsFor and Wx.historyOpenDay for guess.js (spec 0028), and
// Wx.historyPostcard for postcard.js (spec 0030).
// Opened by #history/<cityId>/<period>/<source>[/<compareId>] hashes. In demo mode (spec 0017) the city comes from Wx.demo.cities and
// each period from Wx.demo.history (the demo Edge Function), never from Supabase.
// Uses Wx.supabase, Wx.user, Wx.unit, Wx.onAccountChange, Wx.fmt, Wx.condition, Wx.pic, Wx.aqi, Wx.uv, Wx.pollen,
// Wx.daylight, Wx.fmtDaylight, Wx.todayIn, Wx.daysCounted, Wx.sunshine and Wx.followed (cities.js), plus the global Chart (Chart.js 4).
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  const NONE = "–";
  const PAGE_SIZE = 1000;    // PostgREST's default row cap, so readings are requested in pages of this size
  const MAX_PAGES = 10;      // a safety stop; 12 months needs 2
  const TABLE_ROWS = 31;
  const MAX_DAYS = 366;
  const PRESETS = { "7d": 7, "30d": 30, "90d": 90, "12m": 365 };
  // Own keys only, so hash parts like "constructor" or "toString" aren't taken for presets.
  const isPreset = p => Object.prototype.hasOwnProperty.call(PRESETS, p);
  const SOURCES = { avg: "Average", "open-meteo": "Open-Meteo", "met-norway": "MET Norway" };
  const SLOTS = [["day", "Day (12pm)"], ["night", "Night (12am)"]];
  const FIELDS = [["temperature_c", "Temperature", "temp"], ["feels_like_c", "Feels like", "temp"], ["humidity_pct", "Humidity", "pct"],
    ["wind_speed_ms", "Wind", "wind"], ["precipitation_mm", "Precipitation", "rain"], ["weather_code", "Conditions", null]];
  const COLS = "source, slot, local_date, temperature_c, feels_like_c, humidity_pct, wind_speed_ms, precipitation_mm, weather_code";
  const PIC_COLS = "local_date, slot, layer, bbox, storage_path";
  const AIR_COLS = "local_date, slot, european_aqi, pm2_5_ugm3";
  const SEA_COLS = "local_date, slot, sea_surface_temperature_c";
  const PIC_MAX_AGE_MS = 50 * 60e3; // signed URLs last an hour, so older ones are made again on the next load
  const COMPARE_TIMEOUT_MS = 20000;  // a compare city's readings that take longer count as failed
  // Auth screens that take the place of the city list; while one shows, the history view is hidden too.
  const OTHER_SCREENS = ["loading", "unavailable", "landing", "signin", "signup", "forgot", "reset", "settings"];
  const MSG = {
    loading: "Loading history…",
    both: "Choose both a start and an end date.",
    order: "The start date must be on or before the end date.",
    future: "The end date can't be after today in this city",
    long: "Choose a range of at most 366 days.",
    picFailed: "Picture unavailable",
    cmpLoading: name => "Loading " + name + "…",
    cmpEmpty: name => "No readings for " + name + " in this period.",
    cmpFailed: name => "Couldn't load " + name + "'s readings.",
    precipEmpty: "No daily totals yet for this period. Each day's total is added just after midnight in the city.",
    precipFailed: "Rain and snow totals couldn't be loaded.",
    sunEmpty: "No sunshine totals yet for this period. Each day's total is added just after midnight in the city.",
    sunFailed: "Sunshine couldn't be loaded."
  };

  // --- State, reset whenever the signed-in user changes ---
  let userId = null;
  let route = null;          // the parsed history hash { cityId, period, source, compare }, or null; compare is a city id or null
  let city = null;           // the route's city once loaded: { id, name, admin1, country, timezone }
  let cache = {};            // "cityId|from|to" -> readings rows
  let rows = null;           // the rows of the period on show
  let range = null;          // { from, to } of the period on show, city-local dates
  let view = "idle";         // "loading" | "error" | "gone" | "ready"
  let seq = 0;               // bumped on every load and reset, so older replies are dropped
  let page = 0;
  let pageKey = "";
  let lastCityId = null;     // whose History button gets focus back
  let customOpen = false;    // the Custom range panel was opened over a preset period, so it stays open until left
  let charts = [];
  let picCache = {};         // "cityId|from|to" -> { rows, urls, failed, at }: the period's pictures and their signed URLs
  let pics = null;           // the picCache entry of the period on show
  let sel = null;            // the viewer's { date, slot }, kept across source and unit changes
  let selKey = "";           // the period sel belongs to; a new period selects the default again
  let shown = null;          // what render() drew: { g, steps, dates }, for selection changes without a full render
  let tempChart = null;      // the temperature chart, for its selected point and keyboard tooltip
  const viewer = { frame: $("history-pic-frame"), text: $("history-pic-empty"), img: null, marker: null };
  let viewerKey = null;      // the picture in the viewer ("path|url"), so re-renders don't reload it
  let viewerFailed = false;  // that picture failed to load
  let airCache = {};         // "cityId|from|to" -> air_quality rows; only successful loads are kept, so a failure is retried
  let air = null;            // the period on show: { status: "loading" | "ready" | "no-table" | "failed", rows }
  let airKey = "";           // the period air belongs to
  let airSeq = 0;            // bumped by every air load and reset, so an older reply is dropped
  let seaCache = {};         // "cityId|from|to" -> sea_temperature rows; only successful loads are kept (spec 0022)
  let sea = null;            // the period on show: { status: "loading" | "ready" | "no-table" | "failed", rows }
  let seaKey = "";           // the period sea belongs to
  let seaSeq = 0;            // bumped by every sea load and reset, so an older reply is dropped
  // The daily totals (specs 0023 and 0027), one row per date. For each: demo is the demo reply's list, cache holds
  // "cityId|from|to" -> rows (successful loads only), now is the period on show { status, rows } as for sea, key its period
  // and seq is bumped by every load and reset, so an older reply is dropped.
  const DAILY = {
    precip: { table: "daily_precip", cols: "local_date, precip_mm, snow_cm", field: "precip_mm", demo: "precip", cache: {}, now: null, key: "", seq: 0 },
    sun: { table: "daily_sunshine", cols: "local_date, sunshine_s", field: "sunshine_s", demo: "sunshine", cache: {}, now: null, key: "", seq: 0 }
  };
  const DAILY_KEYS = Object.keys(DAILY);
  let rowsKey = "";          // the period of rows, "cityId|from|to"
  let demoOn = false;        // showing a demo city (spec 0017)
  let cmp = null;            // the compare city's load (spec 0018): { id, key, status, air, precip, sun }, each "loading" | "ready" | "failed"
  let cmpSeq = 0;            // bumped by every compare load and reset, so an older reply is dropped
  let cmpEnded = "";         // the message left when a demo compare city was not found and the comparison ended
  let agreeTarget = null;    // the Source agreement day shown in the table (spec 0021): { date, unit }, or null
  let openTarget = null;     // a date to show once that city's History is ready (spec 0028): { cityId, date }, or null
  let rowsGen = 0;           // bumped on reset, so a game load that ends after it doesn't fill the new cache

  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined) e.textContent = text;
    return e;
  }
  const place = c => [c.name, c.admin1, c.country].filter(Boolean).join(", ");
  const setHidden = (node, hide) => { if (node.hidden !== hide) node.hidden = hide; };

  // Runs a Supabase call and always resolves to { data, error }. Throws and rejections become errors.
  function request(fn) {
    return Promise.resolve().then(fn)
      .catch(e => ({ data: null, error: { network: true, message: String((e && e.message) || e) } }))
      .then(res => res || { data: null, error: null });
  }

  // --- Dates (ISO "YYYY-MM-DD" strings, worked out in UTC so no local offset applies) ---
  function parseIso(s) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(s || "")) return null;
    const d = new Date(Date.UTC(+s.slice(0, 4), +s.slice(5, 7) - 1, +s.slice(8, 10)));
    return d.toISOString().slice(0, 10) === s ? d : null;
  }
  function addDays(s, n) {
    const d = parseIso(s);
    d.setUTCDate(d.getUTCDate() + n);
    return d.toISOString().slice(0, 10);
  }
  const span = (from, to) => Math.round((parseIso(to) - parseIso(from)) / 864e5) + 1;
  const todayIn = Wx.todayIn;
  // "2026-10" -> "Oct 2026"
  const monthLabel = ym => new Date(Date.UTC(+ym.slice(0, 4), +ym.slice(5, 7) - 1, 1))
    .toLocaleDateString("en-US", { month: "short", year: "numeric", timeZone: "UTC" });
  // The Monday on or before a date.
  const monday = s => addDays(s, -((parseIso(s).getUTCDay() + 6) % 7));

  // --- Routing ---
  function customRange(period) {
    const m = /^(\d{4}-\d{2}-\d{2})\.\.(\d{4}-\d{2}-\d{2})$/.exec(period || "");
    if (!m || !parseIso(m[1]) || !parseIso(m[2]) || m[1] > m[2] || span(m[1], m[2]) > MAX_DAYS) return null;
    return { from: m[1], to: m[2] };
  }
  const hashFor = (cityId, period, source, compare) => "#history/" + cityId + "/" + period + "/" + source +
    (compare == null ? "" : "/" + compare);
  // Only "#history/<digits>..." is a history hash; anything else (auth hashes, empty) belongs to the city list.
  function parse(hash) {
    if (!/^#history\//.test(hash)) return null;
    const parts = hash.slice(9).split("/");
    if (!/^\d+$/.test(parts[0])) return null;
    const period = isPreset(parts[1]) || customRange(parts[1]) ? parts[1] : "30d";
    const source = Object.prototype.hasOwnProperty.call(SOURCES, parts[2]) ? parts[2] : "avg";
    const cityId = Number(parts[0]);
    return { cityId, period, source, compare: checkCompare(parts[3], cityId) };
  }
  // The cities that can be compared (spec 0018): the followed list from cities.js, or the demo cities, or null until
  // a list has loaded.
  function followedList() {
    const src = demoOn ? Wx.demo && Wx.demo.cities : Wx.followed;
    if (!Array.isArray(src)) return null;
    return src.filter(c => c && Number.isSafeInteger(Number(c.id))).map(c => ({ id: Number(c.id), name: String(c.name || ""),
      admin1: c.admin1 || "", country: c.country || "", timezone: c.timezone || "UTC", lat: c.lat }));
  }
  // A hash's compare part as a city id, or null to drop it: not all digits, the city on show, or not in the list. While
  // the list loads a well-formed part is kept; after the load failed it is dropped.
  function checkCompare(part, cityId) {
    if (!/^\d+$/.test(part || "")) return null;
    const id = Number(part);
    if (id === cityId) return null;
    const list = followedList();
    if (list) return list.some(c => c.id === id) ? id : null;
    return !demoOn && Wx.followedFailed ? null : id;
  }
  // The compare city from the list, or null while there is none (or the list hasn't loaded).
  function compareCity() {
    if (!route || route.compare == null) return null;
    return (followedList() || []).find(c => c.id === route.compare) || null;
  }
  // A short city name for chart labels and the tile, with the country (or the region) added when another city in the
  // list has the same name.
  function shortName(c) {
    const twins = (followedList() || []).filter(x => x.id !== c.id && x.name === c.name);
    if (!twins.length) return c.name;
    return c.name + ", " + (twins.some(x => x.country === c.country) ? c.admin1 : c.country);
  }
  const pageUrl = () => location.href.split("#")[0];
  // Corrects the hash in place, without a new history entry.
  function replaceHash(hash) {
    try { history.replaceState(history.state, "", pageUrl() + hash); } catch (e) { /* the hash stays as it was */ }
  }
  // Every hash change keeps the compare part unless it is given.
  function go(period, source, compare) {
    if (route) location.hash = hashFor(route.cityId, period, source, compare === undefined ? route.compare : compare);
  }

  function apply() {
    const r = parse(location.hash);
    if (r) {
      const fixed = hashFor(r.cityId, r.period, r.source, r.compare);
      if (fixed !== location.hash) replaceHash(fixed);
    }
    const prev = route;
    if (!r || !prev || r.cityId !== prev.cityId || r.period !== prev.period || r.compare !== prev.compare) cmpEnded = "";
    if (!r || !prev || r.cityId !== prev.cityId || r.period !== prev.period || r.source !== prev.source ||
        r.compare !== prev.compare) clearAgree();
    const wasOpen = !$("screen-history").hidden;
    // Only the compare city changed: the main city's view stays as it is (its load, if one runs, carries on) and only the
    // compare city is loaded.
    if (wasOpen && r && prev && r.cityId === prev.cityId && r.period === prev.period && r.source === prev.source &&
        r.compare !== prev.compare) {
      prev.compare = r.compare;
      renderControls();
      startCompare();
      render();
      return;
    }
    // A different city (or the list) starts from a fresh city query, so a removed city is noticed.
    if (city && (!r || r.cityId !== city.id)) { city = null; endCompare(); }
    if (openTarget && (!r || r.cityId !== openTarget.cityId)) openTarget = null;
    if (!r || !route || r.cityId !== route.cityId) customOpen = false;
    route = r;
    sync();
    if (wasOpen && !$("screen-history").hidden) refresh();
  }

  // Shows the history view in place of the city list while a history hash is set, someone is signed in and
  // auth.js is on the list (not on settings or a sign-in screen). Runs again whenever a screen is shown or hidden.
  function sync() {
    const screen = $("screen-history"), shell = $("screen-shell");
    const other = OTHER_SCREENS.some(s => !$("screen-" + s).hidden);
    const want = !!((userId || demoOn) && route && !other);
    if (want) {
      setHidden(shell, true);
      if (screen.hidden) {
        screen.hidden = false;
        lastCityId = route.cityId;
        refresh();
        $("history-title").focus();
      }
    } else if (!screen.hidden) {
      screen.hidden = true;
      destroyCharts();
      // Reopening History tries a failed compare load again.
      endCompare();
      if (!other && (userId || demoOn)) {
        setHidden(shell, false);
        const btn = $("city-list").querySelector('button[data-history="' + lastCityId + '"]');
        (btn || $("cities-title")).focus();
      }
    }
  }

  // --- Loading ---
  async function fetchRows(sb, cityId, from, to) {
    const seen = new Set();
    const all = [];
    for (let p = 0; p < MAX_PAGES; p++) {
      const start = p * PAGE_SIZE;
      // source and slot after local_date make the order total, so pages can't overlap.
      const res = await request(() => sb.from("readings").select(COLS).eq("city_id", cityId)
        .gte("local_date", from).lte("local_date", to)
        .order("local_date", { ascending: false }).order("source", { ascending: true }).order("slot", { ascending: true })
        .range(start, start + PAGE_SIZE - 1));
      if (res.error) return { error: res.error };
      const got = Array.isArray(res.data) ? res.data : [];
      got.forEach(r => {
        const k = r && r.source + "|" + r.slot + "|" + r.local_date;
        if (k && !seen.has(k)) { seen.add(k); all.push(r); }
      });
      if (got.length < PAGE_SIZE) break;
    }
    return { data: all };
  }

  // The period's air quality rows (spec 0015), paged like the readings. Rejects nothing: errors come back as { error }.
  async function fetchAir(sb, cityId, from, to) {
    const seen = new Set();
    const all = [];
    for (let p = 0; p < MAX_PAGES; p++) {
      const start = p * PAGE_SIZE;
      // Wx.aqi.select drops the UV and pollen columns (spec 0016) when they don't exist yet.
      const res = await Wx.aqi.select(cols => request(() => sb.from("air_quality").select(cols).eq("city_id", cityId)
        .gte("local_date", from).lte("local_date", to)
        .order("local_date", { ascending: false }).order("slot", { ascending: true })
        .range(start, start + PAGE_SIZE - 1)), AIR_COLS);
      if (res.error) return { error: res.error };
      const got = Array.isArray(res.data) ? res.data : [];
      got.forEach(r => {
        const k = r && r.slot + "|" + r.local_date;
        if (k && !seen.has(k)) { seen.add(k); all.push(r); }
      });
      if (got.length < PAGE_SIZE) break;
    }
    return { data: all };
  }
  // PostgREST's "table not found" (PGRST205) or Postgres's undefined_table (42P01): the 0007 migration hasn't run.
  const missingTable = e => !!e && (e.code === "PGRST205" || e.code === "42P01");
  // Starts the period's air load unless it is cached or already running. It never holds up the rest of the page:
  // the air parts show when the reply arrives. A failed load isn't cached, so the next load of the period retries.
  function startAir(sb, cityId, rg, key) {
    if (airCache[key]) { air = { status: "ready", rows: airCache[key] }; airKey = key; return; }
    if (airKey === key && air && air.status === "loading") return;
    const n = ++airSeq;
    air = { status: "loading", rows: [] };
    airKey = key;
    fetchAir(sb, cityId, rg.from, rg.to).then(res => {
      if (n !== airSeq) return;
      if (!res.error) airCache[key] = res.data;
      if (airKey !== key) return;
      air = res.error ? { status: missingTable(res.error) ? "no-table" : "failed", rows: [] } : { status: "ready", rows: res.data };
      if (view === "ready") render();
    });
  }
  const airShown = () => (air && airKey === rowsKey ? air : null);
  // Air columns, hint and caption show once the table is known to exist: loaded, or failed for another reason.
  const airStatus = () => { const a = airShown(); return a ? a.status : "loading"; };
  const airAvailable = () => airStatus() === "ready" || airStatus() === "failed";
  // The UV and pollen chart and tile (spec 0016) show when the air rows loaded with their 0016 fields. Rows from before the
  // 0008 migration lack them; with no rows at all, the fallback flag tells.
  const uvpReady = () => {
    if (airStatus() !== "ready" || Wx.aqi.noExtra) return false;
    const list = airShown().rows || [];
    return !list.length || list.some(Wx.uv.has);
  };

  // The period's sea temperature rows (spec 0022), paged like the air rows. Errors come back as { error }.
  async function fetchSea(sb, cityId, from, to) {
    const seen = new Set();
    const all = [];
    for (let p = 0; p < MAX_PAGES; p++) {
      const start = p * PAGE_SIZE;
      const res = await request(() => sb.from("sea_temperature").select(SEA_COLS).eq("city_id", cityId)
        .gte("local_date", from).lte("local_date", to)
        .order("local_date", { ascending: false }).order("slot", { ascending: true })
        .range(start, start + PAGE_SIZE - 1));
      if (res.error) return { error: res.error };
      const got = Array.isArray(res.data) ? res.data : [];
      got.forEach(r => {
        const k = r && r.slot + "|" + r.local_date;
        if (k && !seen.has(k)) { seen.add(k); all.push(r); }
      });
      if (got.length < PAGE_SIZE) break;
    }
    return { data: all };
  }
  // Starts the period's sea load like startAir: cached, already running, or a new request whose failure isn't cached.
  // A missing table (before the 0009 migration) shows nothing, like an inland city, and isn't asked again until another
  // period is loaded, so source and unit changes make no request.
  function startSea(sb, cityId, rg, key) {
    if (seaCache[key]) { sea = { status: "ready", rows: seaCache[key] }; seaKey = key; return; }
    if (seaKey === key && sea && (sea.status === "loading" || sea.status === "no-table")) return;
    const n = ++seaSeq;
    sea = { status: "loading", rows: [] };
    seaKey = key;
    fetchSea(sb, cityId, rg.from, rg.to).then(res => {
      if (n !== seaSeq) return;
      if (!res.error) seaCache[key] = res.data;
      if (seaKey !== key) return;
      sea = res.error ? { status: missingTable(res.error) ? "no-table" : "failed", rows: [] } : { status: "ready", rows: res.data };
      if (view === "ready") render();
    });
  }
  const seaStatus = () => (sea && seaKey === rowsKey ? sea.status : "loading");
  // The period's sea temperatures in °C on the table's dates, oldest first: { dates, day, night, has }. A date with no
  // value is null; has is true when any value is there.
  function seaSeries(g) {
    const by = {};
    if (seaStatus() === "ready") {
      (sea.rows || []).forEach(r => {
        const v = r ? r.sea_surface_temperature_c : null;
        if (!r || (r.slot !== "day" && r.slot !== "night") || v == null || v === "" || !isFinite(v)) return;
        (by[r.local_date] = by[r.local_date] || {})[r.slot] = Number(v);
      });
    }
    const dates = g.dates.slice().reverse();
    const pick = slot => dates.map(d => (by[d] && by[d][slot] != null ? by[d][slot] : null));
    const day = pick("day"), night = pick("night");
    return { dates, day, night, has: day.concat(night).some(v => v != null) };
  }

  // The period's daily totals (specs 0023 and 0027), paged like the sea rows. Errors come back as { error }.
  async function fetchDaily(sb, spec, cityId, from, to) {
    const seen = new Set();
    const all = [];
    for (let p = 0; p < MAX_PAGES; p++) {
      const start = p * PAGE_SIZE;
      const res = await request(() => sb.from(spec.table).select(spec.cols).eq("city_id", cityId)
        .gte("local_date", from).lte("local_date", to)
        .order("local_date", { ascending: false }).range(start, start + PAGE_SIZE - 1));
      if (res.error) return { error: res.error };
      const got = Array.isArray(res.data) ? res.data : [];
      got.forEach(r => { if (r && !seen.has(r.local_date)) { seen.add(r.local_date); all.push(r); } });
      if (got.length < PAGE_SIZE) break;
    }
    return { data: all };
  }
  // Starts one daily load like startSea; a missing table (before the 0010 or 0011 migration) shows nothing.
  function startDaily(sb, spec, cityId, rg, key) {
    if (spec.cache[key]) { spec.now = { status: "ready", rows: spec.cache[key] }; spec.key = key; return; }
    if (spec.key === key && spec.now && (spec.now.status === "loading" || spec.now.status === "no-table")) return;
    const n = ++spec.seq;
    spec.now = { status: "loading", rows: [] };
    spec.key = key;
    fetchDaily(sb, spec, cityId, rg.from, rg.to).then(res => {
      if (n !== spec.seq) return;
      if (!res.error) spec.cache[key] = res.data;
      if (spec.key !== key) return;
      spec.now = res.error ? { status: missingTable(res.error) ? "no-table" : "failed", rows: [] } : { status: "ready", rows: res.data };
      if (view === "ready") render();
    });
  }
  const dailyStatus = spec => (spec.now && spec.key === rowsKey ? spec.now.status : "loading");
  // Rows of one daily table within the period, newest first, with numbers for values: { d, v, snow }. A row without a
  // valid main value counts as missing; snow is null when unknown.
  function dailyList(spec, list) {
    const num = v => (v == null || v === "" || !isFinite(v) ? null : Number(v));
    return (list || []).filter(r => r && parseIso(r.local_date) && r.local_date >= range.from && r.local_date <= range.to)
      .map(r => ({ d: r.local_date, v: num(r[spec.field]), snow: num(r.snow_cm) }))
      .filter(x => x.v !== null).sort((a, b) => (a.d < b.d ? 1 : -1));
  }
  // The main city's rows for the period on show, [] while there are none to show.
  const dailyMain = spec => (dailyStatus(spec) === "ready" ? dailyList(spec, spec.now.rows) : []);
  // The compare city's { name, list, counted }, or null while it has no rows; counted uses its own time zone.
  function dailyCompare(key) {
    const c = compareShown();
    const list = c && cmp[key] === "ready" ? dailyList(DAILY[key], DAILY[key].cache[cmp.key]) : [];
    return list.length ? { name: c.label, list, counted: Wx.daysCounted(range.from, range.to, c.city.timezone) } : null;
  }

  // The period's pictures and one batch of signed URLs. A failure leaves the history as it is: the viewer then shows
  // "Picture unavailable" for the pictures it knows of (all of them when the list itself failed).
  async function fetchPictures(sb, cityId, from, to) {
    const out = { rows: [], urls: {}, failed: false, at: Date.now() };
    const res = await request(() => sb.from("city_pictures").select(PIC_COLS).eq("city_id", cityId)
      .gte("local_date", from).lte("local_date", to).order("local_date", { ascending: true }));
    if (res.error) { out.failed = true; return out; }
    out.rows = (Array.isArray(res.data) ? res.data : []).filter(p => p && p.storage_path && parseIso(p.local_date) &&
      (p.slot === "day" || p.slot === "night"));
    if (out.rows.length) {
      const signed = await request(() => Wx.pic.sign(sb, out.rows.map(p => p.storage_path)).then(data => ({ data, error: null })));
      if (signed.error) out.failed = true; else out.urls = signed.data;
    }
    return out;
  }

  // Any unexpected error ends in the error state with Try again, never an unhandled rejection.
  async function refresh() {
    const s = ++seq, r = route;
    try {
      await load(s, r);
    } catch (e) {
      if (s === seq && route === r && r) setView("error");
    }
  }

  async function load(s, r) {
    const sb = Wx.supabase;
    // A reply for a route that is no longer on show (a newer load, another city or back to the list) is dropped.
    const stale = () => s !== seq || route !== r;
    if (!r || !(sb || demoOn)) return;
    renderControls();
    if (demoOn) return loadDemo(s, r, stale);
    if (!city || city.id !== r.cityId) {
      city = null;
      renderHeader();
      setView("loading");
      const res = await request(() => sb.from("cities").select("id, name, admin1, country, lat, lon, timezone").eq("id", r.cityId).maybeSingle());
      if (stale()) return;
      if (res.error) return setView("error");
      if (!res.data) return setView("gone");
      const c = res.data;
      city = { id: Number(c.id), name: c.name || "", admin1: c.admin1 || "", country: c.country || "", lat: c.lat, lon: c.lon,
        timezone: c.timezone || "UTC" };
      renderHeader();
    }
    const rg = rangeFor(r);
    range = rg;
    renderControls();
    startCompare();
    const key = r.cityId + "|" + rg.from + "|" + rg.to;
    startAir(sb, r.cityId, rg, key);
    startSea(sb, r.cityId, rg, key);
    DAILY_KEYS.forEach(k => startDaily(sb, DAILY[k], r.cityId, rg, key));
    const freshPics = picCache[key] && Date.now() - picCache[key].at < PIC_MAX_AGE_MS;
    if (!cache[key]) {
      setView("loading");
      const [res, pr] = await Promise.all([fetchRows(sb, r.cityId, rg.from, rg.to), freshPics ? null : fetchPictures(sb, r.cityId, rg.from, rg.to)]);
      if (stale()) return;
      if (res.error) return setView("error");
      cache[key] = res.data;
      if (pr) picCache[key] = pr;
    } else if (!freshPics) {
      const pr = await fetchPictures(sb, r.cityId, rg.from, rg.to);
      if (stale()) return;
      picCache[key] = pr;
    }
    showPeriod(key, r);
  }
  // The period's range for the route, in the city's local dates; an invalid custom range becomes the default period.
  function rangeFor(r) {
    const today = todayIn(city.timezone);
    let rg = isPreset(r.period) ? { from: addDays(today, -(PRESETS[r.period] - 1)), to: today } : customRange(r.period);
    if (!rg || rg.to > today) {
      r.period = "30d";
      replaceHash(hashFor(r.cityId, r.period, r.source, r.compare));
      rg = { from: addDays(today, -29), to: today };
    }
    return rg;
  }
  function showPeriod(key, r) {
    rows = cache[key];
    rowsKey = key;
    pics = picCache[key];
    if (key !== selKey) { selKey = key; sel = null; }
    // A new period or source starts on the first table page; a unit change or a reopen keeps the page.
    if (key + "|" + r.source !== pageKey) { pageKey = key + "|" + r.source; page = 0; }
    setView("ready");
  }

  // Demo mode: one demo function request per city and period, kept in the same caches as a signed-in load. A failure
  // isn't cached; a period whose air read failed, or whose signed URLs are getting old, is asked for again.
  async function loadDemo(s, r, stale) {
    if (!city || city.id !== r.cityId) {
      const c = (Wx.demo.cities || []).find(x => x && Number(x.id) === r.cityId);
      if (!c) { city = null; renderHeader(); return setView("gone"); }
      city = { id: r.cityId, name: c.name || "", admin1: c.admin1 || "", country: c.country || "", lat: c.lat, lon: c.lon,
        timezone: c.timezone || "UTC" };
      renderHeader();
    }
    const rg = rangeFor(r);
    range = rg;
    renderControls();
    startCompare();
    const key = r.cityId + "|" + rg.from + "|" + rg.to;
    const fresh = cache[key] && airCache[key] && picCache[key] && Date.now() - picCache[key].at < PIC_MAX_AGE_MS;
    if (!fresh) {
      setView("loading");
      airSeq++;
      air = { status: "loading", rows: [] };
      airKey = key;
      seaSeq++;
      sea = { status: "loading", rows: [] };
      seaKey = key;
      DAILY_KEYS.forEach(k => { DAILY[k].seq++; DAILY[k].now = { status: "loading", rows: [] }; DAILY[k].key = key; });
      const res = await Wx.demo.history(r.cityId, rg.from, rg.to);
      if (stale()) return;
      if (res.status === 404) return setView("gone");
      if (!res.data) return setView("error");
      storeDemo(key, res.data);
    }
    air = airCache[key] ? { status: "ready", rows: airCache[key] } : { status: "failed", rows: [] };
    airKey = key;
    // A demo reply without a sea list (missing or null) shows nothing sea-related.
    sea = seaCache[key] ? { status: "ready", rows: seaCache[key] } : { status: "no-table", rows: [] };
    seaKey = key;
    // The same for the daily totals; an empty list shows their empty messages.
    DAILY_KEYS.forEach(k => {
      const spec = DAILY[k];
      spec.now = spec.cache[key] ? { status: "ready", rows: spec.cache[key] } : { status: "no-table", rows: [] };
      spec.key = key;
    });
    showPeriod(key, r);
  }
  // Keeps one demo function reply in the caches a signed-in load uses.
  function storeDemo(key, d) {
    const list = v => (Array.isArray(v) ? v.filter(x => x && typeof x === "object") : []);
    cache[key] = list(d.readings);
    if (Array.isArray(d.air)) airCache[key] = list(d.air);
    if (Array.isArray(d.sea)) seaCache[key] = list(d.sea);
    DAILY_KEYS.forEach(k => { if (Array.isArray(d[DAILY[k].demo])) DAILY[k].cache[key] = list(d[DAILY[k].demo]); });
    const out = { rows: [], urls: {}, failed: false, at: Date.now() };
    list(d.pictures).forEach(p => {
      if (!parseIso(p.local_date) || (p.slot !== "day" && p.slot !== "night")) return;
      const path = "demo:" + p.local_date + "/" + p.slot;
      out.rows.push(Object.assign({}, p, { storage_path: path }));
      if (typeof p.url === "string" && /^https:\/\//.test(p.url)) out.urls[path] = p.url;
    });
    picCache[key] = out;
  }

  // --- The compare city (spec 0018) ---
  // Starts the compare city's load for the period on show, unless that city and period is already loaded, running or
  // failed (a failure is tried again only when the city is chosen again, the period changes or History is reopened).
  // It runs alongside the main city's loads and never holds them up; the compare parts show when the reply arrives.
  function startCompare() {
    const c = compareCity();
    if (!c || !route || !range || !city || city.id !== route.cityId) {
      if (!route || route.compare == null) endCompare();
      return;
    }
    const key = c.id + "|" + range.from + "|" + range.to;
    if (cmp && cmp.key === key) return;
    const n = ++cmpSeq;
    const done = () => n === cmpSeq && cmp && cmp.key === key;
    const known = store => (store[key] ? "ready" : "loading");
    const current = { id: c.id, key, status: known(cache), air: known(airCache), precip: known(DAILY.precip.cache), sun: known(DAILY.sun.cache) };
    const extras = ["air"].concat(DAILY_KEYS);
    cmp = current;
    const finish = () => { if (!done()) return; renderCompareMsg(); if (view === "ready") render(); };
    if (current.status === "ready" && extras.every(k => current[k] === "ready")) return renderCompareMsg();
    if (demoOn && current.status === "ready") {
      extras.forEach(k => { if (current[k] === "loading") current[k] = "failed"; });
      return renderCompareMsg();
    }
    if (demoOn) {
      // One demo function request per city and period. A city the demo account doesn't have ends the comparison.
      const gen = rowsGen;
      current.wait = Promise.resolve().then(() => Wx.demo.history(c.id, range.from, range.to)).catch(() => ({ status: 0 })).then(res => {
        // Kept even when the comparison has ended meanwhile, so a game waiting on this load still gets it (spec 0028).
        if (res && res.data && gen === rowsGen) storeDemo(key, res.data);
        if (!done()) return;
        if (res && res.status === 404) {
          current.gone = true;
          cmpEnded = MSG.cmpFailed(shortName(c));
          route.compare = null;
          replaceHash(hashFor(route.cityId, route.period, route.source, null));
          endCompare();
          renderControls();
          if (view === "ready") render();
          return;
        }
        current.status = cache[key] ? "ready" : "failed";
        current.air = airCache[key] ? "ready" : "failed";
        DAILY_KEYS.forEach(k => { current[k] = DAILY[k].cache[key] ? "ready" : "failed"; });
        finish();
      });
      renderCompareMsg();
      return;
    }
    const sb = Wx.supabase;
    // A load that takes too long resolves to an error.
    const timed = promise => {
      let timer = null;
      const late = new Promise(resolve => { timer = setTimeout(() => resolve({ error: { timeout: true } }), COMPARE_TIMEOUT_MS); });
      return Promise.race([promise, late]).catch(e => ({ error: e })).then(res => { clearTimeout(timer); return res; });
    };
    if (current.status === "loading") {
      current.wait = timed(fetchRows(sb, c.id, range.from, range.to)).then(res => {
        if (!res.error) cache[key] = res.data;
        if (!done()) return;
        current.status = res.error ? "failed" : "ready";
        finish();
      });
    }
    if (current.air === "loading") {
      fetchAir(sb, c.id, range.from, range.to).catch(e => ({ error: e })).then(res => {
        if (!res.error) airCache[key] = res.data;
        if (!done()) return;
        current.air = res.error ? "failed" : "ready";
        finish();
      });
    }
    // The daily totals (specs 0023 and 0027): a failure, a timeout or a missing table just leaves the compare parts out.
    DAILY_KEYS.filter(k => current[k] === "loading").forEach(k => {
      timed(fetchDaily(sb, DAILY[k], c.id, range.from, range.to)).then(res => {
        if (!res.error) DAILY[k].cache[key] = res.data;
        if (!done()) return;
        current[k] = res.error ? "failed" : "ready";
        finish();
      });
    });
    renderCompareMsg();
  }
  // Ends any compare load, so its reply is dropped and the next start loads again.
  function endCompare() {
    cmpSeq++;
    cmp = null;
  }
  // The compare city's data for the period on show: { city, label, g, air }, g null until its readings are loaded and
  // air true once its air rows are. Null without a compare city.
  function compareShown() {
    const c = compareCity();
    if (!c || !cmp || !range || cmp.id !== c.id || cmp.key !== c.id + "|" + range.from + "|" + range.to) return null;
    const air = cmp.air === "ready" && cmp.status === "ready";
    return { city: c, label: shortName(c), air,
      g: cmp.status === "ready" ? group(cache[cmp.key], null, air ? airCache[cmp.key] : null) : null };
  }

  function reset() {
    seq++;
    city = null;
    cache = {};
    picCache = {};
    pics = null;
    airCache = {};
    air = null;
    airKey = "";
    airSeq++;
    seaCache = {};
    sea = null;
    seaKey = "";
    seaSeq++;
    DAILY_KEYS.forEach(k => Object.assign(DAILY[k], { cache: {}, now: null, key: "", seq: DAILY[k].seq + 1 }));
    sel = null;
    selKey = "";
    rows = null;
    rowsKey = "";
    range = null;
    page = 0;
    pageKey = "";
    customOpen = false;
    demoOn = false;
    endCompare();
    cmpEnded = "";
    agreeTarget = null;
    openTarget = null;
    rowsGen++;
    setView("idle");
    renderHeader();
  }

  // --- Values ---
  // Groups rows by date and lists every date from the newest with a reading, a picture or an air row back to the oldest,
  // newest first. pic holds the period's pictures and aq its air quality rows, by date and slot.
  function group(list, picRows, airRows) {
    const by = {}, pic = {}, aq = {};
    (list || []).forEach(r => {
      if (!r || !SOURCES[r.source] || r.source === "avg" || (r.slot !== "day" && r.slot !== "night") || !parseIso(r.local_date)) return;
      const d = by[r.local_date] || (by[r.local_date] = {});
      (d[r.source] = d[r.source] || {})[r.slot] = r;
    });
    (picRows || []).forEach(p => { (pic[p.local_date] = pic[p.local_date] || {})[p.slot] = p; });
    (airRows || []).forEach(a => {
      if (a && (a.slot === "day" || a.slot === "night") && parseIso(a.local_date)) (aq[a.local_date] = aq[a.local_date] || {})[a.slot] = a;
    });
    const keys = Object.keys(by).concat(Object.keys(pic), Object.keys(aq)).sort();
    const dates = [];
    if (keys.length) for (let d = keys[keys.length - 1]; d >= keys[0]; d = addDays(d, -1)) dates.push(d);
    return { by, pic, aq, dates };
  }
  const groupShown = () => group(rows, pics && pics.rows, airStatus() === "ready" ? airShown().rows : null);
  // One air value of one slot, or null.
  function airValue(g, d, slot, field) {
    const a = g.aq && g.aq[d] && g.aq[d][slot];
    const v = a ? a[field] : null;
    return v == null || v === "" || !isFinite(v) ? null : Number(v);
  }
  // The viewer's steps: every date and slot with a reading from any source or a picture, oldest first (night, then day).
  function steps(g) {
    const out = [];
    g.dates.slice().reverse().forEach(d => {
      ["night", "day"].forEach(slot => {
        const rec = g.by[d];
        if ((rec && Object.keys(rec).some(src => rec[src][slot])) || (g.pic[d] && g.pic[d][slot])) out.push({ date: d, slot });
      });
    });
    return out;
  }
  const stepIndex = (list, s) => (s ? list.findIndex(x => x.date === s.date && x.slot === s.slot) : -1);
  // The viewer's default: the newest step with a saved picture, or the newest step when the period has none.
  // A day's pictures are saved after its midnight, so the newest steps often have none yet.
  function defaultStep(list, g) {
    for (let i = list.length - 1; i >= 0; i--) if (g.pic[list[i].date] && g.pic[list[i].date][list[i].slot]) return list[i];
    return list.length ? list[list.length - 1] : null;
  }
  // One field of one slot for the chosen source. Average: the mean of the sources that have a value;
  // conditions can't be averaged, so Open-Meteo's is used, or MET Norway's when Open-Meteo has none.
  function value(rec, slot, field, source) {
    const get = src => {
      const r = rec && rec[src] && rec[src][slot];
      const v = r ? r[field] : null;
      return v == null || v === "" ? null : field === "weather_code" ? v : Number(v);
    };
    if (source !== "avg") return get(source);
    const a = get("open-meteo"), b = get("met-norway");
    if (field === "weather_code") return a != null ? a : b;
    if (a != null && b != null) return (a + b) / 2;
    return a != null ? a : b;
  }
  // A Celsius value in the user's unit, to 1 decimal, for the charts.
  const chartTemp = c => (c == null ? null : Math.round((Wx.unit === "F" ? c * 9 / 5 + 32 : c) * 10) / 10);
  const cell = (fmt, v) => (fmt ? Wx.fmt[fmt](v) : Wx.condition(v));

  // --- Rendering ---
  function renderHeader() {
    $("history-title").textContent = city ? place(city) : "History";
    $("history-tz").textContent = city ? city.timezone : "";
  }
  function renderControls() {
    if (!route) return;
    const custom = !isPreset(route.period) || customOpen;
    $("history-period").value = custom ? "custom" : route.period;
    sourceRadios().forEach(r => { r.checked = r.value === route.source; });
    setHidden($("history-source-hint"), route.source !== "avg");
    setHidden($("history-air-hint"), !airAvailable());
    setHidden($("history-custom"), !custom);
    // While the panel is open its typed dates are kept (a source change mustn't reset them).
    const cr = customOpen ? null : customRange(route.period);
    if (cr) { $("history-from").value = cr.from; $("history-to").value = cr.to; }
    const max = city ? todayIn(city.timezone) : "";
    $("history-from").max = max;
    $("history-to").max = max;
    renderPicker();
  }
  // The Compare with picker (spec 0018): None, then the other cities in the list's order. The whole field is hidden while
  // there is nothing to compare with: no list yet (or it failed), fewer than 2 cities, or the city is gone.
  function renderPicker() {
    const field = $("history-compare-field"), select = $("history-compare");
    const list = route ? followedList() : null;
    const hide = !list || list.length < 2 || view === "gone";
    setHidden(field, hide);
    if (hide) return;
    const want = [["", "None"]].concat(list.filter(c => c.id !== route.cityId).map(c => [String(c.id), place(c)]));
    const have = Array.from(select.options).map(o => [o.value, o.text]);
    // Rebuilt only when the list changed, so a re-render doesn't disturb the select.
    if (JSON.stringify(have) !== JSON.stringify(want)) {
      select.textContent = "";
      want.forEach(([value, text]) => {
        const o = el("option", "", text);
        o.value = value;
        select.appendChild(o);
      });
    }
    select.value = route.compare == null ? "" : String(route.compare);
    renderCompareMsg();
  }
  // "Loading Oslo…", "No readings for Oslo in this period." or "Couldn't load Oslo's readings." under the picker.
  function renderCompareMsg() {
    const msg = $("history-compare-msg"), c = compareShown();
    let text = cmpEnded, error = !!cmpEnded;
    if (c && cmp.status === "loading") text = MSG.cmpLoading(c.label);
    else if (c && cmp.status === "failed") { text = MSG.cmpFailed(c.label); error = true; }
    else if (c && c.g && !Object.keys(c.g.by).length) text = MSG.cmpEmpty(c.label);
    if (msg.textContent !== text) msg.textContent = text;
    msg.classList.toggle("is-error", error);
  }
  const sourceRadios = () => Array.from(document.querySelectorAll('#history-source input[name="history-source"]'));
  function setView(v) {
    view = v;
    $("history-status").textContent = v === "loading" ? MSG.loading : "";
    setHidden($("history-error"), v !== "error");
    setHidden($("history-retry"), v !== "error");
    setHidden($("history-gone"), v !== "gone");
    setHidden($("history-controls"), v === "gone");
    if (route) renderPicker();
    render();
  }

  function render() {
    const ready = view === "ready" && !$("screen-history").hidden;
    const g = ready ? groupShown() : { dates: [] };
    setHidden($("history-sea-hint"), !(g.dates.length && seaSeries(g).has));
    setHidden($("history-sun-hint"), !(g.dates.length && dailyMain(DAILY.sun).length));
    setHidden($("history-empty"), !(ready && !g.dates.length));
    setHidden($("history-content"), !g.dates.length);
    if (!g.dates.length) {
      shown = null;
      destroyCharts();
      document.dispatchEvent(new Event("wx-history-render"));
      return;
    }
    const list = steps(g);
    if (stepIndex(list, sel) < 0) sel = defaultStep(list, g);
    shown = { g, steps: list, dates: g.dates.slice().reverse() };
    if (route) setHidden($("history-air-hint"), !airAvailable());
    setHidden($("history-air-msg"), airStatus() !== "failed");
    renderStats(g);
    renderTable(g);
    renderCharts(g);
    renderDaily();
    renderAgree(g);
    renderPicture();
    // A row link from guess.js to this city (spec 0028) shows its date once the city's period is on show.
    if (openTarget && city && openTarget.cityId === city.id && rowsKey.split("|")[0] === String(city.id)) {
      const d = openTarget.date;
      openTarget = null;
      showAgreeDay(d);
    }
    document.dispatchEvent(new Event("wx-history-render"));
  }

  // Period summary tiles over the whole loaded period for the chosen source, from memory (spec 0007).
  // Highs and lows take the newest date on a tie; dates are newest first, so only a strictly better value replaces one.
  function renderStats(g) {
    const source = route.source;
    const stat = slot => {
      let best = null, bestDate = null, low = null, lowDate = null, sum = 0, n = 0;
      g.dates.forEach(d => {
        const v = value(g.by[d], slot, "temperature_c", source);
        if (v == null || !isFinite(v)) return;
        if (best == null || v > best) { best = v; bestDate = d; }
        if (low == null || v < low) { low = v; lowDate = d; }
        sum += v;
        n++;
      });
      return { best, bestDate, low, lowDate, mean: n ? sum / n : null, n };
    };
    const day = stat("day"), night = stat("night");
    const days = n => n + (n === 1 ? " day" : " days");
    const tiles = [
      ["day", "Day high", day.best, day.best == null ? "" : Wx.fmt.day(day.bestDate)],
      ["night", "Night low", night.low, night.low == null ? "" : Wx.fmt.day(night.lowDate)],
      ["day", "Day average", day.mean, day.n ? days(day.n) : ""],
      ["night", "Night average", night.mean, night.n ? days(night.n) : ""]
    ];
    const list = $("history-stats");
    list.textContent = "";
    tiles.forEach(([slot, label, v, caption]) => {
      const li = el("li", "stat stat-" + slot);
      li.appendChild(el("p", "stat-label", label));
      li.appendChild(el("p", "stat-value" + (v == null ? " stat-none" : ""), Wx.fmt.temp(v)));
      if (caption) li.appendChild(el("p", "stat-caption", caption));
      list.appendChild(li);
    });
    const seaTileLi = seaTile(g);
    if (seaTileLi) list.appendChild(seaTileLi);
    precipTiles().concat(sunTiles()).forEach(li => list.appendChild(li));
    const windLi = windTile(g), humidityLi = humidityTile(g);
    if (windLi) list.appendChild(windLi);
    if (humidityLi) list.appendChild(humidityLi);
    if (compareCity()) list.appendChild(compareTile(g));
    if (airStatus() === "ready") list.appendChild(airTile(g));
    if (uvpReady()) list.appendChild(uvpTile(g));
  }
  // "Difference" (spec 0018): the mean of compare minus main over every date and slot where both cities have a temperature
  // for the source, worked out in °C; in °F it is scaled by 9/5 with no offset.
  function compareTile(g) {
    const c = compareShown(), name = shortName(compareCity());
    let sum = 0, n = 0;
    if (c && c.g) {
      g.dates.forEach(d => SLOTS.forEach(([slot]) => {
        const a = value(g.by[d], slot, "temperature_c", route.source), b = value(c.g.by[d], slot, "temperature_c", route.source);
        if (a == null || b == null || !isFinite(a) || !isFinite(b)) return;
        sum += b - a;
        n++;
      }));
    }
    const li = el("li", "stat stat-compare");
    li.appendChild(el("p", "stat-label", "Difference"));
    if (!n) {
      li.appendChild(el("p", "stat-value stat-none", NONE));
      li.appendChild(el("p", "stat-caption", "No shared readings in this period"));
      return li;
    }
    const f = Wx.unit === "F";
    const d = Math.round(sum / n * (f ? 9 / 5 : 1) * 10) / 10;
    const text = d === 0 ? name + " about the same"
      : name + " " + Math.abs(d).toFixed(1) + "°" + (f ? "F" : "C") + (d < 0 ? " colder" : " warmer");
    li.appendChild(el("p", "stat-value", text));
    li.appendChild(el("p", "stat-caption", "On average over " + n + (n === 1 ? " shared reading" : " shared readings")));
    return li;
  }
  // "Air quality peak" (spec 0015): the highest daily peak AQI, where a day's peak is the higher of its two values.
  // The same value at 12am and 12pm gives Day; equal peaks on different dates give the newest (dates are newest first).
  function airTile(g) {
    let best = null, bestDate = null, bestSlot = null;
    g.dates.forEach(d => {
      const dv = airValue(g, d, "day", "european_aqi"), nv = airValue(g, d, "night", "european_aqi");
      if (dv == null && nv == null) return;
      const slot = nv != null && (dv == null || nv > dv) ? "night" : "day";
      const v = slot === "day" ? dv : nv;
      if (best == null || v > best) { best = v; bestDate = d; bestSlot = slot; }
    });
    const li = el("li", "stat stat-air");
    li.appendChild(el("p", "stat-label", "Air quality peak"));
    const value = el("p", "stat-value" + (best == null ? " stat-none" : ""), Wx.aqi.fmt(best));
    const band = Wx.aqi.band(best);
    if (band) {
      const tag = el("span", "stat-band");
      tag.appendChild(Wx.aqi.swatch(band));
      tag.appendChild(el("span", "", band.label));
      value.appendChild(document.createTextNode(" "));
      value.appendChild(tag);
    }
    li.appendChild(value);
    const slotLabel = bestSlot && SLOTS.find(([slot]) => slot === bestSlot)[1];
    li.appendChild(el("p", "stat-caption", best == null ? "Not recorded yet" : Wx.fmt.day(bestDate) + ", " + slotLabel));
    return li;
  }

  // The period's UV and pollen (spec 0016), over the table's dates newest first: the 12pm UV of each date, and for each
  // pollen type with a shown value (rounds to at least 1) its daily higher value and the slot it came from (Day on a tie).
  function uvpSeries(g) {
    const uv = g.dates.map(d => airValue(g, d, "day", "uv_index"));
    const pollen = [];
    Wx.pollen.TYPES.forEach(([type, name]) => {
      const col = Wx.pollen.col(type);
      const daily = g.dates.map(d => {
        const dv = airValue(g, d, "day", col), nv = airValue(g, d, "night", col);
        if (dv == null && nv == null) return null;
        return nv != null && (dv == null || nv > dv) ? { v: nv, slot: "night" } : { v: dv, slot: "day" };
      });
      if (daily.some(x => x && Wx.pollen.on(x.v))) pollen.push({ type, name, daily });
    });
    return { uv, pollen };
  }
  // "Sea temperature" (spec 0022): the period's high and low over the table's dates, compared in °C before rounding.
  // On a tie the newer date wins, and on the same date Day wins. Null when the period has no sea value.
  function seaTile(g) {
    const ser = seaSeries(g);
    if (!ser.has) return null;
    let high = null, low = null;
    // Oldest first, night before day, so a later entry is always the newer (or the Day of the same date).
    ser.dates.forEach((d, i) => {
      [["night", ser.night[i]], ["day", ser.day[i]]].forEach(([slot, v]) => {
        if (v == null) return;
        if (!high || v >= high.v) high = { v, d, slot };
        if (!low || v <= low.v) low = { v, d, slot };
      });
    });
    const li = el("li", "stat stat-sea");
    li.appendChild(el("p", "stat-label", "Sea temperature"));
    const list = el("ul", "uvp-peaks sea-peaks");
    [["High", high], ["Low", low]].forEach(([name, x]) => {
      const item = el("li");
      item.appendChild(el("p", "uvp-peak", name + "\u00a0" + Wx.fmt.temp(x.v)));
      item.appendChild(el("p", "stat-caption", Wx.fmt.day(x.d) + ", " + SLOTS.find(([slot]) => slot === x.slot)[1]));
      list.appendChild(item);
    });
    li.appendChild(list);
    return li;
  }
  // One daily-total tile: the label, the value and the caption, with any extra nodes placed by the caller.
  function dailyTile(cls, label, value, caption) {
    const li = el("li", "stat " + cls);
    li.appendChild(el("p", "stat-label", label));
    li.appendChild(el("p", "stat-value" + (value === NONE ? " stat-none" : ""), value));
    li.appendChild(el("p", "stat-caption", caption));
    return li;
  }
  // Rain and snow over a list of daily rows (spec 0023), on the stored mm and cm: { total, snow, wettest, dry }. The list
  // is newest first, so only a strictly wetter day replaces one; wettest is null when no day reached 0.1 mm.
  function precipStats(list) {
    let total = 0, snow = 0, wettest = null, dry = 0;
    list.forEach(x => {
      total += x.v;
      snow += x.snow || 0;
      if (x.v >= 0.1 && (!wettest || x.v > wettest.v)) wettest = x;
      if (x.v < 0.1 && (x.snow === null || x.snow < 0.1)) dry++;
    });
    return { total, snow, wettest, dry };
  }
  // "Total precipitation", "Wettest day" and "Dry days" (spec 0023), or none without rows.
  function precipTiles() {
    const list = dailyMain(DAILY.precip);
    if (!list.length) return [];
    const s = precipStats(list), other = dailyCompare("precip");
    const total = dailyTile("stat-precip-total", "Total precipitation", Wx.fmt.rain(s.total),
      list.length + " of " + Wx.daysCounted(range.from, range.to, city.timezone) + " days recorded");
    if (s.snow >= 0.1) total.insertBefore(el("p", "precip-snow", ("Snow " + Wx.fmt.snow(s.snow)).replace(/ /g, "\u00a0")), total.lastChild);
    if (other) {
      total.appendChild(el("p", "precip-compare", other.name + " " + Wx.fmt.rain(precipStats(other.list).total) + " · " +
        other.list.length + " of " + other.counted + " days"));
    }
    const dry = dailyTile("stat-precip-dry", "Dry days", String(s.dry), "Days with no rain or snow");
    dry.querySelector(".stat-value").appendChild(el("span", "stat-of", " of " + list.length));
    return [total, s.wettest ? dailyTile("stat-precip-wet", "Wettest day", Wx.fmt.rain(s.wettest.v), Wx.fmt.day(s.wettest.d))
      : dailyTile("stat-precip-wet", "Wettest day", NONE, "No rain or snow"), dry];
  }
  // Sunshine over a list of daily rows (spec 0027), on the stored seconds: { total, high, low }; the newest date on a tie.
  function sunStats(list) {
    let total = 0, high = null, low = null;
    list.forEach(x => {
      total += x.v;
      if (!high || x.v > high.v) high = x;
      if (!low || x.v < low.v) low = x;
    });
    return { total, high, low };
  }
  // "Sunshine total", "Sunniest day" and "Greyest day" (spec 0027), or none without rows. When every row is equal, one
  // "Every day" tile takes the place of the two day tiles.
  function sunTiles() {
    const list = dailyMain(DAILY.sun);
    if (!list.length) return [];
    const s = sunStats(list), other = dailyCompare("sun");
    const fmt = v => Wx.sunshine.fmt(v).replace(" ", "\u00a0");
    const total = dailyTile("stat-sun stat-sun-total", "Sunshine total", fmt(s.total),
      list.length + " of " + Wx.sunshine.daysCounted(range.from, range.to, city.timezone) + " days recorded");
    if (other) {
      const line = el("p", "stat-caption stat-sun-cmp"), text = el("span");
      text.appendChild(el("span", "stat-sun-city", other.name));
      text.appendChild(document.createTextNode(" " + fmt(sunStats(other.list).total) + " · " + other.list.length + " of " + other.counted + " days"));
      line.appendChild(text);
      total.appendChild(line);
    }
    if (s.high.v === s.low.v) return [total, dailyTile("stat-sun stat-sun-every", "Every day", fmt(s.high.v), "Same every recorded day")];
    return [total, dailyTile("stat-sun", "Sunniest day", fmt(s.high.v), Wx.fmt.day(s.high.d)),
      dailyTile("stat-sun", "Greyest day", fmt(s.low.v), Wx.fmt.day(s.low.d))];
  }
  // The highest and lowest reading of a field (spec 0024) over the table's dates for the chosen source, compared in
  // metric before rounding: { high, low } of { v, d, slot }, or null when the period has no value. Zero is a value.
  // On a tie the newer date wins, and on the same date Day wins.
  function readingExtremes(g, field) {
    let high = null, low = null;
    // Oldest first, night before day, so a later entry is always the newer (or the Day of the same date).
    g.dates.slice().reverse().forEach(d => {
      ["night", "day"].forEach(slot => {
        const v = value(g.by[d], slot, field, route.source);
        if (v == null || !isFinite(v)) return;
        if (!high || v >= high.v) high = { v, d, slot };
        if (!low || v <= low.v) low = { v, d, slot };
      });
    });
    return high ? { high, low } : null;
  }
  // A tile of named readings (spec 0024): entries are [name, formatted value, { d, slot }].
  function readingTile(cls, label, entries) {
    const li = el("li", "stat " + cls);
    li.appendChild(el("p", "stat-label", label));
    const list = el("ul", "uvp-peaks");
    entries.forEach(([name, text, x]) => {
      const item = el("li");
      item.appendChild(el("p", "uvp-peak", name + "\u00a0" + text.replace(/ /g, "\u00a0")));
      item.appendChild(el("p", "stat-caption", Wx.fmt.day(x.d) + ", " + SLOTS.find(([slot]) => slot === x.slot)[1]));
      list.appendChild(item);
    });
    li.appendChild(list);
    return li;
  }
  // "Wind" (spec 0024): the windiest reading of the period. Null when the period has no wind value.
  function windTile(g) {
    const ext = readingExtremes(g, "wind_speed_ms");
    return ext && readingTile("stat-wind", "Wind", [["Windiest", Wx.fmt.wind(ext.high.v), ext.high]]);
  }
  // "Humidity" (spec 0024): the most humid and driest readings. Null when the period has no humidity value.
  function humidityTile(g) {
    const ext = readingExtremes(g, "humidity_pct");
    return ext && readingTile("stat-humidity", "Humidity",
      [["Most humid", Wx.fmt.pct(ext.high.v), ext.high], ["Driest", Wx.fmt.pct(ext.low.v), ext.low]]);
  }
  // "UV and pollen peak" (spec 0016): the highest 12pm UV and each shown pollen type's highest value. Dates are newest
  // first, so only a strictly higher value replaces one and equal values keep the newest date.
  function uvpTile(g) {
    const ser = uvpSeries(g);
    const peak = list => {
      let best = -1;
      list.forEach((x, i) => { if (x != null && (best < 0 || x > list[best])) best = i; });
      return best;
    };
    const entries = [];
    const ui = peak(ser.uv);
    if (ui >= 0) {
      const v = ser.uv[ui];
      entries.push(["UV", Wx.uv.fmt(v), Wx.uv.band(v), Wx.fmt.day(g.dates[ui])]);
    }
    ser.pollen.forEach(p => {
      const i = peak(p.daily.map(x => (x ? x.v : null)));
      const x = p.daily[i];
      entries.push([p.name, Wx.pollen.fmt(x.v), Wx.pollen.band(p.type, x.v),
        Wx.fmt.day(g.dates[i]) + ", " + SLOTS.find(([slot]) => slot === x.slot)[1]]);
    });
    const li = el("li", "stat stat-uvp");
    li.appendChild(el("p", "stat-label", "UV and pollen peak"));
    if (!entries.length) {
      li.appendChild(el("p", "stat-value stat-none", NONE));
      li.appendChild(el("p", "stat-caption", "Not recorded yet"));
      return li;
    }
    const list = el("ul", "uvp-peaks");
    entries.forEach(([name, num, band, caption]) => {
      const item = el("li");
      const line = el("p", "uvp-peak", name + "\u00a0" + num + " ");
      line.appendChild(el("span", "uvp-sep", "·"));
      line.appendChild(document.createTextNode("\u00a0" + band.replace(/ /g, "\u00a0")));
      item.appendChild(line);
      item.appendChild(el("p", "stat-caption", caption));
      list.appendChild(item);
    });
    li.appendChild(list);
    return li;
  }

  function renderTable(g) {
    const source = route.source;
    const pages = Math.max(1, Math.ceil(g.dates.length / TABLE_ROWS));
    page = Math.min(page, pages - 1);
    const first = page * TABLE_ROWS;
    const onPage = g.dates.slice(first, first + TABLE_ROWS);
    const table = $("history-table");
    // A focused highlighted date cell (Source agreement or a guess.js row link, spec 0028) gets focus back after a
    // re-render, such as a late air, sea or daily reply.
    const had = document.activeElement;
    const refocus = had && table.contains(had) && had.closest("tr.is-agree-target") ? had.closest("tr").dataset.date : null;
    table.textContent = "";
    const withAir = airAvailable();
    table.appendChild(el("caption", "visually-hidden", "Daily readings, " + SOURCES[source] + ", newest first" +
      (withAir ? ". Air quality from Open-Meteo." : "")));
    const head = el("thead");
    const top = el("tr");
    const dateTh = el("th", "date", "Date");
    dateTh.scope = "col";
    dateTh.rowSpan = 2;
    top.appendChild(dateTh);
    const sub = el("tr");
    SLOTS.forEach(([, label]) => {
      const th = el("th", "slot-start", label);
      th.scope = "colgroup";
      th.colSpan = FIELDS.length + (withAir ? 2 : 0);
      top.appendChild(th);
      FIELDS.forEach(([, name], i) => {
        const h = el("th", i ? "" : "slot-start", name);
        h.scope = "col";
        sub.appendChild(h);
      });
      if (!withAir) return;
      const aqiTh = el("th", "", "AQI");
      aqiTh.scope = "col";
      sub.appendChild(aqiTh);
      const pmTh = el("th", "", "PM2.5 ");
      pmTh.scope = "col";
      pmTh.appendChild(el("span", "th-unit", "µg/m³"));
      sub.appendChild(pmTh);
    });
    head.appendChild(top);
    head.appendChild(sub);
    table.appendChild(head);
    const body = el("tbody");
    onPage.forEach(d => {
      const tr = el("tr");
      tr.dataset.date = d;
      // A date with only an air row isn't a viewer step, so its cells don't look clickable.
      if (!g.by[d] && !g.pic[d]) tr.classList.add("is-air-only");
      const th = el("th", "date", Wx.fmt.day(d));
      th.scope = "row";
      tr.appendChild(th);
      SLOTS.forEach(([slot]) => {
        FIELDS.forEach(([field, , fmt], i) => {
          const td = el("td", i ? "" : "slot-start", cell(fmt, value(g.by[d], slot, field, source)));
          td.dataset.slot = slot;
          tr.appendChild(td);
        });
        if (withAir) airCells(g, d, slot).forEach(td => tr.appendChild(td));
      });
      body.appendChild(tr);
    });
    table.appendChild(body);
    $("history-page-info").textContent = "Days " + (first + 1) + "–" + (first + onPage.length) + " of " + g.dates.length;
    $("history-newer").disabled = page === 0;
    $("history-older").disabled = page >= pages - 1;
    markTable();
    markAgree();
    const back = refocus && table.querySelector("tr.is-agree-target");
    if (back && back.dataset.date === refocus) back.querySelector("th").focus({ preventScroll: true });
  }
  // The AQI cell ("[swatch] 32 Fair", the label as text) and the PM2.5 cell ("8.4") of one slot; missing values show "–".
  function airCells(g, d, slot) {
    const aqi = airValue(g, d, slot, "european_aqi"), band = Wx.aqi.band(aqi);
    const a = el("td", "aqi-cell", band ? undefined : NONE);
    if (band) {
      a.appendChild(Wx.aqi.swatch(band));
      a.appendChild(el("span", "aqi-num", Wx.aqi.fmt(aqi)));
      a.appendChild(document.createTextNode(" " + band.label));
    }
    const pm = el("td", "pm-cell", Wx.aqi.num(airValue(g, d, slot, "pm2_5_ugm3")));
    a.dataset.slot = slot;
    pm.dataset.slot = slot;
    return [a, pm];
  }
  // Outlines the selected date's Day or Night cells, when that row is on this page.
  function markTable() {
    $("history-table").querySelectorAll(".is-pick, .is-pick-date").forEach(c => c.classList.remove("is-pick", "is-pick-first", "is-pick-last", "is-pick-date"));
    if (!sel) return;
    const tr = Array.from($("history-table").querySelectorAll("tbody tr")).find(t => t.dataset.date === sel.date);
    if (!tr) return;
    tr.querySelector("th").classList.add("is-pick-date");
    const cells = Array.from(tr.querySelectorAll("td")).filter(td => td.dataset.slot === sel.slot);
    cells.forEach((td, i) => {
      td.classList.add("is-pick");
      if (i === 0) td.classList.add("is-pick-first");
      if (i === cells.length - 1) td.classList.add("is-pick-last");
    });
  }

  // --- Satellite picture viewer ---
  function renderPicture() {
    if (!shown || !sel) return;
    const i = stepIndex(shown.steps, sel);
    const when = Wx.pic.when(sel.date, sel.slot);
    if ($("history-pic-label").textContent !== when) $("history-pic-label").textContent = when;
    const older = $("history-pic-older"), newer = $("history-pic-newer");
    const had = document.activeElement;
    older.disabled = i <= 0;
    newer.disabled = i < 0 || i >= shown.steps.length - 1;
    // A button that was focused and is now disabled hands focus to the other one, so focus isn't lost.
    if (had === older && older.disabled && !newer.disabled) newer.focus();
    if (had === newer && newer.disabled && !older.disabled) older.focus();
    const row = shown.g.pic[sel.date] && shown.g.pic[sel.date][sel.slot];
    const url = row && pics && !pics.failed ? pics.urls[row.storage_path] || null : null;
    const caption = $("history-pic-caption");
    if (url) {
      const k = row.storage_path + "|" + url;
      if (k !== viewerKey) {
        viewerKey = k;
        viewerFailed = false;
        Wx.pic.show(viewer, { url, row, city, failText: MSG.picFailed,
          onFail: () => { if (viewerKey === k) { viewerFailed = true; caption.textContent = Wx.pic.CREDIT; } } });
      }
      caption.textContent = viewerFailed ? Wx.pic.CREDIT : Wx.pic.caption(row);
      return;
    }
    viewerKey = null;
    caption.textContent = Wx.pic.CREDIT;
    // The city's today (or later) has no picture yet: it is saved after midnight.
    const pending = city && sel.date >= todayIn(city.timezone);
    Wx.pic.show(viewer, { text: row || (pics && pics.failed) ? MSG.picFailed
      : pending ? "The satellite picture for " + when + " is saved after midnight, city time." : "No satellite picture for " + when });
  }
  // Selects a date and slot from the viewer buttons, the chart or the table, and updates all three.
  // fromKeys shows that point's tooltip on the chart.
  function select(s, fromKeys) {
    if (!shown || stepIndex(shown.steps, s) < 0) return;
    const same = sel && sel.date === s.date && sel.slot === s.slot;
    sel = { date: s.date, slot: s.slot };
    if (!same) { markTable(); renderPicture(); }
    if (!same || fromKeys) updateChart(fromKeys);
  }
  function step(by, fromKeys) {
    if (!shown) return;
    const i = stepIndex(shown.steps, sel), next = shown.steps[i + by];
    if (next) select(next, fromKeys);
  }

  // --- Charts ---
  function destroyCharts() {
    charts.forEach(c => { try { c.destroy(); } catch (e) { /* already gone */ } });
    charts = [];
    tempChart = null;
  }
  function colors() {
    const css = getComputedStyle(document.documentElement);
    const v = name => css.getPropertyValue(name).trim();
    return { day: v("--chart-day"), night: v("--chart-night"), compare: v("--chart-compare"), daylight: v("--chart-daylight"), gap: v("--chart-gap"),
      sunshine: v("--chart-sunshine"), snow: v("--text"),
      surface: v("--surface"), grid: v("--chart-grid"), text: v("--chart-text"), pick: v("--pick"),
      alder: v("--chart-night"), birch: v("--aqi-extremely-poor"), grass: v("--ok") };
  }
  // The temperature chart's selected point as { dataset, index } in its data (day is dataset 0, night 1), or null.
  function chartPick() {
    if (!shown || !sel) return null;
    const index = shown.dates.indexOf(sel.date);
    return index < 0 ? null : { dataset: sel.slot === "day" ? 0 : 1, index };
  }
  // A line chart of day (solid) and night (dashed) temperatures; gaps where a value is missing.
  // With pick, the selected point is drawn larger with a --pick ring, over a dashed --pick guide line (spec 0009).
  // With cmp ({ main, name, day, night }, spec 0018) the compare city's Day and Night follow in --chart-compare, with
  // their own dashes and markers, drawn under the main city's lines; the labels then start with the city names.
  function lineConfig(labels, day, night, c, points, pick, cmp) {
    const radius = points || labels.length <= 45 ? 3 : 0;
    const picked = ctx => {
      const p = pick && chartPick();
      return !!p && ctx.type === "data" && ctx.datasetIndex === p.dataset && ctx.dataIndex === p.index;
    };
    const dataset = (label, data, color, dash, style) => ({
      label, data, borderColor: color, backgroundColor: color, borderWidth: 2.5, borderDash: dash, pointStyle: style,
      pointRadius: pick ? ctx => (picked(ctx) ? 6 : radius) : radius, pointHoverRadius: pick ? ctx => (picked(ctx) ? 6 : 5) : 5,
      pointBorderWidth: pick ? ctx => (picked(ctx) ? 3 : 0) : 0, pointBorderColor: pick ? ctx => (picked(ctx) ? c.pick : color) : color,
      pointHoverBorderWidth: pick ? ctx => (picked(ctx) ? 3 : 0) : 0, pointHoverBorderColor: pick ? ctx => (picked(ctx) ? c.pick : color) : color,
      pointHitRadius: 8, spanGaps: false, tension: 0
    });
    const font = { family: getComputedStyle(document.body).fontFamily, size: 12 };
    const ticks = extra => Object.assign({ color: c.text, font }, extra);
    const prefix = who => (cmp ? who + " · " : "");
    const datasets = [dataset(prefix(cmp && cmp.main) + "Day (12pm)", day, c.day, [], "circle"),
      dataset(prefix(cmp && cmp.main) + "Night (12am)", night, c.night, [6, 4], "rect")];
    if (cmp) {
      datasets.forEach(d => { d.order = 0; });
      datasets.push(compareDataset(cmp.name + " · Day (12pm)", cmp.day, c, [2, 3], "triangle", radius),
        compareDataset(cmp.name + " · Night (12am)", cmp.night, c, [12, 4], "star", radius));
    }
    const config = {
      type: "line",
      data: { labels, datasets },
      options: {
        responsive: true, maintainAspectRatio: false, animation: false,
        interaction: { mode: "index", intersect: false },
        // The legend is HTML in the card head (it shows the real dash and marker), so Chart.js's own is off.
        plugins: {
          legend: { display: false },
          tooltip: { usePointStyle: true, borderColor: c.grid, borderWidth: 1, padding: 10, boxPadding: 4 }
        },
        scales: {
          x: { grid: { display: false }, border: { color: c.grid }, ticks: ticks({ autoSkip: true, autoSkipPadding: 16, maxRotation: 0 }) },
          y: { grid: { color: c.grid }, border: { display: false }, ticks: ticks({ padding: 8, maxTicksLimit: 6, callback: v => v + "°" }) }
        }
      }
    };
    if (pick) {
      // Pointing at a point (or tapping near one) selects its date and slot in the viewer.
      const choose = (evt, chart, intersect) => {
        const hit = chart.getElementsAtEventForMode(evt, "nearest", { intersect }, false)[0];
        const date = hit && hit.datasetIndex <= 1 && shown && shown.dates[hit.index];
        if (date && hit.element && !hit.element.skip) select({ date, slot: hit.datasetIndex === 0 ? "day" : "night" });
      };
      config.options.onHover = (evt, active, chart) => choose(evt, chart, true);
      config.options.onClick = (evt, active, chart) => choose(evt, chart, false);
      config.plugins = [{
        id: "wxPickLine",
        beforeDatasetsDraw(chart) {
          const p = chartPick(), area = chart.chartArea;
          if (!p || !area || !chart.scales.x) return;
          const x = chart.scales.x.getPixelForValue(p.index), ctx = chart.ctx;
          ctx.save();
          ctx.strokeStyle = c.pick;
          ctx.lineWidth = 1;
          ctx.setLineDash([3, 3]);
          ctx.beginPath();
          ctx.moveTo(x, area.top);
          ctx.lineTo(x, area.bottom);
          ctx.stroke();
          ctx.restore();
        }
      }];
    }
    return config;
  }
  // One of the compare city's lines (spec 0018). Star and crossRot markers are only stroked, so they get a border and are
  // one size larger; the line is drawn under the main city's (a higher order is drawn first).
  function compareDataset(label, data, c, dash, style, radius) {
    const stroked = style === "star" || style === "crossRot";
    return {
      label, data, borderColor: c.compare, backgroundColor: c.compare, pointBorderColor: c.compare, pointBackgroundColor: c.compare,
      borderWidth: 2.5, borderDash: dash, pointStyle: style, pointRadius: radius && stroked ? radius + 1 : radius,
      pointHoverRadius: stroked ? 6 : 5, pointBorderWidth: stroked ? 2 : 0, pointHoverBorderWidth: stroked ? 2 : 0,
      pointHitRadius: 8, spanGaps: false, tension: 0, order: 1
    };
  }
  // The HTML legend of a chart card: [modifier, label] items.
  function setLegend(node, items) {
    node.textContent = "";
    items.forEach(([key, label]) => {
      const item = el("span", "legend-item legend-" + key);
      item.appendChild(el("span", "legend-glyph"));
      item.appendChild(document.createTextNode(label));
      node.appendChild(item);
    });
  }
  // Day and Night legend items, with the compare city's when it has lines.
  const slotLegend = cmp => (cmp ? [["day", cmp.main + " · Day (12pm)"], ["night", cmp.main + " · Night (12am)"],
    ["compare-day", cmp.name + " · Day (12pm)"], ["compare-night", cmp.name + " · Night (12am)"]]
    : [["day", "Day (12pm)"], ["night", "Night (12am)"]]);
  // Redraws the selected point and guide line. From the keyboard it also shows that point's tooltip, when it has a value.
  // Hover and taps redraw on the next tick, outside Chart.js's own event handling.
  function updateChart(fromKeys) {
    const chart = tempChart;
    if (!chart || typeof chart.update !== "function") return;
    if (!fromKeys) {
      Promise.resolve().then(() => { if (chart === tempChart) chart.update("none"); });
      return;
    }
    const p = chartPick();
    const meta = p && chart.getDatasetMeta(p.dataset);
    const point = meta && meta.data[p.index];
    const has = p && chart.data.datasets[p.dataset].data[p.index] != null;
    const active = has ? [{ datasetIndex: p.dataset, index: p.index }] : [];
    chart.setActiveElements(active);
    if (chart.tooltip) chart.tooltip.setActiveElements(active, point ? { x: point.x, y: point.y } : { x: 0, y: 0 });
    chart.update();
  }
  // "Day and night temperature, Sep 28 to Oct 27, Average. Day 12°C to 24°C, night 4°C to 15°C."
  function summary(title, day, night) {
    const t = v => Math.round(v) + "°" + (Wx.unit === "F" ? "F" : "C");
    const spread = list => {
      const v = list.filter(x => x != null);
      return v.length ? t(Math.min(...v)) + " to " + t(Math.max(...v)) : "no readings";
    };
    return title + ", " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) + ", " + SOURCES[route.source] +
      ". Day " + spread(day) + ", night " + spread(night) + ".";
  }
  // " Oslo: day 10°C to 18°C, night 2°C to 9°C." for a chart label; fmt formats one value.
  function compareSentence(name, day, night, fmt) {
    const spread = list => {
      const v = list.filter(x => x != null);
      return v.length ? fmt(Math.min(...v)) + " to " + fmt(Math.max(...v)) : "no readings";
    };
    return " " + name + ": day " + spread(day) + ", night " + spread(night) + ".";
  }
  function draw(canvas, config, label) {
    canvas.setAttribute("aria-label", label);
    const chart = new window.Chart(canvas, config);
    charts.push(chart);
    return chart;
  }

  function renderCharts(g) {
    destroyCharts();
    const source = route.source;
    const len = span(range.from, range.to);
    const usable = typeof window.Chart === "function";
    setHidden($("history-charts-msg"), usable);
    setHidden($("history-temp-card"), !usable);
    setHidden($("history-avg-card"), !usable || len <= 31);
    setHidden($("history-air-card"), !usable || airStatus() !== "ready");
    setHidden($("history-uvp-card"), !usable || !uvpReady());
    setHidden($("history-daylight-card"), !usable || Wx.daylight(city.lat, range.to) === null);
    const seaSer = seaSeries(g), seaFailed = seaStatus() === "failed";
    setHidden($("history-sea-card"), !usable || !(seaSer.has || seaFailed));
    setHidden($("history-sea-legend"), seaFailed);
    setHidden($("history-sea-box"), seaFailed);
    setHidden($("history-sea-msg"), !seaFailed);
    setHidden($("history-wind-card"), !usable);
    setHidden($("history-humidity-card"), !usable);
    if (!usable) return;
    const c = colors();
    try {
      // Main graph: the table's dates, oldest first.
      const dates = g.dates.slice().reverse();
      const temps = (gg, slot) => dates.map(d => chartTemp(value(gg.by[d], slot, "temperature_c", source)));
      const day = temps(g, "day"), night = temps(g, "night");
      // The compare city (spec 0018), on the main city's dates; it has lines on a chart only where it has a value.
      const other = compareShown();
      const main = other && shortName(city);
      let cmpTemp = null;
      if (other && other.g) {
        const cDay = temps(other.g, "day"), cNight = temps(other.g, "night");
        if (cDay.concat(cNight).some(v => v != null)) cmpTemp = { main, name: other.label, day: cDay, night: cNight };
      }
      setLegend($("history-temp-legend"), slotLegend(cmpTemp));
      const t = v => Math.round(v) + "°" + (Wx.unit === "F" ? "F" : "C");
      tempChart = draw($("history-temp-chart"), lineConfig(dates.map(Wx.fmt.day), day, night, c, false, true, cmpTemp),
        summary("Day and night temperature", day, night) + (cmpTemp ? compareSentence(cmpTemp.name, cmpTemp.day, cmpTemp.night, t) : ""));
      const air = other && other.air && other.g ? { main, name: other.label, g: other.g } : null;
      if (seaSer.has) seaChart(seaSer, c);
      readingChart(READING_CHARTS.wind, g, dates, c, other);
      readingChart(READING_CHARTS.humidity, g, dates, c, other);
      if (airStatus() === "ready") airChart(g, dates, c, air);
      if (uvpReady()) uvpChart(g, dates, c, air);
      if (Wx.daylight(city.lat, range.to) !== null) daylightChart(c);

      // Period averages: weeks from Monday up to 120 days, calendar months beyond, over the whole period.
      if (len > 31) {
        const weekly = len <= 120;
        const buckets = [];
        for (let d = range.from; d <= range.to; d = addDays(d, 1)) {
          const k = weekly ? monday(d) : d.slice(0, 7);
          if (!buckets.length || buckets[buckets.length - 1].key !== k) buckets.push({ key: k, dates: [] });
          buckets[buckets.length - 1].dates.push(d);
        }
        const mean = (b, slot) => {
          const v = b.dates.map(d => value(g.by[d], slot, "temperature_c", source)).filter(x => x != null);
          return v.length ? chartTemp(v.reduce((a, x) => a + x, 0) / v.length) : null;
        };
        const title = weekly ? "Weekly averages" : "Monthly averages";
        $("history-avg-title").textContent = title;
        const aDay = buckets.map(b => mean(b, "day")), aNight = buckets.map(b => mean(b, "night"));
        const labels = buckets.map(b => (weekly ? "Week of " + Wx.fmt.day(b.key) : monthLabel(b.key)));
        draw($("history-avg-chart"), lineConfig(labels, aDay, aNight, c, true),
          summary((weekly ? "Weekly" : "Monthly") + " average temperature", aDay, aNight));
      }
    } catch (e) {
      destroyCharts();
      setHidden($("history-charts-msg"), false);
      setHidden($("history-temp-card"), true);
      setHidden($("history-avg-card"), true);
      setHidden($("history-sea-card"), true);
      setHidden($("history-wind-card"), true);
      setHidden($("history-humidity-card"), true);
      setHidden($("history-air-card"), true);
      setHidden($("history-uvp-card"), true);
      setHidden($("history-daylight-card"), true);
    }
  }
  // The sea temperature chart (spec 0022): Day and Night sea surface temperature over the table's dates, with the
  // temperature chart's dashes and marker shapes but thinner lines and hollow markers. Not focusable, no picture link.
  // The y-axis keeps a minimum span, so a steady sea looks steady.
  function seaChart(ser, c) {
    const day = ser.day.map(chartTemp), night = ser.night.map(chartTemp);
    const config = lineConfig(ser.dates.map(Wx.fmt.day), day, night, c, false, false, null);
    const radius = ser.dates.length <= 45 ? 3.5 : 0;
    config.data.datasets.forEach((d, i) => {
      const color = i === 0 ? c.day : c.night;
      Object.assign(d, { label: "Sea · " + (i === 0 ? "Day (12pm)" : "Night (12am)"), borderWidth: 2,
        pointRadius: radius, pointHoverRadius: 5, pointBackgroundColor: c.surface, pointBorderColor: color,
        pointBorderWidth: 2, pointHoverBorderWidth: 2, pointHoverBorderColor: color, pointHoverBackgroundColor: c.surface });
    });
    const f = Wx.unit === "F";
    const all = day.concat(night).filter(v => v != null);
    let lo = Math.min(...all) - (f ? 2 : 1), hi = Math.max(...all) + (f ? 2 : 1);
    const minSpan = f ? 7 : 4;
    if (hi - lo < minSpan) { const mid = (lo + hi) / 2; lo = mid - minSpan / 2; hi = mid + minSpan / 2; }
    const y = config.options.scales.y;
    y.beginAtZero = false;
    y.suggestedMin = lo;
    y.suggestedMax = hi;
    const deg = v => Math.round(v) + "°" + (f ? "F" : "C");
    config.options.plugins.tooltip.callbacks = { label: ctx => ctx.dataset.label + ": " + deg(ctx.parsed.y) };
    // "Day 18 to 21°C", "Day 19°C" or "night not recorded", from the °C values rounded as Wx.fmt.temp does.
    const num = v => Wx.fmt.temp(v).replace(/°[CF]$/, "");
    const spread = (name, list) => {
      const v = list.filter(x => x != null);
      if (!v.length) return name + " not recorded";
      const a = num(Math.min(...v)), b = num(Math.max(...v));
      return name + " " + (a === b ? a : a + " to " + b) + "°" + (f ? "F" : "C");
    };
    draw($("history-sea-chart"), config, "Sea temperature, " + Wx.fmt.day(ser.dates[0]) + " to " +
      Wx.fmt.day(ser.dates[ser.dates.length - 1]) + ". " + spread("Day", ser.day) + ", " + spread("night", ser.night) + ".");
  }
  // The Wind and Humidity charts (spec 0024): a field's Day and Night values over the table's dates for the chosen source,
  // with the temperature chart's lines. chart(v) turns a metric value into the chart's unit (1 decimal), fmt is the
  // Wx.fmt formatter and unit the text it ends in, so ranges read "Day 4 to 31 km/h" with the unit once.
  const READING_CHARTS = {
    wind: {
      key: "wind", title: "Wind", field: "wind_speed_ms", fmt: v => Wx.fmt.wind(v),
      unit: () => (Wx.unit === "F" ? " mph" : " km/h"),
      chart: v => (v == null ? null : Math.round(v * (Wx.unit === "F" ? 2.236936 : 3.6) * 10) / 10)
    },
    humidity: {
      key: "humidity", title: "Humidity", field: "humidity_pct", fmt: v => Wx.fmt.pct(v), unit: () => "%",
      chart: v => (v == null ? null : Math.round(v * 10) / 10)
    }
  };
  // other is compareShown(): the compare city's lines are drawn on the main city's dates when it has a value.
  function readingChart(spec, g, dates, c, other) {
    const metric = (gg, slot) => dates.map(d => value(gg.by[d], slot, spec.field, route.source));
    const day = metric(g, "day"), night = metric(g, "night");
    const has = day.concat(night).some(v => v != null);
    const id = name => $("history-" + spec.key + "-" + name);
    setHidden(id("box"), !has);
    setHidden(id("legend"), !has);
    setHidden(id("empty"), has);
    let cmp = null, cDay = null, cNight = null;
    if (other && other.g) {
      cDay = metric(other.g, "day");
      cNight = metric(other.g, "night");
      if (cDay.concat(cNight).some(v => v != null)) {
        cmp = { main: shortName(city), name: other.label, day: cDay.map(spec.chart), night: cNight.map(spec.chart) };
      }
    }
    setLegend(id("legend"), slotLegend(has && cmp));
    if (!has) return;
    const unit = spec.unit();
    const config = lineConfig(dates.map(Wx.fmt.day), day.map(spec.chart), night.map(spec.chart), c, false, false, cmp);
    const y = config.options.scales.y;
    if (spec.key === "humidity") {
      y.min = 0;
      y.max = 100;
      y.ticks = Object.assign({}, y.ticks, { stepSize: 20, callback: v => v + "%" });
      delete y.ticks.maxTicksLimit;
    } else {
      y.beginAtZero = true;
      y.ticks.callback = v => Math.round(v * 10) / 10 + unit;
    }
    // Tooltips format the metric value as the tiles and table do: "Day (12pm): 18 km/h".
    const sets = [day, night, cDay, cNight];
    config.options.plugins.tooltip.callbacks = {
      label: ctx => ctx.dataset.label + ": " + spec.fmt(sets[ctx.datasetIndex][ctx.dataIndex])
    };
    // "Day 4 to 31 km/h", "Day 4 km/h" or "night not recorded", rounded as the Wx.fmt formatter rounds.
    const num = v => spec.fmt(v).slice(0, -unit.length);
    const spread = (name, list) => {
      const v = list.filter(x => x != null);
      if (!v.length) return name + " not recorded";
      const a = num(Math.min(...v)), b = num(Math.max(...v));
      return name + " " + (a === b ? a : a + " to " + b) + unit;
    };
    draw(id("chart"), config, spec.title + ", " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) + ", " +
      SOURCES[route.source] + ". " + spread("Day", day) + ", " + spread("night", night) + "." +
      (cmp ? " " + cmp.name + ": " + spread("day", cDay) + ", " + spread("night", cNight) + "." : ""));
  }
  // The air quality chart (spec 0015): day and night European AQI over the table's dates, y from 0 with grid lines on
  // the band edges. With no AQI in the period, a short text takes the place of the canvas.
  // With other (the compare city's { main, name, g } once its air rows are ready, spec 0018) its Day and Night AQI are
  // drawn too, when it has any.
  function airChart(g, dates, c, other) {
    const aqi = (gg, slot) => dates.map(d => airValue(gg, d, slot, "european_aqi"));
    const day = aqi(g, "day"), night = aqi(g, "night");
    const has = day.concat(night).some(v => v != null);
    setHidden($("history-air-box"), !has);
    setHidden($("history-air-legend"), !has);
    setHidden($("history-air-empty"), has);
    let cmpAir = null;
    if (other) {
      const cDay = aqi(other.g, "day"), cNight = aqi(other.g, "night");
      if (cDay.concat(cNight).some(v => v != null)) cmpAir = { main: other.main, name: other.name, day: cDay, night: cNight };
    }
    setLegend($("history-air-legend"), slotLegend(has && cmpAir));
    if (!has) return;
    const config = lineConfig(dates.map(Wx.fmt.day), day, night, c, false, false, cmpAir);
    const y = config.options.scales.y;
    y.min = 0;
    y.suggestedMax = 60;
    y.ticks = Object.assign({}, y.ticks, { stepSize: 20, callback: v => String(v) });
    delete y.ticks.maxTicksLimit;
    // The tooltip names the band, so it doesn't rely on colour: "Day (12pm): 32 Fair".
    config.options.plugins.tooltip.callbacks = {
      label: ctx => {
        const band = Wx.aqi.band(ctx.parsed.y);
        return ctx.dataset.label + ": " + Wx.aqi.fmt(ctx.parsed.y) + (band ? " " + band.label : "");
      }
    };
    const spread = list => {
      const v = list.filter(x => x != null);
      return v.length ? Wx.aqi.fmt(Math.min(...v)) + " to " + Wx.aqi.fmt(Math.max(...v)) : "not recorded";
    };
    draw($("history-air-chart"), config, "European AQI, " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) +
      ". Day " + spread(day) + ", night " + spread(night) + "." +
      (cmpAir ? compareSentence(cmpAir.name, cmpAir.day, cmpAir.night, Wx.aqi.fmt) : ""));
  }

  // The Daylight chart (spec 0020): the hours of daylight on every date of the period, oldest first, from the city's
  // latitude alone, so the source, the unit and the readings never change it. The shortest and longest days (the newest on
  // a tie) are marked unless every day is the same. A compare city with a latitude gets a dashed line, never marked.
  function daylightChart(c) {
    const dates = [];
    for (let d = range.from; d <= range.to; d = addDays(d, 1)) dates.push(d);
    const hours = lat => dates.map(d => Wx.daylight(lat, d));
    const main = hours(city.lat), ext = extremes(main);
    const other = compareCity();
    const cmpOn = !!other && Wx.daylight(other.lat, range.to) !== null;
    const cmpName = cmpOn ? shortName(other) : "";
    const cmpData = cmpOn ? hours(other.lat) : null;
    const label = cmpOn ? shortName(city) + " · Daylight" : "Daylight";
    // Marks draw on top (the lowest order), then the main line, then the compare line underneath.
    const line = (name, data, color, dash, order) => ({ label: name, data, borderColor: color, backgroundColor: color, borderWidth: 2.5,
      borderDash: dash, pointRadius: 0, pointHoverRadius: 4, pointHitRadius: 8, spanGaps: false, tension: 0, order });
    const mark = (name, at, style) => ({ label: name, data: main.map((v, i) => (i === at ? v : null)), showLine: false, wxMark: true,
      borderColor: c.daylight, backgroundColor: c.daylight, pointBorderColor: c.surface, pointHoverBorderColor: c.surface,
      pointBorderWidth: 2, pointHoverBorderWidth: 2, pointStyle: style, pointRadius: 6, pointHoverRadius: 7, pointHitRadius: 8, order: 0 });
    const datasets = [line(label, main, c.daylight, [], 1)];
    const items = [["daylight", label]];
    if (ext.differ) {
      datasets.push(mark("Shortest day", ext.min, "rectRot"), mark("Longest day", ext.max, "triangle"));
      items.push(["shortest", "Shortest day"], ["longest", "Longest day"]);
    }
    if (cmpOn) {
      datasets.push(line(cmpName + " · Daylight", cmpData, c.compare, [2, 3], 2));
      items.push(["compare-daylight", cmpName + " · Daylight"]);
    }
    setLegend($("history-daylight-legend"), items);
    // "Dec 11: 6h 05m, −2 min 3 s since Dec 10. Shortest: Dec 11, 6h 05m · Longest: Dec 1, 6h 32m. Oslo: …"
    const at = i => Wx.fmt.day(dates[i]) + ", " + Wx.fmtDaylight(main[i]);
    let text = Wx.fmt.day(range.to) + ": " + daylightDay(city.lat) + ".";
    if (ext.differ) text += " Shortest: " + at(ext.min) + " · Longest: " + at(ext.max) + ".";
    if (cmpOn) text += " " + cmpName + ": " + daylightDay(other.lat) + ".";
    $("history-daylight-summary").textContent = text;
    const font = { family: getComputedStyle(document.body).fontFamily, size: 12 };
    const ticks = extra => Object.assign({ color: c.text, font }, extra);
    const config = {
      type: "line",
      data: { labels: dates.map(Wx.fmt.day), datasets },
      options: {
        responsive: true, maintainAspectRatio: false, animation: false,
        interaction: { mode: "index", intersect: false },
        plugins: {
          legend: { display: false },
          // "Jun 21: 18h 50m"; with a compare city the date is the title and each line is named: "Oslo · Daylight: 18h 50m".
          tooltip: { usePointStyle: true, borderColor: c.grid, borderWidth: 1, padding: 10, boxPadding: 4,
            filter: item => item.raw != null,
            callbacks: {
              title: list => (cmpOn && list.length ? list[0].label : ""),
              label: ctx => (ctx.dataset.wxMark ? ctx.dataset.label
                : (cmpOn ? ctx.dataset.label : ctx.label) + ": " + Wx.fmtDaylight(ctx.parsed.y))
            } }
        },
        scales: {
          x: { grid: { display: false }, border: { color: c.grid }, ticks: ticks({ autoSkip: true, autoSkipPadding: 16, maxRotation: 0 }) },
          y: { min: 0, max: 24, grid: { color: c.grid }, border: { display: false }, ticks: ticks({ padding: 8, stepSize: 6, callback: v => v + "h" }) }
        }
      }
    };
    // "Daylight: shortest 5h 54m on Dec 22, longest 6h 32m on Dec 1." or "Daylight: 24h 00m every day."
    const spread = (vals, e) => (e.differ ? "shortest " + Wx.fmtDaylight(vals[e.min]) + " on " + Wx.fmt.day(dates[e.min]) +
      ", longest " + Wx.fmtDaylight(vals[e.max]) + " on " + Wx.fmt.day(dates[e.max]) : Wx.fmtDaylight(vals[0]) + " every day");
    draw($("history-daylight-chart"), config, "Daylight: " + spread(main, ext) + "." +
      (cmpOn ? " " + cmpName + ": " + spread(cmpData, extremes(cmpData)) + "." : ""));
  }
  // The indexes of the lowest and highest values, the later one on a tie, and whether they differ.
  function extremes(vals) {
    let min = 0, max = 0;
    vals.forEach((v, i) => { if (v <= vals[min]) min = i; if (v >= vals[max]) max = i; });
    return { min, max, differ: vals[min] !== vals[max] };
  }
  // The period's last day against the day before it (even when that is outside the period) at one latitude:
  // "6h 05m, −2 min 3 s since Dec 10", with a note when the sun doesn't set or rise at all.
  function daylightDay(lat) {
    const prev = addDays(range.to, -1);
    const now = Wx.daylight(lat, range.to);
    const s = Math.round((now - Wx.daylight(lat, prev)) * 3600);
    const a = Math.abs(s), min = Math.floor(a / 60), sec = a % 60;
    const change = !s ? "no change" : (s < 0 ? "−" : "+") + (min ? min + " min" + (sec ? " " + sec + " s" : "") : sec + " s");
    const note = now === 24 ? " (sun doesn't set)" : now === 0 ? " (sun doesn't rise)" : "";
    return Wx.fmtDaylight(now) + note + ", " + change + " since " + Wx.fmt.day(prev);
  }

  // --- Daily totals (specs 0023 and 0027) ---
  // The Rain and snow and Sunshine cards: hidden while loading or without their table, otherwise a chart, or the empty or
  // error message in its place. Without Chart.js only the chart and its legend are hidden; the text and tiles still show.
  function renderDaily() {
    [["precip", MSG.precipEmpty, MSG.precipFailed, precipChart], ["sun", MSG.sunEmpty, MSG.sunFailed, sunChart]].forEach(([key, empty, failed, chart]) => {
      const id = name => $("history-" + key + "-" + name);
      const status = dailyStatus(DAILY[key]), list = dailyMain(DAILY[key]);
      const plot = show => { setHidden(id("box"), !show); setHidden(id("legend"), !show); };
      const usable = typeof window.Chart === "function";
      setHidden(id("card"), status !== "ready" && status !== "failed");
      id("msg").textContent = status === "failed" ? failed : status === "ready" && !list.length ? empty : "";
      setHidden(id("msg"), !id("msg").textContent);
      plot(usable && list.length > 0);
      if (!usable || !list.length) return;
      try {
        chart(list, dailyCompare(key), colors());
      } catch (e) {
        plot(false);
        setHidden($("history-charts-msg"), false);
      }
    });
  }
  // Every date of the period, oldest first, and one value of each daily row on those dates (null where there is no row).
  function periodDates() {
    const dates = [];
    for (let d = range.from; d <= range.to; d = addDays(d, 1)) dates.push(d);
    return dates;
  }
  function onDates(dates, list, field) {
    const by = {};
    list.forEach(x => { by[x.d] = x[field]; });
    return dates.map(d => (by[d] === undefined ? null : by[d]));
  }
  // Chart.js skips a line's missing points, so its own tooltip would jump from a gap to the nearest recorded day. This
  // tooltip mode always takes the date under the pointer and gives a missing point a place to stand, for "Not recorded".
  function dateMode() {
    const modes = window.Chart.Interaction && window.Chart.Interaction.modes;
    if (!modes) return "index";
    modes.wxDate = (chart, evt) => {
      const x = chart.scales.x, last = chart.data.labels.length - 1;
      const index = Math.max(0, Math.min(last, x.getValueForPixel(evt.x)));
      const at = { x: x.getPixelForValue(index), y: (chart.chartArea.top + chart.chartArea.bottom) / 2 };
      return chart.getSortedVisibleDatasetMetas().filter(meta => meta.data[index]).map(meta => ({ datasetIndex: meta.index, index,
        element: meta.data[index].skip ? { x: at.x, y: at.y, hasValue: () => true, tooltipPosition: () => at } : meta.data[index] }));
    };
    return "wxDate";
  }
  // The options both daily charts share; callbacks and scales are their own.
  function dailyOptions(c, tooltip, scales) {
    return {
      responsive: true, maintainAspectRatio: false, animation: false,
      interaction: { mode: "index", intersect: false },
      plugins: {
        legend: { display: false },
        tooltip: Object.assign({ mode: dateMode(), usePointStyle: true, borderColor: c.grid, borderWidth: 1, padding: 10, boxPadding: 4 }, tooltip)
      },
      scales
    };
  }
  // The Rain and snow chart (spec 0023): one solid bar per recorded date on the left axis, and a dashed snow line on a right
  // axis when a date has 0.1 cm or more. The compare city (dailyCompare or null) gets hollow bars up to 31 dates and a
  // dotted line beyond, and its own snow line. Data are in the chart's unit; the 0.1 cm rule uses the stored cm.
  function precipChart(list, other, c) {
    const f = Wx.unit === "F", dates = periodDates(), n = dates.length;
    const main = other ? shortName(city) + " · " : "", name = other ? other.name + " · " : "";
    const convert = (vals, per) => vals.map(v => (v === null ? null : f ? v / per : v));
    const snowy = vals => vals.some(v => v !== null && v >= 0.1);
    const pair = !!other && n <= 31;
    // Each dataset carries its city's stored rows by date (wxRows), for the tooltip.
    const byDate = rowsOf => { const by = {}; rowsOf.forEach(x => { by[x.d] = x; }); return by; };
    const mainRows = byDate(list), otherRows = other ? byDate(other.list) : null;
    // Bar widths by the number of dates and whether the bars are side by side (docs/design/0023).
    const size = n <= 14 ? { categoryPercentage: pair ? 0.8 : 0.7, barPercentage: 0.9, maxBarThickness: pair ? 18 : 28 }
      : n <= 31 ? { categoryPercentage: pair ? 0.9 : 0.85, barPercentage: 0.9, maxBarThickness: pair ? 12 : 20 }
        : { categoryPercentage: n <= 100 ? 0.9 : 1, barPercentage: 1 };
    const items = [["precip", main + "Precipitation"]];
    const datasets = [Object.assign({ type: "bar", label: main + "Precipitation", data: convert(onDates(dates, list, "v"), 25.4), yAxisID: "y",
      backgroundColor: c.night, borderColor: c.night, hoverBackgroundColor: c.night, hoverBorderColor: c.night, borderWidth: 0,
      borderRadius: n <= 31 ? 2 : 0, borderSkipped: "start", pointStyle: "rect", order: 3, wxRows: mainRows }, size)];
    if (other) {
      const base = { label: name + "Precipitation", data: convert(onDates(dates, other.list, "v"), 25.4), yAxisID: "y", borderColor: c.compare, wxRows: otherRows };
      items.push([pair ? "compare-bar" : "compare-precip-line", base.label]);
      datasets.push(pair ? Object.assign(base, { type: "bar", backgroundColor: "transparent", hoverBackgroundColor: "transparent",
        hoverBorderColor: c.compare, borderWidth: n <= 14 ? 1.5 : 1, borderSkipped: false, pointStyle: "rect", order: 3 }, size)
        : Object.assign(base, { type: "line", backgroundColor: c.compare, borderWidth: 2, borderDash: [2, 3], fill: false, pointStyle: "line",
          pointRadius: 0, pointHoverRadius: 3, pointHitRadius: 6, spanGaps: false, tension: 0, order: 2 }));
    }
    // A snow line's markers sit only on snow days, so a dry spell is a bare line on 0.
    const snowLine = (label, cm, color, dash, style, r, order, wxRows) => {
      const radius = ctx => (cm[ctx.dataIndex] >= 0.1 ? r : 0);
      return { type: "line", label, data: convert(cm, 2.54), yAxisID: "y1", borderColor: color, backgroundColor: color, borderWidth: 2,
        borderDash: dash, fill: false, pointStyle: style, pointBackgroundColor: color, pointBorderColor: c.surface, pointBorderWidth: 1.5,
        pointHoverBackgroundColor: color, pointHoverBorderColor: c.surface, pointHoverBorderWidth: 1.5, pointRadius: radius,
        pointHoverRadius: ctx => radius(ctx) + 1.5, pointHitRadius: 6, spanGaps: false, tension: 0, clip: 6, order, wxRows, wxSnow: true };
    };
    const snow = onDates(dates, list, "snow"), cSnow = other ? onDates(dates, other.list, "snow") : [];
    if (snowy(snow)) {
      items.push(["snow", main + "Snowfall"]);
      datasets.push(snowLine(main + "Snowfall", snow, c.snow, [6, 4], "rectRot", n <= 45 ? 4 : 2.5, 0, mainRows));
    }
    if (snowy(cSnow)) {
      items.push(["compare-snow", name + "Snowfall"]);
      datasets.push(snowLine(name + "Snowfall", cSnow, c.compare, [12, 3, 2, 3], "triangle", n <= 45 ? 4.5 : 3, 1, otherRows));
    }
    setLegend($("history-precip-legend"), items);
    const font = { family: getComputedStyle(document.body).fontFamily, size: 12 };
    const ticks = extra => Object.assign({ color: c.text, font }, extra);
    // "0", "5 mm" or "0.25 in", without trailing zeros.
    const tick = unit => v => (v === 0 ? "0" : Number(v.toFixed(2)) + " " + unit);
    const scales = {
      x: { grid: { display: false }, border: { color: c.grid }, ticks: ticks({ autoSkip: true, autoSkipPadding: 12, maxRotation: 0 }) },
      y: { beginAtZero: true, suggestedMax: f ? 0.2 : 5, grid: { color: c.grid }, border: { display: false },
        ticks: ticks({ padding: 8, maxTicksLimit: 5, callback: tick(f ? "in" : "mm") }) }
    };
    if (snowy(snow) || snowy(cSnow)) {
      scales.y1 = { position: "right", beginAtZero: true, suggestedMax: f ? 1 : 2, grid: { drawOnChartArea: false }, border: { display: false },
        ticks: ticks({ padding: 8, maxTicksLimit: 5, callback: tick(f ? "in" : "cm") }) };
    }
    // "Precipitation: 18.2 mm", "Snowfall: 4 cm" or "Precipitation: Not recorded", from the stored values. A missing snow
    // value has no line of its own.
    const label = ctx => {
      const row = ctx.dataset.wxRows[dates[ctx.dataIndex]];
      return ctx.dataset.label + ": " + (!row ? "Not recorded" : ctx.dataset.wxSnow ? Wx.fmt.snow(row.snow) : Wx.fmt.rain(row.v));
    };
    // The lines are listed in the datasets' order (precipitation first), not the drawing order.
    const options = dailyOptions(c, { filter: item => !(item.dataset.wxSnow && item.raw === null),
      itemSort: (a, b) => a.datasetIndex - b.datasetIndex, callbacks: { label } }, scales);
    // "Rain and snow, Oct 1 to Oct 7. Total 23.4 mm over 6 recorded days, wettest Oct 3 with 18.2 mm, snowfall 4 cm, 3 dry days."
    const days = (k, word) => k + " " + word + (k === 1 ? " day" : " days");
    const total = (word, s, l) => " " + word + " " + Wx.fmt.rain(s.total) + " over " + days(l.length, "recorded") +
      (s.wettest ? ", wettest " + Wx.fmt.day(s.wettest.d) + " with " + Wx.fmt.rain(s.wettest.v) : "") +
      (s.snow >= 0.1 ? ", snowfall " + Wx.fmt.snow(s.snow) : "") + ", " + days(s.dry, "dry") + ".";
    draw($("history-precip-chart"), { type: "bar", data: { labels: dates.map(Wx.fmt.day), datasets }, options },
      "Rain and snow, " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) + "." + total("Total", precipStats(list), list) +
      (other ? " " + other.name + ":" + total("total", precipStats(other.list), other.list) : ""));
  }
  // The Sunshine chart (spec 0027): hours of bright sun on every date of the period, with a light fill, and the compare
  // city's as a dotted line. A recorded 0 is a point on the axis; a date without a row is a gap.
  function sunChart(list, other, c) {
    const dates = periodDates();
    const seconds = onDates(dates, list, "v"), cSeconds = other ? onDates(dates, other.list, "v") : null;
    const hours = seconds.map(Wx.sunshine.hours);
    const mainName = other ? shortName(city) : "";
    // On long periods only a day between two gaps keeps its point, so it doesn't disappear.
    const missing = i => hours[i] === undefined || hours[i] === null;
    const radius = dates.length <= 45 ? 3 : ctx => (missing(ctx.dataIndex - 1) && missing(ctx.dataIndex + 1) ? 3 : 0);
    const datasets = [{ label: other ? mainName + " · Sunshine" : "Sunshine", data: hours, borderColor: c.sunshine, backgroundColor: c.sunshine + "29",
      fill: "origin", borderWidth: 2, borderDash: [], pointStyle: "circle", pointBackgroundColor: c.sunshine, pointBorderColor: c.sunshine,
      pointHoverBackgroundColor: c.sunshine, pointRadius: radius, pointHoverRadius: 5, pointBorderWidth: 0, pointHitRadius: 8,
      spanGaps: false, tension: 0, clip: 4, order: 1 }];
    const items = [["sun", other ? mainName : "Sunshine"]];
    if (other) {
      datasets.push({ label: other.name + " · Sunshine", data: cSeconds.map(Wx.sunshine.hours), borderColor: c.compare, backgroundColor: c.compare,
        fill: false, borderWidth: 2, borderDash: [2, 3], pointRadius: 0, pointHoverRadius: 4, pointHitRadius: 8, spanGaps: false, tension: 0, order: 2 });
      items.push(["compare-sun", other.name]);
    }
    setLegend($("history-sun-legend"), items);
    const font = { family: getComputedStyle(document.body).fontFamily, size: 12 };
    const ticks = extra => Object.assign({ color: c.text, font }, extra);
    // The date is the title; the line reads "5.2 h", "Oslo · Sunshine: 5.2 h" with a compare city, or "Not recorded".
    const label = ctx => (other ? ctx.dataset.label + ": " : "") +
      (Wx.sunshine.fmt((ctx.datasetIndex === 0 ? seconds : cSeconds)[ctx.dataIndex]) || "Not recorded");
    const options = dailyOptions(c, { callbacks: { label } }, {
      x: { grid: { display: false }, border: { color: c.grid }, ticks: ticks({ autoSkip: true, autoSkipPadding: 16, maxRotation: 0 }) },
      y: { min: 0, suggestedMax: 4, grid: { color: c.grid }, border: { display: false },
        ticks: ticks({ padding: 8, precision: 0, maxTicksLimit: 6, callback: v => v + "h" }) }
    });
    // "Sunshine, Dec 15 to Dec 21. Total 11.4 h, 4 of 6 days recorded. Sunniest Dec 18, 5.2 h. Greyest Dec 16, 0.0 h."
    const s = sunStats(list), fmt = Wx.sunshine.fmt;
    const total = (word, l, sum, counted) => " " + word + " " + fmt(sum) + ", " + l.length + " of " + counted + " days recorded.";
    draw($("history-sun-chart"), { type: "line", data: { labels: dates.map(Wx.fmt.day), datasets }, options },
      "Sunshine, " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) + "." +
      total("Total", list, s.total, Wx.sunshine.daysCounted(range.from, range.to, city.timezone)) +
      (s.high.v === s.low.v ? " Every recorded day " + fmt(s.high.v) + "."
        : " Sunniest " + Wx.fmt.day(s.high.d) + ", " + fmt(s.high.v) + ". Greyest " + Wx.fmt.day(s.low.d) + ", " + fmt(s.low.v) + ".") +
      (other ? " " + other.name + ":" + total("total", other.list, sunStats(other.list).total, other.counted) : ""));
  }

  // --- Source agreement (spec 0021) ---
  // Every date and slot where both Open-Meteo and MET Norway have a temperature, newest first and Day before Night on a
  // date, as { date, slot, gap } with gap = Open-Meteo − MET Norway in °C on the stored values. A slot with one source,
  // or a missing temperature in either, is skipped. Pure, and published as Wx.sourceGaps for the tests.
  function sourceGaps(list) {
    const by = {};
    (list || []).forEach(r => {
      if (!r || (r.source !== "open-meteo" && r.source !== "met-norway") || (r.slot !== "day" && r.slot !== "night") ||
          !parseIso(r.local_date)) return;
      const v = r.temperature_c;
      if (v == null || v === "" || !isFinite(v)) return;
      const d = by[r.local_date] || (by[r.local_date] = {});
      (d[r.slot] = d[r.slot] || {})[r.source] = Number(v);
    });
    const out = [];
    Object.keys(by).sort().reverse().forEach(date => SLOTS.forEach(([slot]) => {
      const p = by[date][slot];
      if (p && p["open-meteo"] != null && p["met-norway"] != null) out.push({ date, slot, gap: p["open-meteo"] - p["met-norway"] });
    }));
    return out;
  }
  Wx.sourceGaps = sourceGaps;
  // A gap is large when, rounded to 2 decimals in °C, it is over 3°C, so the unit never changes which days are large.
  const largeGap = gap => Math.round(Math.abs(gap) * 100) / 100 > 3;
  // A °C difference in the user's unit (°F scales by 9/5 with no offset), rounded on its size to 2 decimals to drop
  // floating-point noise, then to 1 decimal half away from zero, with the sign put back: 1.15 -> 1.2, -1.875 -> -1.9.
  function agreeValue(c) {
    const v = Wx.unit === "F" ? c * 9 / 5 : c;
    const t = Math.round(Math.round(Math.abs(v) * 100) / 10);
    return t === 0 ? 0 : (v < 0 ? -t : t) / 10;
  }
  // The size of a °C difference in the user's unit: "1.9°C".
  const agreeText = c => Math.abs(agreeValue(c)).toFixed(1) + "°" + (Wx.unit === "F" ? "F" : "C");
  const agreeLimit = () => (Wx.unit === "F" ? "5.4°F" : "3°C");
  // The pairs summed up: the mean size of the gaps, the mean of the signed gaps, the largest gap (the newest on a tie,
  // Day before Night on a date) and each large day at its largest gap, newest first. Sizes compare to 2 decimals.
  function agreeStats(pairs) {
    const size = p => Math.round(Math.abs(p.gap) * 100);
    let sum = 0, signed = 0, largest = null;
    const days = [];
    pairs.forEach(p => {
      sum += Math.abs(p.gap);
      signed += p.gap;
      if (!largest || size(p) > size(largest)) largest = p;
      const last = days[days.length - 1];
      if (!last || last.date !== p.date) days.push(p);
      else if (size(p) > size(last)) days[days.length - 1] = p;
    });
    return { n: pairs.length, mean: sum / pairs.length, signed: signed / pairs.length, largest, large: days.filter(p => largeGap(p.gap)) };
  }

  // The Source agreement card: tiles, a signed gap chart and the large-day buttons, for the main city whatever the Source
  // and compare choices. Without Chart.js only the chart box is hidden; the tiles and buttons still work.
  function renderAgree(g) {
    const pairs = sourceGaps(rows);
    const has = pairs.length > 0, usable = typeof window.Chart === "function";
    const legend = $("history-agree-legend"), stats = $("history-agree-stats"), days = $("history-agree-days");
    setHidden($("history-agree-empty"), has);
    setHidden(legend, !has);
    setHidden(stats, !has);
    setHidden(days, !has);
    setHidden($("history-agree-box"), !has || !usable);
    stats.textContent = "";
    if (!has) { days.textContent = ""; return; }
    const s = agreeStats(pairs), limit = agreeLimit(), m = agreeValue(s.signed);
    const tiles = [
      ["", "Average gap", agreeText(s.mean), s.n === 1 ? "1 paired reading" : "Over " + s.n + " paired readings"],
      ["", "Largest gap", agreeText(s.largest.gap), Wx.fmt.day(s.largest.date) + ", " + (s.largest.slot === "day" ? "Day" : "Night")],
      ["agree-warmer", "Warmer source", m === 0 ? "Neither" : m > 0 ? "Open-Meteo" : "MET Norway",
        m === 0 ? "They balanced out on average" : "by " + agreeText(s.signed) + " on average"]
    ];
    tiles.forEach(([cls, label, v, caption]) => {
      const li = el("li", cls);
      li.appendChild(el("p", "stat-label", label));
      li.appendChild(el("p", "stat-value", v));
      li.appendChild(el("p", "stat-caption", caption));
      stats.appendChild(li);
    });
    renderAgreeDays(s.large, limit);
    const items = [["day", "Day (12pm)"], ["night", "Night (12am)"]];
    if (s.large.length) items.push(["gap", "Over " + limit]);
    setLegend(legend, items);
    if (!usable) return;
    try {
      agreeChart(g, pairs, s, limit);
    } catch (e) {
      setHidden($("history-agree-box"), true);
      setHidden($("history-charts-msg"), false);
    }
  }
  // "Days over 3°C" and a button per large day, newest first: the 10 newest, then "Show all N". A re-render collapses the
  // list again and keeps focus on a day button that had it.
  function renderAgreeDays(large, limit) {
    const box = $("history-agree-days");
    const had = document.activeElement;
    const focusDate = had && box.contains(had) ? had.dataset.date : null;
    box.textContent = "";
    box.appendChild(el("h4", "", "Days over " + limit));
    if (!large.length) {
      box.appendChild(el("p", "chart-empty", "No day over " + limit + " in this period."));
      return;
    }
    const list = el("ul", "agree-days");
    large.forEach((p, i) => {
      const li = el("li");
      li.hidden = i >= 10;
      const btn = el("button", "btn-secondary agree-day", Wx.fmt.day(p.date) + " · " + agreeText(p.gap));
      btn.type = "button";
      btn.dataset.date = p.date;
      btn.setAttribute("aria-describedby", "history-agree-desc");
      li.appendChild(btn);
      list.appendChild(li);
    });
    if (large.length > 10) {
      const li = el("li");
      const more = el("button", "btn-secondary agree-more", "Show all " + large.length);
      more.type = "button";
      li.appendChild(more);
      list.appendChild(li);
    }
    box.appendChild(list);
    const again = focusDate && list.querySelector('button[data-date="' + focusDate + '"]');
    if (again && !again.parentNode.hidden) again.focus();
  }
  // The signed gap chart over the table's dates, oldest first: Day and Night gaps (null where the slot isn't a pair) and,
  // when there are large days, a diamond at each one's largest gap. No pick line; a point on a large day shows it in the table.
  function agreeChart(g, pairs, s, limit) {
    const c = colors(), f = Wx.unit === "F";
    const dates = g.dates.slice().reverse();
    const at = {}, largeAt = {};
    pairs.forEach(p => { (at[p.date] = at[p.date] || {})[p.slot] = p.gap; });
    s.large.forEach(p => { largeAt[p.date] = p.gap; });
    const isLarge = d => Object.prototype.hasOwnProperty.call(largeAt, d);
    const series = slot => dates.map(d => (at[d] && at[d][slot] != null ? agreeValue(at[d][slot]) : null));
    const radius = dates.length <= 45 ? 3 : 0;
    const line = (label, data, color, dash, style, order) => ({ label, data, borderColor: color, backgroundColor: color, borderWidth: 2.5,
      borderDash: dash, pointStyle: style, pointRadius: radius, pointHoverRadius: 5, pointBorderWidth: 0, pointHitRadius: 8,
      spanGaps: false, tension: 0, order });
    const datasets = [line("Day (12pm)", series("day"), c.day, [], "circle", 1), line("Night (12am)", series("night"), c.night, [6, 4], "rect", 2)];
    if (s.large.length) {
      datasets.push({ label: "Over " + limit, data: dates.map(d => (isLarge(d) ? agreeValue(largeAt[d]) : null)), showLine: false,
        borderColor: c.gap, backgroundColor: c.gap, pointBorderColor: c.surface, pointHoverBorderColor: c.surface, pointBorderWidth: 2,
        pointHoverBorderWidth: 2, pointStyle: "rectRot", pointRadius: 6, pointHoverRadius: 7, pointHitRadius: 8, spanGaps: false, order: 0 });
    }
    // The large day under the pointer, or null.
    const largeHit = (evt, chart) => {
      const hit = chart.getElementsAtEventForMode(evt, "nearest", { intersect: true }, false)[0];
      const date = hit && hit.element && !hit.element.skip ? dates[hit.index] : null;
      return date && isLarge(date) ? date : null;
    };
    const unit = "°" + (f ? "F" : "C");
    const warmer = v => (v === 0 ? "Same" : (v > 0 ? "Open-Meteo " : "MET Norway ") + Math.abs(v).toFixed(1) + unit + " warmer");
    const zero = ctx => !!ctx.tick && ctx.tick.value === 0;
    const font = { family: getComputedStyle(document.body).fontFamily, size: 12 };
    const ticks = extra => Object.assign({ color: c.text, font }, extra);
    const config = {
      type: "line",
      data: { labels: dates.map(Wx.fmt.day), datasets },
      options: {
        responsive: true, maintainAspectRatio: false, animation: false,
        interaction: { mode: "index", intersect: false },
        onHover: (evt, active, chart) => { chart.canvas.style.cursor = largeHit(evt, chart) ? "pointer" : "default"; },
        onClick: (evt, active, chart) => { const d = largeHit(evt, chart); if (d) showAgreeDay(d); },
        plugins: {
          legend: { display: false },
          // "Oct 24 · Day: Open-Meteo 1.4°C warmer"; the marks have no tooltip of their own.
          tooltip: { usePointStyle: true, borderColor: c.grid, borderWidth: 1, padding: 10, boxPadding: 4,
            filter: item => item.datasetIndex < 2 && item.raw != null,
            callbacks: {
              title: () => [],
              label: ctx => Wx.fmt.day(dates[ctx.dataIndex]) + " · " + (ctx.datasetIndex === 0 ? "Day" : "Night") + ": " + warmer(ctx.parsed.y)
            } }
        },
        scales: {
          x: { grid: { display: false }, border: { color: c.grid }, ticks: ticks({ autoSkip: true, autoSkipPadding: 16, maxRotation: 0 }) },
          y: { suggestedMin: f ? -4 : -2, suggestedMax: f ? 4 : 2, border: { display: false },
            grid: { color: ctx => (zero(ctx) ? c.text : c.grid), lineWidth: ctx => (zero(ctx) ? 1.5 : 1) },
            ticks: ticks({ padding: 8, maxTicksLimit: 7,
              callback: v => (v > 0 ? "+" : v < 0 ? "−" : "") + Math.round(Math.abs(v) * 10) / 10 + "°" }) }
        }
      }
    };
    // "Source agreement, Sep 28 to Oct 27. 52 paired readings. Average gap 0.9°C, largest 3.6°C on Oct 24 at night.
    // Open-Meteo ran warmer. 2 days over 3°C."
    const m = agreeValue(s.signed), n = s.large.length;
    draw($("history-agree-chart"), config, "Source agreement, " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) + ". " +
      (s.n === 1 ? "1 paired reading" : s.n + " paired readings") + ". Average gap " + agreeText(s.mean) + ", largest " +
      agreeText(s.largest.gap) + " on " + Wx.fmt.day(s.largest.date) + (s.largest.slot === "day" ? " at noon" : " at night") + ". " +
      (m === 0 ? "Neither source ran warmer on average." : (m > 0 ? "Open-Meteo" : "MET Norway") + " ran warmer.") + " " +
      (n ? n + (n === 1 ? " day" : " days") + " over " + limit : "No day over " + limit) + ".");
  }
  // Puts is-agree-target on the target date's row when it is on this page. A unit change since the target was set ends it.
  function markAgree() {
    if (agreeTarget && agreeTarget.unit !== Wx.unit) agreeTarget = null;
    const table = $("history-table");
    table.querySelectorAll("tr.is-agree-target").forEach(tr => tr.classList.remove("is-agree-target"));
    const tr = agreeTarget && Array.from(table.querySelectorAll("tbody tr")).find(t => t.dataset.date === agreeTarget.date);
    if (!tr) return;
    tr.classList.add("is-agree-target");
    tr.querySelector("th").tabIndex = -1;
  }
  function clearAgree() {
    agreeTarget = null;
    markAgree();
  }
  // A large day's button or chart point: the table turns to the page that holds the date, highlights its row and moves
  // focus to its date cell, which is the announcement. The hash, period, viewer and charts stay as they are.
  function showAgreeDay(date) {
    const g = groupShown(), i = g.dates.indexOf(date);
    if (i < 0) return;
    agreeTarget = { date, unit: Wx.unit };
    page = Math.floor(i / TABLE_ROWS);
    renderTable(g);
    const tr = $("history-table").querySelector("tr.is-agree-target");
    if (!tr) return;
    tr.querySelector("th").focus({ preventScroll: true });
    const smooth = !!window.matchMedia && window.matchMedia("(prefers-reduced-motion: no-preference)").matches;
    tr.scrollIntoView({ block: "center", behavior: smooth ? "smooth" : "auto" });
  }

  // What History shows, for goodday.js (spec 0025) and story.js (spec 0026). Null when no content shows; otherwise the city,
  // the period, the source, the raw readings rows, the same rows grouped, and the compare city ({ name, status, g }, g null
  // until its readings are loaded) or null.
  Wx.historyView = () => {
    if (!shown || !route || !city || view !== "ready" || $("screen-history").hidden) return null;
    const c = compareShown();
    return { city: { id: city.id, name: shortName(city) }, range: { from: range.from, to: range.to }, source: route.source,
      rows, g: shown.g, compare: c ? { name: c.label, status: cmp.status, g: c.g } : null };
  };
  // Spec 0030, for postcard.js: the viewer's selected day as { city, date, slot, source, day, night, picture }, or null when
  // no content shows or nothing is selected. day and night hold the three card values for the route's source (each may be
  // null); picture is the selected slot's picture row, or else the same date's other slot, with its signed URL (null when it
  // has none or the pictures failed), or null. The city's lat and lon place the marker.
  Wx.historyPostcard = () => {
    if (!Wx.historyView() || !sel) return null;
    const rec = shown.g.by[sel.date];
    const slot = s => ({ temperature_c: value(rec, s, "temperature_c", route.source),
      wind_speed_ms: value(rec, s, "wind_speed_ms", route.source), weather_code: value(rec, s, "weather_code", route.source) });
    const day = shown.g.pic[sel.date] || {};
    const row = day[sel.slot] || day[sel.slot === "day" ? "night" : "day"] || null;
    const url = row && pics && !pics.failed ? pics.urls[row.storage_path] || null : null;
    return { city: { id: city.id, name: shortName(city), place: place(city), lat: city.lat, lon: city.lon },
      date: sel.date, slot: sel.slot, source: route.source, day: slot("day"), night: slot("night"), picture: row ? { url, row } : null };
  };
  // One reading value as the table shows it (before rounding), so goodday.js applies the same Average rule.
  Wx.historyValue = value;
  Wx.historyShowDay = showAgreeDay;

  // Spec 0028, for guess.js: the followed list (or the demo cities) as [{ id, name }], or null until it has loaded or
  // when its load failed.
  Wx.historyCities = () => {
    const list = followedList();
    return list ? list.map(c => ({ id: c.id, name: shortName(c) })) : null;
  };
  // One followed city's readings for the period on show, grouped like shown.g: from the cache, from a running compare
  // load, or loaded as Compare does (the same readings query, or Wx.demo.history in demo mode) with its 20 s timeout and
  // kept in the cache. Resolves to { status: "ready", g }, { status: "failed" } or { status: "gone" } (demo 404).
  Wx.historyRowsFor = cityId => {
    const id = Number(cityId);
    if (!range || !route || !Number.isSafeInteger(id) || !(demoOn || Wx.supabase)) return Promise.resolve({ status: "failed" });
    const key = id + "|" + range.from + "|" + range.to, gen = rowsGen;
    const ready = () => ({ status: "ready", g: group(cache[key], null, null) });
    if (cache[key]) return Promise.resolve(ready());
    const running = cmp && cmp.key === key && cmp.status === "loading" && cmp.wait ? cmp : null;
    if (running) return running.wait.then(() => (cache[key] ? ready() : { status: running.gone ? "gone" : "failed" }));
    let timer = null;
    const late = new Promise(resolve => { timer = setTimeout(() => resolve({ error: { timeout: true } }), COMPARE_TIMEOUT_MS); });
    const ask = demoOn
      ? Promise.resolve().then(() => Wx.demo.history(id, range.from, range.to)).then(res =>
        (res && res.data ? { data: res.data } : { error: { status: res ? res.status : 0 } }))
      : fetchRows(Wx.supabase, id, range.from, range.to);
    const demo = demoOn;
    return Promise.race([ask, late]).catch(e => ({ error: e || {} })).then(res => {
      clearTimeout(timer);
      if (res.error) return { status: demo && res.error.status === 404 ? "gone" : "failed" };
      if (gen !== rowsGen) return { status: "failed" };
      if (demo) storeDemo(key, res.data); else cache[key] = res.data;
      return ready();
    });
  };
  // A row link from guess.js: for the city on show the table shows the date as Source agreement does; another city opens
  // its History with the same period and source (no compare) and shows the date there once it is ready.
  Wx.historyOpenDay = (cityId, date) => {
    const id = Number(cityId);
    if (!route) return;
    if (city && id === city.id && route.cityId === id) return showAgreeDay(date);
    openTarget = { cityId: id, date };
    location.hash = hashFor(id, route.period, route.source, null);
  };

  // The UV and pollen chart (spec 0016): the 12pm UV on the left axis and each shown pollen type's daily higher value on
  // a right axis in grains/m³, over the table's dates. The lines differ by dash and marker as well as colour, and the HTML
  // legend lists only the lines drawn. With no UV and no shown pollen, a short text takes the place of the canvas.
  const UVP_LINES = { uv: ["UV (12pm)", "day", [], "circle"], alder: ["Alder", "alder", [3, 3], "rect"],
    birch: ["Birch", "birch", [8, 4], "triangle"], grass: ["Grass", "grass", [10, 3, 3, 3], "rectRot"] };
  // With other (as for airChart, spec 0018) the compare city's 12pm UV is drawn on the left axis, when it has any.
  function uvpChart(g, dates, c, other) {
    const ser = uvpSeries(g);
    // uvpSeries runs newest first; the chart runs oldest first.
    const uv = ser.uv.slice().reverse();
    const cUv = other ? dates.map(d => airValue(other.g, d, "day", "uv_index")) : [];
    const withCmp = cUv.some(v => v != null);
    const hasUv = uv.some(v => v != null);
    const has = hasUv || ser.pollen.length > 0;
    const legend = $("history-uvp-legend");
    legend.textContent = "";
    setHidden($("history-uvp-box"), !has);
    setHidden(legend, !has);
    setHidden($("history-uvp-empty"), has);
    if (!has) return;
    const lines = [["uv", uv]].concat(ser.pollen.map(p => [p.type, p.daily.slice().reverse().map(x => (x ? x.v : null))]));
    const radius = dates.length <= 45 ? 3 : 0;
    const items = [];
    const datasets = lines.map(([key, data]) => {
      const [name, color, dash, style] = UVP_LINES[key];
      const label = withCmp && key === "uv" ? other.main + " · " + name : name;
      items.push([key, label]);
      const d = {
        label, data, borderColor: c[color], backgroundColor: c[color], borderWidth: 2.5, borderDash: dash, pointStyle: style,
        pointRadius: radius, pointHoverRadius: 5, pointBorderWidth: 0, pointHitRadius: 8, spanGaps: false, tension: 0,
        yAxisID: key === "uv" ? "y" : "y1", wxKey: key
      };
      if (withCmp) d.order = 0;
      return d;
    });
    if (withCmp) {
      const label = other.name + " · " + UVP_LINES.uv[0];
      items.push(["compare-uv", label]);
      datasets.push(Object.assign(compareDataset(label, cUv, c, [16, 4], "crossRot", radius), { yAxisID: "y", wxKey: "uv" }));
    }
    setLegend(legend, items);
    const font = { family: getComputedStyle(document.body).fontFamily, size: 12 };
    const ticks = extra => Object.assign({ color: c.text, font }, extra);
    const title = text => ({ display: true, text, color: c.text, font });
    const scales = {
      x: { grid: { display: false }, border: { color: c.grid }, ticks: ticks({ autoSkip: true, autoSkipPadding: 16, maxRotation: 0 }) },
      y: { min: 0, suggestedMax: 6, grid: { color: c.grid }, border: { display: false }, title: title("UV"),
        ticks: ticks({ padding: 8, stepSize: 2, precision: 0, callback: v => String(v) }) }
    };
    if (ser.pollen.length) {
      scales.y1 = { position: "right", min: 0, grid: { drawOnChartArea: false }, border: { display: false }, title: title("grains/m³"),
        ticks: ticks({ padding: 8, maxTicksLimit: 5, precision: 0, callback: v => Math.round(v).toLocaleString("en-US") }) };
    }
    const config = {
      type: "line",
      data: { labels: dates.map(Wx.fmt.day), datasets },
      options: {
        responsive: true, maintainAspectRatio: false, animation: false,
        interaction: { mode: "index", intersect: false },
        plugins: {
          legend: { display: false },
          // The band is given as text: "UV (12pm): 6 High", "Birch: 240 grains/m³ High". A pollen value that rounds to 0
          // shows no band, so "None" is never displayed.
          tooltip: { usePointStyle: true, borderColor: c.grid, borderWidth: 1, padding: 10, boxPadding: 4, callbacks: {
            label: ctx => {
              const key = ctx.dataset.wxKey, v = ctx.parsed.y;
              return key === "uv" ? ctx.dataset.label + ": " + Wx.uv.fmt(v) + " " + Wx.uv.band(v)
                : ctx.dataset.label + ": " + Wx.pollen.fmt(v) + " grains/m³" + (Wx.pollen.on(v) ? " " + Wx.pollen.band(key, v) : "");
            }
          } }
        },
        scales
      }
    };
    // "UV and pollen, Mar 1 to Mar 31. UV at 12pm 0 to 8. Pollen peaks: birch 240 on Mar 28, grass 12 on Mar 30."
    const uvVals = uv.filter(v => v != null);
    let label = "UV and pollen, " + Wx.fmt.day(range.from) + " to " + Wx.fmt.day(range.to) + ". " +
      (hasUv ? "UV at 12pm " + Wx.uv.fmt(Math.min(...uvVals)) + " to " + Wx.uv.fmt(Math.max(...uvVals)) + "." : "UV not recorded.");
    if (withCmp) {
      const cVals = cUv.filter(v => v != null);
      label += " " + other.name + ": UV at 12pm " + Wx.uv.fmt(Math.min(...cVals)) + " to " + Wx.uv.fmt(Math.max(...cVals)) + ".";
    }
    if (ser.pollen.length) {
      label += " Pollen peaks: " + ser.pollen.map(p => {
        let best = null, at = null;
        p.daily.forEach((x, i) => { if (x && (best == null || x.v > best)) { best = x.v; at = g.dates[i]; } });
        return p.name.toLowerCase() + " " + Wx.pollen.fmt(best) + " on " + Wx.fmt.day(at);
      }).join(", ") + ".";
    }
    draw($("history-uvp-chart"), config, label);
  }

  // --- Controls ---
  $("history-back").addEventListener("click", () => {
    try { history.pushState(null, "", pageUrl()); } catch (e) { location.hash = ""; return; }
    apply();
  });
  // The header logo (auth.js shows Landing) leaves History the way Back to cities does, so Go to your cities opens the list.
  $("brand-link").addEventListener("click", () => {
    if (!route || $("screen-landing").hidden) return;
    try { history.pushState(null, "", pageUrl()); } catch (e) { replaceHash(""); }
    apply();
  });
  $("history-retry").addEventListener("click", refresh);
  $("history-period").addEventListener("change", () => {
    const v = $("history-period").value;
    if (v !== "custom") { customOpen = false; return go(v, route.source); }
    // Custom starts from the period on show; the hash changes on Apply.
    customOpen = true;
    $("history-custom").hidden = false;
    $("history-range-msg").textContent = "";
    if (range) { $("history-from").value = range.from; $("history-to").value = range.to; }
  });
  // Source radios: a change (click or arrow keys) moves the hash, which re-renders from memory.
  $("history-source").addEventListener("change", e => {
    if (route && e.target.name === "history-source" && e.target.checked) go(route.period, e.target.value);
  });
  // Compare with (spec 0018): a change moves the hash; None removes its compare part.
  $("history-compare").addEventListener("change", () => {
    const v = $("history-compare").value;
    if (route) go(route.period, route.source, /^\d+$/.test(v) ? Number(v) : null);
  });
  $("history-controls").addEventListener("submit", e => {
    e.preventDefault();
    if (!route || $("history-custom").hidden) return;
    const from = $("history-from").value, to = $("history-to").value;
    const msg = $("history-range-msg");
    const today = city ? todayIn(city.timezone) : null;
    let problem = "";
    if (!parseIso(from) || !parseIso(to)) problem = MSG.both;
    else if (from > to) problem = MSG.order;
    else if (today && to > today) problem = MSG.future + " (" + Wx.fmt.day(today) + ").";
    else if (span(from, to) > MAX_DAYS) problem = MSG.long;
    msg.textContent = problem;
    if (!problem) { customOpen = false; go(from + ".." + to, route.source); }
  });
  // Paging redraws only the table; the charts and the picture viewer always cover the whole period.
  // Paging also ends the Source agreement highlight (spec 0021).
  $("history-newer").addEventListener("click", () => { clearAgree(); page = Math.max(0, page - 1); renderTable(groupShown()); });
  $("history-older").addEventListener("click", () => { clearAgree(); page++; renderTable(groupShown()); });
  // Source agreement day buttons and "Show all N" (spec 0021).
  $("history-agree-days").addEventListener("click", e => {
    const btn = e.target.closest && e.target.closest("button");
    if (!btn) return;
    if (btn.dataset.date) return showAgreeDay(btn.dataset.date);
    if (!btn.classList.contains("agree-more")) return;
    const list = btn.closest("ul");
    list.querySelectorAll("li[hidden]").forEach(li => { li.hidden = false; });
    btn.parentNode.remove();
    const next = list.querySelectorAll("button")[10];
    if (next) next.focus();
  });

  // Picture viewer: Older and Newer step one slot; with the chart focused, Left and Right do the same.
  $("history-pic-older").addEventListener("click", () => step(-1));
  $("history-pic-newer").addEventListener("click", () => step(1));
  $("history-temp-chart").addEventListener("keydown", e => {
    if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
    e.preventDefault();
    step(e.key === "ArrowLeft" ? -1 : 1, true);
  });
  // Clicking or tapping a row's Day or Night cells selects that date and slot (the keyboard uses the viewer and chart).
  $("history-table").addEventListener("click", e => {
    const td = e.target.closest && e.target.closest("tbody td[data-slot]");
    const tr = td && td.closest("tr");
    if (tr && tr.dataset.date) select({ date: tr.dataset.date, slot: td.dataset.slot });
  });

  // Chart colors come from the CSS tokens, so the charts are rebuilt when the color scheme changes.
  const scheme = window.matchMedia ? window.matchMedia("(prefers-color-scheme: dark)") : null;
  if (scheme && scheme.addEventListener) scheme.addEventListener("change", render);
  new MutationObserver(render).observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme"] });

  // auth.js shows and hides the screens; the history view follows along.
  const screens = new MutationObserver(sync);
  OTHER_SCREENS.concat("shell").forEach(s => screens.observe($("screen-" + s), { attributes: true, attributeFilter: ["hidden"] }));
  window.addEventListener("hashchange", apply);

  // --- Account changes ---
  // Signing out or switching account closes the view and drops its data; a unit-only change re-renders from memory.
  function onAccount(user) {
    const id = user ? user.id : null;
    if (id !== userId) {
      const had = userId !== null;
      reset();
      userId = id;
      // The next person to sign in shouldn't land on this user's city.
      if (had && route) { replaceHash(""); route = null; }
      sync();
    } else {
      render();
    }
  }
  Wx.onAccountChange(onAccount);

  // --- Demo mode (spec 0017) ---
  // demo.js fires wx-demo when demo mode starts, ends or its unit changes. Starting and ending drop all data and any
  // history hash, so a demo city never shows for a signed-in user and vice versa; a unit change re-renders from memory.
  document.addEventListener("wx-demo", () => {
    const on = !!(Wx.demo && Wx.demo.active);
    if (on === demoOn) { render(); return; }
    reset();
    demoOn = on;
    if (route) { replaceHash(""); route = null; }
    sync();
  });

  // --- The followed list (spec 0018) ---
  // cities.js fires wx-followed when its list loads, fails, gains or loses a city, or is cleared. The picker follows it,
  // a compare part kept while the list loaded is checked now, and a city no longer followed ends the comparison.
  document.addEventListener("wx-followed", () => {
    if (demoOn || !route) return;
    const keep = checkCompare(route.compare == null ? "" : String(route.compare), route.cityId);
    if (keep !== route.compare) {
      route.compare = keep;
      replaceHash(hashFor(route.cityId, route.period, route.source, keep));
    }
    if ($("screen-history").hidden) return;
    renderControls();
    startCompare();
    if (view === "ready") render();
  });
  apply();
  if (Wx.user) onAccount(Wx.user);
})();
