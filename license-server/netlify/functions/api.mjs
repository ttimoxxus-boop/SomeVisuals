import crypto from "node:crypto";
import { getStore } from "@netlify/blobs";

export const config = { path: "/api/*" };

const STORE_NAME = "sv-licenses";
const KEY_PREFIX = "lic_";
const TOKEN_TTL_SECONDS = 72 * 3600;
const SESSION_TTL_SECONDS = 12 * 3600;
const DAY_MS = 24 * 3600 * 1000;
const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford base32, no I L O U
const KEY_LEN = 20;

const store = getStore({ name: STORE_NAME, consistency: "strong" });

/* ---------------- helpers ---------------- */

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "access-control-allow-origin": "*",
      "access-control-allow-headers": "content-type, authorization",
      "access-control-allow-methods": "GET, POST, DELETE, OPTIONS",
    },
  });

const ok = (body) => json(200, { ok: true, ...body });
const fail = (status, error, message) => json(status, { ok: false, error, message });

const sha256 = (value) => crypto.createHash("sha256").update(String(value)).digest();
const sha256hex = (value) => sha256(value).toString("hex");

function clientIp(req) {
  return (
    req.headers.get("x-nf-client-connection-ip") ||
    (req.headers.get("x-forwarded-for") || "").split(",")[0].trim() ||
    "unknown"
  );
}

async function readBody(req) {
  try {
    const text = await req.text();
    if (!text) return {};
    const data = JSON.parse(text);
    return data && typeof data === "object" ? data : {};
  } catch {
    return {};
  }
}

/* ---------------- license keys ---------------- */

