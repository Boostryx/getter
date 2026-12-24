// Getter supporters feed: a Cloudflare Worker between Gumroad and the app.
//
// POST /ping?key=...        Gumroad "Ping" for each sale. The sale is re-read from
//                           Gumroad's API before anything is stored, so a forged ping
//                           cannot add a name.
// GET  /supporters.json     Public feed read by the app and the README action.
// POST /admin/remove?id=... Hide one entry (header: Authorization: Bearer <ADMIN_KEY>).
// Cron                      Re-checks stored sales and drops refunded ones.
//
// Stored per supporter: a random public id, the name they chose to show (or none),
// the day, and the Gumroad sale id (kept private, only for refund checks).
// Never stored: email, amount, country, or anything else from the sale.

export const RECENT_LIMIT = 5;
export const WALL_LIMIT = 1000;
export const NAME_MAX = 30;
const STATE_KEY = "state";
const RECHECK_DAYS = 60;

const DEFAULT_SHOW_FIELD = "Show my name in Getter's supporters list";
const DEFAULT_NAME_FIELD = "Name to show";

// Small built-in filter; add more whole words with the BLOCKED_WORDS variable (comma separated).
// Blocked anywhere in the name: these don't occur inside ordinary names.
const BLOCKED_PARTS = ["fuck", "cunt", "nigg", "porn", "whore", "onlyfans"];
// Blocked only as whole words, so names like Nazia, Hancock or Draper stay.
const BLOCKED_WORDS = [
  "shit", "bitch", "dick", "cock", "pussy", "slut", "fag", "faggot", "retard", "rape",
  "nazi", "hitler", "kys", "casino", "crypto", "airdrop",
];

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    try {
      if (url.pathname === "/supporters.json" && (request.method === "GET" || request.method === "HEAD")) {
        return feedResponse(await loadState(env));
      }
      if (url.pathname === "/ping" && request.method === "POST") {
        return await handlePing(request, url, env);
      }
      if (url.pathname === "/admin/remove" && request.method === "POST") {
        return await handleRemove(request, url, env);
      }
      if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders() });
      return text(404, "Not found");
    } catch (e) {
      console.error("worker error", e && e.message);
      return text(500, "Error");
    }
  },

  async scheduled(_event, env, ctx) {
    ctx.waitUntil(recheckRefunds(env));
  },
};

// ---------- Gumroad ping ----------

async function handlePing(request, url, env) {
  if (!env.PING_KEY || !safeEqual(url.searchParams.get("key") || "", env.PING_KEY)) {
    return text(403, "Forbidden");
  }
  const form = await request.formData().catch(() => null);
  const saleId = form && String(form.get("sale_id") || "").trim();
  if (!saleId || saleId.length > 100) return ignored("no sale_id in ping");
  if (env.SELLER_ID && String(form.get("seller_id") || "") !== env.SELLER_ID) {
    return ignored("seller_id in ping doesn't match SELLER_ID");
  }

  const state = await loadState(env);
  if (state.recent.some((e) => e.sale === saleId) || state.wall.some((e) => e.sale === saleId)) {
    return text(200, "ok: already listed");
  }

  // Trust only what Gumroad's API says about this sale.
  const sale = await fetchSale(env, saleId);
  if (sale === undefined) {
    console.log("ping: Gumroad API unavailable, asking Gumroad to retry");
    return text(503, "Gumroad unavailable, retry later"); // temporary failure
  }
  const verdict = judgeSale(sale, env);
  if (!verdict.ok) return ignored(verdict.reason, sale);

  const entry = {
    id: randomId(),
    sale: saleId,
    name: verdict.name,
    day: dayOf(sale.created_at),
  };
  addEntry(state, entry);
  await saveState(env, state);
  console.log(`ping: listed (${entry.name ? "with a name" : "anonymous"})`);
  return text(200, "ok");
}

/** Says in the Worker log why a sale wasn't listed; field labels and product ids only, never buyer data. */
function ignored(reason, sale) {
  const details = sale ? ` | product: ${JSON.stringify(productIds(sale))} | checkout fields: ${JSON.stringify(fieldLabels(sale))}` : "";
  console.log(`ping ignored: ${reason}${details}`);
  return text(200, "ignored: " + reason);
}

function productIds(sale) {
  return [sale.product_id, sale.product_permalink, sale.short_product_id, sale.permalink]
    .filter(Boolean).map(String);
}

function fieldLabels(sale) {
  const f = sale && sale.custom_fields;
  if (Array.isArray(f)) return f.map((x) => x && (x.name ?? x.label ?? x.key)).filter(Boolean);
  return f && typeof f === "object" ? Object.keys(f) : [];
}

