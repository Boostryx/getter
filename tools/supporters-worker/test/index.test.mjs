import { test, beforeEach } from "node:test";
import assert from "node:assert/strict";
import worker, { cleanName, judgeSale, readField, publicFeed, addEntry, RECENT_LIMIT } from "../src/index.js";

const SHOW = "Show my name in Getter's supporters list";
const NAME = "Name to show";

function kv() {
  const m = new Map();
  return { get: async (k) => m.get(k) ?? null, put: async (k, v) => void m.set(k, v), _m: m };
}

let env;
let sales;
let apiCalls;

beforeEach(() => {
  sales = {};
  apiCalls = 0;
  env = {
    SUPPORTERS: kv(),
    PING_KEY: "k".repeat(32),
    ADMIN_KEY: "a".repeat(32),
    GUMROAD_ACCESS_TOKEN: "token",
    SELLER_ID: "seller1",
    PRODUCT_IDS: "getter",
  };
  globalThis.fetch = async (url) => {
    apiCalls++;
    const id = decodeURIComponent(String(url).split("/sales/")[1].split("?")[0]);
    if (sales[id] === "down") return new Response("bad gateway", { status: 502 });
    if (!sales[id]) return new Response(JSON.stringify({ success: false }), { status: 404 });
    return new Response(JSON.stringify({ success: true, sale: sales[id] }));
  };
});

function sale(id, fields = {}, extra = {}) {
  sales[id] = {
    id, seller_id: "seller1", product_permalink: "getter", product_id: "pid",
    created_at: "2026-12-09T10:00:00Z", price: 500, email: "buyer@example.com",
    custom_fields: fields, refunded: false, ...extra,
  };
}

async function ping(id, key = env.PING_KEY, seller = "seller1") {
  const body = new URLSearchParams({ sale_id: id, seller_id: seller, price: "500", email: "buyer@example.com" });
  return worker.fetch(new Request(`https://w.dev/ping?key=${key}`, { method: "POST", body }), env);
}

async function feed() {
  const res = await worker.fetch(new Request("https://w.dev/supporters.json"), env);
  assert.equal(res.status, 200);
  return res.json();
}

test("a ticked name is listed, without amount or email", async () => {
  sale("s1", { [SHOW]: true, [NAME]: "Aarav" });
  assert.equal((await ping("s1")).status, 200);
  const f = await feed();
  assert.equal(f.recent.length, 1);
  assert.equal(f.recent[0].name, "Aarav");
  assert.equal(f.recent[0].day, "2026-12-09");
  assert.deepEqual(f.wall, ["Aarav"]);
  const raw = JSON.stringify(f) + env.SUPPORTERS._m.get("state");
  assert.ok(!raw.includes("500") && !raw.includes("buyer@"), "no amount or email stored");
  assert.ok(!JSON.stringify(f).includes("s1"), "sale id stays private");
});

test("unticked box or empty name shows as anonymous", async () => {
  sale("s1", { [SHOW]: false, [NAME]: "Hidden Person" });
  sale("s2", { [SHOW]: "on", [NAME]: "   " });
  sale("s3", {});
  await ping("s1"); await ping("s2"); await ping("s3");
  const f = await feed();
  assert.deepEqual(f.recent.map((e) => e.name), [null, null, null]);
  assert.deepEqual(f.wall, []);
});

test("wrong key, other seller, forged or refunded sales are ignored", async () => {
  sale("s1", { [SHOW]: true, [NAME]: "Mallory" }, { refunded: true });
  sale("s2", { [SHOW]: true, [NAME]: "Other" }, { product_permalink: "other", product_id: "x" });
  assert.equal((await ping("s1", "wrong")).status, 403);
  await ping("s1");
  await ping("s2");
  await ping("nope"); // not a real sale: Gumroad's API says no
  await ping("s1", env.PING_KEY, "seller2");
  assert.deepEqual((await feed()).recent, []);
});

test("Gumroad being down asks for a retry and stores nothing", async () => {
  sales.s1 = "down";
  assert.equal((await ping("s1")).status, 503);
  assert.deepEqual((await feed()).recent, []);
});

test("test purchases count only when allowed", async () => {
  sale("t1", { [SHOW]: true, [NAME]: "Tester" }, { is_test_purchase: true });
  await ping("t1");
  assert.equal((await feed()).recent.length, 0);
  env.ALLOW_TEST = "true";
  await ping("t1");
  assert.equal((await feed()).recent.length, 1);
});

test("the same sale is listed once", async () => {
  sale("s1", { [SHOW]: true, [NAME]: "Aarav" });
  await ping("s1"); await ping("s1");
  assert.equal((await feed()).recent.length, 1);
});

test("only the latest five are recent, newest first", async () => {
  for (let i = 1; i <= 7; i++) {
    sale("s" + i, { [SHOW]: true, [NAME]: "Name " + i });
    await ping("s" + i);
  }
  const f = await feed();
  assert.equal(f.recent.length, RECENT_LIMIT);
  assert.deepEqual(f.recent.map((e) => e.name), ["Name 7", "Name 6", "Name 5", "Name 4", "Name 3"]);
  assert.equal(f.wall.length, 7);
});