// Accepts "SV-XXXXX-XXXXX-XXXXX-XXXXX", digits/letters without dashes, and
// common typos (O->0, I/L->1). Returns the 20-char body or null.
function normalizeKey(input) {
  let s = String(input || "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "")
    .replace(/O/g, "0")
    .replace(/[IL]/g, "1")
    .replace(/U/g, "V");
  if (s.length === KEY_LEN + 2 && s.startsWith("SV")) s = s.slice(2);
  if (s.length !== KEY_LEN) return null;
  for (const ch of s) if (!ALPHABET.includes(ch)) return null;
  return s;
}

const formatKey = (body) => "SV-" + body.match(/.{5}/g).join("-");
const maskKey = (key) => {
  const parts = String(key || "").split("-");
  if (parts.length !== 5) return "SV-•••••";
  return `${parts[0]}-${parts[1]}-•••••-•••••-${parts[4]}`;
};
const keyId = (body) => sha256hex("sv-license-v1:" + body).slice(0, 24);

function randomBody() {
  const bytes = crypto.randomBytes(KEY_LEN);
  let out = "";
  for (const b of bytes) out += ALPHABET[b % ALPHABET.length];
  return out;
}

/* ---------------- tokens ---------------- */

function loadPrivateKey() {
  const raw = process.env.LICENSE_PRIVATE_KEY || "";
  if (!raw) throw new Error("LICENSE_PRIVATE_KEY is not configured");
  const pem = raw.includes("BEGIN")
    ? raw
    : Buffer.from(raw, "base64").toString("utf8");
  return crypto.createPrivateKey(pem);
}

function verifyToken(token) {
  const parts = String(token || "").split(".");
  if (parts.length !== 2) return null;
  try {
    const pem = loadPrivateKey();
    const pub = crypto.createPublicKey(pem);
    const good = crypto.verify(
      null,
      Buffer.from(parts[0], "ascii"),
      pub,
      Buffer.from(parts[1], "base64url")
    );
    if (!good) return null;
    const payload = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
    if (!payload || payload.v !== 1) return null;
    if (typeof payload.id !== "string" || typeof payload.hwid !== "string") return null;
    return payload;
  } catch {
    return null;
  }
}

function issueAccess(rec, hwid) {
  const nowSec = Math.floor(Date.now() / 1000);
  const expSec = rec.expiresAt ? Math.floor(new Date(rec.expiresAt).getTime() / 1000) : null;
  const tokExp = expSec == null ? nowSec + TOKEN_TTL_SECONDS : Math.min(expSec, nowSec + TOKEN_TTL_SECONDS);
  const payload = {
    v: 1,
    id: rec.id,
    hwid,
    exp: expSec,
    tokExp,
    plan: rec.durationDays == null ? 0 : rec.durationDays,
    iat: nowSec,
  };
  const b64 = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
  const sig = crypto.sign(null, Buffer.from(b64, "ascii"), loadPrivateKey()).toString("base64url");
  return {
    token: `${b64}.${sig}`,
    info: {
      id: rec.id,
      keyMasked: maskKey(rec.key),
      status: "active",
      durationDays: rec.durationDays,
      perpetual: rec.durationDays == null,
      activatedAt: rec.activatedAt,
      expiresAt: rec.expiresAt,
      hwidShort: hwid.slice(0, 8),
      tokenExpiresAt: new Date(tokExp * 1000).toISOString(),
    },
  };
}

/* ---------------- storage ---------------- */

async function listAll(prefix) {
  const keys = [];
  for await (const page of store.list({ prefix, paginate: true })) {
    for (const blob of page.blobs) keys.push(blob.key);
  }
  return keys;
}

function withState(rec) {
  const now = Date.now();
  let state = "active";
  if (rec.revoked) state = "revoked";
  else if (!rec.boundHwid) state = "unused";
  else if (rec.expiresAt && new Date(rec.expiresAt).getTime() <= now) state = "expired";
  return { ...rec, state };
}

const licenseId = (value) => (/^[0-9a-f]{24}$/.test(String(value || "")) ? String(value) : null);

/* ---------------- public endpoints ---------------- */

async function handleActivate(req) {
  const body = await readBody(req);
  const bodyKey = normalizeKey(body.key);
  if (!bodyKey) {
    return fail(400, "invalid_format", "Неверный формат ключа. Пример: SV-XXXXX-XXXXX-XXXXX-XXXXX.");
  }
  const hwid = String(body.hwid || "").toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(hwid)) {
    return fail(400, "invalid_hwid", "Не удалось определить код устройства. Перезапусти лаунчер.");
  }
  const id = keyId(bodyKey);
  const blobKey = KEY_PREFIX + id;
  const ip = clientIp(req);

  for (let attempt = 0; attempt < 5; attempt++) {
    const res = await store.getWithMetadata(blobKey, { type: "json", consistency: "strong" });
    if (!res || !res.data) return fail(404, "invalid_key", "Ключ не найден. Проверь ввод.");
    const rec = res.data;
    const now = new Date();
    if (rec.revoked) return fail(403, "revoked", "Ключ отозван.");
    if (rec.boundHwid && rec.boundHwid !== hwid) {
      return fail(
        409,
        "already_activated",
        "Ключ уже активирован на другом компьютере. Если ты сменил ПК — попроси продавца сбросить привязку."
      );
    }
    if (rec.boundHwid === hwid && rec.expiresAt && new Date(rec.expiresAt).getTime() <= now.getTime()) {
      return fail(403, "expired", "Срок действия ключа истёк. Продли лицензию или введи новый ключ.");
    }
    if (!rec.boundHwid) {
      rec.boundHwid = hwid;
      rec.boundHwidShort = hwid.slice(0, 8);
      rec.activatedAt = now.toISOString();
      rec.expiresAt =
        rec.durationDays == null ? null : new Date(now.getTime() + rec.durationDays * DAY_MS).toISOString();
      rec.activatedIp = ip;
      rec.keyFirstSeen = rec.keyFirstSeen || now.toISOString();
    }
    rec.lastSeenAt = now.toISOString();
    rec.lastIp = ip;
    rec.activations = (rec.activations || 0) + 1;

    const write = await store.setJSON(blobKey, rec, { onlyIfMatch: res.etag });
    if (write.modified) {
      const access = issueAccess(rec, hwid);
      return ok({ token: access.token, license: access.info, serverTime: now.toISOString() });
    }
  }
  return fail(409, "busy", "Не удалось активировать ключ. Попробуй ещё раз через минуту.");
}

