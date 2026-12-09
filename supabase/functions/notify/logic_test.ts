// Deno unit tests for logic.ts (spec 0004, checks 8 to 11; spec 0018, checks 1 to 10). Run by hand (Deno isn't part of tests/run.sh):
//   deno test --allow-read supabase/functions/notify/logic_test.ts
import { assert, assertEquals, assertNotEquals } from "jsr:@std/assert@1";
import {
  aqiBand, buildAlert, buildDaily, buildWeekly, classifySend, cleanSubject, digestCities, digestDue, escapeHtml, loadAir,
  matchAlerts, pollenBand, pollenText, rangeText, unsubToken, uvBand, verifyUnsubToken, type AirRow, type AlertRule,
  type City, type Email, type ReadingRow
} from "./logic.ts";

const fixture = (name: string) =>
  JSON.parse(Deno.readTextFileSync(new URL("./fixtures/" + name, import.meta.url)));
const at = (iso: string) => new Date(iso);
const ROWS: ReadingRow[] = fixture("readings.json");
const [LISBON, AB]: City[] = fixture("cities.json");
const LINKS = { appUrl: "https://treefinderer.github.io/weather/", unsubscribeUrl: "https://treefinderer.github.io/weather/?unsubscribe=t" };

// --- Check 8: send windows ---

Deno.test("digestDue: due in local hours send_hour to send_hour + 2 only", () => {
  assertEquals(digestDue(at("2026-10-28T06:20:00Z"), "Europe/Lisbon", 7), null);
  assertEquals(digestDue(at("2026-10-28T07:20:00Z"), "Europe/Lisbon", 7), "2026-10-28");
  assertEquals(digestDue(at("2026-10-28T09:20:00Z"), "Europe/Lisbon", 7), "2026-10-28");
  assertEquals(digestDue(at("2026-10-28T10:20:00Z"), "Europe/Lisbon", 7), null);
});

Deno.test("digestDue: uses the user's timezone", () => {
  // 07:20 UTC is 03:20 in New York and 16:20 in Tokyo.
  assertEquals(digestDue(at("2026-10-28T07:20:00Z"), "America/New_York", 7), null);
  assertEquals(digestDue(at("2026-10-28T11:20:00Z"), "America/New_York", 7), "2026-10-28");
  assertEquals(digestDue(at("2026-10-28T07:20:00Z"), "Asia/Tokyo", 16), "2026-10-28");
});

Deno.test("digestDue: across DST changes", () => {
  // New York falls back on Nov 1 2026 (01:00-01:59 happens twice): every window hour stays on Nov 1.
  assertEquals(digestDue(at("2026-11-01T05:20:00Z"), "America/New_York", 1), "2026-11-01"); // 01:20 EDT
  assertEquals(digestDue(at("2026-11-01T06:20:00Z"), "America/New_York", 1), "2026-11-01"); // 01:20 EST
  assertEquals(digestDue(at("2026-11-01T07:20:00Z"), "America/New_York", 1), "2026-11-01"); // 02:20 EST
  assertEquals(digestDue(at("2026-11-01T08:20:00Z"), "America/New_York", 1), "2026-11-01"); // 03:20 EST
  assertEquals(digestDue(at("2026-11-01T09:20:00Z"), "America/New_York", 1), null);         // 04:20 EST
  // Berlin skips 02:00-02:59 on Mar 28 2027: a 02:00 send time still goes out at 03:20.
  assertEquals(digestDue(at("2027-03-28T00:20:00Z"), "Europe/Berlin", 2), null);         // 01:20 CET
  assertEquals(digestDue(at("2027-03-28T01:20:00Z"), "Europe/Berlin", 2), "2027-03-28"); // 03:20 CEST
  assertEquals(digestDue(at("2027-03-28T03:20:00Z"), "Europe/Berlin", 2), null);         // 05:20 CEST
});

Deno.test("digestDue: a window past midnight keeps the date it opened on", () => {
  assertEquals(digestDue(at("2026-10-27T23:20:00Z"), "UTC", 23), "2026-10-27");
  assertEquals(digestDue(at("2026-10-28T01:20:00Z"), "UTC", 23), "2026-10-27");
  assertEquals(digestDue(at("2026-10-28T02:20:00Z"), "UTC", 23), null);
});