/** Decides whether a sale (from Gumroad's API) is listed, and under what name. */
export function judgeSale(sale, env) {
  if (!sale) return { ok: false, reason: "Gumroad's API doesn't know this sale (fake ping, or a sale the token can't see)" };
  if (env.SELLER_ID && sale.seller_id && String(sale.seller_id) !== env.SELLER_ID) {
    return { ok: false, reason: "sale belongs to another seller" };
  }
  const products = String(env.PRODUCT_IDS || "")
    .split(",").map((s) => s.trim()).filter(Boolean);
  if (products.length) {
    // Gumroad may give the permalink as a full link (https://you.gumroad.com/l/getter): compare its last part too.
    const ids = productIds(sale).flatMap((id) => [id, id.replace(/[?#].*$/, "").replace(/\/+$/, "").split("/").pop()]);
    if (!ids.some((id) => products.includes(id))) return { ok: false, reason: "product not in PRODUCT_IDS" };
  }
  if (isTrue(sale.refunded) || isTrue(sale.partially_refunded) || isTrue(sale.chargedback) || isTrue(sale.disputed)) {
    return { ok: false, reason: "sale was refunded or disputed" };
  }
  if (isTrue(sale.is_test_purchase ?? sale.test) && !isTrue(env.ALLOW_TEST)) {
    return { ok: false, reason: "test purchase (set ALLOW_TEST to \"true\" to accept)" };
  }
  // SHOW_FIELD set to "" means there is no checkbox: typing a name in the name field is the consent.
  const nameOnly = env.SHOW_FIELD !== undefined && String(env.SHOW_FIELD).trim() === "";
  const show = nameOnly || isTrue(readField(sale, env.SHOW_FIELD || DEFAULT_SHOW_FIELD));
  const name = show ? cleanName(readField(sale, env.NAME_FIELD || DEFAULT_NAME_FIELD), env) : null;
  return { ok: true, name };
}

/** Reads a checkout field by its label; Gumroad sends custom fields as an object or a list. */
export function readField(sale, label) {
  const want = norm(label);
  if (!want) return undefined;
  const fields = sale && sale.custom_fields;
  const pairs = [];
  if (Array.isArray(fields)) {
    for (const f of fields) if (f && typeof f === "object") pairs.push([f.name ?? f.label ?? f.key, f.value]);
  } else if (fields && typeof fields === "object") {
    for (const [k, v] of Object.entries(fields)) pairs.push([k, v]);
  }
  for (const [k, v] of pairs) if (norm(k) === want) return v;
  // Labels can get trimmed or reworded slightly on Gumroad's side; accept a clear prefix match.
  for (const [k, v] of pairs) {
    const key = norm(k);
    if (key.length >= 6 && (key.startsWith(want) || want.startsWith(key))) return v;
  }
  return undefined;
}

/** Makes a buyer-chosen name safe to show, or returns null to show "Anonymous supporter". */
export function cleanName(raw, env = {}) {
  if (typeof raw !== "string") return null;
  let s = raw.normalize("NFKC");
  s = s.replace(/\p{C}/gu, ""); // control, format (incl. bidi overrides), private-use, unassigned
  s = s.replace(/\S+@\S+/g, ""); // emails
  s = s.replace(/(https?:\/\/|www\.)\S*/gi, ""); // links
  s = s.replace(/\b[\w-]+\.(com|net|org|io|xyz|ru|in|me|gg|ly|co|app|dev|site|link|shop|top|tk)\b\S*/gi, "");
  s = s.replace(/[<>{}\[\]\\`|*_#~@^=$%]/g, "");
  s = s.replace(/\s+/g, " ").trim();
  const chars = Array.from(s);
  if (chars.length > NAME_MAX) s = chars.slice(0, NAME_MAX).join("").trim();
  if (!/[\p{L}\p{N}]/u.test(s)) return null;
  const extra = String(env.BLOCKED_WORDS || "").split(",").map((w) => unleet(w.trim())).filter(Boolean);
  const words = s.split(/[^\p{L}\p{N}]+/u).map(unleet).filter(Boolean);
  const squashed = words.join("");
  if (BLOCKED_PARTS.some((w) => squashed.includes(w))) return null;
  if (words.some((w) => BLOCKED_WORDS.includes(w) || extra.includes(w))) return null;
  return s;
}

function unleet(w) {
  return w.toLowerCase().normalize("NFKD").replace(/\p{M}/gu, "")
    .replace(/0/g, "o").replace(/1/g, "i").replace(/3/g, "e").replace(/4/g, "a").replace(/5/g, "s").replace(/7/g, "t");
}

// ---------- feed ----------

export function publicFeed(state) {
  return {
    updated: state.updated || null,
    recent: state.recent.slice(0, RECENT_LIMIT).map((e) => ({ id: e.id, name: e.name || null, day: e.day })),
    wall: state.wall.filter((e) => e.name).map((e) => e.name),
  };
}

function feedResponse(state) {
  return new Response(JSON.stringify(publicFeed(state)), {
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "public, max-age=300",
      ...corsHeaders(),
    },
  });
}

export function addEntry(state, entry) {
  state.recent = [entry, ...state.recent].slice(0, RECENT_LIMIT);
  if (entry.name) state.wall = [entry, ...state.wall].slice(0, WALL_LIMIT);
  state.updated = new Date().toISOString();
}

export function removeWhere(state, pred) {
  const before = state.recent.length + state.wall.length;
  state.recent = state.recent.filter((e) => !pred(e));
  state.wall = state.wall.filter((e) => !pred(e));
  const changed = state.recent.length + state.wall.length !== before;
  if (changed) state.updated = new Date().toISOString();
  return changed;
}

// ---------- admin ----------

async function handleRemove(request, url, env) {
  const auth = request.headers.get("authorization") || "";
  if (!env.ADMIN_KEY || !safeEqual(auth.replace(/^Bearer\s+/i, ""), env.ADMIN_KEY)) {
    return text(403, "Forbidden");
  }
  const id = url.searchParams.get("id") || "";
  const state = await loadState(env);
  if (!removeWhere(state, (e) => e.id === id)) return text(404, "No entry with that id");
  await saveState(env, state);
  return text(200, "Removed");
}

// ---------- refunds ----------

async function recheckRefunds(env) {
  const state = await loadState(env);
  const cutoff = Date.now() - RECHECK_DAYS * 86400000;
  const sales = new Set();
  for (const e of [...state.recent, ...state.wall]) {
    if (state.recent.includes(e) || Date.parse(e.day) >= cutoff) sales.add(e.sale);
  }
  const refunded = new Set();
  for (const saleId of sales) {
    const sale = await fetchSale(env, saleId);
    if (sale === undefined) continue; // Gumroad down: try again next run
    if (!judgeSale(sale, { ...env, ALLOW_TEST: "true", SHOW_FIELD: "-", NAME_FIELD: "-" }).ok) refunded.add(saleId);
  }
  if (refunded.size && removeWhere(state, (e) => refunded.has(e.sale))) await saveState(env, state);
}

// ---------- helpers ----------

/** The sale from Gumroad's API; null when Gumroad says it doesn't exist, undefined on a temporary failure. */
async function fetchSale(env, saleId) {
  if (!env.GUMROAD_ACCESS_TOKEN) return undefined;
  const api = `https://api.gumroad.com/v2/sales/${encodeURIComponent(saleId)}?access_token=${encodeURIComponent(env.GUMROAD_ACCESS_TOKEN)}`;
  let res;
  try {
    res = await fetch(api, { headers: { accept: "application/json" } });
  } catch {
    return undefined;
  }
  if (res.status === 404) return null;
  if (!res.ok) {
    console.log(`Gumroad API answered HTTP ${res.status}` + (res.status === 401 || res.status === 403 ? " (check GUMROAD_ACCESS_TOKEN)" : ""));
    return undefined;
  }
  const body = await res.json().catch(() => null);
  if (!body) return undefined;
  return body.success && body.sale ? body.sale : null;
}

export async function loadState(env) {
  const raw = await env.SUPPORTERS.get(STATE_KEY);
  try {
    const s = raw ? JSON.parse(raw) : {};
    return { updated: s.updated || null, recent: s.recent || [], wall: s.wall || [] };
  } catch {
    return { updated: null, recent: [], wall: [] };
  }
}

async function saveState(env, state) {
  await env.SUPPORTERS.put(STATE_KEY, JSON.stringify(state));
}

function dayOf(ts) {
  const t = ts ? Date.parse(ts) : NaN;
  return new Date(Number.isNaN(t) ? Date.now() : t).toISOString().slice(0, 10);
}

function isTrue(v) {
  if (v === true) return true;
  if (typeof v === "number") return v === 1;
  if (typeof v !== "string") return false;
  return ["true", "on", "yes", "1", "checked"].includes(v.trim().toLowerCase());
}

function norm(s) {
  return typeof s === "string" ? s.normalize("NFKC").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, " ").trim() : "";
}

function randomId() {
  const b = new Uint8Array(6);
  crypto.getRandomValues(b);
  return Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("");
}

function safeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function corsHeaders() {
  return { "access-control-allow-origin": "*", "access-control-allow-methods": "GET, HEAD, OPTIONS" };
}

function text(status, body) {
  return new Response(body, { status, headers: { "content-type": "text/plain; charset=utf-8" } });
}
