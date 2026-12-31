// Postcard from a past day (spec 0030): the "Make a postcard" button under History's satellite picture viewer opens a
// dialog that draws the selected day as a 1200 × 1600 card on a canvas: the day's satellite picture (or a plain panel
// when there is none or it can't be drawn), the city, the date, the Day and Night readings for the Source switch in the
// user's unit, an optional line the visitor types, and the credits. It downloads as a PNG, or goes to the share sheet
// where the browser can share files. The typed line is never saved or sent.
// Uses Wx.historyPostcard (history.js), Wx.fmt, Wx.condition, Wx.pic and Wx.unit. Publishes Wx.postcard.lines and
// Wx.postcard.fileName for the tests. No Supabase call and no Chart.js; the only request is the picture's Image load.
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  const NONE = "–";
  const W = 1200, H = 1600, M = 56, PIC = 1088;   // card size, margin and picture square, in card pixels
  const MAX_LINE = 80;
  const PIC_TIMEOUT_MS = 10000;                   // a picture slower than this gives the fallback card
  const FONT_WAIT_MS = 3000;                      // a slow Google Fonts load falls back to the stack
  const REDRAW_MS = 150;                          // typing redraws the card after this pause
  const SLOTS = [["day", "Day (12pm)"], ["night", "Night (12am)"]];
  const CREDITS = { "open-meteo": "Weather: Open-Meteo", "met-norway": "Weather: MET Norway", avg: "Weather: Open-Meteo and MET Norway" };
  const MSG = {
    making: "Making your postcard…",
    none: "No satellite picture for this day, so the postcard has none.",
    failed: "The satellite picture couldn't be added.",
    share: "Couldn't share. Use Download instead."
  };

  const button = $("history-postcard");
  const dialog = $("postcard-dialog");
  const canvas = $("postcard-canvas");
  const input = $("postcard-line");
  const count = $("postcard-count");
  const note = $("postcard-note");
  const downloadBtn = $("postcard-download");
  const shareBtn = $("postcard-share");
  const closeBtn = $("postcard-close");
  if (!button || !dialog || !canvas || !canvas.getContext) return;

  let gen = 0;          // bumped on every open and close, so a late picture load from an earlier postcard is dropped
  let busy = false;     // a postcard is drawing or the dialog is open
  let card = null;      // the postcard on show: { data, img, status: "ok" | "none" | "failed" }
  let timer = null;     // the typing redraw
  let blob = null;      // the newest PNG of the card, for Share
  let drawn = 0;        // bumped on every draw; blobAt is the draw blob was made from
  let blobAt = -1;
  let markerLoad = null; // the city marker image's load, started once
  let markerImg = null;  // that image once loaded

  // --- Text ---
  // "Wednesday, Dec 3, 2025"
  function longDate(iso) {
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso || "");
    if (!m) return "";
    return new Date(Date.UTC(+m[1], m[2] - 1, +m[3])).toLocaleDateString("en-US",
      { weekday: "long", month: "short", day: "numeric", year: "numeric", timeZone: "UTC" });
  }
  // The typed line as it goes on the card: line breaks and control characters out, trimmed, at most 80 characters.
  function clean(text) {
    return String(text == null ? "" : text).replace(/[\u0000-\u001f\u007f-\u009f\u2028\u2029]+/g, " ").trim().slice(0, MAX_LINE).replace(/[\uD800-\uDBFF]$/, "").trim();
  }
  // One slot's values, or null when it has no temperature: [temperature, sky words, wind].
  function slotParts(v) {
    if (!v || v.temperature_c == null) return null;
    return [Wx.fmt.temp(v.temperature_c), Wx.condition(v.weather_code), "Wind " + Wx.fmt.wind(v.wind_speed_ms)];
  }
  // Formats in the given unit ("C" or "F", else the user's), then puts Wx.unit back.
  function inUnit(unit, fn) {
    const was = Wx.unit;
    if (unit === "C" || unit === "F") Wx.unit = unit;
    try { return fn(); } finally { Wx.unit = was; }
  }
  // Everything the card says, as { place, date, slots: [[label, parts or null]], line, brand, credits: [] }.
  function parts(data, unit) {
    return inUnit(unit, () => ({
      place: (data.city && (data.city.place || data.city.name)) || "",
      date: longDate(data.date),
      slots: SLOTS.map(([k, label]) => [label, slotParts(data[k])]),
      line: clean(data.line),
      brand: "Weather Insights",
      credits: [CREDITS[data.source] || CREDITS.avg].concat(data.drawn ? [Wx.pic.CREDIT] : [])
    }));
  }
  // The card's text lines, top to bottom. data is Wx.historyPostcard()'s object, plus line (the typed text) and drawn
  // (the picture is on the card).
  function lines(data, unit) {
    const p = parts(data, unit);
    return [p.place, p.date]
      .concat(p.slots.map(([label, v]) => label + " · " + (v ? v.join(" · ") : NONE)))
      .concat(p.line ? [p.line] : [], [p.brand], p.credits);
  }
  // "postcard-sao-paulo-2025-12-03.png": the short name lower-cased without accents, other characters as "-".
  function fileName(data) {
    const name = String((data && data.city && data.city.name) || "").normalize("NFD").replace(/[\u0300-\u036f]/g, "")
      .toLowerCase().replace(/[^\p{L}\p{N}]+/gu, "-").replace(/^-+|-+$/g, "");
    return "postcard-" + (name || "city") + "-" + ((data && data.date) || "") + ".png";
  }
  Wx.postcard = { lines, fileName };

  // --- Drawing ---
  function token(css, name, fallback) {
    return css.getPropertyValue(name).trim() || fallback;
  }
  function roundRect(ctx, x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }
  // The text cut to fit width, with an ellipsis. Cut by code point, so an emoji's surrogate pair stays whole.
  function ellipsis(ctx, text, width) {
    if (ctx.measureText(text).width <= width) return text;
    const chars = Array.from(text);
    while (chars.length && ctx.measureText(chars.join("") + "…").width > width) chars.pop();
    return chars.join("").replace(/\s+$/, "") + "…";
  }
  // The typed line in at most two lines of width, broken at word gaps (or inside a word too long for a line).
  function wrap(ctx, text, width) {
    const out = [];
    let cur = "";
    text.split(/\s+/).forEach(word => {
      const next = cur ? cur + " " + word : word;
      if (ctx.measureText(next).width <= width) { cur = next; return; }
      if (cur) out.push(cur);
      cur = word;
      while (ctx.measureText(cur).width > width && Array.from(cur).length > 1) {
        const chars = Array.from(cur);
        let n = chars.length - 1;
        while (n > 1 && ctx.measureText(chars.slice(0, n).join("")).width > width) n--;
        out.push(chars.slice(0, n).join(""));
        cur = chars.slice(n).join("");
      }
    });
    if (cur) out.push(cur);
    if (out.length > 2) out.splice(1, out.length, ellipsis(ctx, out.slice(1).join(" "), width));
    return out;
  }
  // The "no picture" glyph from assets/pic-empty.svg (32 × 32), drawn 5× in colour, centred at (cx, cy).
  function glyph(ctx, cx, cy, color) {
    ctx.save();
    ctx.translate(cx - 80, cy - 80);
    ctx.scale(5, 5);
    ctx.strokeStyle = color;
    ctx.fillStyle = color;
    ctx.lineWidth = 2;
    ctx.lineCap = "round";
    ctx.lineJoin = "round";
    ctx.beginPath(); ctx.arc(14, 18, 9, 0, Math.PI * 2); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(5, 18); ctx.lineTo(23, 18); ctx.stroke();
    ctx.beginPath(); ctx.ellipse(14, 18, 4, 9, 0, 0, Math.PI * 2); ctx.stroke();
    ctx.translate(25, 7);
    ctx.rotate(Math.PI / 4);
    ctx.translate(-25, -7);
    [[23.5, 5, 3, 4], [19, 6, 3.5, 2], [27.5, 6, 3.5, 2]].forEach(([x, y, w, h]) => { roundRect(ctx, x, y, w, h, 0.5); ctx.fill(); });
    ctx.restore();
  }
  // Draws the card, with img when given. Returns false when the picture was drawn but taints the canvas (no CORS headers).
  function draw(data, img) {
    const ctx = canvas.getContext("2d");
    const css = getComputedStyle(document.documentElement);
    const paper = token(css, "--postcard-paper", "#fbf8f1"), ink = token(css, "--postcard-ink", "#1d1d1f");
    const muted = token(css, "--postcard-muted", "#6b6760");
    const family = token(css, "--font", "sans-serif");
    const font = (weight, size) => { ctx.font = weight + " " + size + "px " + family; };
    const spacing = v => { if ("letterSpacing" in ctx) ctx.letterSpacing = v; };
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.globalAlpha = 1;
    ctx.clearRect(0, 0, W, H);
    ctx.fillStyle = paper;
    ctx.fillRect(0, 0, W, H);

    // The picture square, or the plain panel and glyph.
    ctx.save();
    roundRect(ctx, M, M, PIC, PIC, 20);
    ctx.clip();
    if (img) {
      const iw = img.naturalWidth || img.width, ih = img.naturalHeight || img.height, s = Math.min(iw, ih);
      ctx.drawImage(img, (iw - s) / 2, (ih - s) / 2, s, s, M, M, PIC, PIC);
      const spot = data.picture && Wx.pic.spot(data.picture.row && data.picture.row.bbox, data.city);
      if (spot && markerImg) ctx.drawImage(markerImg, M + spot.left / 100 * PIC - 36, M + spot.top / 100 * PIC - 36, 72, 72);
    } else {
      ctx.globalAlpha = 0.16;
      ctx.fillStyle = muted;
      ctx.fillRect(M, M, PIC, PIC);
      ctx.globalAlpha = 1;
      glyph(ctx, M + PIC / 2, M + PIC / 2, muted);
    }
    ctx.restore();
    ctx.save();
    ctx.globalAlpha = 0.35;
    ctx.strokeStyle = muted;
    ctx.lineWidth = 2;
    roundRect(ctx, M + 1, M + 1, PIC - 2, PIC - 2, 19);
    ctx.stroke();
    ctx.restore();
    if (img) {
      try { ctx.getImageData(0, 0, 1, 1); } catch (e) { return false; }
    }

    const p = parts(Object.assign({}, data, { line: input.value, drawn: !!img }));
    const width = W - 2 * M;
    ctx.textAlign = "left";
    ctx.textBaseline = "top";
    // Place: one line, shrunk to 36px to fit, then cut.
    let size = 46;
    spacing("-0.01em");
    font(700, size);
    while (size > 36 && ctx.measureText(p.place).width > width) font(700, (size -= 2));
    ctx.fillStyle = ink;
    ctx.fillText(ellipsis(ctx, p.place, width), M, 1180);
    spacing("0px");
    font(500, 30);
    ctx.fillStyle = muted;
    ctx.fillText(ellipsis(ctx, p.date, width), M, 1238);
    // Day and Night rows: the label, then the values from x 300, the temperature in 600.
    p.slots.forEach(([label, v], i) => {
      const y = 1294 + i * 44, x = 300, room = W - M - x;
      font(600, 34);
      ctx.fillStyle = muted;
      ctx.fillText(label, M, y);
      ctx.fillStyle = ink;
      if (!v) { ctx.fillText(NONE, x, y); return; }
      const temp = v[0], rest = " · " + v.slice(1).join(" · ");
      let s = 34, tw = 0, rw = 0;
      for (; s >= 28; s -= 2) {
        font(600, s); tw = ctx.measureText(temp).width;
        font(400, s); rw = ctx.measureText(rest).width;
        if (tw + rw <= room) break;
      }
      s = Math.max(s, 28);
      font(600, s);
      ctx.fillText(temp, x, y + (34 - s) / 2);
      tw = ctx.measureText(temp).width;
      font(400, s);
      ctx.fillText(ellipsis(ctx, rest, room - tw), x + tw, y + (34 - s) / 2);
    });
    // Your line: up to two lines.
    if (p.line) {
      font(500, 32);
      ctx.fillStyle = ink;
      wrap(ctx, p.line, width).forEach((t, i) => ctx.fillText(t, M, 1396 + i * 42));
    }
    // Footer: a rule, the app's name on the left and the credits on the right.
    ctx.save();
    ctx.globalAlpha = 0.3;
    ctx.fillStyle = muted;
    ctx.fillRect(M, 1511, width, 2);
    ctx.restore();
    ctx.textBaseline = "alphabetic";
    ctx.fillStyle = muted;
    font(600, 22);
    ctx.fillText(p.brand, M, 1556);
    const left = ctx.measureText(p.brand).width;
    const credits = p.credits.join(" · ");
    font(400, 22);
    if (left + 24 + ctx.measureText(credits).width > width) font(400, 20);
    ctx.textAlign = "right";
    ctx.fillText(ellipsis(ctx, credits, width - left - 24), W - M, 1556);
    ctx.textAlign = "left";
    canvas.setAttribute("aria-label", lines(Object.assign({}, data, { line: input.value, drawn: !!img })).join(". "));
    drawn++;
    return true;
  }
  // Draws the card on show; a tainted canvas drops the picture and draws the fallback card instead.
  function render() {
    if (!card) return;
    if (!draw(card.data, card.img)) {
      card.img = null;
      card.status = "failed";
      draw(card.data, null);
    }
  }

  // --- Loading ---
  // An image, or null when it fails or takes longer than ms. cors loads it with crossOrigin "anonymous".
  function loadImage(url, cors, ms) {
    return new Promise(resolve => {
      const img = new Image();
      let wait = null;
      const end = ok => {
        if (!wait) return;
        clearTimeout(wait);
        wait = null;
        img.onload = img.onerror = null;
        resolve(ok && (img.naturalWidth || img.width) ? img : null);
      };
      wait = setTimeout(() => end(false), ms);
      if (cors) img.crossOrigin = "anonymous";
      img.onload = () => end(true);
      img.onerror = () => end(false);
      try { img.src = url; } catch (e) { end(false); }
    });
  }
  function fontsReady() {
    const fonts = document.fonts;
    if (!fonts || !fonts.ready) return Promise.resolve();
    const family = getComputedStyle(document.documentElement).getPropertyValue("--font").trim() || "sans-serif";
    const loads = [400, 500, 600, 700].map(w => {
      try { return fonts.load ? fonts.load(w + " 32px " + family).catch(() => null) : null; } catch (e) { return null; }
    });
    const late = new Promise(resolve => setTimeout(resolve, FONT_WAIT_MS));
    return Promise.race([Promise.all([fonts.ready].concat(loads)), late]).catch(() => null);
  }

  // --- Dialog ---
  function setNote(text, error) {
    note.textContent = text || "";
    note.classList.toggle("is-error", !!error);
  }
  function refresh() {
    // History left, emptied or signed out while the dialog is open: the modal mustn't stay over another screen.
    if (dialog.open && !Wx.historyView()) return finish();
    button.disabled = busy || dialog.open || !Wx.historyPostcard || !Wx.historyPostcard();
  }
  // Makes a PNG of the card as drawn now, then shows Share when the browser can share that file.
  function makeBlob() {
    const n = gen, at = drawn;
    canvas.toBlob(b => {
      if (n !== gen || !b || !card) return;
      blob = b;
      blobAt = at;
      let can = false;
      try {
        const file = new File([b], fileName(card.data), { type: "image/png" });
        can = typeof navigator.canShare === "function" && !!navigator.canShare({ files: [file] });
      } catch (e) { can = false; }
      shareBtn.hidden = !can;
    }, "image/png");
  }
  async function open() {
    if (busy || dialog.open) return;
    const data = Wx.historyPostcard ? Wx.historyPostcard() : null;
    if (!data) return refresh();
    busy = true;
    const n = ++gen;
    card = null;
    blob = null;
    blobAt = -1;
    shareBtn.hidden = true;
    downloadBtn.disabled = shareBtn.disabled = true;
    input.value = "";
    count.textContent = "0 / " + MAX_LINE;
    canvas.getContext("2d").clearRect(0, 0, W, H);
    canvas.setAttribute("aria-label", "Postcard");
    setNote(MSG.making);
    refresh();
    try { dialog.showModal(); } catch (e) { dialog.setAttribute("open", ""); }
    input.focus();
    const pic = data.picture;
    const url = pic && typeof pic.url === "string" && pic.url ? pic.url : null;
    if (url && !markerLoad) markerLoad = loadImage("assets/pic-marker.svg", false, PIC_TIMEOUT_MS).then(m => { markerImg = m; });
    const [img] = await Promise.all([url ? loadImage(url, true, PIC_TIMEOUT_MS) : null, url ? markerLoad : null, fontsReady()]);
    if (n !== gen) return;
    card = { data, img, status: img ? "ok" : pic ? "failed" : "none" };
    try {
      render();
    } catch (e) {
      card.img = null;
      card.status = "failed";
      try { draw(data, null); } catch (e2) { /* the canvas stays as it was; Download still works */ }
    }
    setNote(card.status === "ok" ? "" : card.status === "none" ? MSG.none : MSG.failed);
    downloadBtn.disabled = shareBtn.disabled = false;
    makeBlob();
  }
  // Draws again now when a typing redraw is waiting.
  function flush() {
    if (!timer) return;
    clearTimeout(timer);
    timer = null;
    redraw();
  }
  function redraw() {
    if (!card) return;
    try { render(); } catch (e) { /* keep the last card */ }
    makeBlob();
  }
  function download() {
    if (!card) return;
    flush();
    const name = fileName(card.data);
    canvas.toBlob(b => {
      if (!b) return;
      const href = URL.createObjectURL(b);
      const a = document.createElement("a");
      a.href = href;
      a.download = name;
      a.hidden = true;
      dialog.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(href), 1000);
    }, "image/png");
  }
  async function share() {
    if (!card || !blob) return;
    flush();
    const data = card.data;
    const send = async b => {
      try {
        await navigator.share({ files: [new File([b], fileName(data), { type: "image/png" })], title: data.city.name + ", " + longDate(data.date) });
      } catch (e) {
        if (e && e.name === "AbortError") return;
        setNote(MSG.share, true);
      }
    };
    if (blobAt === drawn) return send(blob);
    canvas.toBlob(b => { if (b) send(b); else setNote(MSG.share, true); }, "image/png");
  }

  button.addEventListener("click", open);
  downloadBtn.addEventListener("click", download);
  shareBtn.addEventListener("click", share);
  // Every way of closing ends the same: the line cleared, nothing kept, and focus back on the button. The close event
  // comes a task later, so Close and cancel finish at once and the event finishes a close() from elsewhere.
  function finish() {
    if (dialog.open) dialog.close();
    if (!busy) return;
    gen++;
    clearTimeout(timer);
    timer = null;
    busy = false;
    card = null;
    blob = null;
    input.value = "";
    count.textContent = "0 / " + MAX_LINE;
    setNote("");
    refresh();
    if (button.getClientRects().length && !button.disabled) button.focus();
  }
  closeBtn.addEventListener("click", finish);
  // Esc fires cancel and then closes the dialog natively; a cancel event alone closes it too.
  dialog.addEventListener("cancel", finish);
  // A close() from anywhere removes the open attribute; the close event alone comes a task later and can be lost when the
  // dialog is opened again before it fires, so the attribute is watched instead.
  new MutationObserver(() => { if (!dialog.open) finish(); }).observe(dialog, { attributes: true, attributeFilter: ["open"] });
  dialog.addEventListener("close", () => { if (!dialog.open) finish(); });
  input.addEventListener("input", () => {
    // Cut to 80 like maxlength (UTF-16 units), without leaving half of an emoji.
    if (input.value.length > MAX_LINE) input.value = input.value.slice(0, MAX_LINE).replace(/[\uD800-\uDBFF]$/, "");
    count.textContent = input.value.length + " / " + MAX_LINE;
    if (!card) return;
    clearTimeout(timer);
    timer = setTimeout(() => { timer = null; redraw(); }, REDRAW_MS);
  });
  // The button follows History: disabled with no selected day. Any hash change (another screen, period or source) closes
  // the dialog, and so does History hiding (sign-out, demo start or end).
  document.addEventListener("wx-history-render", refresh);
  window.addEventListener("hashchange", finish);
  document.addEventListener("wx-demo", finish);
  new MutationObserver(refresh).observe($("screen-history"), { attributes: true, attributeFilter: ["hidden"] });
  refresh();
})();