Deno.test("digestDue: weekly only on the chosen ISO weekday", () => {
  // Oct 28 2026 is a Wednesday (3).
  assertEquals(digestDue(at("2026-10-28T07:20:00Z"), "UTC", 7, 3), "2026-10-28");
  assertEquals(digestDue(at("2026-10-28T07:20:00Z"), "UTC", 7, 1), null);
  assertEquals(digestDue(at("2026-10-28T10:20:00Z"), "UTC", 7, 3), null);
  // Monday 00:20 in Auckland is still Sunday in UTC.
  assertEquals(digestDue(at("2026-10-25T11:20:00Z"), "Pacific/Auckland", 0, 1), "2026-10-26");
});

// --- Check 9: digests ---

Deno.test("buildDaily: Average rule, units, missing values", () => {
  const now = at("2026-10-28T15:20:00Z");
  const c = buildDaily("2026-10-28", [LISBON], ROWS, "C", now, LINKS)!;
  assertEquals(c.subject, "Weather: daily digest, 28 Oct");
  assert(c.text.includes("Temperature: 31.2 °C"), "day average of 30.0 and 32.4");
  assert(c.text.includes("Wind: 18.0 km/h"), "only Open-Meteo has wind: 5 m/s");
  assert(c.text.includes("Temperature: 14.5 °C"), "night average");
  assert(c.text.includes("Precipitation: 0.1 mm"));
  assert(c.text.includes("Conditions: Clear"));
  const f = buildDaily("2026-10-28", [LISBON], ROWS, "F", now, LINKS)!;
  assert(f.text.includes("Temperature: 88.2 °F"));
  assert(f.text.includes("Wind: 11.2 mph"));
  assert(f.text.includes("Precipitation: 0.00 in"));
  const ab = buildDaily("2026-10-28", [AB], ROWS, "C", now, LINKS)!;
  assert(ab.text.includes("Feels like: –"), "MET has no feels-like");
  assert(ab.text.includes("No readings") === false);
  assert(ab.text.includes("Night (12am)") === false, "no night reading: only the day slot shows");
});

Deno.test("buildDaily: a city with no reading in 36 hours, and no cities at all", () => {
  const d = buildDaily("2026-10-31", [LISBON], ROWS, "C", at("2026-10-31T07:20:00Z"), LINKS)!;
  assert(d.text.includes("No readings in the last day."));
  assertEquals(buildDaily("2026-10-28", [], ROWS, "C", at("2026-10-28T07:20:00Z"), LINKS), null);
});

Deno.test("buildDaily: escapes a city name in HTML, keeps the text part readable", () => {
  const e = buildDaily("2026-10-28", [AB], ROWS, "C", at("2026-10-28T15:20:00Z"), LINKS)!;
  assert(e.html.includes("&lt;b&gt;&quot;A&amp;B&quot;&lt;/b&gt;, Testland"));
  assert(!e.html.includes('<b>"A&B"</b>'));
  assert(e.text.includes('<b>"A&B"</b>, Testland'));
  assertEquals(escapeHtml(`<&>"'`), "&lt;&amp;&gt;&quot;&#39;");
});

Deno.test("emails have the footer, app link and unsubscribe link", () => {
  const e = buildDaily("2026-10-28", [LISBON], ROWS, "C", at("2026-10-28T15:20:00Z"), LINKS)!;
  assert(e.text.includes("You get this because email notifications are on in Settings."));
  assert(e.html.includes('href="https://treefinderer.github.io/weather/?unsubscribe=t">Unsubscribe</a>'));
  assert(e.html.includes('href="https://treefinderer.github.io/weather/"'));
});

Deno.test("digestCities: null is all followed cities; unfollowed ids are ignored", () => {
  assertEquals(digestCities([LISBON, AB], null), [LISBON, AB]);
  assertEquals(digestCities([LISBON, AB], [2, 99]), [AB]);
  assertEquals(digestCities([LISBON], [99]), []);
});

