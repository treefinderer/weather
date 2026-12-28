// Which city was it? (spec 0028): a History card that shows one past reading from the chosen period and source without
// the city name, and the visitor guesses which followed city it came from. Rounds of up to 10 cards, a streak and best kept
// in this browser (wx-guess). Nothing is requested until Play; then every followed city not yet cached for the period is
// loaded through History (Wx.historyRowsFor). Uses Wx.historyView, Wx.historyValue, Wx.historyCities, Wx.historyRowsFor,
// Wx.historyOpenDay and the wx-history-render event (history.js), Wx.fmt, Wx.condition, Wx.load and Wx.save.
(function () {
  "use strict";
  const Wx = window.Wx;
  const $ = id => document.getElementById(id);
  const KEY = "guess";   // stored as wx-guess
  const ROUND = 10;
  const SLOTS = { day: "Day (12pm)", night: "Night (12am)" };
  const MSG = {
    intro: "Guess which of your cities a past reading came from.",
    loading: "Loading your cities' readings…",
    few: "Follow at least 2 cities to play.",
    empty: "Needs readings from at least 2 of your cities in this period."
  };
  const setHidden = (node, hide) => { if (node.hidden !== hide) node.hidden = hide; };
  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined) e.textContent = text;
    return e;
  }

  // --- Streak and best ---
  let score = { streak: 0, best: 0 };
  let memOnly = false;   // a save didn't stick (blocked storage), so the score lives in memory only
  const whole = n => Number.isInteger(n) && n >= 0;
  const valid = s => !!s && typeof s === "object" && whole(s.streak) && whole(s.best);
  function readScore() {
    if (memOnly) return;
    const s = Wx.load(KEY, null);
    score = valid(s) ? { streak: s.streak, best: s.best } : { streak: 0, best: 0 };
  }
  function saveScore() {
    Wx.save(KEY, score);
    const back = Wx.load(KEY, null);
    memOnly = !(valid(back) && back.streak === score.streak && back.best === score.best);
  }

  // --- State ---
  let key = "";          // the city, period and followed ids the game belongs to; a change goes back to Before play
  let token = 0;         // bumped on every return to Before play, so an older load is dropped
  let phase = "before";  // "before" | "loading" | "ready" (a card, or too few cities) | "over"
  let data = {};         // city id -> { status: "ready", g } | { status: "failed" } | { status: "gone" }
  let source = null;     // the source the round was dealt with
  let players = [];      // the cities in the round, in followed-list order: [{ id, name }]
  let left = [];         // the left-out note's items, "Rome (no readings)"
  let cards = [];        // the round's cards: [{ cityId, date, slot }]
  let at = 0;            // the card on show
  let pick = null;       // the city picked for the card on show, or null while unanswered
  let right = 0;         // right answers this round
  let rove = 0;          // the answer group's Tab stop

  function toBefore() {
    token++;
    phase = "before";
    data = {};
    source = null;
    players = [];
    left = [];
    cards = [];
    pick = null;
  }

  // Every city, date and slot of one city with a temperature under the source.
  function cardsOf(id, src) {
    const d = data[id];
    if (!d || d.status !== "ready" || !d.g) return [];
    const out = [];
    d.g.dates.forEach(date => ["day", "night"].forEach(slot => {
      const t = Wx.historyValue(d.g.by[date], slot, "temperature_c", src);
      if (t != null && isFinite(t)) out.push({ cityId: id, date, slot });
    }));
    return out;
  }
  // Works out the cities in the round and deals up to 10 cards at random, none twice, for the source on show.
  function deal(src) {
    readScore();
    source = src;
    players = [];
    left = [];
    const pool = [];
    (Wx.historyCities() || []).forEach(c => {
      const d = data[c.id];
      if (!d || d.status !== "ready") { left.push(c.name + " (couldn't load)"); return; }
      const list = cardsOf(c.id, src);
      if (!list.length) { left.push(c.name + " (no readings)"); return; }
      players.push(c);
      list.forEach(x => pool.push(x));
    });
    cards = [];
    if (players.length >= 2) {
      while (cards.length < ROUND && pool.length) {
        const i = Math.min(pool.length - 1, Math.floor(Math.random() * pool.length));
        cards.push(pool.splice(i, 1)[0]);
      }
    }
    at = 0;
    pick = null;
    right = 0;
    rove = 0;
    phase = "ready";
  }

  // --- Actions ---
  function play() {
    const v = Wx.historyView(), cities = Wx.historyCities();
    if (phase === "loading" || !v || !cities || cities.length < 2) return;
    const t = token;
    phase = "loading";
    draw();
    const need = cities.filter(c => !data[c.id] || data[c.id].status !== "ready");
    Promise.all(need.map(c => Promise.resolve().then(() => Wx.historyRowsFor(c.id)).catch(() => null).then(res => {
      if (t === token) data[c.id] = res && res.status ? res : { status: "failed" };
    }))).then(() => {
      if (t !== token) return;
      const now = Wx.historyView();
      deal(now ? now.source : v.source);
      const card = $("history-guess-card"), a = document.activeElement;
      const lost = !a || a === document.body || card.contains(a);
      draw();
      if (lost) (cards.length ? focusAnswers() : $("history-guess-play").focus());
    });
  }
  function answer(id) {
    if (phase !== "ready" || pick != null || !cards[at]) return;
    readScore();
    pick = id;
    if (id === cards[at].cityId) {
      right++;
      score.streak++;
      score.best = Math.max(score.best, score.streak);
    } else {
      score.streak = 0;
    }
    saveScore();
    draw();
    $("history-guess-next").focus();
  }
  function next() {
    if (phase === "over") {
      const v = Wx.historyView();
      if (!v) return;
      deal(v.source);
      draw();
      return focusAnswers();
    }
    if (phase !== "ready" || pick == null) return;
    if (at < cards.length - 1) {
      at++;
      pick = null;
      rove = 0;
      draw();
      return focusAnswers();
    }
    phase = "over";
    draw();
    $("history-guess-next").focus();
  }
  const answerButtons = () => Array.from($("history-guess-answers").querySelectorAll("button"));
  function setStop(i) {
    rove = i;
    answerButtons().forEach((b, j) => { b.tabIndex = j === i ? 0 : -1; });
  }
  function focusAnswers() {
    const b = answerButtons()[rove];
    if (b) b.focus();
  }

  // --- Drawing ---
  function draw() {
    const card = $("history-guess-card");
    const cities = Wx.historyCities();
    setHidden(card, !cities);
    if (!cities) return;
    const v = Wx.historyView();
    const reading = $("history-guess-reading"), empty = $("history-guess-empty"), playBtn = $("history-guess-play");
    const answers = $("history-guess-answers"), result = $("history-guess-result"), nextBtn = $("history-guess-next");
    const scoreLine = $("history-guess-score"), note = $("history-guess-left");
    const c = phase === "ready" ? cards[at] : null;
    let emptyText = "", readingText = "", showPlay = false, showScore = false;
    if (cities.length < 2) emptyText = MSG.few;
    else if (phase === "before") { readingText = MSG.intro; showPlay = true; }
    else if (phase === "loading") { readingText = MSG.loading; showPlay = true; }
    else if (players.length < 2) { emptyText = MSG.empty; showPlay = true; }
    else showScore = true;
    const showCard = !!(c && v && cities.length >= 2);

    if (emptyText && empty.textContent !== emptyText) empty.textContent = emptyText;
    setHidden(empty, !emptyText);
    setHidden(reading, !readingText && !showCard);
    reading.classList.toggle("is-card", showCard);
    if (showCard) fillReading(reading, c, v);
    else if (readingText && reading.textContent !== readingText) {
      reading.textContent = "";
      reading.appendChild(el("p", "", readingText));
    }
    setHidden(playBtn, !showPlay);
    playBtn.disabled = phase === "loading";

    setHidden(answers, !showCard);
    fillAnswers(answers, showCard ? c : null);

    // The reveal, or the round's end, in the live region; set only when it changes, so it is announced once. The region
    // is never hidden (it collapses when empty), so screen readers hear text put into it.
    let say = "", link = null;
    if (phase === "over" && cities.length >= 2 && players.length >= 2) say = "Round over: " + right + " of " + cards.length + " right.";
    else if (showCard && pick != null) {
      const who = players.find(p => p.id === c.cityId) || { name: "" };
      say = (pick === c.cityId ? "Right, it was " : "Not quite, it was ") + who.name + ".";
      link = { text: "Show " + dayLabel(c.date, v) + " in " + who.name + "'s table", cityId: c.cityId, date: c.date };
    }
    const sig = say + "|" + (link ? link.text + "|" + link.cityId + "|" + link.date : "");
    if (result.dataset.sig !== sig) {
      result.dataset.sig = sig;
      result.textContent = say;
      if (link) {
        const a = el("a", "link", link.text);
        const parts = location.hash.split("/");
        a.href = "#history/" + link.cityId + "/" + (parts[2] || "30d") + "/" + (v ? v.source : "avg");
        a.dataset.city = link.cityId;
        a.dataset.date = link.date;
        result.appendChild(document.createTextNode(" "));
        result.appendChild(a);
      }
    }

    const nextText = phase === "over" ? "Play again" : at < cards.length - 1 ? "Next" : "See score";
    if (nextBtn.textContent !== nextText) nextBtn.textContent = nextText;
    setHidden(nextBtn, !((showCard && pick != null) || (phase === "over" && showScore)));

    const scoreText = "Card " + Math.min(at + 1, cards.length) + " of " + cards.length + " · Streak " + score.streak + " · Best " + score.best;
    if (showScore && scoreLine.textContent !== scoreText) scoreLine.textContent = scoreText;
    setHidden(scoreLine, !showScore);

    const leftText = "Left out: " + left.join(", ") + ".";
    const showLeft = cities.length >= 2 && (phase === "ready" || phase === "over") && left.length > 0;
    if (showLeft && note.textContent !== leftText) note.textContent = leftText;
    setHidden(note, !showLeft);
  }
  // The date, with the year when the period spans two calendar years (as in spec 0025).
  const dayLabel = (d, v) => Wx.fmt.day(d) + (v && v.range.from.slice(0, 4) !== v.range.to.slice(0, 4) ? ", " + d.slice(0, 4) : "");
  function fillReading(box, c, v) {
    const rec = data[c.cityId] && data[c.cityId].g ? data[c.cityId].g.by[c.date] : null;
    const val = f => {
      const x = Wx.historyValue(rec, c.slot, f, source);
      return x == null || (f !== "weather_code" && !isFinite(x)) ? null : x;
    };
    const sky = val("weather_code");
    const items = [["Temperature", Wx.fmt.temp(val("temperature_c"))], ["Wind", Wx.fmt.wind(val("wind_speed_ms"))],
      ["Humidity", Wx.fmt.pct(val("humidity_pct"))], ["Sky", sky == null ? "–" : Wx.condition(sky) || "–"]];
    box.textContent = "";
    box.appendChild(el("p", "guess-when", dayLabel(c.date, v) + " · " + SLOTS[c.slot]));
    const dl = el("dl", "guess-values");
    items.forEach(([label, text]) => {
      const pair = el("div");
      pair.appendChild(el("dt", "", label));
      pair.appendChild(el("dd", "", text));
      dl.appendChild(pair);
    });
    box.appendChild(dl);
  }
  // One button per city in the round, numbered 1 to 9 and 0; rebuilt only when the card or the answer changes.
  function fillAnswers(box, c) {
    const sig = c ? players.map(p => p.id + ":" + p.name).join(",") + "|" + at + "|" + c.cityId + c.date + c.slot + "|" + pick + "|" + rove : "";
    if (box.dataset.sig === sig) return;
    box.dataset.sig = sig;
    const had = document.activeElement && box.contains(document.activeElement) ? answerButtons().indexOf(document.activeElement) : -1;
    box.textContent = "";
    if (!c) return;
    players.forEach((p, i) => {
      const b = el("button", "btn-secondary guess-btn");
      b.type = "button";
      b.dataset.id = p.id;
      b.tabIndex = i === rove ? 0 : -1;
      const k = el("span", "guess-key", String((i + 1) % 10));
      k.setAttribute("aria-hidden", "true");
      b.appendChild(k);
      b.appendChild(el("span", "guess-name", p.name));
      if (pick != null) {
        b.disabled = true;
        const isRight = p.id === c.cityId, isPick = p.id === pick;
        b.classList.add(isRight ? "is-right" : isPick ? "is-wrong" : "is-other");
        if (isRight || isPick) {
          const m = el("span", "guess-mark", isRight ? "✓" : "✗");
          m.setAttribute("aria-hidden", "true");
          b.appendChild(m);
          b.appendChild(el("span", "guess-note", isRight ? "(right answer)" : "(your pick)"));
        }
      }
      box.appendChild(b);
    });
    if (had >= 0 && pick == null) focusAnswers();
  }

  // --- History's renders: a new account, city, period or followed list goes back to Before play, a new source deals
  // again. Leaving History (Settings, the city list) and coming back to the same view keeps the round. ---
  function render() {
    const v = Wx.historyView();
    if (!v) { draw(); return; }
    const who = Wx.demo && Wx.demo.active ? "demo" : Wx.user && Wx.user.id ? "u:" + Wx.user.id : "";
    const k = who + "|" + v.city.id + "|" + v.range.from + "|" + v.range.to + "|" + (Wx.historyCities() || []).map(c => c.id).join(",");
    if (k !== key) { key = k; toBefore(); }
    else if ((phase === "ready" || phase === "over") && v.source !== source) deal(v.source);
    draw();
  }

  // --- Events ---
  $("history-guess-play").addEventListener("click", play);
  $("history-guess-next").addEventListener("click", next);
  $("history-guess-answers").addEventListener("click", e => {
    const b = e.target.closest && e.target.closest("button[data-id]");
    if (!b || b.disabled) return;
    setStop(answerButtons().indexOf(b));
    answer(Number(b.dataset.id));
  });
  $("history-guess-result").addEventListener("click", e => {
    const a = e.target.closest && e.target.closest("a[data-city]");
    if (!a || e.ctrlKey || e.metaKey || e.shiftKey || e.altKey || e.button > 0) return;
    e.preventDefault();
    Wx.historyOpenDay(Number(a.dataset.city), a.dataset.date);
  });
  // Arrows move between the answers (wrapping); 1-9 and 0 answer while focus is in the card and the card is unanswered.
  $("history-guess-card").addEventListener("keydown", e => {
    if (e.ctrlKey || e.altKey || e.metaKey) return;
    const t = e.target;
    if (t && /^(INPUT|SELECT|TEXTAREA)$/.test(t.tagName)) return;
    const btns = answerButtons(), i = btns.indexOf(t);
    const step = { ArrowLeft: -1, ArrowUp: -1, ArrowRight: 1, ArrowDown: 1 }[e.key];
    if (step && i >= 0) {
      e.preventDefault();
      const to = (i + step + btns.length) % btns.length;
      setStop(to);
      btns[to].focus();
      return;
    }
    if (!/^[0-9]$/.test(e.key) || phase !== "ready" || pick != null || !cards[at]) return;
    const n = e.key === "0" ? 9 : Number(e.key) - 1;
    if (n >= players.length) return;
    e.preventDefault();
    setStop(n);
    answer(players[n].id);
  });
  document.addEventListener("wx-history-render", render);
  readScore();
})();
