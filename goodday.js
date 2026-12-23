// Good days for hobbies (spec 0025): a History card that counts the period's days that met a fixed weather rule for one of
// four activities (Run, Cycle, Washing line, Starry night), for the chosen source, with the compare city's count too, and a
// strip of the period's days whose good days show their row in the table. Readings only, from memory: no request of its own.
// Uses Wx.historyView, Wx.historyValue, Wx.historyShowDay and the wx-history-render event (history.js), Wx.condition,
// Wx.fmt.day, Wx.unit, Wx.load and Wx.save. Publishes Wx.goodDay for the tests.
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  const KEY = "good-activity";   // stored as wx-good-activity
  const ACTIVITIES = ["run", "cycle", "laundry", "stars"];
  const NOUNS = { run: ["running day", "running days"], cycle: ["cycling day", "cycling days"],
    laundry: ["drying day", "drying days"], stars: ["starry night", "starry nights"] };
  const WET = ["Drizzle", "Rain", "Sleet", "Snow", "Thunderstorm"];
  const CLEAR = ["Clear", "Mostly clear"];
  const T = "temperature_c", H = "humidity_pct", W = "wind_speed_ms", P = "precipitation_mm", C = "weather_code";
  // Every bound is inclusive and in metric; wind in km/h. v holds the slot's values, code its condition label.
  const RULES = {
    run: { slot: "day", need: [T, H, W, P],
      ok: (v, cond) => v[T] >= 5 && v[T] <= 20 && dewPoint(v[T], v[H]) <= 15 && v[W] * 3.6 <= 25 && v[P] < 0.1 && !WET.includes(cond) },
    cycle: { slot: "day", need: [T, W, P],
      ok: (v, cond) => v[T] >= 10 && v[T] <= 25 && v[W] * 3.6 <= 20 && v[P] < 0.1 && !WET.includes(cond) },
    laundry: { slot: "day", need: [T, H, W, P],
      ok: (v, cond) => v[T] >= 12 && v[H] <= 65 && v[W] * 3.6 >= 4 && v[W] * 3.6 <= 35 && v[P] < 0.1 &&
        !WET.includes(cond) && cond !== "Fog" },
    stars: { slot: "night", need: [C, P], ok: (v, cond) => CLEAR.includes(cond) && v[P] < 0.1 }
  };

  // Dew point in °C (Magnus, a = 17.62, b = 243.12); a humidity below 1% counts as 1%.
  function dewPoint(t, rh) {
    const a = 17.62, b = 243.12;
    const g = Math.log(Math.max(rh, 1) / 100) + a * t / (b + t);
    return b * g / (a - g);
  }
  // "good", "bad" or "none" (a required value is missing) for one date's readings, rec as History groups them
  // ({ source: { slot: row } }), under the chosen source ("avg" averages as the table does).
  function goodDay(activity, rec, source) {
    const rule = RULES[activity];
    if (!rule) return "none";
    const v = {};
    [T, H, W, P, C].forEach(f => {
      const x = Wx.historyValue(rec, rule.slot, f, source);
      v[f] = x == null || (f !== C && !isFinite(x)) ? null : x;
    });
    if (rule.need.some(f => v[f] == null)) return "none";
    return rule.ok(v, Wx.condition(v[C])) ? "good" : "bad";
  }
  Wx.goodDay = goodDay;

  // The chosen activity: the saved one, or Run. Kept here too, so a choice still works when storage is blocked.
  let chosen = Wx.load(KEY, "run");
  if (!ACTIVITIES.includes(chosen)) chosen = "run";
  const radios = () => Array.from(document.querySelectorAll('#history-good-activity input[name="history-good-activity"]'));
  const noun = (act, n) => NOUNS[act][n === 1 ? 0 : 1];
  const setHidden = (node, hide) => { if (node.hidden !== hide) node.hidden = hide; };

  // Counts the good days and the days with readings of one city's grouped rows over the given dates.
  function tally(act, g, dates, source) {
    let good = 0, known = 0;
    dates.forEach(d => {
      const r = goodDay(act, g.by[d], source);
      if (r !== "none") known++;
      if (r === "good") good++;
    });
    return { good, known };
  }

  // --- "How we count", in the user's unit ---
  let rulesUnit = null;
  function renderRules() {
    if (rulesUnit === Wx.unit) return;
    rulesUnit = Wx.unit;
    const f = Wx.unit === "F";
    const deg = c => Math.round(f ? c * 9 / 5 + 32 : c);
    const u = f ? "°F" : "°C";
    const wind = k => Math.round(f ? k * 0.621371 : k);
    const wu = f ? " mph" : " km/h";
    const dry = "precipitation below 0.1 mm";
    const items = [
      ["Run", deg(5) + " to " + deg(20) + u + ", dew point " + deg(15) + u + " or lower, wind " + wind(25) + wu + " or less, " + dry +
        ", and no drizzle, rain, sleet, snow or thunderstorm."],
      ["Cycle", deg(10) + " to " + deg(25) + u + ", wind " + wind(20) + wu + " or less, " + dry +
        ", and no drizzle, rain, sleet, snow or thunderstorm."],
      ["Washing line", deg(12) + u + " or warmer, humidity 65% or lower, wind " + wind(4) + " to " + wind(35) + wu + ", " + dry +
        ", and no drizzle, rain, sleet, snow, thunderstorm or fog."],
      ["Starry night", "a clear or mostly clear sky and " + dry + "."]
    ];
    const list = $("history-good-rules");
    list.textContent = "";
    items.forEach(([name, text]) => {
      const li = document.createElement("li");
      const b = document.createElement("strong");
      b.textContent = name;
      li.appendChild(b);
      li.appendChild(document.createTextNode(": " + text));
      list.appendChild(li);
    });
  }

  // --- The card ---
  let rove = null;   // the date of the strip's Tab stop
  function render() {
    renderRules();
    const v = Wx.historyView();
    // Without content the card is hidden with the rest of #history-content.
    if (!v) return;
    const act = chosen;
    radios().forEach(r => { if (r.checked !== (r.value === act)) r.checked = r.value === act; });
    const dates = v.g.dates.slice().reverse();
    const marks = dates.map(d => goodDay(act, v.g.by[d], v.source));
    const main = tally(act, v.g, dates, v.source);
    const empty = main.known === 0;
    const summary = $("history-good-summary"), strip = $("history-good-strip"), ends = $("history-good-ends");
    const msg = $("history-good-empty");
    setHidden(summary, empty);
    setHidden($("history-good-legend"), empty);
    setHidden(strip, empty);
    setHidden(ends, empty);
    setHidden(msg, !empty);
    // The message is a polite live region, so its text is set after it shows and only when it changes.
    if (empty) {
      const none = "Not enough readings to count " + noun(act, 0) + " for this source in this period.";
      if (msg.textContent !== none) msg.textContent = none;
      summary.textContent = "";
      fillStrip(strip, [], [], act, false);
      return;
    }
    msg.textContent = "";
    let text = v.city.name + " gave you " + main.good + " good " + noun(act, main.good) + " in this period";
    const other = v.compare && v.compare.status === "ready" && v.compare.g ? v.compare : null;
    const o = other && tally(act, other.g, dates, v.source);
    if (o && o.known) text += ", " + other.name + " " + o.good + ". Out of " + main.known + " and " + o.known + " days with readings.";
    else {
      text += ", out of " + main.known + " with readings.";
      if (o) text += " " + other.name + " has no readings for this.";
    }
    if (summary.textContent !== text) summary.textContent = text;
    // The year is added to every date when the period spans two calendar years, so no two labels match.
    const years = dates.length && dates[0].slice(0, 4) !== dates[dates.length - 1].slice(0, 4);
    fillStrip(strip, dates, marks, act, years);
    const day = d => Wx.fmt.day(d) + (years ? ", " + d.slice(0, 4) : "");
    ends.children[0].textContent = dates.length ? day(dates[0]) : "";
    ends.children[1].textContent = dates.length ? day(dates[dates.length - 1]) : "";
  }

  // One cell per date, oldest first: a button for a good day, a hidden outline otherwise. One good button is the Tab stop.
  function fillStrip(strip, dates, marks, act, years) {
    const had = document.activeElement;
    const focusDate = had && strip.contains(had) ? had.dataset.date : null;
    strip.textContent = "";
    const goods = [];
    dates.forEach((d, i) => {
      const label = Wx.fmt.day(d) + (years ? ", " + d.slice(0, 4) : "");
      let cell;
      if (marks[i] === "good") {
        cell = document.createElement("button");
        cell.type = "button";
        cell.dataset.date = d;
        cell.tabIndex = -1;
        cell.setAttribute("aria-label", label + ", good " + noun(act, 1));
        cell.title = label + ", good " + noun(act, 1);
        goods.push(cell);
      } else {
        cell = document.createElement("span");
        cell.setAttribute("aria-hidden", "true");
        cell.title = marks[i] === "bad" ? label + ", not a good " + noun(act, 1) : label + ", no reading";
      }
      cell.className = "good-cell is-" + marks[i];
      strip.appendChild(cell);
    });
    const stop = goods.find(b => b.dataset.date === rove) || goods[0];
    rove = stop ? stop.dataset.date : null;
    if (stop) stop.tabIndex = 0;
    const again = focusDate && goods.find(b => b.dataset.date === focusDate);
    if (again) { setStop(again); again.focus(); }
  }
  function setStop(btn) {
    $("history-good-strip").querySelectorAll("button.good-cell").forEach(b => { b.tabIndex = b === btn ? 0 : -1; });
    rove = btn.dataset.date;
  }

  // --- Events ---
  $("history-good-activity").addEventListener("change", e => {
    if (!e.target || e.target.name !== "history-good-activity" || !ACTIVITIES.includes(e.target.value)) return;
    chosen = e.target.value;
    Wx.save(KEY, chosen);
    render();
  });
  // Left and Right move between good days, Home and End go to the first and last; Enter, Space or a click shows the day.
  $("history-good-strip").addEventListener("keydown", e => {
    if (e.altKey || e.ctrlKey || e.metaKey) return;
    const goods = Array.from($("history-good-strip").querySelectorAll("button.good-cell"));
    const i = goods.indexOf(e.target);
    if (i < 0) return;
    const to = { ArrowLeft: i - 1, ArrowRight: i + 1, Home: 0, End: goods.length - 1 }[e.key];
    if (to === undefined) return;
    e.preventDefault();
    const next = goods[Math.max(0, Math.min(goods.length - 1, to))];
    setStop(next);
    next.focus();
  });
  $("history-good-strip").addEventListener("click", e => {
    const btn = e.target.closest && e.target.closest("button.good-cell");
    if (!btn) return;
    setStop(btn);
    Wx.historyShowDay(btn.dataset.date);
  });
  document.addEventListener("wx-history-render", render);
  radios().forEach(r => { r.checked = r.value === chosen; });
  renderRules();
})();