test("admin can hide an entry; others can't", async () => {
  sale("s1", { [SHOW]: true, [NAME]: "Oops" });
  await ping("s1");
  const id = (await feed()).recent[0].id;
  const bad = await worker.fetch(new Request(`https://w.dev/admin/remove?id=${id}`, { method: "POST", headers: { authorization: "Bearer nope" } }), env);
  assert.equal(bad.status, 403);
  const ok = await worker.fetch(new Request(`https://w.dev/admin/remove?id=${id}`, { method: "POST", headers: { authorization: "Bearer " + env.ADMIN_KEY } }), env);
  assert.equal(ok.status, 200);
  const f = await feed();
  assert.deepEqual(f.recent, []);
  assert.deepEqual(f.wall, []);
});

test("refunds found by the daily check are removed", async () => {
  sale("s1", { [SHOW]: true, [NAME]: "Keep" }, { created_at: new Date().toISOString() });
  sale("s2", { [SHOW]: true, [NAME]: "Refund" }, { created_at: new Date().toISOString() });
  await ping("s1"); await ping("s2");
  sales.s2.refunded = true;
  let job;
  await worker.scheduled({}, env, { waitUntil: (p) => (job = p) });
  await job;
  assert.deepEqual((await feed()).recent.map((e) => e.name), ["Keep"]);
});

test("names are cleaned", () => {
  assert.equal(cleanName("  Priya   Sharma "), "Priya Sharma");
  assert.equal(cleanName("visit https://spam.example now"), "visit now");
  assert.equal(cleanName("me@mail.com"), null);
  assert.equal(cleanName("buy at cheap.xyz"), "buy at");
  assert.equal(cleanName("Ab‮cd"), "Abcd", "bidi override removed");
  assert.equal(cleanName("<script>"), "script");
  assert.equal(cleanName("!!!"), null);
  assert.equal(cleanName("x".repeat(80)).length, 30);
  assert.equal(cleanName("田中 太郎"), "田中 太郎");
  assert.equal(cleanName(42), null);
});

test("rude names are refused but real names that contain the letters stay", () => {
  for (const bad of ["fuck you", "F.U.C.K", "sh1t head", "Nazi", "crypto king"]) assert.equal(cleanName(bad), null, bad);
  for (const ok of ["Nazia", "Hancock", "Draper", "Dickson", "Ashitaka"]) assert.equal(cleanName(ok), ok, ok);
  assert.equal(cleanName("Spammy", { BLOCKED_WORDS: "spammy" }), null);
});

test("checkout fields are found as an object or a list, with small label changes", () => {
  assert.equal(readField({ custom_fields: { [SHOW]: "true" } }, SHOW), "true");
  assert.equal(readField({ custom_fields: [{ name: NAME, value: "Lin" }] }, NAME), "Lin");
  assert.equal(readField({ custom_fields: { "name to show:": "Lin" } }, NAME), "Lin");
  assert.equal(readField({ custom_fields: { Other: "x" } }, NAME), undefined);
  assert.equal(readField({}, NAME), undefined);
});

test("judgeSale accepts product id or permalink", () => {
  assert.ok(judgeSale({ product_id: "abc" }, { PRODUCT_IDS: "abc" }).ok);
  assert.ok(judgeSale({ product_permalink: "getter" }, { PRODUCT_IDS: "zzz, getter" }).ok);
  assert.ok(!judgeSale({ product_permalink: "other" }, { PRODUCT_IDS: "getter" }).ok);
  assert.ok(!judgeSale({ chargedback: true }, {}).ok);
});

test("feed shape", () => {
  const s = { updated: null, recent: [], wall: [] };
  addEntry(s, { id: "1", sale: "x", name: null, day: "2026-12-01" });
  assert.deepEqual(publicFeed(s).recent, [{ id: "1", name: null, day: "2026-12-01" }]);
  assert.deepEqual(publicFeed(s).wall, []);
});

test("a permalink given as a full link still matches PRODUCT_IDS", () => {
  assert.ok(judgeSale({ product_permalink: "https://boostryx.gumroad.com/l/getter" }, { PRODUCT_IDS: "getter" }).ok);
  assert.ok(judgeSale({ product_permalink: "https://boostryx.gumroad.com/l/getter/?x=1" }, { PRODUCT_IDS: "getter" }).ok);
  assert.ok(!judgeSale({ product_permalink: "https://boostryx.gumroad.com/l/other" }, { PRODUCT_IDS: "getter" }).ok);
});

test("with SHOW_FIELD empty, a typed name is the consent", () => {
  const env = { SHOW_FIELD: "", NAME_FIELD: "Name to show in Supporters List" };
  assert.equal(judgeSale({ custom_fields: { "Name to show in Supporters List": "Aarav" } }, env).name, "Aarav");
  assert.equal(judgeSale({ custom_fields: {} }, env).name, null);
  assert.ok(judgeSale({ custom_fields: {} }, env).ok, "no name still lists as anonymous");
  // Without that setting, the checkbox is still required.
  assert.equal(judgeSale({ custom_fields: { "Name to show": "Aarav" } }, {}).name, null);
});