Deno.test("buildWeekly: 7 days before the send date, n of 7, No readings", () => {
  const w = buildWeekly("2026-10-29", [LISBON, AB], ROWS, "C", LINKS)!;
  assertEquals(w.subject, "Weather: week of 22–28 Oct");
  assert(w.text.includes("Day (12pm), 1 of 7 days"));
  assert(w.text.includes("Average: 31.2 °C"));
  assert(w.text.includes("Night (12am): No readings"), "city 2 has no night reading");
  assertEquals(buildWeekly("2026-10-02", [LISBON], [], "C", LINKS)!.subject, "Weather: week of 25 Sep–1 Oct");
});

Deno.test("cleanSubject removes control characters and line breaks", () => {
  assertEquals(cleanSubject("Weather alert: A\r\nBcc: x\u0007y"), "Weather alert: A Bcc: x y");
});

// --- Check 10: alerts ---

const rule = (o: Partial<AlertRule>): AlertRule => ({
  id: 10, city_id: 1, metric: "temperature", condition: "outside", slot: "both", min_value: 0, max_value: 30,
  created_at: "2026-10-27T00:00:00Z", ...o
});
const LATE = at("2026-10-28T15:20:00Z");

Deno.test("matchAlerts: outside fires on the day slot and makes the per-day key", () => {
  const fired = matchAlerts([rule({})], ROWS, LISBON, LATE);
  assertEquals(fired.length, 1);
  assertEquals(fired[0].slot, "day");
  assertEquals(Math.round(fired[0].value * 10) / 10, 31.2);
  assertEquals(fired[0].key, "10|1|2026-10-28");
});

Deno.test("matchAlerts: inside bounds are inclusive", () => {
  assertEquals(matchAlerts([rule({ condition: "inside", slot: "night", min_value: 14.5, max_value: 20 })], ROWS, LISBON, LATE).length, 1);
  assertEquals(matchAlerts([rule({ condition: "inside", slot: "night", min_value: 10, max_value: 14.5 })], ROWS, LISBON, LATE).length, 1);
  assertEquals(matchAlerts([rule({ condition: "outside", slot: "night", min_value: 14.5, max_value: 20 })], ROWS, LISBON, LATE).length, 0);
});

Deno.test("matchAlerts: nothing for a null value", () => {
  assertEquals(matchAlerts([rule({ city_id: 2, metric: "feels_like", min_value: 50, max_value: 60 })], ROWS, AB, LATE).length, 0);
});

Deno.test("matchAlerts: nothing for an unsettled slot, then it fires once settled", () => {
  const r = rule({ city_id: 2, min_value: 10, max_value: 20 });
  assertEquals(matchAlerts([r], ROWS, AB, at("2026-10-28T12:20:00Z")).length, 0); // 13:20 in Berlin, only MET
  assertEquals(matchAlerts([r], ROWS, AB, at("2026-10-28T14:20:00Z")).length, 1); // 15:20: the window has ended
});

Deno.test("matchAlerts: nothing for a slot of the other type", () => {
  assertEquals(matchAlerts([rule({ city_id: 2, slot: "night", min_value: 10, max_value: 20 })], ROWS, AB, LATE).length, 0);
});

Deno.test("matchAlerts: nothing for a reading fetched before the alert was created", () => {
  assertEquals(matchAlerts([rule({ created_at: "2026-10-28T13:00:00Z" })], ROWS, LISBON, LATE).length, 0);
});

Deno.test("matchAlerts: nothing for slots fetched over 48 hours ago", () => {
  assertEquals(matchAlerts([rule({})], ROWS, LISBON, at("2026-10-30T13:00:00Z")).length, 0);
});

Deno.test("matchAlerts: once per city-local day; the night reading comes first", () => {
  const fired = matchAlerts([rule({ min_value: 0, max_value: 10 })], ROWS, LISBON, LATE);
  assertEquals(fired.length, 1);
  assertEquals(fired[0].slot, "night");
  assertEquals(fired[0].key, "10|1|2026-10-28");
});

Deno.test("buildAlert: subject, range text and escaping", () => {
  const fired = matchAlerts([rule({})], ROWS, LISBON, LATE);
  const e = buildAlert(LISBON, fired, ROWS, "C", LINKS);
  assertEquals(e.subject, "Weather alert: Lisbon, temperature 31.2 °C");
  assert(e.text.includes("Temperature is 31.2 °C, outside your range 0.0–30.0 °C."));
  assertEquals(rangeText(rule({ metric: "precipitation", min_value: 0, max_value: 25.4 }), "F"), "0.00–1.00 in");
  assertEquals(rangeText(rule({ metric: "humidity", min_value: 20, max_value: 80 }), "C"), "20.0–80.0 %");
});