async function handleRefresh(req) {
  const body = await readBody(req);
  const hwid = String(body.hwid || "").toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(hwid)) {
    return fail(400, "invalid_hwid", "Не удалось определить код устройства.");
  }
  const payload = verifyToken(body.token);
  if (!payload) {
    return fail(401, "invalid_token", "Сохранённые данные ключа повреждены. Введи ключ заново.");
  }
  if (payload.hwid !== hwid) {
    return fail(403, "hwid_mismatch", "Ключ привязан к другому компьютеру.");
  }
  const blobKey = KEY_PREFIX + licenseId(payload.id);
  if (!licenseId(payload.id)) return fail(401, "invalid_token", "Сохранённые данные ключа повреждены.");
  const ip = clientIp(req);

  for (let attempt = 0; attempt < 5; attempt++) {
    const res = await store.getWithMetadata(blobKey, { type: "json", consistency: "strong" });
    if (!res || !res.data) return fail(404, "invalid_key", "Ключ больше не существует.");
    const rec = res.data;
    const now = new Date();
    if (rec.revoked) return fail(403, "revoked", "Ключ отозван.");
    if (!rec.boundHwid || rec.boundHwid !== hwid) {
      return fail(403, "hwid_mismatch", "Ключ привязан к другому компьютеру.");
    }
    if (rec.expiresAt && new Date(rec.expiresAt).getTime() <= now.getTime()) {
      return fail(403, "expired", "Срок действия ключа истёк. Продли лицензию или введи новый ключ.");
    }
    rec.lastSeenAt = now.toISOString();
    rec.lastIp = ip;
    const write = await store.setJSON(blobKey, rec, { onlyIfMatch: res.etag });
    if (write.modified) {
      const access = issueAccess(rec, hwid);
      return ok({ token: access.token, license: access.info, serverTime: now.toISOString() });
    }
  }
  return fail(409, "busy", "Сервер занят. Попробуй ещё раз через минуту.");
}

/* ---------------- admin auth ---------------- */

const loginAttempts = new Map();

function loginBlocked(ip) {
  const now = Date.now();
  for (const [key, rec] of loginAttempts) if (rec.resetAt <= now) loginAttempts.delete(key);
  const rec = loginAttempts.get(ip);
  return !!rec && rec.count >= 8;
}

function recordLoginFail(ip) {
  const now = Date.now();
  const rec = loginAttempts.get(ip);
  if (!rec || rec.resetAt <= now) loginAttempts.set(ip, { count: 1, resetAt: now + 10 * 60 * 1000 });
  else rec.count += 1;
}

function sessionSecret() {
  const secret = process.env.SESSION_SECRET || "";
  if (!secret) throw new Error("SESSION_SECRET is not configured");
  return secret;
}

function makeSession() {
  const nowSec = Math.floor(Date.now() / 1000);
  const exp = nowSec + SESSION_TTL_SECONDS;
  const payload = Buffer.from(JSON.stringify({ sub: "admin", iat: nowSec, exp }), "utf8").toString("base64url");
  const sig = crypto.createHmac("sha256", sessionSecret()).update(payload).digest("base64url");
  return { token: `a1.${payload}.${sig}`, expiresAt: new Date(exp * 1000).toISOString() };
}

function isAdmin(req) {
  const header = req.headers.get("authorization") || "";
  if (!header.toLowerCase().startsWith("bearer ")) return false;
  const parts = header.slice(7).trim().split(".");
  if (parts.length !== 3 || parts[0] !== "a1") return false;
  try {
    const expected = crypto.createHmac("sha256", sessionSecret()).update(parts[1]).digest();
    const given = Buffer.from(parts[2], "base64url");
    if (expected.length !== given.length || !crypto.timingSafeEqual(expected, given)) return false;
    const payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
    return payload && payload.sub === "admin" && Number(payload.exp) * 1000 > Date.now();
  } catch {
    return false;
  }
}

