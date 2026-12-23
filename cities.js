// Your cities: search (Open-Meteo geocoding), follow up to 10 cities, remove them, and show each city's
// latest day and night reading per source in the user's unit (spec 0002), its newest satellite picture (spec 0009)
// and its Live view webcam block (spec 0010, built by webcam.js), plus its latest air quality line (spec 0015) with a
// UV and pollen chip (spec 0016), and above it the latest sea temperature for coastal cities (spec 0022)
// and yesterday's sunshine (spec 0027).
// In demo mode (spec 0017) it shows Wx.demo.cities from demo.js instead, read-only: no search, no Remove, no Supabase call.
// Shares the followed list for History's Compare with picker (spec 0018): Wx.followed, Wx.followedFailed and a
// "wx-followed" event on document whenever either changes.
// Uses Wx.supabase, Wx.user, Wx.unit, Wx.fmt, Wx.pic, Wx.aqi, Wx.uv, Wx.pollen, Wx.sunshine, Wx.yesterdayIn, Wx.webcam and Wx.demo.
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  Wx.followed = null;
  Wx.followedFailed = false;
  const LIMIT = 10;
  const TIMEOUT_MS = 20000;
  const SEARCH_TIMEOUT_MS = 10000;
  const DEBOUNCE_MS = 300;
  const GEO_URL = "https://geocoding-api.open-meteo.com/v1/search";
  const SOURCES = [["open-meteo", "Open-Meteo"], ["met-norway", "MET Norway"]];
  const SLOTS = [["day", "Day (12pm)"], ["night", "Night (12am)"]];
  // Condition label -> glyph file in assets/ (spec 0006). Clear and partly cloudy have night variants.
  const GLYPHS = { "Clear": "clear", "Mostly clear": "clear", "Partly cloudy": "partly-cloudy", "Cloudy": "cloudy", "Fog": "fog",
    "Rain": "rain", "Drizzle": "rain", "Snow": "snow", "Sleet": "snow", "Thunderstorm": "thunderstorm" };
  const DAY_NIGHT = ["clear", "partly-cloudy"];
  const MSG = {
    loading: "Loading your cities…",
    loadFailed: "Can't load your cities. Check your connection and try again.",
    empty: "No cities yet. Search for a city to add it.",
    short: "Type at least 2 letters.",
    searchFailed: "Can't search right now. Check your connection and try again.",
    limit: "You can follow up to 10 cities. Remove one to add another.",
    addFailed: "Can't add the city. Check your connection and try again.",
    removeFailed: "Can't remove the city. Try again.",
    noReadings: "No readings yet. First reading at 12am/12pm local time.",
    noReading: "No reading yet",
    noPicture: "No satellite picture yet",
    pictureFailed: "Picture unavailable",
    noAir: "Air quality: not recorded yet"
  };

  // --- State, reset whenever the signed-in user changes ---
  let userId = null;
  let gen = 0;               // bumped on every reset, so replies for an earlier user are dropped
  let state = "idle";        // "loading" | "error" | "ready"
  let cities = [];           // followed cities in added_at order: { id, name, admin1, country, lat, lon, timezone, webcam_* }
  let readings = {};         // city id -> latest_readings rows
  let pictures = {};         // city id -> its latest_pictures row
  let picStatus = {};        // city id -> "loading" | "failed" | "ready"
  let picUrls = {};          // storage path -> signed URL
  let air = {};              // city id -> its latest_air_quality row, or null when none yet; no key while unknown or failed
  let sea = {};              // city id -> its latest_sea_temperature row, or null when none; no key while unknown or failed
  let sun = {};              // city id -> its latest_sunshine row, or null when none; no key while unknown or failed
  const media = new Map();   // city id -> its picture block, kept across re-renders so a unit change reloads no picture
  let results = [];          // the current suggestions, shaped like cities
  const adding = new Set();  // result ids with a follow_city call running
  const removing = new Set();
  const removeFailed = new Set();
  let searchSeq = 0;         // bumped by every search and every clear, so a late reply for an older search is dropped
  let searchTimer = null;    // the debounce timer of the next search
  let pendingQuery = null;   // the query of the search still running
  let shownQuery = null;     // the query whose suggestions are in the list
  let active = -1;           // index of the highlighted suggestion, -1 for none
  let demo = false;          // showing the demo cities (spec 0017)

  function setMsg(id, text, kind) {
    const el = $(id);
    el.textContent = text || "";
    el.className = "msg" + (kind ? " msg-" + kind : "");
  }
  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined) e.textContent = text;
    return e;
  }
  const place = c => [c.name, c.admin1, c.country].filter(Boolean).join(", ");
  const follows = id => cities.some(c => c.id === id);

  // --- Requests ---
  // Runs a Supabase call and always resolves to { data, error }. Throws, rejections and timeouts become network errors.
  function request(fn) {
    let timer;
    const timeout = new Promise(resolve => {
      timer = setTimeout(() => resolve({ data: null, error: { network: true, message: "Timed out" } }), TIMEOUT_MS);
    });
    return Promise.race([Promise.resolve().then(fn), timeout])
      .catch(e => ({ data: null, error: { network: true, message: String((e && e.message) || e) } }))
      .then(res => { clearTimeout(timer); return res || { data: null, error: null }; });
  }
  // fetch with a timeout; rejects on network failure, timeout or a non-2xx reply.
  function getJson(url) {
    const ctrl = typeof AbortController === "function" ? new AbortController() : null;
    let timer;
    const timeout = new Promise((resolve, reject) => {
      timer = setTimeout(() => { if (ctrl) ctrl.abort(); reject(new Error("Timed out")); }, SEARCH_TIMEOUT_MS);
    });
    const go = fetch(url, ctrl ? { signal: ctrl.signal } : undefined).then(res => {
      if (!res.ok) throw new Error("HTTP " + res.status);
      return res.json();
    });
    return Promise.race([go, timeout]).finally(() => clearTimeout(timer));
  }

  // --- Units (shared with the history view) ---
  const { temp, wind, rain, pct, day } = Wx.fmt;

  // --- Rendering ---
  function renderCount() {
    const ready = state === "ready";
    // The demo is read-only: no count, search, limit, Try again or empty-state prompt.
    $("city-search").hidden = demo;
    $("cities-count").hidden = !ready || demo;
    $("cities-count").textContent = cities.length + " of " + LIMIT + " cities";
    $("cities-limit").hidden = demo || !(ready && cities.length >= LIMIT);
    $("cities-retry").hidden = demo || state !== "error";
    const status = state === "loading" ? MSG.loading : state === "error" ? MSG.loadFailed :
      ready && !cities.length && !demo ? MSG.empty : "";
    $("cities-status").textContent = status;
    $("cities-status").hidden = !status;
    $("cities-status").className = state === "error" ? "msg msg-error" : status === MSG.empty ? "lede cities-empty" : "lede";
    $("cities-empty-art").hidden = status !== MSG.empty;
  }

  // A suggestion can be chosen when the list is ready, nothing is being added, and it isn't followed or over the limit.
  const choosable = r => state === "ready" && !adding.size && !follows(r.id) && cities.length < LIMIT;
  // Sets each suggestion's status, disabled state and accessible name from the state; keeps the same elements.
  function syncResults() {
    const list = $("city-results");
    list.classList.toggle("is-busy", adding.size > 0);
    list.classList.toggle("is-full", state === "ready" && cities.length >= LIMIT);
    list.querySelectorAll("li[data-id]").forEach(li => {
      const r = results[Number(li.dataset.index)];
      if (!r) return;
      const status = follows(r.id) ? "Added" : adding.has(r.id) ? "Adding…" : "";
      const tag = li.querySelector(".city-result-status");
      tag.textContent = status;
      tag.hidden = !status;
      li.setAttribute("aria-label", place(r) + (status === "Added" ? ", already added" : status ? ", adding" : ""));
      li.setAttribute("aria-disabled", String(!choosable(r)));
    });
  }
  function renderResults() {
    const list = $("city-results");
    list.textContent = "";
    active = -1;
    $("city-query").removeAttribute("aria-activedescendant");
    results.forEach((r, i) => {
      const li = el("li", "city-result");
      li.id = "city-option-" + i;
      li.setAttribute("role", "option");
      li.setAttribute("aria-selected", "false");
      li.dataset.id = r.id;
      li.dataset.index = i;
      const text = el("span", "city-result-text");
      text.appendChild(el("span", "city-result-name", r.name));
      const rest = [r.admin1, r.country].filter(Boolean).join(", ");
      if (rest) text.appendChild(el("span", "city-result-region", rest));
      li.appendChild(text);
      li.appendChild(el("span", "city-result-status"));
      // Keeps focus in the input, so the click isn't lost to its blur.
      li.addEventListener("mousedown", e => e.preventDefault());
      li.addEventListener("click", () => { if (choosable(r)) add(r); });
      list.appendChild(li);
    });
    if (!results.length) setOpen(false);
    syncResults();
  }
  // Opens or closes the list; the drop-in animation plays only when it goes from closed to open.
  function setOpen(open) {
    const list = $("city-results");
    open = open && results.length > 0;
    if (open && list.hidden) {
      list.classList.remove("is-opening");
      void list.offsetWidth;
      list.classList.add("is-opening");
    }
    list.hidden = !open;
    $("city-query").setAttribute("aria-expanded", String(open));
    if (!open) setActive(-1);
  }
  const isOpen = () => !$("city-results").hidden;
  // Highlights suggestion i (-1 for none); DOM focus stays in the input.
  function setActive(i) {
    active = i;
    const input = $("city-query");
    $("city-results").querySelectorAll("li[role=option]").forEach((li, n) => li.setAttribute("aria-selected", String(n === i)));
    const li = i >= 0 ? $("city-option-" + i) : null;
    if (li) {
      input.setAttribute("aria-activedescendant", li.id);
      li.scrollIntoView({ block: "nearest" });
    } else {
      input.removeAttribute("aria-activedescendant");
    }
  }

  function entry(sourceLabel, r) {
    const box = el("div", "reading");
    box.appendChild(el("h5", "reading-source", sourceLabel));
    if (!r) {
      box.appendChild(el("p", "reading-none", MSG.noReading));
      return box;
    }
    box.appendChild(el("p", "reading-date", day(r.local_date)));
    const dl = el("dl", "reading-values");
    [["Temperature", temp(r.temperature_c)], ["Feels like", temp(r.feels_like_c)], ["Humidity", pct(r.humidity_pct)],
      ["Wind", wind(r.wind_speed_ms)], ["Precipitation", rain(r.precipitation_mm)]].forEach(([k, v]) => {
      dl.appendChild(el("dt", "", k));
      dl.appendChild(el("dd", "", v));
    });
    box.appendChild(dl);
    return box;
  }
  // The newest reading (by date; day is newer than night on the same date) as a large average temperature,
  // a condition and a caption naming the sources (spec 0006).
  function summary(rows) {
    const rank = r => (r.local_date || "") + (r.slot === "day" ? "1" : "0");
    const known = rows.filter(r => SOURCES.some(([source]) => source === r.source));
    if (!known.length) return null;
    const top = known.reduce((a, r) => (rank(r) > rank(a) ? r : a));
    const at = SOURCES.map(([source, label]) => [label, rows.find(r => r.source === source && r.slot === top.slot &&
      r.local_date === top.local_date)]).filter(([, r]) => r);
    const withTemp = at.filter(([, r]) => r.temperature_c != null);
    const avg = withTemp.length ? withTemp.reduce((sum, [, r]) => sum + Number(r.temperature_c), 0) / withTemp.length : null;
    const box = el("div", "city-summary");
    const line = el("div", "city-summary-row");
    line.appendChild(el("p", "city-temp", temp(avg)));
    // Open-Meteo's code wins when it maps to a condition; otherwise MET Norway's.
    let cond = "–";
    at.forEach(([, r]) => { if (cond === "–") cond = Wx.condition(r.weather_code); });
    if (cond !== "–") {
      const p = el("p", "city-cond");
      const glyph = GLYPHS[cond];
      if (glyph) {
        const img = el("img", "city-glyph");
        img.src = "assets/wx-" + glyph + (DAY_NIGHT.includes(glyph) ? (top.slot === "night" ? "-night" : "-day") : "") + ".svg";
        img.alt = "";
        img.width = 40;
        img.height = 40;
        p.appendChild(img);
      }
      p.appendChild(el("span", "", cond));
      line.appendChild(p);
    }
    box.appendChild(line);
    const names = (withTemp.length ? withTemp : at).map(([label]) => label);
    const who = names.length > 1 ? (withTemp.length ? "Average of " : "") + names.join(" and ") : names[0];
    const slotLabel = SLOTS.find(([slot]) => slot === top.slot);
    box.appendChild(el("p", "city-caption", who + " · " + (slotLabel ? slotLabel[1] : top.slot) + ", " + day(top.local_date)));
    // The air line compares its own date and slot with these.
    box.dataset.date = top.local_date;
    box.dataset.slot = top.slot;
    return box;
  }
  // "Air quality: [swatch] 32 · Fair · PM2.5 8.4 µg/m³" (spec 0015), plus a caption with the air row's slot and date when
  // they differ from the weather summary's (ref). No nodes while the air query hasn't answered or failed.
  function airLine(c, ref) {
    const row = air[c.id];
    if (row === undefined) return [];
    if (!row) return [el("p", "city-air is-empty", MSG.noAir)];
    const p = el("p", "city-air");
    p.appendChild(el("span", "city-air-label", "Air quality:"));
    p.appendChild(document.createTextNode(" "));
    // The line can wrap only between its two parts.
    const first = el("span", "city-air-part");
    const band = Wx.aqi.band(row.european_aqi);
    if (band) {
      first.appendChild(Wx.aqi.swatch(band));
      first.appendChild(el("span", "aqi-num", Wx.aqi.fmt(row.european_aqi)));
      first.appendChild(document.createTextNode(" "));
      first.appendChild(el("span", "city-air-sep", "·"));
      first.appendChild(document.createTextNode(" " + band.label + " "));
    } else {
      first.appendChild(el("span", "city-air-none", "–"));
      first.appendChild(document.createTextNode(" "));
    }
    first.appendChild(el("span", "city-air-sep", "·"));
    p.appendChild(first);
    p.appendChild(document.createTextNode(" "));
    p.appendChild(el("span", "city-air-part", "PM2.5 " + Wx.aqi.pm(row.pm2_5_ugm3)));
    const chip = uvpChip(row);
    if (chip) {
      p.appendChild(document.createTextNode(" "));
      p.appendChild(chip);
    }
    const out = [p];
    if (!ref || ref.date !== row.local_date || ref.slot !== row.slot) {
      out.push(el("p", "city-caption city-air-caption", Wx.pic.when(row.local_date, row.slot)));
    }
    return out;
  }
  // "Sea: 19°C" (spec 0022), plus a caption with the sea row's slot and date when they differ from the weather
  // summary's (ref) or there is no summary. No nodes for an inland city, a city not recorded yet, or a failed query.
  function seaLine(c, ref) {
    const row = sea[c.id];
    if (!row || row.sea_surface_temperature_c == null || !Number.isFinite(Number(row.sea_surface_temperature_c))) return [];
    const p = el("p", "city-air city-sea");
    p.appendChild(el("span", "city-air-label", "Sea:"));
    p.appendChild(document.createTextNode("\u00a0"));
    p.appendChild(el("span", "city-sea-num", temp(Number(row.sea_surface_temperature_c))));
    const out = [p];
    if (!ref || ref.date !== row.local_date || ref.slot !== row.slot) {
      out.push(el("p", "city-caption city-air-caption city-sea-caption", Wx.pic.when(row.local_date, row.slot)));
    }
    return out;
  }
  // "Sunshine yesterday: 3.4 h" (spec 0027), or "Sunshine Dec 14: 3.4 h" for an older row, with yesterday in the city's own
  // time zone. No nodes for a city with no row or a failed query; 0.0 h is a real value and shows.
  function sunLine(c) {
    const row = sun[c.id];
    const text = row ? Wx.sunshine.fmt(row.sunshine_s) : null;
    if (text === null || !day(row.local_date)) return [];
    const p = el("p", "city-air city-sun");
    const when = row.local_date === Wx.yesterdayIn(c.timezone) ? "yesterday" : day(row.local_date);
    p.appendChild(el("span", "city-air-label", "Sunshine " + when + ":"));
    p.appendChild(document.createTextNode(" "));
    p.appendChild(el("span", "city-sun-num", text.replace(" ", "\u00a0")));
    return [p];
  }
  // "UV 6 · High · Pollen: High (Birch)" (spec 0016), from the same row as the air line, or null when the row has no UV
  // and no pollen to show (including rows from before the 0008 migration). The pollen part names every type at the
  // highest band reached, highest value first.
  function uvpChip(row) {
    if (!Wx.uv.has(row)) return null;
    const uv = Wx.uv.fmt(row.uv_index);
    const shown = Wx.pollen.TYPES.map(([t, name]) => ({ name, v: Number(row[Wx.pollen.col(t)]), band: Wx.pollen.band(t, row[Wx.pollen.col(t)]) }))
      .filter(x => Wx.pollen.on(x.v));
    if (uv === null && !shown.length) return null;
    const chip = el("span", "uvp-chip");
    if (uv !== null) {
      const part = el("span", "uvp-part");
      part.appendChild(document.createTextNode("UV\u00a0"));
      part.appendChild(el("span", "uvp-num", uv));
      part.appendChild(document.createTextNode("\u00a0·\u00a0" + Wx.uv.band(row.uv_index) + (shown.length ? "\u00a0·" : "")));
      chip.appendChild(part);
    }
    if (shown.length) {
      const rank = b => Wx.pollen.RANK.indexOf(b);
      const top = Math.max(...shown.map(x => rank(x.band)));
      const names = shown.filter(x => rank(x.band) === top).sort((a, b) => b.v - a.v || a.name.localeCompare(b.name)).map(x => x.name);
      if (uv !== null) chip.appendChild(document.createTextNode(" "));
      chip.appendChild(el("span", "uvp-part", ("Pollen: " + Wx.pollen.RANK[top] + " (" + names.join(", ") + ")").replace(/ /g, "\u00a0")));
    }
    return chip;
  }
  // The picture block (spec 0009), built once per city and updated in place.
  function mediaFor(c) {
    let m = media.get(c.id);
    if (!m) {
      const box = el("div", "city-media");
      const fig = el("figure", "city-picture");
      const f = Wx.pic.frame();
      const caption = el("figcaption", "pic-caption");
      fig.appendChild(f.frame);
      fig.appendChild(caption);
      box.appendChild(fig);
      m = { box, f, caption, url: null };
      media.set(c.id, m);
    }
    syncMedia(c, m);
    return m.box;
  }
  // Loading shows the bare frame; no picture and a failure show a quiet placeholder and no caption.
  function syncMedia(c, m) {
    const status = picStatus[c.id], row = pictures[c.id];
    const url = status === "ready" && row ? picUrls[row.storage_path] || null : null;
    if (url && url === m.url) return;
    m.url = url;
    m.caption.hidden = !url;
    if (url) {
      m.caption.textContent = Wx.pic.caption(row);
      Wx.pic.show(m.f, { url, row, city: c, lazy: true, failText: MSG.pictureFailed, onFail: () => { m.caption.hidden = true; } });
    } else {
      const text = status === "failed" || (status === "ready" && row) ? MSG.pictureFailed : status === "ready" ? MSG.noPicture : "";
      Wx.pic.show(m.f, { text });
    }
  }
  // The Remove button and its failure message; never rendered in demo mode.
  function addRemove(c, actions, li) {
    const btn = el("button", "btn-secondary", "Remove");
    btn.type = "button";
    btn.dataset.remove = c.id;
    btn.setAttribute("aria-label", "Remove " + place(c));
    btn.disabled = removing.has(c.id);
    btn.addEventListener("click", () => remove(c));
    actions.appendChild(btn);
    const fail = el("p", "msg msg-error", removeFailed.has(c.id) ? MSG.removeFailed : "");
    fail.setAttribute("aria-live", "polite");
    li.appendChild(fail);
  }
  function card(c) {
    const li = el("li", "city-card");
    li.dataset.id = c.id;
    const head = el("div", "city-head");
    const title = el("div", "city-title");
    title.appendChild(el("h3", "city-name", place(c)));
    title.appendChild(el("p", "city-tz", c.timezone));
    head.appendChild(title);
    const actions = el("div", "city-actions");
    // history.js opens the view from the hash and returns focus to this button.
    const hist = el("button", "btn-secondary", "History");
    hist.type = "button";
    hist.dataset.history = c.id;
    hist.setAttribute("aria-label", "History for " + place(c));
    hist.addEventListener("click", () => { location.hash = "#history/" + c.id + "/30d/avg"; });
    actions.appendChild(hist);
    head.appendChild(actions);
    li.appendChild(head);
    if (!demo) addRemove(c, actions, li);
    const rows = readings[c.id] || [];
    if (!rows.length) {
      li.appendChild(el("p", "lede", MSG.noReadings));
      seaLine(c, null).forEach(n => li.appendChild(n));
      sunLine(c).forEach(n => li.appendChild(n));
      airLine(c, null).forEach(n => li.appendChild(n));
      li.appendChild(mediaFor(c));
      return withWebcam(li, c);
    }
    const sum = summary(rows);
    if (sum) {
      seaLine(c, sum.dataset).forEach(n => sum.appendChild(n));
      sunLine(c).forEach(n => sum.appendChild(n));
      airLine(c, sum.dataset).forEach(n => sum.appendChild(n));
      li.appendChild(sum);
    } else {
      seaLine(c, null).forEach(n => li.appendChild(n));
      sunLine(c).forEach(n => li.appendChild(n));
      airLine(c, null).forEach(n => li.appendChild(n));
    }
    li.appendChild(mediaFor(c));
    const slots = el("div", "slots");
    SLOTS.forEach(([slot, slotLabel]) => {
      const group = el("section", "slot");
      group.appendChild(el("h4", "slot-title", slotLabel));
      const entries = el("div", "readings");
      SOURCES.forEach(([source, sourceLabel]) => {
        entries.appendChild(entry(sourceLabel, rows.find(r => r.source === source && r.slot === slot)));
      });
      group.appendChild(entries);
      slots.appendChild(group);
    });
    li.appendChild(slots);
    return withWebcam(li, c);
  }
  // The Live view block (spec 0010) goes last on the card, rendered with it from the same cities query.
  function withWebcam(li, c) {
    const cam = Wx.webcam ? Wx.webcam.block(c) : null;
    if (cam) li.appendChild(cam);
    return li;
  }
  // Rebuilds the cards, keeping focus on the same card's Remove button when it had it. Webcam blocks are reused
  // across rebuilds, so a focused control inside one gets its focus back.
  function renderCards() {
    const active = document.activeElement;
    const focusId = active && active.dataset && active.dataset.remove;
    const inWebcam = active && active.closest && active.closest(".webcam") ? active : null;
    const list = $("city-list");
    list.textContent = "";
    if (state === "ready") cities.forEach(c => list.appendChild(card(c)));
    if (focusId) focusRemove(Number(focusId));
    else if (inWebcam && inWebcam.isConnected) inWebcam.focus();
  }
  function focusRemove(id) {
    const btn = $("city-list").querySelector('button[data-remove="' + id + '"]');
    if (btn) btn.focus();
    return !!btn;
  }
  function renderAll() {
    renderCount();
    renderCards();
    syncResults();
  }
  // Publishes the followed list (spec 0018): Wx.followed is null until a list has loaded, and Wx.followedFailed is true
  // only after a failed load.
  function publish(list, failed) {
    Wx.followed = list ? list.map(c => ({ id: c.id, name: c.name, admin1: c.admin1, country: c.country, timezone: c.timezone,
      lat: c.lat })) : null;
    Wx.followedFailed = !!failed;
    document.dispatchEvent(new Event("wx-followed"));
  }

  // --- Loading ---
  const READING_COLS = "city_id, source, slot, local_date, temperature_c, feels_like_c, humidity_pct, wind_speed_ms, precipitation_mm, weather_code";
  const PICTURE_COLS = "city_id, local_date, slot, layer, bbox, storage_path";
  const AIR_COLS = "city_id, local_date, slot, european_aqi, pm2_5_ugm3";
  const SEA_COLS = "city_id, local_date, slot, sea_surface_temperature_c";
  const SUN_COLS = "city_id, local_date, sunshine_s";
  const WEBCAM_COLS = ["webcam_id", "webcam_title", "webcam_page_url", "webcam_player_url", "webcam_status"];

  function reset(user) {
    gen++;
    userId = user ? user.id : null;
    demo = false;
    state = "idle";
    cities = [];
    readings = {};
    pictures = {};
    picStatus = {};
    picUrls = {};
    air = {};
    sea = {};
    sun = {};
    media.clear();
    if (Wx.webcam) Wx.webcam.clear();
    results = [];
    adding.clear();
    removing.clear();
    removeFailed.clear();
    $("city-query").value = "";
    clearSearch();
    setMsg("cities-msg", "");
    renderAll();
    if (Wx.followed || Wx.followedFailed) publish(null, false);
  }

  async function load() {
    const g = gen, uid = userId, sb = Wx.supabase;
    if (!uid || !sb || demo) return;
    state = "loading";
    renderAll();
    if (Wx.followedFailed) publish(null, false);
    // Pictures, air quality, sea temperature and sunshine are optional: their queries run alongside, and their failure never
    // blocks the list.
    const pics = request(() => sb.from("latest_pictures").select(PICTURE_COLS));
    const airQ = Wx.aqi.select(cols => request(() => sb.from("latest_air_quality").select(cols)), AIR_COLS);
    const seaQ = request(() => sb.from("latest_sea_temperature").select(SEA_COLS));
    const sunQ = request(() => sb.from("latest_sunshine").select(SUN_COLS));
    const userCities = cols => request(() => sb.from("user_cities").select("city_id, added_at, cities(id, name, admin1, country, lat, lon, timezone" + cols + ")")
      .eq("user_id", uid).order("added_at", { ascending: true }));
    let [uc, lr] = await Promise.all([
      userCities(", " + WEBCAM_COLS.join(", ")),
      request(() => sb.from("latest_readings").select(READING_COLS))
    ]);
    if (g !== gen) return;
    // Webcams are optional too: before their migration the columns don't exist, so retry once without them.
    if (uc.error) {
      uc = await userCities("");
      if (g !== gen) return;
    }
    if (uc.error || lr.error) {
      state = "error";
      renderAll();
      publish(null, true);
      return;
    }
    cities = (uc.data || []).filter(row => row && row.cities).map(row => {
      const c = {
        id: Number(row.cities.id), name: row.cities.name, admin1: row.cities.admin1 || "", country: row.cities.country || "",
        lat: row.cities.lat, lon: row.cities.lon, timezone: row.cities.timezone
      };
      WEBCAM_COLS.forEach(k => { c[k] = row.cities[k] == null ? null : row.cities[k]; });
      return c;
    });
    readings = {};
    (lr.data || []).forEach(r => { (readings[r.city_id] = readings[r.city_id] || []).push(r); });
    cities.forEach(c => { picStatus[c.id] = "loading"; });
    state = "ready";
    renderAll();
    publish(cities, false);
    const ids = cities.map(c => c.id);
    airQ.then(res => applyAir(g, ids, res));
    seaQ.then(res => applyLatest(sea, g, ids, res));
    sunQ.then(res => applyLatest(sun, g, ids, res));
    applyPictures(g, ids, await pics);
  }

  // Stores a latest_air_quality reply for these cities and re-renders the cards. A failed reply (including a missing
  // table before the 0007 migration) changes nothing, so those cards show no air line. Before the 0008 migration
  // Wx.aqi.select asks again without the UV and pollen columns, so the rows lack them and the card shows no chip.
  function applyAir(g, ids, res) {
    if (g !== gen || !res || res.error) return;
    const got = {};
    (Array.isArray(res.data) ? res.data : []).forEach(r => { if (r) got[Number(r.city_id)] = r; });
    let changed = false;
    ids.forEach(id => {
      if (!follows(id)) return;
      air[id] = got[id] || null;
      changed = true;
    });
    if (changed) renderCards();
  }

  // Stores a latest_sea_temperature (spec 0022) or latest_sunshine (spec 0027) reply for these cities in its store (sea or
  // sun) and re-renders the cards. A failed reply (including a missing table before the 0009 or 0011 migration) changes
  // nothing, so those cards show no such line.
  function applyLatest(store, g, ids, res) {
    if (g !== gen || !res || res.error) return;
    const got = {};
    (Array.isArray(res.data) ? res.data : []).forEach(r => { if (r) got[Number(r.city_id)] = r; });
    let changed = false;
    ids.forEach(id => {
      if (!follows(id)) return;
      store[id] = got[id] || null;
      changed = true;
    });
    if (changed) renderCards();
  }

  // Stores a latest_pictures reply for these cities, then signs their files in one batch call and updates the blocks.
  async function applyPictures(g, ids, res) {
    if (g !== gen) return;
    const got = {};
    if (!res.error) (res.data || []).forEach(r => { if (r && r.storage_path) got[Number(r.city_id)] = r; });
    const paths = ids.map(id => got[id] && got[id].storage_path).filter(Boolean);
    let failed = !!res.error;
    if (!failed && paths.length) {
      const signed = await request(() => Wx.pic.sign(Wx.supabase, paths).then(data => ({ data, error: null })));
      if (g !== gen) return;
      if (signed.error) failed = true;
      else Object.assign(picUrls, signed.data);
    }
    ids.forEach(id => {
      if (!follows(id)) return;
      if (got[id]) pictures[id] = got[id]; else delete pictures[id];
      picStatus[id] = failed ? "failed" : "ready";
      const c = cities.find(x => x.id === id), m = media.get(id);
      if (c && m) syncMedia(c, m);
    });
  }

  // --- Search ---
  // Autocomplete (spec 0008): typing 2+ characters searches after a short pause, and the latest reply fills the list.
  const queryText = () => $("city-query").value.trim();
  async function search(query) {
    const g = gen, seq = ++searchSeq;
    pendingQuery = query;
    let found = null;
    try {
      const body = await getJson(GEO_URL + "?name=" + encodeURIComponent(query) + "&count=10&language=en&format=json");
      found = Array.isArray(body && body.results) ? body.results : [];
    } catch (err) { /* found stays null */ }
    if (g !== gen || seq !== searchSeq) return;
    pendingQuery = null;
    if (!found) {
      results = [];
      shownQuery = null;
      renderResults();
      $("city-results-status").textContent = "";
      return setMsg("search-msg", MSG.searchFailed, "error");
    }
    // Places without a time zone or coordinates can't be collected, so they aren't offered.
    results = found.filter(r => r && r.id != null && r.name && r.timezone &&
        typeof r.latitude === "number" && typeof r.longitude === "number")
      .slice(0, 10)
      .map(r => ({ id: Number(r.id), name: r.name, admin1: r.admin1 || "", country: r.country || "",
        lat: r.latitude, lon: r.longitude, timezone: r.timezone }));
    shownQuery = query;
    renderResults();
    if (!results.length) {
      $("city-results-status").textContent = "";
      return setMsg("search-msg", 'No places found for "' + query + '".', "error");
    }
    setMsg("search-msg", "");
    setOpen(true);
    $("city-results-status").textContent = results.length === 1 ? "1 suggestion available." : results.length + " suggestions available.";
  }
  // Runs the debounced search now. The same query as the list (or the one running) sends no request.
  function runSearch() {
    clearTimeout(searchTimer);
    searchTimer = null;
    const query = queryText();
    if (query.length < 2 || query === pendingQuery) return;
    if (query === shownQuery) {
      // Back to the shown query: a reply for a longer query still running must not replace it.
      searchSeq++;
      pendingQuery = null;
      return setOpen(true);
    }
    search(query);
  }

  // Closes the list, clears the search messages, and drops the pending search and any reply still running.
  function clearSearch() {
    clearTimeout(searchTimer);
    searchTimer = null;
    searchSeq++;
    pendingQuery = null;
    shownQuery = null;
    results = [];
    renderResults();
    setMsg("search-msg", "");
    $("city-results-status").textContent = "";
  }
  // Each edit (typing, paste, cut, autofill, the native clear button) restarts the pause; under 2 characters clears.
  $("city-query").addEventListener("input", () => {
    setActive(-1);
    if (queryText().length < 2) return clearSearch();
    clearTimeout(searchTimer);
    searchTimer = setTimeout(runSearch, DEBOUNCE_MS);
  });
  // Enter with nothing highlighted: runs a pending search at once, or asks for 2 letters. Never reloads the page.
  function enterWithoutHighlight() {
    if (queryText().length < 2) return setMsg("search-msg", MSG.short, "error");
    if (searchTimer) runSearch();
  }
  $("city-search").addEventListener("submit", e => {
    e.preventDefault();
    enterWithoutHighlight();
  });
  // Combobox keys: Down/Up move the highlight, Enter chooses, Escape and Tab close.
  $("city-query").addEventListener("keydown", e => {
    const open = isOpen();
    if (e.key === "ArrowDown") {
      if (open) {
        e.preventDefault();
        setActive(Math.min(active + 1, results.length - 1));
      } else if (results.length && queryText() === shownQuery) {
        e.preventDefault();
        setOpen(true);
      }
    } else if (e.key === "ArrowUp") {
      if (open && active >= 0) {
        e.preventDefault();
        setActive(active - 1);
      }
    } else if (e.key === "Enter") {
      e.preventDefault();
      if (open && active >= 0) {
        const r = results[active];
        if (r && choosable(r)) add(r);
      } else {
        enterWithoutHighlight();
      }
    } else if (e.key === "Escape") {
      // With the list closed, the native type="search" Escape is left alone.
      if (!open) return;
      e.preventDefault();
      setOpen(false);
    } else if (e.key === "Tab") {
      if (open) setOpen(false);
    }
  });
  // Clicking back into the input reopens the list it already has, without a request.
  $("city-query").addEventListener("click", () => {
    if (!isOpen() && results.length && queryText() === shownQuery) setOpen(true);
  });
  // Clicking or tapping outside the input and the list closes the list.
  document.addEventListener("click", e => {
    if (isOpen() && !e.target.closest(".city-search-row")) setOpen(false);
  });

  // --- Add and remove ---
  async function add(r) {
    if (demo || state !== "ready" || adding.has(r.id) || follows(r.id) || cities.length >= LIMIT) return;
    const g = gen;
    adding.add(r.id);
    setMsg("cities-msg", "");
    syncResults();
    const res = await request(() => Wx.supabase.rpc("follow_city", {
      p_id: r.id, p_name: r.name, p_admin1: r.admin1 || null, p_country: r.country,
      p_lat: r.lat, p_lon: r.lon, p_timezone: r.timezone
    }));
    if (g !== gen) return;
    adding.delete(r.id);
    const err = res.error;
    if (err) {
      if (err.code === "23505") setMsg("cities-msg", r.name + " is already in your list.", "error");
      else if (/city_limit/.test(err.message || "")) setMsg("cities-msg", MSG.limit, "error");
      else setMsg("cities-msg", MSG.addFailed, "error");
      syncResults();
      return;
    }
    cities.push(Object.assign({}, r));
    $("city-query").value = "";
    clearSearch();
    renderAll();
    publish(cities, false);
    setMsg("cities-msg", "Added " + r.name + ".", "ok");
    $("city-query").focus();
    loadReadings(r.id);
    loadPicture(r.id);
    loadAir(r.id);
    loadSea(r.id);
    loadSunshine(r.id);
  }

  // A newly added city's latest sea temperature, which exists when someone else already follows the city.
  async function loadSea(id) {
    const g = gen;
    const res = await request(() => Wx.supabase.from("latest_sea_temperature").select(SEA_COLS).eq("city_id", id));
    applyLatest(sea, g, [id], res);
  }

  // A newly added city's latest sunshine total, which exists when someone else already follows the city.
  async function loadSunshine(id) {
    const g = gen;
    const res = await request(() => Wx.supabase.from("latest_sunshine").select(SUN_COLS).eq("city_id", id));
    applyLatest(sun, g, [id], res);
  }

  // A newly added city's latest air quality row, which exists when someone else already follows the city.
  async function loadAir(id) {
    const g = gen;
    const res = await Wx.aqi.select(cols => request(() => Wx.supabase.from("latest_air_quality").select(cols).eq("city_id", id)), AIR_COLS);
    applyAir(g, [id], res);
  }

  // A newly added city's newest picture, which exists when someone else already follows the city.
  async function loadPicture(id) {
    const g = gen;
    picStatus[id] = "loading";
    const res = await request(() => Wx.supabase.from("latest_pictures").select(PICTURE_COLS).eq("city_id", id));
    applyPictures(g, [id], res);
  }

  // Fetches a newly added city's latest readings, so one that already has readings (followed by someone else,
  // or removed and re-added) shows them at once. On failure the card keeps "No readings yet".
  async function loadReadings(id) {
    const g = gen;
    const res = await request(() => Wx.supabase.from("latest_readings").select(READING_COLS).eq("city_id", id));
    if (g !== gen || res.error || !follows(id)) return;
    const rows = (res.data || []).filter(row => row && Number(row.city_id) === id);
    if (!rows.length) return;
    readings[id] = rows;
    renderCards();
  }

  async function remove(c) {
    if (demo || removing.has(c.id)) return;
    const g = gen, uid = userId;
    removing.add(c.id);
    removeFailed.delete(c.id);
    const btn = $("city-list").querySelector('button[data-remove="' + c.id + '"]');
    if (btn) btn.disabled = true;
    setMsg("cities-msg", "");
    const res = await request(() => Wx.supabase.from("user_cities").delete().eq("user_id", uid).eq("city_id", c.id));
    if (g !== gen) return;
    removing.delete(c.id);
    if (res.error) {
      removeFailed.add(c.id);
      renderCards();
      focusRemove(c.id);
      return;
    }
    const i = cities.findIndex(x => x.id === c.id);
    if (i >= 0) cities.splice(i, 1);
    media.delete(c.id);
    if (Wx.webcam) Wx.webcam.forget(c.id);
    delete pictures[c.id];
    delete picStatus[c.id];
    delete air[c.id];
    delete sea[c.id];
    delete sun[c.id];
    renderAll();
    publish(cities, false);
    setMsg("cities-msg", "Removed " + c.name + ".", "ok");
    const next = cities[i] || cities[cities.length - 1];
    if (!next || !focusRemove(next.id)) $("city-query").focus();
  }

  $("cities-retry").addEventListener("click", load);

  // --- Account changes ---
  // A different user (or sign-out) starts over; a unit-only change re-renders from the data already loaded.
  function onAccount(user) {
    if ((user ? user.id : null) !== userId) {
      reset(user);
      load();
    } else {
      renderCards();
    }
  }
  Wx.onAccountChange(onAccount);

  // --- Demo mode (spec 0017) ---
  // The summary demo.js fetched, already allow-listed by the demo function, in the shapes the cards use. Picture URLs
  // come signed in the reply, so each picture is keyed by its city instead of a storage path.
  function showDemo() {
    reset(null);
    demo = true;
    (Wx.demo.cities || []).forEach(d => {
      const id = Number(d && d.id);
      if (!Number.isSafeInteger(id) || follows(id)) return;
      const c = { id, name: String(d.name || ""), admin1: d.admin1 || "", country: d.country || "", lat: d.lat, lon: d.lon,
        timezone: d.timezone || "" };
      WEBCAM_COLS.forEach(k => { c[k] = d[k] == null ? null : d[k]; });
      cities.push(c);
      readings[id] = (Array.isArray(d.readings) ? d.readings : []).filter(r => r && typeof r === "object");
      // No "air" key: its read failed on the server, so no air line (as when the query fails for a signed-in user).
      if ("air" in d) air[id] = d.air && typeof d.air === "object" ? d.air : null;
      if ("sea" in d) sea[id] = d.sea && typeof d.sea === "object" ? d.sea : null;
      if ("sunshine" in d) sun[id] = d.sunshine && typeof d.sunshine === "object" ? d.sunshine : null;
      const p = d.picture;
      if (p && typeof p === "object") {
        const path = "demo:" + id;
        pictures[id] = Object.assign({}, p, { storage_path: path });
        if (typeof p.url === "string" && /^https:\/\//.test(p.url)) picUrls[path] = p.url;
      }
      picStatus[id] = "ready";
    });
    state = "ready";
    renderAll();
  }
  // demo.js fires wx-demo when demo mode starts, ends or its unit changes.
  document.addEventListener("wx-demo", () => {
    const on = !!(Wx.demo && Wx.demo.active);
    if (on && !demo) showDemo();
    else if (on) renderCards();
    else if (demo) { reset(Wx.user); if (Wx.user) load(); }
  });

  if (Wx.user) onAccount(Wx.user);
  else renderAll();
})();