Deno.test("classifySend", () => {
  assertEquals(classifySend(200), "sent");
  assertEquals(classifySend(null), "retry");
  assertEquals(classifySend(503), "retry");
  assertEquals(classifySend(429), "rate_limited");
  assertEquals(classifySend(403), "permanent");
});

// --- Check 11: unsubscribe tokens ---

const ID = "6f1c2a7e-3b4d-4c5e-8f90-a1b2c3d4e5f6";

Deno.test("unsubscribe tokens verify with the right secret", async () => {
  const t = await unsubToken("secret-one", ID);
  assert(t.startsWith(ID + "."));
  assertEquals(await verifyUnsubToken("secret-one", t), ID);
});

Deno.test("unsubscribe tokens fail when any character changes or the secret differs", async () => {
  const t = await unsubToken("secret-one", ID);
  for (let i = 0; i < t.length; i++) {
    const c = t[i] === "a" ? "b" : "a";
    const bad = t.slice(0, i) + c + t.slice(i + 1);
    assertNotEquals(bad, t);
    assertEquals(await verifyUnsubToken("secret-one", bad), null, "changed character " + i);
  }
  assertEquals(await verifyUnsubToken("secret-two", t), null);
  assertEquals(await verifyUnsubToken("secret-one", ""), null);
  assertEquals(await verifyUnsubToken("secret-one", ID), null);
  assertEquals(await verifyUnsubToken("", t), null);
});

// --- Spec 0018: digest refresh ---

const AIR: AirRow[] = fixture("air.json");
const BANDS: { kind: "aqi" | "uv" | "pollen"; type?: string; value: number | null; label: string | null }[] = fixture("bands.json");
const NOW = at("2026-10-28T15:20:00Z");
const daily = (air: AirRow[], cities: City[] = [LISBON], rows: ReadingRow[] = ROWS, unit: "C" | "F" = "C") =>
  buildDaily("2026-10-28", cities, rows, unit, NOW, LINKS, air)!;
// Lisbon's air row for a slot with some fields replaced.
const airRow = (slot: "day" | "night", o: Partial<AirRow>): AirRow =>
  ({ ...AIR.find(a => a.city_id === 1 && a.local_date === "2026-10-28" && a.slot === slot)!, ...o });
// The text part between a slot heading and the next blank line or heading.
const slotText = (e: Email, slot: "Day (12pm)" | "Night (12am)") => {
  const i = e.text.indexOf(slot);
  if (i < 0) return "";
  const rest = e.text.slice(i + slot.length);
  const end = rest.search(/\n(?! {2})/);
  return end < 0 ? rest : rest.slice(0, end);
};

// Check 9: every content line of the text part appears in the HTML part in the same order, once tags are stripped and
// entities decoded. "Label: url" lines are links, shown as the label with that href.
function assertParts(e: Email) {
  const decode = (s: string) => s.replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&#39;/g, "'")
    .replace(/&amp;/g, "&");
  const html = e.html.replace(/<[^>]+>/g, "\n").split("\n").map(l => decode(l).trim()).filter(Boolean);
  let pos = 0;
  const take = (want: string) => {
    const i = html.indexOf(want, pos);
    assert(i >= 0, "HTML part is missing, or has out of order: " + want);
    pos = i + 1;
  };
  for (const raw of e.text.split("\n")) {
    const line = raw.trim();
    if (!line || line === "--") continue;
    const link = line.match(/^(.*?): (https?:\/\/\S+)$/);
    if (link) {
      take(link[1]);
      assert(e.html.includes('href="' + escapeHtml(link[2]) + '"'), "no href for " + link[2]);
    } else if (html.indexOf(line, pos) >= 0) take(line);
    else {
      const sep = line.indexOf(": ");
      assert(sep > 0, "HTML part is missing: " + line);
      take(line.slice(0, sep));
      take(line.slice(sep + 2));
    }
  }
}

