// Capture page script (spec 0014). capture.html?slot=<slot> draws one Landing screenshot: a gradient tile with plain
// device frames, each holding the real app (../../index.html with stand-ins for config.js and supabase-js, modelled on
// the INJECT block in tests/tests.js) or email.html, scaled into its screen. Data comes from fixtures/ (see SOURCES.md).
// The real pinned Chart.js and Google Fonts load; everything else is offline. capture.sh screenshots the result.
(function () {
  "use strict";
  const SLOT = new URLSearchParams(location.search).get("slot") || "hero";
  const FIX = "fixtures/";
  // Fixed clock: 2026-09-01 14:00 Europe/Oslo, so the newest readings are 12pm on 1 Sep and the newest pictures 31 Aug.
  const NOW = Date.UTC(2026, 8, 1, 12);
  const USER = { id: "sample-user", email: "name@example.com" };
  const PIC_DATE = "2026-08-31";
  // The sample cities in followed order (Open-Meteo geocoding), matching the order of the forecast fixtures.
  const CITIES = [
    { id: 3143244, name: "Oslo", admin1: "Oslo", country: "Norway", lat: 59.91273, lon: 10.74609, timezone: "Europe/Oslo" },
    { id: 3161732, name: "Bergen", admin1: "Vestland", country: "Norway", lat: 60.39299, lon: 5.32415, timezone: "Europe/Oslo" },
    { id: 2673730, name: "Stockholm", admin1: "Stockholm County", country: "Sweden", lat: 59.32938, lon: 18.06871, timezone: "Europe/Stockholm" },
    { id: 658225, name: "Helsinki", admin1: "Uusimaa", country: "Finland", lat: 60.16952, lon: 24.93545, timezone: "Europe/Helsinki" },
    { id: 2618425, name: "Copenhagen", admin1: "Capital Region", country: "Denmark", lat: 55.67594, lon: 12.56553, timezone: "Europe/Copenhagen" }
  ];
  const byName = n => CITIES.find(c => c.name === n);
  // WMO code -> MET Norway symbol code, so the MET Norway column is stored the way the collector stores it.
  // Codes with day/night variants get the slot's suffix; a code with no counterpart is left empty.
  function metSymbol(wmo, slot) {
    const dn = s => s + (slot === "night" ? "_night" : "_day");
    if (wmo === 0) return dn("clearsky");
    if (wmo === 1) return dn("fair");
    if (wmo === 2) return dn("partlycloudy");
    if (wmo === 3) return "cloudy";
    if (wmo === 45 || wmo === 48) return "fog";
    if (wmo >= 51 && wmo <= 57) return "lightrain";
    if (wmo >= 61 && wmo <= 65) return wmo === 65 ? "heavyrain" : wmo === 61 ? "lightrain" : "rain";
    if (wmo === 66 || wmo === 67) return "sleet";
    if (wmo >= 71 && wmo <= 77) return "snow";
    if (wmo >= 80 && wmo <= 82) return dn("rainshowers");
    if (wmo === 85 || wmo === 86) return dn("snowshowers");
    if (wmo >= 95 && wmo <= 99) return "rainandthunder";
    return null;
  }

  // --- Slots: tile gradient, size, devices (placement in capture px, viewport, scale) and screen state ---
  const PHONE = { kind: "phone", x: 143, y: 36, vw: 412, vh: 915, s: 0.8, bezel: 12, cam: 6 };
  const SLOTS = {
    hero: { w: 960, h: 512, tile: "linear-gradient(160deg, #1F2C74 0, #3F5FCF 45%, #8CCBFF 100%)", devices: [
      { kind: "laptop", x: 150, y: 36, vw: 960, vh: 640, s: 0.6, base: { x: 120, w: 660 }, follow: CITIES, state: "cities" },
      { kind: "phone", x: 716, y: 40, vw: 412, vh: 915, s: 0.46, bezel: 9, cam: 4, follow: CITIES, state: "card", city: "Stockholm" }
    ] },
    cities: { w: 640, h: 480, tile: "linear-gradient(135deg, #3E7BFA, #62C6F0)", devices: [
      { kind: "tablet", x: 40, y: 36, vw: 820, vh: 1180, s: 0.65, bezel: 14, cam: 6, follow: CITIES.filter(c => c.name !== "Helsinki"), state: "search" }
    ] },
    readings: { w: 640, h: 480, tile: "linear-gradient(135deg, #5B4FD9, #3FA0F5)", devices: [
      Object.assign({}, PHONE, { follow: CITIES, state: "slots", city: "Bergen" })
    ] },
    history: { w: 640, h: 480, tile: "linear-gradient(135deg, #F7A55A, #EE6A82)", devices: [
      { kind: "laptop", x: 20, y: 22, vw: 900, vh: 600, s: 0.64, base: { x: 12, w: 616 }, follow: CITIES, state: "history", city: "Oslo" }
    ] },
    satellite: { w: 640, h: 480, tile: "linear-gradient(135deg, #7A56E0, #3D7FEA)", devices: [
      Object.assign({}, PHONE, { follow: CITIES, state: "picture", city: "Copenhagen" })
    ] },
    email: { w: 640, h: 480, tile: "linear-gradient(135deg, #2FBF9B, #3C8FE0)", devices: [
      Object.assign({}, PHONE, { state: "email" })
    ] }
  };

  // --- Sample data, built once from the fixtures ---
  let DATA = null;
  async function loadData() {
    const json = f => fetch(FIX + f, { cache: "no-store" }).then(r => { if (!r.ok) throw new Error(f + ": " + r.status); return r.json(); });
    const [om, met, geo] = await Promise.all([json("forecast-best_match.json"), json("forecast-metno_nordic.json"), json("geocoding-helsinki.json")]);
    const readings = [];
    CITIES.forEach((c, i) => {
      [["open-meteo", om[i]], ["met-norway", met[i]]].forEach(([source, loc]) => {
        const h = loc.hourly;
        h.time.forEach((t, k) => {
          const hour = t.slice(11);
          if (hour !== "00:00" && hour !== "12:00") return;
          const slot = hour === "12:00" ? "day" : "night";
          if (h.temperature_2m[k] == null) throw new Error("gap in " + source + " for " + c.name + " at " + t);
          const code = h.weather_code[k];
          readings.push({ city_id: c.id, source, slot, local_date: t.slice(0, 10), temperature_c: h.temperature_2m[k],
            // MET Norway gives no feels-like; the collector stores none.
            feels_like_c: source === "met-norway" ? null : h.apparent_temperature[k],
            humidity_pct: h.relative_humidity_2m[k], wind_speed_ms: h.wind_speed_10m[k], precipitation_mm: h.precipitation[k],
            weather_code: code == null ? null : source === "met-norway" ? metSymbol(code, slot) : String(code) });
        });
      });
    });
    const pictures = [];
    CITIES.forEach(c => {
      const halfLat = 150 / 111.32, halfLon = Math.min(halfLat / Math.cos(c.lat * Math.PI / 180), 20);
      const r4 = n => Math.round(n * 1e4) / 1e4;
      const bbox = [r4(c.lat - halfLat), r4(c.lon - halfLon), r4(c.lat + halfLat), r4(c.lon + halfLon)];
      [["night", "VIIRS_NOAA20_Brightness_Temp_BandI5_Night"], ["day", "VIIRS_NOAA20_CorrectedReflectance_TrueColor"]].forEach(([slot, layer]) => {
        pictures.push({ city_id: c.id, local_date: PIC_DATE, slot, layer, bbox, storage_path: c.id + "/" + PIC_DATE + "/" + slot + ".jpg" });
      });
    });
    DATA = { readings, pictures, geo };
  }

  // A tiny PostgREST stand-in over arrays: eq, gte, lte, order, range, single and maybeSingle.
  function query(rows, chain) {
    let out = rows.slice();
    const orders = [];
    let one = null, range = null;
    chain.forEach(({ op, args }) => {
      if (op === "eq") out = out.filter(r => String(r[args[0]]) === String(args[1]));
      else if (op === "gte") out = out.filter(r => r[args[0]] >= args[1]);
      else if (op === "lte") out = out.filter(r => r[args[0]] <= args[1]);
      else if (op === "order") orders.push([args[0], !(args[1] && args[1].ascending === false)]);
      else if (op === "range") range = args;
      else if (op === "single" || op === "maybeSingle") one = op;
    });
    if (orders.length) out.sort((a, b) => {
      for (const [k, asc] of orders) { if (a[k] < b[k]) return asc ? -1 : 1; if (a[k] > b[k]) return asc ? 1 : -1; }
      return 0;
    });
    if (range) out = out.slice(range[0], range[1] + 1);
    if (one) return { data: out[0] || null, error: null };
    return { data: out, error: null };
  }
  // Supabase replies for one device: its followed cities and the fixture readings and pictures.
  function replies(follow) {
    const ids = follow.map(c => c.id);
    const mine = r => ids.includes(r.city_id);
    const latest = {};
    DATA.readings.filter(mine).forEach(r => {
      const k = r.city_id + "|" + r.source + "|" + r.slot;
      if (!latest[k] || r.local_date > latest[k].local_date) latest[k] = r;
    });
    const latestPics = {};
    DATA.pictures.filter(mine).forEach(p => {
      const rank = x => x.local_date + (x.slot === "day" ? "1" : "0");
      if (!latestPics[p.city_id] || rank(p) > rank(latestPics[p.city_id])) latestPics[p.city_id] = p;
    });
    const tables = {
      profiles: [{ id: USER.id, unit: "C" }],
      user_cities: follow.map((c, i) => ({ user_id: USER.id, city_id: c.id, added_at: "2026-07-0" + (i + 1) + "T09:00:00Z",
        cities: Object.assign({ webcam_id: null, webcam_title: null, webcam_page_url: null, webcam_player_url: null, webcam_status: null }, c) })),
      cities: follow.slice(),
      readings: DATA.readings.filter(mine),
      latest_readings: Object.keys(latest).map(k => latest[k]),
      city_pictures: DATA.pictures.filter(mine),
      latest_pictures: Object.keys(latestPics).map(k => latestPics[k])
    };
    return function (method, args) {
      if (method === "auth.getSession") return { data: { session: { user: USER, access_token: "sample" } }, error: null };
      if (method === "storage.createSignedUrls") {
        return { data: args[0].map(p => ({ path: p, signedUrl: "tools/screenshots/fixtures/gibs/" + p.replace(/\//g, "-") })), error: null };
      }
      const m = /^(\w+)\.select$/.exec(method);
      if (m && tables[m[1]]) return query(tables[m[1]], args[0]);
      return { data: null, error: null };
    };
  }

  // --- The app inside a device ---
  // No scrollbars (a phone or tablet shows none), and no transitions or animations, so a picture's fade-in or the
  // suggestion list's drop-in can't be caught half way (the screenshot then shows each element's end state).
  window.WxShot = { NOW, geo: () => DATA.geo };
  const INJECT = `<base href="../../"><style>html { scrollbar-width: none; } *, *::before, *::after { transition: none !important; animation: none !important; }</style><script>
(function () {
  var S = parent.WxShot, me = S.devices[window.name];
  var now = S.NOW, RealDate = Date;
  window.Date = class extends RealDate {
    constructor() { if (arguments.length) super(...arguments); else super(now); }
    static now() { return now; }
  };
  window.fetch = function (url) {
    url = String(url);
    if (url.indexOf("https://geocoding-api.open-meteo.com/v1/search") === 0) {
      var body = JSON.stringify(S.geo());
      return Promise.resolve({ ok: true, status: 200, json: function () { return Promise.resolve(JSON.parse(body)); } });
    }
    return Promise.reject(new TypeError("Offline capture: " + url));
  };
  window.WX_CONFIG = { supabaseUrl: "https://sample.supabase.co", supabaseAnonKey: "sample-anon-key" };
  window.supabase = { createClient: function () {
    function call(method, args) { return Promise.resolve(me.reply(method, Array.prototype.slice.call(args))); }
    var auth = { onAuthStateChange: function () { return { data: { subscription: { unsubscribe: function () {} } } }; } };
    ["getSession", "getUser", "signInWithPassword", "signUp", "signOut", "resetPasswordForEmail", "updateUser", "resend"].forEach(function (name) {
      auth[name] = function () { return call("auth." + name, arguments); };
    });
    function from(table) {
      var chain = [], q = {};
      ["select", "insert", "update", "upsert", "delete", "eq", "neq", "gt", "gte", "lt", "lte", "in", "is", "match", "order",
        "limit", "range", "single", "maybeSingle"].forEach(function (op) {
        q[op] = function () { chain.push({ op: op, args: Array.prototype.slice.call(arguments) }); return q; };
      });
      q.then = function (done, fail) { return call(table + "." + (chain[0] ? chain[0].op : "select"), [chain]).then(done, fail); };
      return q;
    }
    var storage = { from: function () { return { createSignedUrls: function () { return call("storage.createSignedUrls", arguments); } }; } };
    return { auth: auth, from: from, rpc: function (name, params) { return call("rpc." + name, [params]); }, storage: storage };
  } };
})();
<\/script>`;
  let pageSrc = "";
  async function loadApp() {
    pageSrc = (await (await fetch("../../index.html", { cache: "no-store" })).text())
      .replace(/<html lang="en">/, '<html lang="en" data-theme="light">')
      .replace(/<script[^>]+supabase-js[^>]*><\/script>/, "")
      .replace(/<script src="config\.js(\?[^"]*)?"><\/script>/, "")
      // The page's policy refuses inline scripts after it, so INJECT goes before it.
      .replace(/<head>/i, "<head>" + INJECT);
  }

  // --- Frames ---
  function div(cls, parent, css) {
    const d = document.createElement("div");
    d.className = cls;
    Object.assign(d.style, css || {});
    parent.appendChild(d);
    return d;
  }
  const px = n => n + "px";
  window.WxShot.devices = {};
  function frame(dev, i, tile) {
    const sw = Math.round(dev.vw * dev.s), sh = Math.round(dev.vh * dev.s);
    let outer, scr;
    if (dev.kind === "laptop") {
      outer = { left: px(dev.x), top: px(dev.y), width: px(sw + 24), height: px(sh + 34), borderRadius: "14px 14px 6px 6px" };
      scr = { left: "12px", top: "12px", borderRadius: "4px" };
    } else {
      const b = dev.bezel;
      const r = dev.kind === "tablet" ? 30 : Math.round(0.15 * sw), rs = dev.kind === "tablet" ? 16 : Math.round(0.115 * sw);
      outer = { left: px(dev.x), top: px(dev.y), width: px(sw + 2 * b), height: px(sh + 2 * b), borderRadius: px(r) };
      scr = { left: px(b), top: px(b), borderRadius: px(rs) };
    }
    const d = div("dev", tile, outer);
    const s = div("screen", d, Object.assign(scr, { width: px(sw), height: px(sh) }));
    const camTop = dev.kind === "laptop" ? 6 : (dev.bezel / 2);
    div("cam", d, { left: "50%", top: px(camTop), width: px(dev.kind === "laptop" ? 5 : dev.cam), height: px(dev.kind === "laptop" ? 5 : dev.cam) });
    if (dev.base) {
      const base = div("base", tile, { left: px(dev.base.x), top: px(dev.y + sh + 34), width: px(dev.base.w) });
      div("notch", base);
    }
    const f = document.createElement("iframe");
    f.name = "dev" + i;
    f.title = "Weather Insights";
    f.width = dev.vw;
    f.height = dev.vh;
    f.style.transform = "scale(" + dev.s + ")";
    s.appendChild(f);
    div("glare", s);
    return f;
  }

  // --- Screen states ---
  const wait = ms => new Promise(r => setTimeout(r, ms));
  async function until(test, ms) {
    for (let t = 0; t < (ms || 6000); t += 50) { if (test()) return true; await wait(50); }
    throw new Error("timed out in slot " + SLOT);
  }
  // Images on screen (lazy ones further down never load, so only these are waited for).
  const imagesDone = (win, doc) => [...doc.images].filter(im => {
    const r = im.getBoundingClientRect();
    return !im.hidden && r.height > 0 && r.bottom > 0 && r.top < win.innerHeight;
  }).every(im => im.complete && im.naturalWidth > 0);
  const top = (win, el) => el.getBoundingClientRect().top + win.scrollY;
  async function drive(dev, f) {
    const win = f.contentWindow, doc = f.contentDocument, $ = id => doc.getElementById(id);
    // The real Chart.js stays; its animation runs on Date.now, which the fixed clock stops, so it's switched off before
    // the first chart is drawn.
    if (win.Chart) win.Chart.defaults.animation = false;
    await win.document.fonts.ready;
    if (dev.state === "email") return;
    await until(() => !$("screen-shell").hidden && doc.querySelectorAll(".city-card").length === dev.follow.length);
    await until(() => doc.querySelectorAll(".city-card .pic-img").length === dev.follow.length);
    const card = dev.city && doc.querySelector('.city-card[data-id="' + byName(dev.city).id + '"]');
    if (dev.state === "card") win.scrollTo(0, top(win, card) - 8);
    // Both slots fill the phone screen, so the picture caption above them is scrolled away rather than cut half way.
    if (dev.state === "slots") win.scrollTo(0, top(win, card.querySelector(".slots")) - 16);
    if (dev.state === "search") {
      const input = $("city-query");
      input.value = "Helsinki";
      input.dispatchEvent(new win.Event("input", { bubbles: true }));
      await until(() => !$("city-results").hidden);
      input.dispatchEvent(new win.KeyboardEvent("keydown", { key: "ArrowDown", bubbles: true, cancelable: true }));
    }
    if (dev.state === "history" || dev.state === "picture") {
      win.location.hash = "#history/" + byName(dev.city).id + "/30d/avg";
      await until(() => !$("history-content").hidden && $("history-pic-label").textContent && $("history-pic-frame").querySelector(".pic-img.is-loaded"));
      // The History heading takes focus when the view opens; blur it so no focus ring shows.
      if (doc.activeElement && doc.activeElement.blur) doc.activeElement.blur();
      const bar = doc.querySelector(".topbar");
      const sticky = win.getComputedStyle(bar).position === "sticky" ? bar.getBoundingClientRect().height : 0;
      const target = dev.state === "history" ? doc.querySelector(".history-charts") : $("history-pic-card");
      win.scrollTo(0, top(win, target) - sticky - 12);
      // The chat launcher may show but must not cover a control: scroll on until Newer clears it.
      const launcher = doc.querySelector(".chat-launcher"), newer = $("history-pic-newer");
      if (launcher && !launcher.hidden) {
        const over = newer.getBoundingClientRect().bottom + 8 - launcher.getBoundingClientRect().top;
        if (over > 0 && newer.getBoundingClientRect().right > launcher.getBoundingClientRect().left) win.scrollBy(0, over);
      }
      // On the laptop, the Daily readings title shows whole at the bottom edge rather than cut.
      const title = $("history-table-title").getBoundingClientRect();
      if (dev.state === "history" && title.top < win.innerHeight && title.bottom + 6 > win.innerHeight) win.scrollBy(0, title.bottom + 6 - win.innerHeight);
    }
    await wait(400);
    await until(() => imagesDone(win, doc));
  }

  async function run() {
    const slot = SLOTS[SLOT];
    if (!slot) throw new Error("unknown slot " + SLOT);
    const tile = div("tile", document.body, { background: slot.tile });
    await loadData();
    await loadApp();
    const jobs = slot.devices.map((dev, i) => {
      const f = frame(dev, i, tile);
      window.WxShot.devices[f.name] = { reply: dev.follow ? replies(dev.follow) : null };
      return new Promise(resolve => {
        f.addEventListener("load", () => resolve(drive(dev, f)), { once: true });
        if (dev.state === "email") f.src = "email.html"; else f.srcdoc = pageSrc;
      });
    });
    await Promise.all(jobs);
    document.documentElement.dataset.ready = "1";
  }
  run().catch(e => {
    document.documentElement.dataset.error = String(e && e.message || e);
    const p = div("err", document.body, { position: "absolute", left: "8px", top: "8px", padding: "8px", background: "#fff", color: "#b3261e", font: "14px sans-serif" });
    p.textContent = "Capture failed: " + document.documentElement.dataset.error;
  });
})();