async function handleLogin(req) {
  const ip = clientIp(req);
  if (loginBlocked(ip)) {
    return fail(429, "too_many", "Слишком много попыток входа. Попробуй через 10 минут.");
  }
  const body = await readBody(req);
  const expected = process.env.ADMIN_PASSWORD || "";
  const given = String(body.password || "");
  const good =
    expected.length > 0 &&
    sha256(given).length === sha256(expected).length &&
    crypto.timingSafeEqual(sha256(given), sha256(expected));
  if (!good) {
    recordLoginFail(ip);
    return fail(401, "bad_password", "Неверный пароль.");
  }
  loginAttempts.delete(ip);
  return ok(makeSession());
}

/* ---------------- admin endpoints ---------------- */

async function handleList() {
  const keys = await listAll(KEY_PREFIX);
  const records = await Promise.all(keys.map((key) => store.get(key, { type: "json", consistency: "strong" })));
  const licenses = records.filter(Boolean).map(withState);
  licenses.sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)));
  const stats = { total: licenses.length, active: 0, unused: 0, expired: 0, revoked: 0 };
  for (const item of licenses) if (item.state in stats) stats[item.state] += 1;
  return ok({ licenses, stats, serverTime: new Date().toISOString() });
}

async function handleCreate(req) {
  const body = await readBody(req);
  const count = Math.max(1, Math.min(50, Math.trunc(Number(body.count) || 1)));
  let durationDays = null;
  if (body.durationDays !== null && body.durationDays !== undefined && body.durationDays !== 0 && body.durationDays !== "") {
    durationDays = Number(body.durationDays);
    if (!Number.isInteger(durationDays) || durationDays < 1 || durationDays > 3650) {
      return fail(400, "bad_duration", "Срок должен быть целым числом от 1 до 3650 дней или «Навсегда».");
    }
  }
  const note = String(body.note || "").trim().slice(0, 120);
  const createdAt = new Date().toISOString();
  const created = [];
  for (let i = 0; i < count; i++) {
    for (let attempt = 0; attempt < 8; attempt++) {
      const bodyKey = randomBody();
      const id = keyId(bodyKey);
      const rec = {
        id,
        key: formatKey(bodyKey),
        note,
        createdAt,
        durationDays,
        revoked: false,
        boundHwid: null,
        boundHwidShort: null,
        activatedAt: null,
        expiresAt: null,
        lastSeenAt: null,
        lastIp: null,
        activations: 0,
      };
      const write = await store.setJSON(KEY_PREFIX + id, rec, { onlyIfNew: true });
      if (write.modified) {
        created.push(withState(rec));
        break;
      }
      if (attempt === 7) return fail(500, "keygen_failed", "Не удалось сгенерировать ключ. Попробуй ещё раз.");
    }
  }
  return ok({ licenses: created });
}

async function mutateLicense(id, mutate) {
  const blobKey = KEY_PREFIX + id;
  for (let attempt = 0; attempt < 5; attempt++) {
    const res = await store.getWithMetadata(blobKey, { type: "json", consistency: "strong" });
    if (!res || !res.data) return null;
    const rec = res.data;
    mutate(rec);
    const write = await store.setJSON(blobKey, rec, { onlyIfMatch: res.etag });
    if (write.modified) return withState(rec);
  }
  throw new Error("conflict");
}

