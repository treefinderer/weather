// Demo mode (spec 0017): the hero's and header's "Explore a demo account" buttons open Your cities and History for the demo account, read-only, without
// signing in. The data comes only from the demo Edge Function (GET, with the anon key like chat.js), which picks the
// account server-side; this page has no demo login and never calls Supabase Auth, a table or an RPC while in demo.
// Demo state is in memory only: a reload returns to Landing. The °C/°F toggle in the banner sets Wx.unit for the demo
// only; it is never saved and resets to °C on exit.
// Shares Wx.demo: { active, cities, history(cityId, from, to) }. Fires a "wx-demo" event on document whenever demo
// mode starts, ends or its unit changes; cities.js and history.js re-render from it. Uses Wx.showScreen from auth.js.
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  const open = $("demo-open"), msg = $("demo-msg"), banner = $("demo-banner");
  const headerOpen = $("header-demo"), headerMsg = $("header-demo-msg"), signin = $("header-signin");
  if (!open || !headerOpen || !banner || typeof Wx.showScreen !== "function") return;

  const TIMEOUT_MS = 20000;
  const MSG = {
    idle: "Explore a demo account",
    loading: "Loading the demo…",
    unavailable: "The demo isn't available right now. Please try again later."
  };
  const VIEWS = ["shell", "history"];
  const shown = name => !$("screen-" + name).hidden;
  let gen = 0;   // bumped on every enter and exit, so a late reply is dropped

  // GETs the demo function and resolves to { status, body } (body null when it isn't JSON). Rejects on a network
  // error, a missing config or the timeout. Only the anon key is sent; there is no session in demo mode.
  async function get(query) {
    const cfg = window.WX_CONFIG || {};
    if (!cfg.supabaseUrl || !cfg.supabaseAnonKey) throw new Error("not configured");
    const ctrl = window.AbortController ? new AbortController() : null;
    let timer;
    const timeout = new Promise((_, reject) => { timer = setTimeout(() => { if (ctrl) ctrl.abort(); reject(new Error("timeout")); }, TIMEOUT_MS); });
    try {
      const res = await Promise.race([fetch(cfg.supabaseUrl.replace(/\/+$/, "") + "/functions/v1/demo" + query, {
        method: "GET",
        headers: { "apikey": cfg.supabaseAnonKey },
        signal: ctrl ? ctrl.signal : undefined
      }), timeout]);
      let body = null;
      try { body = await res.json(); } catch (e) { body = null; }
      return { status: res.status, body };
    } finally {
      clearTimeout(timer);
    }
  }

  // One city's period for history.js: { status: 200, data } on success, { status: 404 } for a city the demo account
  // doesn't follow, or { status: 0 } for any other failure. Never rejects.
  async function history(cityId, from, to) {
    const g = gen;
    let r = null;
    try {
      r = await get("?city=" + encodeURIComponent(cityId) + "&from=" + encodeURIComponent(from) + "&to=" + encodeURIComponent(to));
    } catch (e) { r = null; }
    if (g !== gen || !Wx.demo.active) return { status: 0 };
    if (r && r.status === 404) return { status: 404 };
    if (!r || r.status !== 200 || !r.body || typeof r.body !== "object" || !Array.isArray(r.body.readings)) return { status: 0 };
    return { status: 200, data: r.body };
  }

  Wx.demo = { active: false, cities: [], history };
  const fire = () => document.dispatchEvent(new CustomEvent("wx-demo"));

  function setUnit(unit) {
    Wx.unit = unit;
    document.querySelectorAll('input[name="demo-unit"]').forEach(r => { r.checked = r.value === unit; });
  }
  function setChat(on) {
    const launcher = $("chat-open"), panel = $("chat-panel");
    if (!on && panel && !panel.hidden && $("chat-close")) $("chat-close").click();
    if (launcher) launcher.hidden = !on;
  }
  function syncBanner() {
    banner.hidden = !(Wx.demo.active && VIEWS.some(shown));
  }
  // The header button follows header Sign in (signed-out visitors only), except in demo mode.
  function syncHeader() {
    headerOpen.hidden = signin.hidden || Wx.demo.active;
  }
  const screenNow = () => { const s = document.querySelector("main.app > .screen:not([hidden])"); return s ? s.id : ""; };

  // Shared by the hero and header buttons. A failure is reported next to the button that was pressed.
  async function enter(e) {
    if (Wx.demo.active || Wx.user || open.disabled || headerOpen.disabled) return;
    const fromHeader = !!e && e.currentTarget === headerOpen;
    const start = screenNow();
    const g = ++gen;
    msg.textContent = "";
    headerMsg.textContent = "";
    open.disabled = headerOpen.disabled = true;
    open.textContent = MSG.loading;
    let r = null;
    try { r = await get(""); } catch (err) { r = null; }
    open.disabled = headerOpen.disabled = false;
    open.textContent = MSG.idle;
    if (g !== gen || Wx.user || screenNow() !== start) return;  // signed in or moved on meanwhile
    const list = r && r.status === 200 && r.body && Array.isArray(r.body.cities) ? r.body.cities.filter(c => c && typeof c === "object") : [];
    if (!list.length) { (fromHeader ? headerMsg : msg).textContent = MSG.unavailable; return; }
    Wx.demo.active = true;
    Wx.demo.cities = list;
    setUnit("C");
    setChat(false);
    syncHeader();
    fire();
    Wx.showScreen("shell");   // focuses Your cities' heading
    syncBanner();
  }

  // Leaves demo mode and drops its data. The screen is chosen by the caller (or already shown).
  function exit() {
    if (!Wx.demo.active) return;
    gen++;
    Wx.demo.active = false;
    Wx.demo.cities = [];
    setUnit("C");
    setChat(true);
    syncHeader();
    fire();
    syncBanner();
  }

  open.addEventListener("click", enter);
  headerOpen.addEventListener("click", enter);
  $("demo-exit").addEventListener("click", () => { Wx.showScreen("landing"); exit(); });
  // Banner Sign up and header Sign in open their screen through data-go (auth.js); demo mode ends with it.
  $("demo-signup").addEventListener("click", exit);
  $("header-signin").addEventListener("click", exit);
  document.querySelectorAll('input[name="demo-unit"]').forEach(r => {
    r.addEventListener("change", () => { if (r.checked && Wx.demo.active) { Wx.unit = r.value; fire(); } });
  });
  // Any other way off Your cities and History (the logo, a sign-in in another tab) ends demo mode too.
  // A screen change also clears the header's unavailable message.
  const watch = new MutationObserver(records => {
    if (records.some(m => m.target !== signin && m.target.hidden === false)) headerMsg.textContent = "";
    if (Wx.demo.active && !VIEWS.some(shown)) exit();
    else syncBanner();
    syncHeader();
  });
  document.querySelectorAll("main.app > .screen").forEach(s => watch.observe(s, { attributes: true, attributeFilter: ["hidden"] }));
  watch.observe(signin, { attributes: true, attributeFilter: ["hidden"] });
  syncHeader();
  if (typeof Wx.onAccountChange === "function") Wx.onAccountChange(user => { if (user) exit(); });
})();
