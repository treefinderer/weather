// Shared helpers for the feature scripts, on window.Wx. Load before any feature file.
(function () {
  "use strict";
  const PREFIX = "wx-";
  const NONE = "–";
  const round = n => String(Math.round(n));
  // Weather code labels (spec 0003). Open-Meteo stores WMO numbers, MET Norway symbol codes.
  const WMO = [[[0], "Clear"], [[1], "Mostly clear"], [[2], "Partly cloudy"], [[3], "Cloudy"], [[45, 48], "Fog"],
    [[51, 57], "Drizzle"], [[61, 67], "Rain"], [[80, 82], "Rain"], [[71, 77], "Snow"], [[85, 86], "Snow"], [[95, 99], "Thunderstorm"]];
  const MET = [[s => s.includes("thunder"), "Thunderstorm"], [s => s.includes("sleet"), "Sleet"], [s => s.includes("snow"), "Snow"],
    [s => s.includes("rain"), "Rain"], [s => s === "fog", "Fog"], [s => s === "partlycloudy", "Partly cloudy"],
    [s => s === "cloudy", "Cloudy"], [s => s === "fair", "Mostly clear"], [s => s === "clearsky", "Clear"]];

  window.Wx = {
    // localStorage that never throws (private windows, blocked storage).
    load(key, fallback) {
      try { const v = localStorage.getItem(PREFIX + key); return v === null ? fallback : JSON.parse(v); } catch (e) { return fallback; }
    },
    save(key, value) {
      try { localStorage.setItem(PREFIX + key, JSON.stringify(value)); } catch (e) { /* storage unavailable */ }
    },
    // Metric values formatted in the user's unit (Wx.unit, set by auth.js); missing values show "–".
    fmt: {
      temp(c) {
        if (c == null) return NONE;
        return window.Wx.unit === "F" ? round(c * 9 / 5 + 32) + "°F" : round(c) + "°C";
      },
      wind(ms) {
        if (ms == null) return NONE;
        return window.Wx.unit === "F" ? round(ms * 2.236936) + " mph" : round(ms * 3.6) + " km/h";
      },
      rain(mm) {
        if (mm == null) return NONE;
        return window.Wx.unit === "F" ? (mm / 25.4).toFixed(2) + " in" : (Math.round(mm * 10) / 10) + " mm";
      },
      // Snowfall in cm (spec 0023), the partner of rain: "2.5 cm" or "1.6 in".
      snow(cm) {
        if (cm == null) return NONE;
        return window.Wx.unit === "F" ? (cm / 2.54).toFixed(1) + " in" : (Math.round(cm * 10) / 10) + " cm";
      },
      pct: v => (v == null ? NONE : round(v) + "%"),
      // "2026-10-24" -> "Oct 24"
      day(iso) {
        const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso || "");
        if (!m) return "";
        return new Date(Date.UTC(+m[1], m[2] - 1, +m[3])).toLocaleDateString("en-US", { month: "short", day: "numeric", timeZone: "UTC" });
      }
    },
    // The current date in an IANA time zone as "YYYY-MM-DD"; UTC's date for a missing or unknown zone.
    todayIn(tz) {
      let parts;
      try {
        parts = new Intl.DateTimeFormat("en-CA", { timeZone: tz || "UTC", year: "numeric", month: "2-digit", day: "2-digit" }).formatToParts(new Date());
      } catch (e) {
        return new Date().toISOString().slice(0, 10);
      }
      const get = t => (parts.find(p => p.type === t) || {}).value;
      return get("year") + "-" + get("month") + "-" + get("day");
    },
    // Daily totals (specs 0023 and 0027) exist for finished days only, so the newest possible one is yesterday's.
    yesterdayIn(tz) {
      return new Date(Date.parse(window.Wx.todayIn(tz)) - 864e5).toISOString().slice(0, 10);
    },
    // How many dates from from to to are no later than yesterday in tz.
    daysCounted(from, to, tz) {
      const last = window.Wx.yesterdayIn(tz), end = to < last ? to : last;
      return end < from ? 0 : Math.round((Date.parse(end) - Date.parse(from)) / 864e5) + 1;
    },
    // Hours of bright sun (spec 0027), stored in seconds. 0 is a real value; only null is missing.
    sunshine: {
      hours: s => (s == null || s === "" || !isFinite(s) ? null : Number(s) / 3600),
      // "3.4 h", or null when missing.
      fmt: s => (window.Wx.sunshine.hours(s) === null ? null : (Math.round(Number(s) / 360) / 10).toFixed(1) + " h"),
      daysCounted: (from, to, tz) => window.Wx.daysCounted(from, to, tz)
    },
    // Satellite pictures (spec 0009), shared by the city cards and the History viewer.
    pic: {
      CREDIT: "Imagery: NASA GIBS / EOSDIS",
      BUCKET: "city-pictures",
      SLOTS: { day: "Day (12pm)", night: "Night (12am)" },
      // The kind of imagery, from the layer the row records, so a later layer change doesn't relabel old pictures.
      infrared(row) {
        const layer = String((row && row.layer) || "");
        if (/TrueColor/i.test(layer)) return false;
        if (/Brightness_Temp|Infrared/i.test(layer)) return true;
        return !!row && row.slot === "night";
      },
      // "Night (12am), Oct 25"
      when(date, slot) { return (window.Wx.pic.SLOTS[slot] || slot) + ", " + window.Wx.fmt.day(date); },
      // Signed URLs for a batch of object names in one call, valid for an hour: { path: url }. Rejects on failure.
      async sign(sb, paths) {
        const res = await sb.storage.from(window.Wx.pic.BUCKET).createSignedUrls(paths, 3600);
        if (!res || res.error || !Array.isArray(res.data)) throw new Error((res && res.error && res.error.message) || "no signed URLs");
        const urls = {};
        res.data.forEach(d => { if (d && d.path && d.signedUrl && !d.error) urls[d.path] = d.signedUrl; });
        return urls;
      },
      // An empty picture frame: { frame, img, marker, glyph, text }. The square is reserved by CSS before anything loads.
      frame() {
        const make = (tag, cls) => { const e = document.createElement(tag); e.className = cls; return e; };
        const frame = make("div", "pic-frame");
        const empty = make("div", "pic-empty");
        const glyph = make("span", "pic-empty-glyph");
        glyph.setAttribute("aria-hidden", "true");
        const text = make("p", "pic-empty-text");
        empty.appendChild(glyph);
        empty.appendChild(text);
        frame.appendChild(empty);
        return { frame, text, img: null, marker: null };
      },
      // Shows one state in a frame: { url, row, city } for a picture, or { text } for the placeholder ("" while loading).
      // A failed image is hidden (no broken-image icon) and the placeholder reads failText; it isn't retried.
      // The marker is placed from the stored box, and hidden when the box or the city's coordinates are missing.
      show(f, opt) {
        if (f.img) { f.img.remove(); f.img = null; }
        if (f.marker) { f.marker.remove(); f.marker = null; }
        f.text.textContent = opt.url ? "" : (opt.text || "");
        f.text.hidden = !f.text.textContent;
        if (!opt.url) return;
        const row = opt.row || {};
        const img = document.createElement("img");
        img.className = "pic-img";
        img.width = 512;
        img.height = 512;
        if (opt.lazy) img.loading = "lazy";
        img.alt = "Satellite picture of the area around " + ((opt.city && opt.city.name) || "the city") + ", " +
          (window.Wx.pic.infrared(row) ? "infrared clouds" : "true color") + ", " + window.Wx.pic.when(row.local_date, row.slot);
        const marker = document.createElement("img");
        marker.className = "pic-marker";
        marker.src = "assets/pic-marker.svg";
        marker.alt = "";
        marker.setAttribute("aria-hidden", "true");
        marker.width = 24;
        marker.height = 24;
        marker.hidden = true;
        const spot = window.Wx.pic.spot(row.bbox, opt.city);
        if (spot) { marker.style.left = spot.left + "%"; marker.style.top = spot.top + "%"; }
        img.addEventListener("load", () => { img.classList.add("is-loaded"); marker.hidden = !spot; }, { once: true });
        img.addEventListener("error", () => {
          img.hidden = true;
          marker.hidden = true;
          f.text.textContent = opt.failText || "Picture unavailable";
          f.text.hidden = false;
          if (opt.onFail) opt.onFail();
        }, { once: true });
        f.frame.appendChild(img);
        f.frame.appendChild(marker);
        f.img = img;
        f.marker = marker;
        img.src = opt.url;
      },
      // The city's place in the picture as percentages from the top left, or null when it can't be worked out.
      spot(bbox, city) {
        if (!Array.isArray(bbox) || bbox.length !== 4 || !city) return null;
        const [minLat, minLon, maxLat, maxLon] = bbox.map(Number);
        const lat = Number(city.lat), lon = Number(city.lon);
        if (![minLat, minLon, maxLat, maxLon, lat, lon].every(isFinite) || maxLat <= minLat || maxLon <= minLon) return null;
        const left = (lon - minLon) / (maxLon - minLon) * 100, top = (maxLat - lat) / (maxLat - minLat) * 100;
        return left >= 0 && left <= 100 && top >= 0 && top <= 100 ? { left, top } : null;
      },
      // "Infrared · Night (12am), Oct 25 · Imagery: NASA GIBS / EOSDIS"
      caption(row) {
        return (window.Wx.pic.infrared(row) ? "Infrared" : "True color") + " · " + window.Wx.pic.when(row.local_date, row.slot) +
          " · " + window.Wx.pic.CREDIT;
      }
    },
    // Air quality (spec 0015), shared by the city cards and History. European AQI has no unit; PM2.5 is in µg/m³.
    aqi: {
      // The EEA bands by their highest AQI. The value is rounded first, so the number and the band always agree.
      BANDS: [[20, "good", "Good"], [40, "fair", "Fair"], [60, "moderate", "Moderate"], [80, "poor", "Poor"],
        [100, "very-poor", "Very poor"], [Infinity, "extremely-poor", "Extremely poor"]],
      // { key, label } for an AQI, or null when there is none.
      band(v) {
        if (v == null || v === "" || !isFinite(v)) return null;
        const n = Math.round(Number(v));
        const hit = window.Wx.aqi.BANDS.find(([max]) => n <= max);
        return { key: hit[1], label: hit[2] };
      },
      // The AQI as a whole number.
      fmt: v => (v == null || v === "" || !isFinite(v) ? NONE : round(Number(v))),
      // PM2.5 to one decimal: "8.4"; pm(v) adds the unit: "8.4 µg/m³".
      num: v => (v == null || v === "" || !isFinite(v) ? NONE : (Math.round(Number(v) * 10) / 10).toFixed(1)),
      pm(v) { const n = window.Wx.aqi.num(v); return n === NONE ? NONE : n + " µg/m³"; },
      // The band's swatch, hidden from screen readers because the label is always shown as text next to it.
      swatch(band) {
        const s = document.createElement("span");
        s.className = "aqi-swatch aqi-" + band.key;
        s.setAttribute("aria-hidden", "true");
        return s;
      },
      // Spec 0016: queries also name the UV and pollen columns. Before the 0008 migration they don't exist and the query
      // fails with an unknown column, so it is run once more with the 0015 columns only, and every later query of the
      // session skips them. run(cols) does the query and resolves to { data, error }.
      EXTRA_COLS: "uv_index, alder_pollen, birch_pollen, grass_pollen",
      noExtra: false,
      missingColumn(e) {
        return !!e && (e.code === "42703" || e.code === "PGRST204" || /column .* does not exist/i.test(String(e.message || "")));
      },
      async select(run, cols) {
        const aqi = window.Wx.aqi;
        if (!aqi.noExtra) {
          const res = await run(cols + ", " + aqi.EXTRA_COLS);
          if (!res || !res.error || !aqi.missingColumn(res.error)) return res;
          aqi.noExtra = true;
        }
        return run(cols);
      }
    },
    // UV index (spec 0016), WHO bands. No unit; the value is rounded first, so the number and the band always agree.
    uv: {
      BANDS: [[2, "Low"], [5, "Moderate"], [7, "High"], [10, "Very high"], [Infinity, "Extreme"]],
      // True when a row has the 0016 fields (the 0008 migration has run and they were asked for).
      has: row => !!row && typeof row === "object" && "uv_index" in row,
      // The value as a number, or null.
      val: v => (v == null || v === "" || !isFinite(v) ? null : Number(v)),
      band(v) {
        const n = window.Wx.uv.val(v);
        if (n === null) return null;
        const r = Math.round(n);
        return window.Wx.uv.BANDS.find(([max]) => r <= max)[1];
      },
      fmt(v) { const n = window.Wx.uv.val(v); return n === null ? null : round(n); }
    },
    // Alder, birch and grass pollen (spec 0016) in grains/m³, on the US National Allergy Bureau scale (tree scale for
    // alder and birch). A value counts only when it rounds to at least 1; below that the band is "None", never shown.
    pollen: {
      TYPES: [["alder", "Alder"], ["birch", "Birch"], ["grass", "Grass"]],
      BANDS: {
        alder: [[14, "Low"], [89, "Moderate"], [1499, "High"], [Infinity, "Very high"]],
        birch: [[14, "Low"], [89, "Moderate"], [1499, "High"], [Infinity, "Very high"]],
        grass: [[4, "Low"], [19, "Moderate"], [199, "High"], [Infinity, "Very high"]]
      },
      RANK: ["None", "Low", "Moderate", "High", "Very high"],
      col: type => type + "_pollen",
      // True when a value is shown: it rounds to at least 1.
      on: v => window.Wx.uv.val(v) !== null && Math.round(Number(v)) >= 1,
      band(type, v) {
        const n = window.Wx.uv.val(v), bands = window.Wx.pollen.BANDS[type];
        if (n === null || !bands) return null;
        const r = Math.round(n);
        return r < 1 ? "None" : bands.find(([max]) => r <= max)[1];
      },
      fmt(v) {
        const n = window.Wx.uv.val(v);
        return n === null ? null : Math.round(n).toLocaleString("en-US");
      },
      // True when any pollen value of any type in the rows is shown.
      any(rows) {
        const p = window.Wx.pollen;
        return (rows || []).some(r => r && p.TYPES.some(([t]) => p.on(r[p.col(t)])));
      }
    },
    // Daylight (spec 0020), worked out from a latitude and a city-local "YYYY-MM-DD" date only, so no time zone applies.
    // The day of year: 1 to 365, or 366 in a leap year; null for a bad date.
    dayOfYear(iso) {
      const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso || "");
      if (!m) return null;
      const t = Date.UTC(+m[1], m[2] - 1, +m[3]);
      if (new Date(t).toISOString().slice(0, 10) !== iso) return null;
      return Math.round((t - Date.UTC(+m[1], 0, 1)) / 864e5) + 1;
    },
    // Hours of daylight, 0 to 24, with the sun's centre 0.833° below the horizon and Spencer's (1971) declination at local
    // noon. Exactly 0 in polar night and 24 in polar day; null for a latitude that isn't a number from -90 to 90 or a bad date.
    daylight(lat, iso) {
      const phiDeg = typeof lat === "number" ? lat : typeof lat === "string" && lat.trim() !== "" ? Number(lat) : NaN;
      const n = window.Wx.dayOfYear(iso);
      if (!isFinite(phiDeg) || phiDeg < -90 || phiDeg > 90 || n === null) return null;
      const y = +iso.slice(0, 4);
      const days = (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0 ? 366 : 365;
      const g = 2 * Math.PI / days * (n - 1);
      const decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) +
        0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g);
      const rad = Math.PI / 180, phi = phiDeg * rad;
      const x = (Math.sin(-0.833 * rad) - Math.sin(phi) * Math.sin(decl)) / (Math.cos(phi) * Math.cos(decl));
      if (x >= 1) return 0;
      if (x <= -1) return 24;
      return 24 * Math.acos(x) / Math.PI;
    },
    // Hours as "6h 05m", to the nearest minute (23h 59.6m is "24h 00m"); missing values show "–".
    fmtDaylight(hours) {
      if (hours == null || !isFinite(hours)) return NONE;
      const total = Math.round(Number(hours) * 60);
      return Math.floor(total / 60) + "h " + String(total % 60).padStart(2, "0") + "m";
    },
    // A readable label for an Open-Meteo WMO code or a MET Norway symbol code; null or unknown codes give "–".
    condition(code) {
      if (code == null) return NONE;
      const s = String(code).trim().toLowerCase();
      if (/^\d+$/.test(s)) {
        const n = Number(s);
        const hit = WMO.find(([r]) => n >= r[0] && n <= r[r.length - 1]);
        return hit ? hit[1] : NONE;
      }
      const base = s.replace(/_(day|night|polartwilight)$/, "");
      const hit = MET.find(([test]) => test(base));
      return hit ? hit[1] : NONE;
    }
  };
})();