Deno.test("0018 check 1: a Day slot's air quality, UV and pollen lines in both parts", () => {
  const e = daily(AIR);
  const day = slotText(e, "Day (12pm)");
  assert(day.includes("Air quality: 32 · Fair · PM2.5 8.4 µg/m³"), day);
  assert(day.includes("UV: 3 · Moderate"), day);
  assert(day.includes("Pollen: High (Birch)"), day);
  for (const v of ["32 · Fair · PM2.5 8.4 µg/m³", "3 · Moderate", "High (Birch)"]) assert(e.html.includes(">" + v + "<"), v);
  const order = ["Conditions:", "Air quality:", "UV:", "Pollen:"].map(k => day.indexOf(k));
  assertEquals([...order].sort((a, b) => a - b), order, "after Conditions, in this order");
});

Deno.test("0018 check 2: no UV at night; pollen only when some type rounds to 1", () => {
  const night = slotText(daily(AIR), "Night (12am)");
  assert(night.includes("Air quality: 85 · Very poor · PM2.5 5.0 µg/m³"), night);
  assert(!night.includes("UV:"), "the night row has UV 5");
  assert(!night.includes("Pollen:"), "all 0");
  const nulls = { alder_pollen: null, birch_pollen: null, grass_pollen: null };
  assert(!slotText(daily([airRow("day", nulls)]), "Day (12pm)").includes("Pollen:"), "all null");
  assert(!slotText(daily([airRow("day", { ...nulls, birch_pollen: 0.4 })]), "Day (12pm)").includes("Pollen:"), "0.4");
  const two = daily([airRow("day", { alder_pollen: 20, birch_pollen: 30, grass_pollen: 0 })]);
  assert(two.text.includes("Pollen: Moderate (Alder, Birch)"));
  assertEquals(pollenText(airRow("day", { alder_pollen: 0.4, birch_pollen: 0, grass_pollen: null })), null);
  const old = { city_id: 1, local_date: "2026-10-28", slot: "day", european_aqi: 32, pm2_5_ugm3: 8 } as AirRow;
  const e = daily([old]);
  assert(e.text.includes("Air quality: 32 · Fair · PM2.5 8.0 µg/m³") && !e.text.includes("UV:") && !e.text.includes("Pollen:"),
    "a row from before 0008 has air quality only");
});

Deno.test("0018 check 3: missing AQI or PM2.5, no air row, UV 0", () => {
  assert(daily([airRow("day", { european_aqi: null, pm2_5_ugm3: 8 })]).text.includes("Air quality: PM2.5 8.0 µg/m³"));
  assert(daily([airRow("day", { pm2_5_ugm3: null })]).text.includes("Air quality: 32 · Fair\n"));
  assert(!daily([airRow("day", { european_aqi: null, pm2_5_ugm3: null })]).text.includes("Air quality:"), "both null");
  assert(!daily(AIR, [AB]).text.includes("Air quality:"), "city 2's row is all null");
  assert(!daily([]).text.includes("Air quality:"), "no air row");
  assert(daily([airRow("day", { uv_index: 0 })]).text.includes("UV: 0 · Low"));
  for (const bad of [-1, Infinity, NaN, "x"]) {
    assert(!daily([airRow("day", { european_aqi: bad as number, pm2_5_ugm3: null })]).text.includes("Air quality:"), String(bad));
  }
});

// Lisbon's Day slot on 28 Oct at t °C, and optionally on 27 Oct at before °C, from both sources.
const tempRows = (t: number, before?: number): ReadingRow[] => {
  const r = (d: string, temp: number, src: string): ReadingRow => ({ city_id: 1, source: src, slot: "day", local_date: d,
    fetched_at: d + "T12:05:10Z", temperature_c: temp, feels_like_c: null, humidity_pct: 50, wind_speed_ms: 3,
    precipitation_mm: 0, weather_code: "0" });
  const out = [r("2026-10-28", t, "open-meteo"), r("2026-10-28", t, "met-norway")];
  if (before !== undefined) out.push(r("2026-10-27", before, "open-meteo"), r("2026-10-27", before, "met-norway"));
  return out;
};

