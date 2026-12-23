// Week in a story (spec 0026): a few rule-based sentences about one week of the city on show in History, from the
// readings History has already loaded. No requests of its own; it reads Wx.historyView() after every
// History render (wx-history-render) and shows a fact's day with Wx.historyShowDay (history.js).
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  const DAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
  const SKY = { snow: ["Snow", "Sleet"], wet: ["Rain", "Drizzle", "Thunderstorm"], grey: ["Cloudy", "Fog"], clear: ["Clear", "Mostly clear"] };
  const FROST = 0, SWING = 5, WIND = 10.8, CLOSE = 1, MOSTLY = 2;   // °C, °C, m/s, °C, °C (auto-lane decision 4)
  const MIN_DAYS = 3, LONG = 14, YEAR = 365;

  // --- Dates (ISO strings, worked out in UTC) ---
  const iso = /^(\d{4})-(\d{2})-(\d{2})$/;
  const toMs = s => { const m = iso.exec(s || ""); return m ? Date.UTC(+m[1], m[2] - 1, +m[3]) : NaN; };
  const addDays = (s, n) => new Date(toMs(s) + n * 864e5).toISOString().slice(0, 10);
  const daysBetween = (a, b) => Math.round((toMs(b) - toMs(a)) / 864e5);
  const weekday = s => DAYS[new Date(toMs(s)).getUTCDay()];

  // --- Values ---
  // Rounded to 1 decimal. Floating-point error is dropped first, so a mean of 4.95 held as 4.949999… still rounds up.
  const r1 = v => Math.round(Math.round(v * 1e6) / 1e5) / 10;
  const r2 = v => Math.round(v * 100) / 100;
  const num = v => (v == null || v === "" || !isFinite(v) ? null : Number(v));
  // One field of one slot for the chosen source, as in the History table: Average is the mean of the sources with a
  // value; conditions use Open-Meteo's code, or MET Norway's when Open-Meteo has none. Numbers stay unrounded for display;
  // every threshold and tie compares them rounded to 1 decimal (r1).
  function value(rec, slot, field, source) {
    const get = src => {
      const r = rec && rec[src] && rec[src][slot];
      if (!r) return null;
      return field === "weather_code" ? (r[field] == null || r[field] === "" ? null : r[field]) : num(r[field]);
    };
    if (source !== "avg") return get(source);
    const a = get("open-meteo"), b = get("met-norway");
    if (field === "weather_code") return a != null ? a : b;
    if (a != null && b != null) return (a + b) / 2;
    return a != null ? a : b;
  }
  function byDate(rows) {
    const by = {};
    (rows || []).forEach(r => {
      if (!r || (r.source !== "open-meteo" && r.source !== "met-norway") || (r.slot !== "day" && r.slot !== "night") ||
          !iso.test(r.local_date || "")) return;
      const d = by[r.local_date] || (by[r.local_date] = {});
      (d[r.source] = d[r.source] || {})[r.slot] = r;
    });
    return by;
  }

  // --- Text, always from the unit argument (never Wx.unit) ---
  const fmtTemp = (c, unit) => (unit === "F" ? String(Math.round(c * 9 / 5 + 32)) + "°F" : String(Math.round(c)) + "°C");
  const fmtWind = (ms, unit) => (unit === "F" ? String(Math.round(ms * 2.236936)) + " mph" : String(Math.round(ms * 3.6)) + " km/h");
  const fmtSwing = (c, unit) => (unit === "F" ? String(Math.round(c * 9 / 5)) + "°F" : String(Math.round(c)) + "°C");
  // A °C gap in the unit, rounded as Source agreement does (spec 0021): "3.0°C", "5.4°F".
  function fmtGap(c, unit) {
    const v = Math.abs(unit === "F" ? c * 9 / 5 : c);
    return (Math.round(Math.round(v * 100) / 10) / 10).toFixed(1) + "°" + (unit === "F" ? "F" : "C");
  }
  const phrase = (date, slot) => (slot === "day" ? weekday(date) + " at noon" : "the night into " + weekday(date));
  const cap = s => s.charAt(0).toUpperCase() + s.slice(1);
  const fact = (text, date, kind) => ({ text, date, fact: kind });

  function tempWord(c) {
    if (c < 0) return "freezing";
    if (c < 5) return "cold";
    if (c < 10) return "cool";
    if (c < 18) return "mild";
    if (c < 25) return "warm";
    return "hot";
  }
  function skyWord(labels) {
    if (!labels.length) return "";
    const count = list => labels.filter(l => list.includes(l)).length;
    if (count(SKY.snow) >= 2) return "snowy";
    if (count(SKY.wet) >= 0.3 * labels.length) return "wet";
    if (count(SKY.grey) >= 0.5 * labels.length) return "grey";
    if (count(SKY.clear) >= 0.5 * labels.length) return "clear";
    return "mixed";
  }

  // The story of the week that ends on weekEnd: { sentences, empty }. Each sentence is a list of parts, a string or
  // { text, date, fact } for a day button. Pure: the same input always gives the same text.
  function weekStory(input) {
    const { rows, source, cityName, from, weekEnd, unit } = input || {};
    const src = source === "open-meteo" || source === "met-norway" ? source : "avg";
    const by = byDate(rows);
    const start = addDays(weekEnd, -6);
    const week = [];
    for (let d = start; d <= weekEnd; d = addDays(d, 1)) week.push(d);
    const temp = (d, slot) => value(by[d], slot, "temperature_c", src);
    const hasTemp = d => temp(d, "day") != null || temp(d, "night") != null;
    const recorded = week.filter(hasTemp);
    if (recorded.length < MIN_DAYS) {
      return { empty: true, sentences: [["Not enough readings to tell this week's story yet (" + recorded.length + " of 7 days recorded)."]] };
    }
    // Every week reading, oldest first and Day before Night on a date.
    const readings = [];
    week.forEach(d => ["day", "night"].forEach(slot => {
      const t = temp(d, slot);
      if (t != null) readings.push({ date: d, slot, t, wind: value(by[d], slot, "wind_speed_ms", src) });
    }));
    // The lookback: loaded dates before the week (from the period's start), oldest first, with a temperature.
    const back = Object.keys(by).filter(d => d < start && (!from || d >= from) && hasTemp(d)).sort();
    const long = back.length >= LONG;
    const sentences = [];

    // 1. Summary
    const mean = readings.reduce((s, r) => s + r1(r.t), 0) / readings.length;
    const labels = [];
    week.forEach(d => ["day", "night"].forEach(slot => {
      const l = Wx.condition(value(by[d], slot, "weather_code", src));
      if (l && l !== "–") labels.push(l);
    }));
    const sky = skyWord(labels);
    sentences.push(["A " + (sky ? sky + ", " : "") + tempWord(r1(mean)) + " week in " + cityName + "."]);

    // 2. Highlights: the first two that apply of frost, swing, wind and warmest.
    const highlights = [];
    const frosty = readings.filter(r => r1(r.t) < FROST);
    if (frosty.length) {
      const date = frosty[0].date;
      const day = temp(date, "day"), night = temp(date, "night");
      const slot = night != null && (day == null || r1(night) <= r1(day)) ? "night" : "day";
      const t = slot === "night" ? night : day;
      const backFrost = back.some(d => ["day", "night"].some(s => { const v = temp(d, s); return v != null && r1(v) < FROST; }));
      const lead = fact(cap(phrase(date, slot)), date, "frost");
      if (long && !backFrost) highlights.push([lead, " brought the first frost since " + Wx.fmt.day(back[0]) + " (" + fmtTemp(t, unit) + ")."]);
      else if (!long) highlights.push([lead, " dropped below freezing (" + fmtTemp(t, unit) + ")."]);
    }
    // A date's swing for display, to 2 decimals so that 16.4 − 7.9 is 8.5 and not 8.499999…, which would round down;
    // compared as the difference of the 1-decimal values.
    const swingOf = d => { const a = temp(d, "day"), b = temp(d, "night"); return a != null && b != null ? r2(Math.abs(a - b)) : null; };
    const swingCmp = d => { const a = temp(d, "day"), b = temp(d, "night"); return a != null && b != null ? r1(Math.abs(r1(a) - r1(b))) : null; };
    let big = null;
    week.forEach(d => { const c = swingCmp(d); if (c != null && (!big || c > big.c)) big = { date: d, c, s: swingOf(d) }; });
    if (big && big.c >= SWING) {
      const earlier = Object.keys(by).filter(d => d < big.date && (!from || d >= from) && swingCmp(d) != null && swingCmp(d) >= big.c).sort();
      const x = earlier.length ? earlier[earlier.length - 1] : null;
      let tail = "the week's biggest";
      if (x && daysBetween(x, big.date) >= 14) tail = "the biggest since " + Wx.fmt.day(x);
      else if (!x && long) tail = "the biggest since " + Wx.fmt.day(back[0]);
      highlights.push([fact(weekday(big.date) + "'s", big.date, "swing"), " " + fmtSwing(big.s, unit) + " swing was " + tail + "."]);
    }
    let windy = null;
    readings.forEach(r => { if (r.wind != null && r1(r.wind) >= WIND && (!windy || r1(r.wind) > r1(windy.wind))) windy = r; });
    if (windy) highlights.push([fact(cap(phrase(windy.date, windy.slot)), windy.date, "wind"), " was the windiest, at " + fmtWind(windy.wind, unit) + "."]);
    let warm = null;
    readings.forEach(r => { if (!warm || r1(r.t) > r1(warm.t)) warm = r; });
    highlights.push(["The warmest reading was ", fact(phrase(warm.date, warm.slot), warm.date, "warmest"), " (" + fmtTemp(warm.t, unit) + ")."]);
    highlights.slice(0, 2).forEach(h => sentences.push(h));

    // 3. Sources, whatever the Source choice
    const pairs = Wx.sourceGaps(rows).filter(p => p.date >= start && p.date <= weekEnd);
    if (pairs.length >= 4) {
      const m = pairs.reduce((s, p) => s + Math.abs(p.gap), 0) / pairs.length, mc = r2(m);
      sentences.push([mc <= CLOSE ? "The two sources agreed closely." : mc <= MOSTLY ? "The two sources mostly agreed." :
        "The two sources often disagreed, by " + fmtGap(m, unit) + " on average."]);
    }
    return { empty: false, sentences };
  }
  Wx.weekStory = weekStory;

  // --- The card ---
  const card = { key: "", week: 0, sig: "", range: "" };
  // Forgets the shown week and what was written, so the next story starts from the newest week and is written afresh.
  const forget = () => { card.key = ""; card.week = 0; card.sig = ""; card.range = ""; };
  // The newest date with a temperature from any source, or null.
  function anchor(rows) {
    let best = null;
    (rows || []).forEach(r => {
      if (r && num(r.temperature_c) != null && iso.test(r.local_date || "") && (!best || r.local_date > best)) best = r.local_date;
    });
    return best;
  }

  function render() {
    const view = Wx.historyView();
    if (!view) {
      // While History is on screen, no content means a load, an error or an empty period: the next story starts from the
      // newest week. While another screen covers it (a °C/°F switch in Settings) the shown week is kept; the render on
      // return rewrites the card, and the key below still catches another city or period.
      if (!$("screen-history").hidden) forget();
      return;
    }
    const { city, range: { from, to }, source, rows } = view;
    const key = city.id + "|" + from + "|" + to;
    if (key !== card.key) { card.key = key; card.week = 0; }
    const end0 = anchor(rows);
    // A period with pictures or air rows but no temperature has no story: the card is hidden, not left as it was.
    const box = $("history-story");
    if (!end0) {
      forget();
      if (!box.hidden) box.hidden = true;
      return;
    }
    if (box.hidden) box.hidden = false;
    // The oldest week is the first that starts on or before the period's start.
    const last = Math.max(0, Math.ceil(daysBetween(from, addDays(end0, -6)) / 7));
    card.week = Math.min(card.week, last);
    const weekEnd = addDays(end0, -7 * card.week), start = addDays(weekEnd, -6);
    const range = Wx.fmt.day(start) + " – " + Wx.fmt.day(weekEnd);
    const story = weekStory({ rows, source, cityName: city.name, from, weekEnd, unit: Wx.unit });
    const sig = JSON.stringify(story);
    if (range !== card.range) { card.range = range; $("history-story-range").textContent = range; }
    if (sig !== card.sig) { card.sig = sig; write(story); }

    const prev = $("history-story-prev"), next = $("history-story-next");
    const focused = document.activeElement;
    const noPrev = start <= from, noNext = card.week === 0;
    if (prev.disabled !== noPrev) prev.disabled = noPrev;
    if (next.disabled !== noNext) next.disabled = noNext;
    // A week button that became disabled hands focus to the other one.
    if (focused === prev && noPrev && !noNext) next.focus();
    else if (focused === next && noNext && !noPrev) prev.focus();
    const hint = noPrev && daysBetween(from, to) + 1 < YEAR ? "Choose a longer period to read older weeks." : "";
    const hintEl = $("history-story-hint");
    if (hintEl.textContent !== hint) hintEl.textContent = hint;
  }
  // Rewrites the story text; a fact button that had focus gets it back, or the title does when that fact is gone.
  function write(story) {
    const text = $("history-story-text");
    const a = document.activeElement;
    const had = a && a.classList && a.classList.contains("story-fact") && text.contains(a) ? { date: a.dataset.date, fact: a.dataset.fact } : null;
    text.textContent = "";
    text.classList.toggle("is-empty", story.empty);
    story.sentences.forEach((parts, i) => {
      if (i) text.appendChild(document.createTextNode(" "));
      parts.forEach(p => {
        if (typeof p === "string") { text.appendChild(document.createTextNode(p)); return; }
        const b = document.createElement("button");
        b.type = "button";
        b.className = "story-fact";
        b.textContent = p.text;
        b.dataset.date = p.date;
        b.dataset.fact = p.fact;
        b.setAttribute("aria-describedby", "history-story-desc");
        text.appendChild(b);
      });
    });
    if (!had) return;
    const back = Array.from(text.querySelectorAll("button.story-fact")).find(b => b.dataset.date === had.date && b.dataset.fact === had.fact);
    (back || $("history-story-title")).focus();
  }

  $("history-story-prev").addEventListener("click", () => { card.week++; render(); });
  $("history-story-next").addEventListener("click", () => { card.week = Math.max(0, card.week - 1); render(); });
  $("history-story-text").addEventListener("click", e => {
    const b = e.target.closest && e.target.closest("button.story-fact");
    if (b) Wx.historyShowDay(b.dataset.date);
  });
  document.addEventListener("wx-history-render", render);
})();