async function handleAdmin(req, url, method) {
  if (!isAdmin(req)) return fail(401, "unauthorized", "Нужно войти заново.");
  const parts = url.pathname.replace(/\/+$/, "").split("/").filter(Boolean);
  // api / admin / licenses [/ id [/ action]]
  if (parts[2] !== "licenses") return fail(404, "not_found", "Не найдено.");

  if (parts.length === 3) {
    if (method === "GET") return handleList();
    if (method === "POST") return handleCreate(req);
    return fail(405, "method", "Метод не поддерживается.");
  }
  const id = licenseId(parts[3]);
  if (!id) return fail(400, "bad_id", "Некорректный идентификатор ключа.");

  if (parts.length === 4 && method === "DELETE") {
    const existing = await store.get(KEY_PREFIX + id, { type: "json", consistency: "strong" });
    if (!existing) return fail(404, "not_found", "Ключ не найден.");
    if (existing.boundHwid) {
      return fail(409, "bound", "Ключ привязан к компьютеру — удалять его нельзя. Сначала сбрось привязку или отзови ключ.");
    }
    await store.delete(KEY_PREFIX + id);
    return ok({ deleted: id });
  }

  const action = parts[4];
  if (method !== "POST") return fail(405, "method", "Метод не поддерживается.");
  const body = await readBody(req);

  if (action === "reset") {
    const updated = await mutateLicense(id, (rec) => {
      rec.boundHwid = null;
      rec.boundHwidShort = null;
      rec.lastSeenAt = null;
      rec.lastIp = null;
    });
    if (!updated) return fail(404, "not_found", "Ключ не найден.");
    return ok({ license: updated });
  }
  if (action === "revoke") {
    const revoked = body.revoked !== false;
    const updated = await mutateLicense(id, (rec) => {
      rec.revoked = revoked;
      if (revoked) rec.revokedAt = new Date().toISOString();
      else delete rec.revokedAt;
    });
    if (!updated) return fail(404, "not_found", "Ключ не найден.");
    return ok({ license: updated });
  }
  if (action === "extend") {
    const days = Number(body.days);
    if (!Number.isInteger(days) || days < 1 || days > 3650) {
      return fail(400, "bad_days", "Количество дней должно быть от 1 до 3650.");
    }
    const updated = await mutateLicense(id, (rec) => {
      if (rec.durationDays == null) return;
      if (!rec.activatedAt) {
        rec.durationDays += days;
      } else {
        const now = Date.now();
        const current = rec.expiresAt ? new Date(rec.expiresAt).getTime() : now;
        rec.expiresAt = new Date(Math.max(now, current) + days * DAY_MS).toISOString();
      }
    });
    if (!updated) return fail(404, "not_found", "Ключ не найден.");
    return ok({ license: updated });
  }
  return fail(404, "not_found", "Неизвестное действие.");
}

/* ---------------- router ---------------- */

export default async function handler(req) {
  try {
    const url = new URL(req.url);
    const method = req.method.toUpperCase();
    if (method === "OPTIONS") return new Response(null, { status: 204, headers: { "access-control-allow-origin": "*", "access-control-allow-headers": "content-type, authorization", "access-control-allow-methods": "GET, POST, DELETE, OPTIONS" } });

    // Normalise Netlify's function mount path (/api/* or /.netlify/functions/api/*).
    let sub = url.pathname;
    const fnIndex = sub.indexOf("/.netlify/functions/api");
    if (fnIndex >= 0) {
      sub = "/api" + sub.slice(fnIndex + "/.netlify/functions/api".length);
    } else if (sub !== "/api" && !sub.startsWith("/api/")) {
      sub = "/api" + (sub === "/" ? "" : sub);
    }

    if (sub === "/api/health" && method === "GET") {
      return ok({ service: "somevisuals-license", time: new Date().toISOString() });
    }
    if (sub === "/api/activate" && method === "POST") return handleActivate(req);
    if (sub === "/api/refresh" && method === "POST") return handleRefresh(req);
    if (sub === "/api/admin/login" && method === "POST") return handleLogin(req);
    if (sub === "/api/admin" || sub.startsWith("/api/admin/")) {
      return handleAdmin(req, new URL(url.origin + sub), method);
    }
    return fail(404, "not_found", "Метод API не найден.");
  } catch (error) {
    console.error("license api error", error);
    return fail(500, "server_error", "Ошибка сервера. Попробуй ещё раз чуть позже.");
  }
}