Deno.test("0018 check 4: temperature change from the same slot the day before", () => {
  assert(daily([], [LISBON], tempRows(14.2, 11.0)).text.includes("Temperature: 14.2 °C (+3° vs. 27 Oct)"));
  assert(daily([], [LISBON], tempRows(14.2, 11.0), "F").text.includes("Temperature: 57.6 °F (+6° vs. 27 Oct)"));
  assert(daily([], [LISBON], tempRows(14.2, 14.6)).text.includes("Temperature: 14.2 °C (0° vs. 27 Oct)"));
  assert(daily([], [LISBON], tempRows(11.0, 13.2)).text.includes("(-2° vs. 27 Oct)"));
  assert(daily([], [LISBON], tempRows(14.2)).text.includes("Temperature: 14.2 °C\n"), "no earlier slot: no suffix");
  const e = daily([], [LISBON], tempRows(14.2, 11.0));
  assert(e.html.includes(">14.2 °C (+3° vs. 27 Oct)<"));
  assert(!e.text.includes("27 Oct, "), "the earlier slot is not shown itself");
});

Deno.test("0018 check 5: a View history link for every city, escaped in HTML", () => {
  const url = (id: number) => "https://treefinderer.github.io/weather/#history/" + id + "/30d/avg";
  const d = daily(AIR, [LISBON, AB]);
  for (const id of [1, 2]) {
    assert(d.text.includes("View history: " + url(id)));
    assert(d.html.includes('href="' + url(id) + '">View history</a>'));
  }
  const none = buildDaily("2026-10-31", [LISBON], ROWS, "C", at("2026-10-31T07:20:00Z"), LINKS, AIR)!;
  assert(none.text.includes("No readings in the last day.\nView history: " + url(1)));
  const w = buildWeekly("2026-10-28", [LISBON, AB], ROWS, "C", LINKS, AIR)!;
  for (const id of [1, 2]) assert(w.text.includes("View history: " + url(id)));
  const odd = { appUrl: "https://example.com/w/?a=1&b=<2>#old", unsubscribeUrl: "https://example.com/u" };
  const o = buildDaily("2026-10-28", [LISBON], ROWS, "C", NOW, odd, AIR)!;
  assert(o.text.includes("View history: https://example.com/w/?a=1&b=<2>#history/1/30d/avg"), "the #... is replaced");
  assert(o.html.includes('href="https://example.com/w/?a=1&amp;b=&lt;2&gt;#history/1/30d/avg"'));
});

Deno.test("0018 check 6: weekly air quality peak and highest Day UV", () => {
  const w = buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, AIR)!;
  assert(w.text.includes("Air quality peak: 64 · Poor (23 Oct, Night (12am))"), "95 on 20 Oct is outside; 23 Oct beats 22 Oct");
  assert(w.text.includes("Highest UV: 6 · High (25 Oct)"), "Night UV 9 on 26 Oct is ignored; 25 Oct beats 22 Oct");
  assert(w.html.includes(">64 · Poor (23 Oct, Night (12am))<") && w.html.includes(">6 · High (25 Oct)<"));
  const same = [airRow("night", { local_date: "2026-10-24", european_aqi: 40 }), airRow("day", { local_date: "2026-10-24", european_aqi: 39.6 })];
  assert(buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, same)!.text.includes("Air quality peak: 40 · Fair (24 Oct, Day (12pm))"),
    "on the same date Day wins");
  const nightOnly = buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, [airRow("night", { local_date: "2026-10-24" })])!;
  assert(nightOnly.text.includes("Air quality peak:") && !nightOnly.text.includes("Highest UV:"), "a row with no value is left out");
  const empty = buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, [airRow("day", { local_date: "2026-10-24", european_aqi: null, uv_index: null })])!;
  assert(!empty.text.includes("peak") && !empty.html.includes("Highest UV"), "both left out: no table");
});

Deno.test("0018 check 7: no air rows give the 0004 emails and subjects", () => {
  const banned = /Air quality|UV:|Pollen:|peak|Highest UV/;
  for (const air of [undefined, []]) {
    const d = buildDaily("2026-10-28", [LISBON, AB], ROWS, "C", NOW, LINKS, air)!;
    const w = buildWeekly("2026-10-29", [LISBON, AB], ROWS, "C", LINKS, air)!;
    assertEquals(d.subject, "Weather: daily digest, 28 Oct");
    assertEquals(buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, air)!.subject, "Weather: week of 21–27 Oct");
    assert(!banned.test(d.text) && !banned.test(d.html) && !banned.test(w.text) && !banned.test(w.html));
  }
  assertEquals(daily(AIR).subject, "Weather: daily digest, 28 Oct");
  assertEquals(buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, AIR)!.subject, "Weather: week of 21–27 Oct");
});

Deno.test("0018 check 8: every case in fixtures/bands.json", () => {
  assert(BANDS.length >= 30);
  for (const c of BANDS) {
    const got = c.kind === "aqi" ? aqiBand(c.value) : c.kind === "uv" ? uvBand(c.value) : pollenBand(c.type || "", c.value);
    assertEquals(got, c.label, JSON.stringify(c));
  }
});

Deno.test("0018 check 9: the text and HTML parts stay in step", () => {
  assertParts(daily(AIR, [LISBON, AB]));
  assertParts(daily([airRow("day", { alder_pollen: 20, birch_pollen: 30 })], [LISBON], tempRows(14.2, 11.0), "F"));
  assertParts(buildDaily("2026-10-31", [LISBON], ROWS, "C", at("2026-10-31T07:20:00Z"), LINKS, AIR)!);
  assertParts(buildWeekly("2026-10-28", [LISBON, AB], ROWS, "C", LINKS, AIR)!);
  assert(!/<img/i.test(daily(AIR).html + buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, AIR)!.html), "no images");
});

Deno.test("0018 check 10: loadAir falls back and never throws", async () => {
  const quiet = () => {};
  const asked: string[] = [];
  const ok = (cols: string) => { asked.push(cols); return Promise.resolve({ data: AIR as unknown[], error: null }); };
  assertEquals(await loadAir(ok, quiet), AIR);
  assertEquals(asked.length, 1);
  assert(asked[0].includes("uv_index, alder_pollen, birch_pollen, grass_pollen"));

  for (const error of [{ code: "42703", message: "column air_quality.uv_index does not exist" }, { code: "PGRST204" },
    { message: "column x.birch_pollen does not exist" }]) {
    const cols: string[] = [];
    const old: AirRow[] = [{ city_id: 1, local_date: "2026-10-28", slot: "day", european_aqi: 32, pm2_5_ugm3: 8 }];
    const rows = await loadAir(c => {
      cols.push(c);
      return Promise.resolve(/uv_index/.test(c) ? { data: null, error } : { data: old as unknown[], error: null });
    }, quiet);
    assertEquals(rows, old);
    assertEquals(cols.length, 2);
    assert(!/uv_index|pollen/.test(cols[1]), "the retry asks for the 0015 columns only");
  }

  const lines: string[] = [];
  const log = (l: string) => lines.push(l);
  for (const error of [{ code: "42P01" }, { code: "PGRST205", message: "Could not find the table" }, { code: "42501" }, { message: "timeout" }]) {
    assertEquals(await loadAir(() => Promise.resolve({ data: null, error }), log), []);
  }
  assertEquals(await loadAir(() => Promise.reject(new Error("AbortError")), log), []);
  assertEquals(await loadAir(() => { throw new TypeError("boom"); }, log), []);
  assertEquals(await loadAir(c => Promise.resolve(/uv_index/.test(c) ? { data: null, error: { code: "42703" } } :
    { data: null, error: { code: "42P01" } }), log), [], "the retry fails too");
  assertEquals(lines.length, 7, "one line per failed load");
  assert(lines.every(l => !/@/.test(l)), "no addresses in the log");
});

// Added by QA (unrun: no Deno here). Check 6 edges: the week is D-7 to D-1, so D itself is out and D-7 is in.
Deno.test("0018 check 6 (QA): weekly window edges", () => {
  const wk = (air: AirRow[]) => buildWeekly("2026-10-28", [LISBON], ROWS, "C", LINKS, air)!.text;
  const hi = { european_aqi: 150, uv_index: 11 };
  assert(!wk([airRow("day", { local_date: "2026-10-28", ...hi })]).includes("Air quality peak"), "the send date is outside");
  assert(wk([airRow("day", { local_date: "2026-10-21", ...hi })]).includes("Air quality peak: 150 · Extremely poor (21 Oct, Day (12pm))"), "D-7 is inside");
  assert(wk([airRow("day", { local_date: "2026-10-20", ...hi })]) .includes("Highest UV") === false, "D-8 is outside");
});
