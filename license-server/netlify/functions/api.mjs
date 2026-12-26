import crypto from "node:crypto";
import tls from "node:tls";
import { getStore } from "@netlify/blobs";

export const config = { path: "/api/*" };

const STORE_NAME = "sv-licenses";
const KEY_PREFIX = "lic_";
const ACCOUNT_PREFIX = "acc_";
const EMAIL_PREFIX = "mail_";
const GOOGLE_PREFIX = "goid_";
const SESSION_PREFIX = "ses_";
const PENDING_PREFIX = "pend_";
const GUEST_PREFIX = "gst_";
const GUEST_HWID_PREFIX = "ghw_";
const DEVICE_PREFIX = "dreq_";
const DEVICE_CODE_PREFIX = "dcode_";

const TOKEN_TTL_SECONDS = 72 * 3600;
const SESSION_TTL_SECONDS = 12 * 3600;
const WEB_SESSION_TTL_SECONDS = 30 * 24 * 3600;
const DAY_MS = 24 * 3600 * 1000;
const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford base32, no I L O U
const KEY_LEN = 20;
const GUEST_TRIAL_DAYS = 3;
const EMAIL_CODE_TTL_MS = 15 * 60 * 1000;
const EMAIL_RESEND_COOLDOWN_MS = 60 * 1000;
const DEVICE_REQUEST_TTL_MS = 10 * 60 * 1000;
const USER_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const SITE_URL = "https://some-visuals.netlify.app";

const store = getStore({ name: STORE_NAME, consistency: "strong" });

class HttpError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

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
const randomId = () => crypto.randomBytes(12).toString("hex");
const isHexId = (value) => /^[0-9a-f]{24}$/.test(String(value || ""));

function safeEqualText(a, b) {
  const left = Buffer.from(String(a || ""), "utf8");
  const right = Buffer.from(String(b || ""), "utf8");
  return left.length === right.length && crypto.timingSafeEqual(left, right);
}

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

function signPayload(payload) {
  const b64 = Buffer.from(JSON.stringify(payload), "utf8").toString("base64url");
  const sig = crypto.sign(null, Buffer.from(b64, "ascii"), loadPrivateKey()).toString("base64url");
  return `${b64}.${sig}`;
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
    kind: "key",
    exp: expSec,
    tokExp,
    plan: rec.durationDays == null ? 0 : rec.durationDays,
    iat: nowSec,
  };
  return {
    token: signPayload(payload),
    info: {
      id: rec.id,
      kind: "key",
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

function activeLicense(lic) {
  if (!lic || lic.revoked) return null;
  if (lic.expiresAt) {
    const expires = new Date(lic.expiresAt).getTime();
    if (!Number.isFinite(expires) || expires <= Date.now()) return null;
  }
  return lic;
}

function issueAccountAccess(acc, hwid) {
  const nowSec = Math.floor(Date.now() / 1000);
  const lic = activeLicense(acc.license);
  const active = !!lic;
  const expSec = active ? (lic.expiresAt ? Math.floor(new Date(lic.expiresAt).getTime() / 1000) : null) : 0;
  const tokExp = active
    ? expSec == null
      ? nowSec + TOKEN_TTL_SECONDS
      : Math.min(expSec, nowSec + TOKEN_TTL_SECONDS)
    : nowSec + TOKEN_TTL_SECONDS;
  const payload = {
    v: 1,
    id: acc.id,
    hwid,
    kind: "account",
    lic: active,
    exp: expSec,
    tokExp,
    plan: 0,
    iat: nowSec,
  };
  return {
    token: signPayload(payload),
    info: {
      id: acc.id,
      kind: "account",
      email: acc.email,
      name: acc.name,
      picture: acc.picture || null,
      keyMasked: acc.email,
      licenseActive: active,
      status: active ? "active" : "no_license",
      perpetual: active && lic.expiresAt == null,
      durationDays: null,
      grantedAt: lic ? lic.grantedAt || null : null,
      expiresAt: active && lic.expiresAt ? lic.expiresAt : null,
      hwidShort: hwid.slice(0, 8),
      tokenExpiresAt: new Date(tokExp * 1000).toISOString(),
    },
  };
}

function issueGuestAccess(guest, hwid) {
  const nowSec = Math.floor(Date.now() / 1000);
  const expSec = Math.floor(new Date(guest.expiresAt).getTime() / 1000);
  const tokExp = Math.min(expSec, nowSec + TOKEN_TTL_SECONDS);
  const payload = {
    v: 1,
    id: guest.id,
    hwid,
    kind: "guest",
    exp: expSec,
    tokExp,
    plan: GUEST_TRIAL_DAYS,
    iat: nowSec,
  };
  return {
    token: signPayload(payload),
    info: {
      id: guest.id,
      kind: "guest",
      keyMasked: "Гостевой доступ",
      status: "active",
      trialStartedAt: guest.createdAt,
      durationDays: GUEST_TRIAL_DAYS,
      perpetual: false,
      expiresAt: guest.expiresAt,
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

const licenseId = (value) => (isHexId(value) ? String(value) : null);
const accountId = (value) => (isHexId(value) ? String(value) : null);

/* ---------------- email ---------------- */

function smtpConfig() {
  const user = (process.env.GMAIL_USER || "").trim();
  const pass = (process.env.GMAIL_APP_PASSWORD || "").trim();
  return user && pass ? { user, pass } : null;
}

function buildMailMessage(user, to, subject, text) {
  const subjectEnc = `=?UTF-8?B?${Buffer.from(subject, "utf8").toString("base64")}?=`;
  const bodyB64 = Buffer.from(text, "utf8")
    .toString("base64")
    .replace(/.{1,76}/g, "$&\r\n");
  return [
    `From: Some Visuals <${user}>`,
    `To: <${to}>`,
    `Subject: ${subjectEnc}`,
    `Date: ${new Date().toUTCString()}`,
    `Message-ID: <${crypto.randomUUID()}@somevisuals.netlify.app>`,
    "MIME-Version: 1.0",
    "Content-Type: text/plain; charset=UTF-8",
    "Content-Transfer-Encoding: base64",
    "",
    bodyB64,
  ].join("\r\n");
}

function createSmtpClient() {
  const socket = tls.connect({ host: "smtp.gmail.com", port: 465, servername: "smtp.gmail.com" });
  socket.setEncoding("utf8");
  socket.setTimeout(15000, () => socket.destroy(new Error("SMTP timeout")));
  let buffer = "";
  let lines = [];
  let multiCode = null;
  let closedError = null;
  const queue = [];
  const rejectAll = (error) => {
    if (!closedError) closedError = error;
    while (queue.length) queue.shift().reject(error);
  };
  socket.on("data", (chunk) => {
    buffer += chunk;
    let index;
    while ((index = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, index).replace(/\r$/, "");
      buffer = buffer.slice(index + 1);
      const match = /^(\d{3})([ -])(.*)$/.exec(line);
      if (!match) continue;
      lines.push(line);
      if (multiCode === null) {
        if (match[2] === "-") {
          multiCode = match[1];
          continue;
        }
      } else if (!(match[1] === multiCode && match[2] === " ")) {
        continue;
      }
      multiCode = null;
      const reply = { code: Number(match[1]), text: lines.join("\n") };
      lines = [];
      const waiter = queue.shift();
      if (waiter) waiter.resolve(reply);
    }
  });
  socket.on("error", rejectAll);
  socket.on("close", () => rejectAll(new Error("SMTP connection closed")));
  return {
    socket,
    next: () =>
      closedError
        ? Promise.reject(closedError)
        : new Promise((resolve, reject) => queue.push({ resolve, reject })),
    send: (line) => socket.write(line + "\r\n"),
    writeRaw: (data) => socket.write(data),
  };
}

async function sendMail(to, subject, text) {
  const cfg = smtpConfig();
  if (!cfg) {
    throw new HttpError(503, "email_not_configured", "Отправка писем не настроена на сервере. Сообщи администратору.");
  }
  if (!/^[^\r\n<>]+@[^\s@]+\.[^\s@]+$/.test(to)) {
    throw new HttpError(400, "invalid_email", "Укажи корректный email.");
  }
  const client = createSmtpClient();
  try {
    const greeting = await client.next();
    if (greeting.code !== 220) throw new Error(`SMTP greeting ${greeting.code}`);
    const command = async (line, expected) => {
      client.send(line);
      const reply = await client.next();
      const codes = Array.isArray(expected) ? expected : [expected];
      if (!codes.includes(reply.code)) throw new Error(`SMTP ${reply.code}: ${reply.text}`);
      return reply;
    };
    await command("EHLO somevisuals.netlify.app", 250);
    await command("AUTH LOGIN", 334);
    await command(Buffer.from(cfg.user, "utf8").toString("base64"), 334);
    await command(Buffer.from(cfg.pass, "utf8").toString("base64"), 235);
    await command(`MAIL FROM:<${cfg.user}>`, 250);
    await command(`RCPT TO:<${to}>`, [250, 251]);
    await command("DATA", 354);
    const message = buildMailMessage(cfg.user, to, subject, text);
    const stuffed = message.replace(/\r?\n/g, "\r\n").replace(/^\./gm, "..");
    client.writeRaw(stuffed + "\r\n.\r\n");
    const done = await client.next();
    if (done.code !== 250) throw new Error(`SMTP DATA ${done.code}: ${done.text}`);
    try {
      client.send("QUIT");
    } catch {
      /* ignore */
    }
    client.socket.end();
  } finally {
    try {
      client.socket.destroy();
    } catch {
      /* ignore */
    }
  }
}

async function sendVerificationEmail(email, name, code) {
  const text = [
    `Привет, ${name}!`,
    "",
    `Код подтверждения регистрации в Some Visuals: ${code}`,
    "",
    "Код действует 15 минут.",
    "Если ты не регистрировался на сайте Some Visuals, просто проигнорируй это письмо.",
  ].join("\n");
  try {
    await sendMail(email, "Some Visuals — код подтверждения", text);
  } catch (error) {
    if (error instanceof HttpError) throw error;
    console.error("verification email failed", error);
    throw new HttpError(502, "email_failed", "Не удалось отправить письмо с кодом. Попробуй позже.");
  }
}

/* ---------------- accounts ---------------- */

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

const normalizeEmail = (value) => String(value || "").trim().toLowerCase();
const emailIndex = (email) => sha256hex("sv-mail-v1:" + normalizeEmail(email)).slice(0, 32);
const googleIndex = (sub) => sha256hex("sv-google-v1:" + String(sub || "")).slice(0, 32);
const emailKey = (email) => EMAIL_PREFIX + emailIndex(email);
const googleKey = (sub) => GOOGLE_PREFIX + googleIndex(sub);
const pendingKey = (email) => PENDING_PREFIX + emailIndex(email);
const sessionKey = (token) => SESSION_PREFIX + sha256hex("sv-web-ses-v1:" + token).slice(0, 32);
const deviceRequestKey = (deviceCode) => DEVICE_PREFIX + sha256hex("sv-device-v1:" + deviceCode).slice(0, 32);

function validateEmail(raw) {
  const email = normalizeEmail(raw);
  if (!EMAIL_RE.test(email) || email.length > 254) {
    throw new HttpError(400, "invalid_email", "Укажи корректный email.");
  }
  return email;
}

function validatePassword(raw) {
  const password = String(raw ?? "");
  if (password.length < 6 || password.length > 128) {
    throw new HttpError(400, "weak_password", "Пароль должен быть от 6 до 128 символов.");
  }
  return password;
}

function cleanName(raw, email) {
  const name = String(raw || "")
    .replace(/[\u0000-\u001f\u007f]/g, " ")
    .trim()
    .slice(0, 32);
  if (name) return name;
  return normalizeEmail(email).split("@")[0].slice(0, 32) || "Игрок";
}

function hashPassword(password, saltHex) {
  const salt = saltHex ? Buffer.from(saltHex, "hex") : crypto.randomBytes(16);
  const hash = crypto.scryptSync(password, salt, 32, { N: 16384, r: 8, p: 1 });
  return { salt: salt.toString("hex"), hash: hash.toString("hex") };
}

function verifyPassword(password, saltHex, hashHex) {
  if (!saltHex || !hashHex) return false;
  try {
    const { hash } = hashPassword(password, saltHex);
    const left = Buffer.from(hash, "hex");
    const right = Buffer.from(hashHex, "hex");
    return left.length === right.length && crypto.timingSafeEqual(left, right);
  } catch {
    return false;
  }
}

function generateEmailCode() {
  return String(crypto.randomInt(0, 1000000)).padStart(6, "0");
}

function codeHash(email, code) {
  return sha256hex(`sv-mail-code-v1:${normalizeEmail(email)}:${code}`).slice(0, 32);
}

function accountLicenseInfo(acc) {
  const lic = acc.license;
  if (!lic) {
    return { active: false, state: "none", perpetual: false, grantedAt: null, expiresAt: null, daysLeft: null, note: "" };
  }
  const expMs = lic.expiresAt ? new Date(lic.expiresAt).getTime() : null;
  const active = expMs == null || expMs > Date.now();
  return {
    active,
    state: active ? "active" : "expired",
    perpetual: active && expMs == null,
    grantedAt: lic.grantedAt || null,
    expiresAt: lic.expiresAt || null,
    daysLeft: active && expMs != null ? Math.max(1, Math.ceil((expMs - Date.now()) / DAY_MS)) : null,
    note: lic.note || "",
  };
}

function accountView(acc) {
  const provider = acc.googleId ? (acc.passwordHash ? "google_email" : "google") : "email";
  return {
    id: acc.id,
    email: acc.email,
    name: acc.name,
    picture: acc.picture || null,
    provider,
    emailVerified: !!acc.emailVerified,
    blocked: !!acc.blocked,
    createdAt: acc.createdAt || null,
    lastLoginAt: acc.lastLoginAt || null,
    hasPassword: !!acc.passwordHash,
    license: accountLicenseInfo(acc),
  };
}

function bearerToken(req) {
  const header = req.headers.get("authorization") || "";
  if (!header.toLowerCase().startsWith("bearer ")) return "";
  return header.slice(7).trim();
}

async function findAccountByEmail(email) {
  const idx = await store.get(emailKey(email), { type: "json", consistency: "strong" });
  if (!idx || !idx.accountId) return null;
  return store.get(ACCOUNT_PREFIX + idx.accountId, { type: "json", consistency: "strong" });
}

async function findAccountByGoogle(sub) {
  const idx = await store.get(googleKey(sub), { type: "json", consistency: "strong" });
  if (!idx || !idx.accountId) return null;
  return store.get(ACCOUNT_PREFIX + idx.accountId, { type: "json", consistency: "strong" });
}

async function createWebSession(account, req) {
  const token = crypto.randomBytes(32).toString("base64url");
  const now = Date.now();
  await store.setJSON(sessionKey(token), {
    accountId: account.id,
    createdAt: new Date(now).toISOString(),
    expiresAt: new Date(now + WEB_SESSION_TTL_SECONDS * 1000).toISOString(),
    ip: clientIp(req),
  });
  return { token, expiresAt: new Date(now + WEB_SESSION_TTL_SECONDS * 1000).toISOString() };
}

async function getWebSession(req) {
  const token = bearerToken(req);
  if (!/^[A-Za-z0-9_-]{20,}$/.test(token)) return null;
  const key = sessionKey(token);
  const ses = await store.get(key, { type: "json", consistency: "strong" });
  if (!ses || !ses.accountId) return null;
  if (ses.expiresAt && new Date(ses.expiresAt).getTime() <= Date.now()) {
    await store.delete(key).catch(() => {});
    return null;
  }
  const acc = await store.get(ACCOUNT_PREFIX + ses.accountId, { type: "json", consistency: "strong" });
  if (!acc) return null;
  return { account: acc, sessionKey: key };
}

/* ---------------- google identity ---------------- */

let googleCerts = { keys: new Map(), expiresAt: 0 };

async function loadGoogleKeys(force = false) {
  const now = Date.now();
  if (!force && googleCerts.expiresAt > now && googleCerts.keys.size) return googleCerts.keys;
  const res = await fetch("https://www.googleapis.com/oauth2/v3/certs");
  if (!res.ok) throw new Error(`google certs HTTP ${res.status}`);
  const data = await res.json();
  const keys = new Map();
  for (const jwk of data.keys || []) {
    if (!jwk || !jwk.kid || jwk.kty !== "RSA") continue;
    try {
      keys.set(jwk.kid, crypto.createPublicKey({ key: { kty: "RSA", n: jwk.n, e: jwk.e }, format: "jwk" }));
    } catch {
      /* skip malformed key */
    }
  }
  const cache = /max-age=(\d+)/i.exec(res.headers.get("cache-control") || "");
  const ttl = cache ? Math.max(60, Math.min(86400, Number(cache[1]))) : 3600;
  googleCerts = { keys, expiresAt: now + ttl * 1000 };
  return keys;
}

async function verifyGoogleCredential(credential) {
  const clientId = (process.env.GOOGLE_CLIENT_ID || "").trim();
  if (!clientId) {
    throw new HttpError(503, "google_not_configured", "Вход через Google не настроен на сервере. Используй email и пароль.");
  }
  const parts = String(credential || "").split(".");
  if (parts.length !== 3) throw new HttpError(400, "invalid_google_token", "Некорректный ответ Google. Попробуй ещё раз.");
  let header;
  let payload;
  try {
    header = JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
    payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
  } catch {
    throw new HttpError(400, "invalid_google_token", "Некорректный ответ Google. Попробуй ещё раз.");
  }
  if (header.alg !== "RS256" || !header.kid) {
    throw new HttpError(400, "invalid_google_token", "Некорректный ответ Google. Попробуй ещё раз.");
  }
  let key = (await loadGoogleKeys()).get(header.kid);
  if (!key) key = (await loadGoogleKeys(true)).get(header.kid);
  const invalid = () => new HttpError(401, "invalid_google_token", "Не удалось подтвердить вход через Google. Попробуй ещё раз.");
  if (!key) throw invalid();
  const good = crypto.verify(
    "RSA-SHA256",
    Buffer.from(`${parts[0]}.${parts[1]}`, "ascii"),
    key,
    Buffer.from(parts[2], "base64url")
  );
  if (!good) throw invalid();
  const nowSec = Math.floor(Date.now() / 1000);
  const aud = Array.isArray(payload.aud) ? payload.aud : [payload.aud];
  if (payload.iss !== "accounts.google.com" && payload.iss !== "https://accounts.google.com") throw invalid();
  if (!aud.includes(clientId)) throw invalid();
  if (!(Number(payload.exp) > nowSec - 30)) throw invalid();
  if (!payload.sub || typeof payload.email !== "string" || !payload.email) throw invalid();
  if (!(payload.email_verified === true || payload.email_verified === "true")) {
    throw new HttpError(403, "email_not_verified", "Почта Google не подтверждена.");
  }
  return payload;
}

/* ---------------- legacy public endpoints ---------------- */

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
    return fail(401, "invalid_token", "Сохранённые данные лицензии повреждены. Войди заново.");
  }
  if (payload.hwid !== hwid) {
    return fail(403, "hwid_mismatch", "Лицензия привязана к другому компьютеру.");
  }
  if (payload.kind === "account") return handleRefreshAccount(req, payload, hwid);
  if (payload.kind === "guest") return handleRefreshGuest(req, payload, hwid);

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

async function handleRefreshAccount(req, payload, hwid) {
  const id = accountId(payload.id);
  if (!id) return fail(401, "invalid_token", "Сохранённые данные входа повреждены. Войди заново.");
  const acc = await store.get(ACCOUNT_PREFIX + id, { type: "json", consistency: "strong" });
  if (!acc) return fail(404, "account_missing", "Аккаунт не найден. Войди заново.");
  if (acc.blocked) return fail(403, "account_blocked", "Аккаунт заблокирован. Обратись к администратору.");
  const now = new Date();
  acc.lastSeenAt = now.toISOString();
  acc.lastSeenIp = clientIp(req);
  await store.setJSON(ACCOUNT_PREFIX + id, acc).catch(() => {});
  const access = issueAccountAccess(acc, hwid);
  return ok({ token: access.token, license: access.info, serverTime: now.toISOString() });
}

async function handleRefreshGuest(req, payload, hwid) {
  const id = accountId(payload.id);
  if (!id) return fail(401, "invalid_token", "Сохранённые данные гостевого доступа повреждены.");
  const guest = await store.get(GUEST_PREFIX + id, { type: "json", consistency: "strong" });
  if (!guest) return fail(404, "invalid_key", "Гостевой доступ не найден. Зарегистрируй аккаунт, чтобы играть.");
  if (guest.hwid !== hwid) return fail(403, "hwid_mismatch", "Гостевой доступ привязан к другому компьютеру.");
  if (new Date(guest.expiresAt).getTime() <= Date.now()) {
    return fail(403, "trial_expired", "Гостевой доступ на 3 дня закончился. Зарегистрируй аккаунт, чтобы продолжить играть.");
  }
  guest.lastSeenAt = new Date().toISOString();
  guest.lastIp = clientIp(req);
  await store.setJSON(GUEST_PREFIX + id, guest).catch(() => {});
  const access = issueGuestAccess(guest, hwid);
  return ok({ token: access.token, license: access.info, serverTime: new Date().toISOString() });
}

/* ---------------- guest trial ---------------- */

async function handleGuestStart(req) {
  const body = await readBody(req);
  const hwid = String(body.hwid || "").toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(hwid)) {
    return fail(400, "invalid_hwid", "Не удалось определить код устройства. Перезапусти лаунчер.");
  }
  const idxKey = GUEST_HWID_PREFIX + hwid;
  let guest = null;
  const idx = await store.get(idxKey, { type: "json", consistency: "strong" });
  if (idx && idx.id) {
    guest = await store.get(GUEST_PREFIX + idx.id, { type: "json", consistency: "strong" });
  }
  if (!guest) {
    const now = Date.now();
    const id = randomId();
    const record = {
      id,
      hwid,
      createdAt: new Date(now).toISOString(),
      expiresAt: new Date(now + GUEST_TRIAL_DAYS * DAY_MS).toISOString(),
      lastSeenAt: new Date(now).toISOString(),
      lastIp: clientIp(req),
    };
    const writeIdx = await store.setJSON(idxKey, { id, createdAt: record.createdAt }, { onlyIfNew: true });
    if (writeIdx && writeIdx.modified) {
      await store.setJSON(GUEST_PREFIX + id, record);
      guest = record;
    } else {
      const again = await store.get(idxKey, { type: "json", consistency: "strong" });
      if (!again || !again.id) return fail(409, "busy", "Не удалось активировать гостевой доступ. Попробуй ещё раз.");
      guest = await store.get(GUEST_PREFIX + again.id, { type: "json", consistency: "strong" });
      if (!guest) return fail(409, "busy", "Не удалось активировать гостевой доступ. Попробуй ещё раз.");
    }
  }
  if (new Date(guest.expiresAt).getTime() <= Date.now()) {
    return fail(403, "trial_expired", "Гостевой доступ на 3 дня уже использован на этом компьютере. Зарегистрируй аккаунт, чтобы продолжить играть.");
  }
  guest.lastSeenAt = new Date().toISOString();
  guest.lastIp = clientIp(req);
  await store.setJSON(GUEST_PREFIX + guest.id, guest).catch(() => {});
  const access = issueGuestAccess(guest, hwid);
  return ok({ token: access.token, license: access.info, serverTime: new Date().toISOString() });
}

/* ---------------- account auth endpoints ---------------- */

async function handleAuthConfig() {
  const googleClientId = (process.env.GOOGLE_CLIENT_ID || "").trim();
  return ok({
    googleClientId,
    googleEnabled: !!googleClientId,
    emailConfigured: !!smtpConfig(),
    siteUrl: SITE_URL,
  });
}

async function handleAuthRegister(req) {
  const body = await readBody(req);
  const email = validateEmail(body.email);
  const password = validatePassword(body.password);
  const name = cleanName(body.name, email);

  const existing = await findAccountByEmail(email);
  if (existing) throw new HttpError(409, "email_taken", "Аккаунт с этой почтой уже существует. Войди в него.");

  const pKey = pendingKey(email);
  const prev = await store.get(pKey, { type: "json", consistency: "strong" });
  const now = Date.now();
  if (prev && prev.lastSentAt) {
    const elapsed = now - new Date(prev.lastSentAt).getTime();
    if (elapsed >= 0 && elapsed < EMAIL_RESEND_COOLDOWN_MS) {
      const wait = Math.ceil((EMAIL_RESEND_COOLDOWN_MS - elapsed) / 1000);
      throw new HttpError(429, "too_soon", `Код уже отправлен. Повторить можно через ${wait} с.`);
    }
  }

  const code = generateEmailCode();
  const { salt, hash } = hashPassword(password);
  const pending = {
    email,
    name,
    passwordSalt: salt,
    passwordHash: hash,
    codeHash: codeHash(email, code),
    attempts: 0,
    createdAt: new Date(now).toISOString(),
    lastSentAt: new Date(now).toISOString(),
    expiresAt: new Date(now + EMAIL_CODE_TTL_MS).toISOString(),
    ip: clientIp(req),
  };
  await store.setJSON(pKey, pending);
  try {
    await sendVerificationEmail(email, name, code);
  } catch (error) {
    await store.delete(pKey).catch(() => {});
    throw error;
  }
  return ok({ pending: true, email, retryAfter: Math.round(EMAIL_RESEND_COOLDOWN_MS / 1000) });
}

async function handleAuthResend(req) {
  const body = await readBody(req);
  const email = validateEmail(body.email);
  const existing = await findAccountByEmail(email);
  if (existing) throw new HttpError(409, "email_taken", "Аккаунт уже подтверждён — просто войди.");
  const pKey = pendingKey(email);
  const pending = await store.get(pKey, { type: "json", consistency: "strong" });
  if (!pending) throw new HttpError(404, "no_pending", "Регистрация не найдена. Заполни форму заново.");
  const now = Date.now();
  if (pending.lastSentAt) {
    const elapsed = now - new Date(pending.lastSentAt).getTime();
    if (elapsed >= 0 && elapsed < EMAIL_RESEND_COOLDOWN_MS) {
      const wait = Math.ceil((EMAIL_RESEND_COOLDOWN_MS - elapsed) / 1000);
      throw new HttpError(429, "too_soon", `Код уже отправлен. Повторить можно через ${wait} с.`);
    }
  }
  const code = generateEmailCode();
  pending.codeHash = codeHash(email, code);
  pending.attempts = 0;
  pending.lastSentAt = new Date(now).toISOString();
  pending.expiresAt = new Date(now + EMAIL_CODE_TTL_MS).toISOString();
  await store.setJSON(pKey, pending);
  try {
    await sendVerificationEmail(email, pending.name || cleanName("", email), code);
  } catch (error) {
    throw error;
  }
  return ok({ pending: true, email, retryAfter: Math.round(EMAIL_RESEND_COOLDOWN_MS / 1000) });
}

async function handleAuthVerify(req) {
  const body = await readBody(req);
  const email = validateEmail(body.email);
  const code = String(body.code || "").replace(/\D/g, "");
  if (code.length !== 6) throw new HttpError(400, "bad_code", "Введи 6-значный код из письма.");
  const pKey = pendingKey(email);
  const pending = await store.get(pKey, { type: "json", consistency: "strong" });
  if (!pending) throw new HttpError(404, "no_pending", "Код устарел. Заполни форму регистрации заново.");
  const now = Date.now();
  if (new Date(pending.expiresAt).getTime() <= now) {
    await store.delete(pKey).catch(() => {});
    throw new HttpError(410, "code_expired", "Код истёк. Запроси новый.");
  }
  if ((pending.attempts || 0) >= 8) {
    throw new HttpError(429, "too_many", "Слишком много неверных попыток. Запроси новый код.");
  }
  const givenHash = codeHash(email, code);
  if (!safeEqualText(givenHash, pending.codeHash)) {
    pending.attempts = (pending.attempts || 0) + 1;
    await store.setJSON(pKey, pending).catch(() => {});
    throw new HttpError(400, "bad_code", "Неверный код подтверждения.");
  }
  const existing = await findAccountByEmail(email);
  if (existing) {
    await store.delete(pKey).catch(() => {});
    throw new HttpError(409, "email_taken", "Аккаунт с этой почтой уже существует. Войди в него.");
  }
  const nowIso = new Date().toISOString();
  const acc = {
    id: randomId(),
    email,
    emailVerified: true,
    name: pending.name || cleanName("", email),
    picture: null,
    googleId: null,
    passwordHash: pending.passwordHash,
    passwordSalt: pending.passwordSalt,
    createdAt: nowIso,
    verifiedAt: nowIso,
    lastLoginAt: nowIso,
    lastLoginIp: clientIp(req),
    blocked: false,
    license: null,
  };
  const mKey = emailKey(email);
  const mailWrite = await store.setJSON(mKey, { accountId: acc.id }, { onlyIfNew: true });
  if (!mailWrite || !mailWrite.modified) {
    throw new HttpError(409, "email_taken", "Аккаунт с этой почтой уже существует. Войди в него.");
  }
  try {
    await store.setJSON(ACCOUNT_PREFIX + acc.id, acc);
    await store.delete(pKey).catch(() => {});
  } catch (error) {
    await store.delete(mKey).catch(() => {});
    throw error;
  }
  const session = await createWebSession(acc, req);
  return ok({ session, account: accountView(acc) });
}

const loginAttempts = new Map();

function authLoginBlocked(ip) {
  const now = Date.now();
  for (const [key, rec] of loginAttempts) if (rec.resetAt <= now) loginAttempts.delete(key);
  const rec = loginAttempts.get(ip);
  return !!rec && rec.count >= 20;
}

function recordAuthLoginFail(ip) {
  const now = Date.now();
  const rec = loginAttempts.get(ip);
  if (!rec || rec.resetAt <= now) loginAttempts.set(ip, { count: 1, resetAt: now + 10 * 60 * 1000 });
  else rec.count += 1;
}

async function handleAuthLogin(req) {
  const ip = clientIp(req);
  if (authLoginBlocked(ip)) {
    throw new HttpError(429, "too_many", "Слишком много попыток входа. Попробуй через 10 минут.");
  }
  const body = await readBody(req);
  const email = validateEmail(body.email);
  const password = String(body.password ?? "");
  const acc = await findAccountByEmail(email);
  if (!acc || !acc.passwordHash) {
    recordAuthLoginFail(ip);
    throw new HttpError(401, "bad_credentials", acc && acc.googleId ? "Этот аккаунт зарегистрирован через Google — войди через Google." : "Неверный email или пароль.");
  }
  if (!verifyPassword(password, acc.passwordSalt, acc.passwordHash)) {
    recordAuthLoginFail(ip);
    throw new HttpError(401, "bad_credentials", "Неверный email или пароль.");
  }
  if (acc.blocked) throw new HttpError(403, "account_blocked", "Аккаунт заблокирован. Обратись к администратору.");
  loginAttempts.delete(ip);
  acc.lastLoginAt = new Date().toISOString();
  acc.lastLoginIp = ip;
  await store.setJSON(ACCOUNT_PREFIX + acc.id, acc).catch(() => {});
  const session = await createWebSession(acc, req);
  return ok({ session, account: accountView(acc) });
}

async function handleAuthGoogle(req) {
  const body = await readBody(req);
  const payload = await verifyGoogleCredential(body.credential);
  const email = normalizeEmail(payload.email);
  const sub = String(payload.sub);
  const nowIso = new Date().toISOString();

  let acc = await findAccountByGoogle(sub);
  if (!acc) acc = await findAccountByEmail(email);
  if (acc) {
    if (acc.blocked) throw new HttpError(403, "account_blocked", "Аккаунт заблокирован. Обратись к администратору.");
    if (!acc.googleId) acc.googleId = sub;
    if (payload.picture && !acc.picture) acc.picture = String(payload.picture).slice(0, 500);
    if (!acc.emailVerified) acc.emailVerified = true;
    acc.lastLoginAt = nowIso;
    acc.lastLoginIp = clientIp(req);
    const gKey = googleKey(sub);
    const gIdx = await store.get(gKey, { type: "json", consistency: "strong" });
    if (!gIdx || gIdx.accountId !== acc.id) await store.setJSON(gKey, { accountId: acc.id });
    const mKey = emailKey(email);
    const mIdx = await store.get(mKey, { type: "json", consistency: "strong" });
    if (!mIdx || mIdx.accountId !== acc.id) await store.setJSON(mKey, { accountId: acc.id });
    await store.setJSON(ACCOUNT_PREFIX + acc.id, acc);
  } else {
    const id = randomId();
    const created = {
      id,
      email,
      emailVerified: true,
      name: cleanName(payload.name, email),
      picture: payload.picture ? String(payload.picture).slice(0, 500) : null,
      googleId: sub,
      passwordHash: null,
      passwordSalt: null,
      createdAt: nowIso,
      verifiedAt: nowIso,
      lastLoginAt: nowIso,
      lastLoginIp: clientIp(req),
      blocked: false,
      license: null,
    };
    const gKey = googleKey(sub);
    const gWrite = await store.setJSON(gKey, { accountId: id }, { onlyIfNew: true });
    if (!gWrite || !gWrite.modified) throw new HttpError(409, "try_again", "Повтори попытку входа.");
    const mKey = emailKey(email);
    const mWrite = await store.setJSON(mKey, { accountId: id }, { onlyIfNew: true });
    if (!mWrite || !mWrite.modified) {
      await store.delete(gKey).catch(() => {});
      throw new HttpError(409, "email_taken", "Аккаунт с этой почтой уже существует. Войди через email и пароль.");
    }
    try {
      await store.setJSON(ACCOUNT_PREFIX + id, created);
    } catch (error) {
      await store.delete(gKey).catch(() => {});
      await store.delete(mKey).catch(() => {});
      throw error;
    }
    acc = created;
  }
  const session = await createWebSession(acc, req);
  return ok({ session, account: accountView(acc) });
}

async function handleAuthLogout(req) {
  const session = await getWebSession(req);
  if (session) await store.delete(session.sessionKey).catch(() => {});
  return ok({});
}

async function handleAuthMe(req) {
  const session = await getWebSession(req);
  if (!session) throw new HttpError(401, "unauthorized", "Сессия истекла — войди заново.");
  return ok({ account: accountView(session.account) });
}

/* ---------------- device login (browser -> launcher) ---------------- */

function makeUserCode() {
  const bytes = crypto.randomBytes(8);
  let out = "";
  for (const b of bytes) out += USER_CODE_ALPHABET[b % USER_CODE_ALPHABET.length];
  return `${out.slice(0, 4)}-${out.slice(4)}`;
}

function normalizeUserCode(value) {
  const raw = String(value || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
  if (raw.length !== 8) return null;
  for (const ch of raw) if (!USER_CODE_ALPHABET.includes(ch)) return null;
  return `${raw.slice(0, 4)}-${raw.slice(4)}`;
}

async function handleDeviceStart(req) {
  const body = await readBody(req);
  const hwid = String(body.hwid || "").toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(hwid)) {
    throw new HttpError(400, "invalid_hwid", "Не удалось определить код устройства. Перезапусти лаунчер.");
  }
  const deviceCode = crypto.randomBytes(24).toString("base64url");
  const reqKey = deviceRequestKey(deviceCode);
  let userCode = null;
  for (let attempt = 0; attempt < 8; attempt++) {
    const candidate = makeUserCode();
    const write = await store.setJSON(
      DEVICE_CODE_PREFIX + candidate,
      { requestKey: reqKey },
      { onlyIfNew: true }
    );
    if (write && write.modified) {
      userCode = candidate;
      break;
    }
  }
  if (!userCode) throw new HttpError(500, "busy", "Не удалось создать код входа. Попробуй ещё раз.");
  const now = Date.now();
  await store.setJSON(reqKey, {
    hwid,
    userCode,
    status: "pending",
    createdAt: new Date(now).toISOString(),
    expiresAt: new Date(now + DEVICE_REQUEST_TTL_MS).toISOString(),
    ip: clientIp(req),
  });
  return ok({
    deviceCode,
    userCode,
    verifyUrl: `${SITE_URL}/login.html?code=${encodeURIComponent(userCode)}`,
    expiresIn: Math.round(DEVICE_REQUEST_TTL_MS / 1000),
  });
}

async function handleDevicePoll(req) {
  const body = await readBody(req);
  const hwid = String(body.hwid || "").toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(hwid)) {
    throw new HttpError(400, "invalid_hwid", "Не удалось определить код устройства.");
  }
  const deviceCode = String(body.deviceCode || "");
  if (!deviceCode) throw new HttpError(400, "invalid_request", "Не указан код устройства входа.");
  const reqKey = deviceRequestKey(deviceCode);
  const pending = await store.get(reqKey, { type: "json", consistency: "strong" });
  if (!pending) throw new HttpError(410, "expired_token", "Время ожидания входа истекло. Начни вход заново.");
  if (pending.hwid !== hwid) throw new HttpError(403, "hwid_mismatch", "Код входа выдан другому устройству.");
  if (new Date(pending.expiresAt).getTime() <= Date.now()) {
    await store.delete(reqKey).catch(() => {});
    if (pending.userCode) await store.delete(DEVICE_CODE_PREFIX + pending.userCode).catch(() => {});
    throw new HttpError(410, "expired_token", "Время ожидания входа истекло. Начни вход заново.");
  }
  if (pending.status !== "approved") return ok({ status: "pending" });
  const acc = await store.get(ACCOUNT_PREFIX + pending.accountId, { type: "json", consistency: "strong" });
  await store.delete(reqKey).catch(() => {});
  if (pending.userCode) await store.delete(DEVICE_CODE_PREFIX + pending.userCode).catch(() => {});
  if (!acc) throw new HttpError(404, "account_missing", "Аккаунт не найден. Войди заново.");
  if (acc.blocked) throw new HttpError(403, "account_blocked", "Аккаунт заблокирован. Обратись к администратору.");
  const access = issueAccountAccess(acc, hwid);
  return ok({
    status: "approved",
    token: access.token,
    license: access.info,
    account: accountView(acc),
    serverTime: new Date().toISOString(),
  });
}

async function handleDeviceApprove(req) {
  const session = await getWebSession(req);
  if (!session) throw new HttpError(401, "unauthorized", "Войди в аккаунт, чтобы подтвердить вход в лаунчере.");
  if (session.account.blocked) throw new HttpError(403, "account_blocked", "Аккаунт заблокирован. Обратись к администратору.");
  const body = await readBody(req);
  const userCode = normalizeUserCode(body.userCode);
  if (!userCode) throw new HttpError(400, "invalid_code", "Некорректный код входа.");
  const codeKey = DEVICE_CODE_PREFIX + userCode;
  const ref = await store.get(codeKey, { type: "json", consistency: "strong" });
  if (!ref || !ref.requestKey) throw new HttpError(404, "not_found", "Код входа не найден. Запусти вход в лаунчере заново.");
  const reqKey = ref.requestKey;
  const pending = await store.get(reqKey, { type: "json", consistency: "strong" });
  if (!pending) {
    await store.delete(codeKey).catch(() => {});
    throw new HttpError(410, "expired_token", "Код входа устарел. Запусти вход в лаунчере заново.");
  }
  if (new Date(pending.expiresAt).getTime() <= Date.now()) {
    await store.delete(reqKey).catch(() => {});
    await store.delete(codeKey).catch(() => {});
    throw new HttpError(410, "expired_token", "Код входа устарел. Запусти вход в лаунчере заново.");
  }
  if (pending.status === "approved" && pending.accountId && pending.accountId !== session.account.id) {
    throw new HttpError(409, "already_approved", "Этот код входа уже подтверждён другим аккаунтом.");
  }
  pending.status = "approved";
  pending.accountId = session.account.id;
  pending.approvedAt = new Date().toISOString();
  await store.setJSON(reqKey, pending);
  const acc = await store.get(ACCOUNT_PREFIX + session.account.id, { type: "json", consistency: "strong" });
  if (!acc) throw new HttpError(404, "account_missing", "Аккаунт не найден.");
  acc.lastLoginAt = new Date().toISOString();
  acc.lastLoginIp = clientIp(req);
  await store.setJSON(ACCOUNT_PREFIX + acc.id, acc).catch(() => {});
  const access = issueAccountAccess(acc, pending.hwid);
  return ok({ approved: true, account: accountView(acc), license: access.info });
}

/* ---------------- admin auth ---------------- */

const adminLoginAttempts = new Map();

function loginBlocked(ip) {
  const now = Date.now();
  for (const [key, rec] of adminLoginAttempts) if (rec.resetAt <= now) adminLoginAttempts.delete(key);
  const rec = adminLoginAttempts.get(ip);
  return !!rec && rec.count >= 8;
}

function recordLoginFail(ip) {
  const now = Date.now();
  const rec = adminLoginAttempts.get(ip);
  if (!rec || rec.resetAt <= now) adminLoginAttempts.set(ip, { count: 1, resetAt: now + 10 * 60 * 1000 });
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
  adminLoginAttempts.delete(ip);
  return ok(makeSession());
}

/* ---------------- admin endpoints: licenses ---------------- */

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

async function handleAdminLicenses(req, parts, method) {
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
      return fail(409, "bound", "Ключ привязан к компьютеру — удалять его нельзя. Сначала сбрось привязку или отозови ключ.");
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

/* ---------------- admin endpoints: accounts ---------------- */

function parseTerm(body) {
  const raw = body ? body.days : undefined;
  if (
    (body && body.forever === true) ||
    raw === null ||
    raw === undefined ||
    raw === 0 ||
    raw === "0" ||
    raw === "" ||
    raw === "forever"
  ) {
    return { forever: true, days: null };
  }
  const days = Number(raw);
  if (!Number.isInteger(days) || days < 1 || days > 3650) return null;
  return { forever: false, days };
}

function applyGrant(acc, term, noteRaw) {
  const now = Date.now();
  const current = activeLicense(acc.license);
  const note = String(noteRaw || "").trim().slice(0, 120);
  let expiresAt = null;
  let durationDays = null;
  if (term.forever || (current && current.expiresAt == null)) {
    expiresAt = null;
    durationDays = null;
  } else {
    const currentMs = current && current.expiresAt ? new Date(current.expiresAt).getTime() : now;
    const base = Math.max(now, Number.isFinite(currentMs) ? currentMs : now);
    const expires = base + term.days * DAY_MS;
    expiresAt = new Date(expires).toISOString();
    durationDays = Math.ceil((expires - now) / DAY_MS);
  }
  acc.license = {
    grantedAt: new Date(now).toISOString(),
    expiresAt,
    durationDays,
    note: note || (current && current.note) || "",
  };
}

async function mutateAccount(id, mutate) {
  const key = ACCOUNT_PREFIX + id;
  for (let attempt = 0; attempt < 5; attempt++) {
    const res = await store.getWithMetadata(key, { type: "json", consistency: "strong" });
    if (!res || !res.data) return null;
    const acc = res.data;
    mutate(acc);
    const write = await store.setJSON(key, acc, { onlyIfMatch: res.etag });
    if (write.modified) return acc;
  }
  throw new HttpError(409, "busy", "Аккаунт изменён одновременно. Попробуй ещё раз.");
}

async function handleAccountsList() {
  const keys = await listAll(ACCOUNT_PREFIX);
  const records = await Promise.all(keys.map((key) => store.get(key, { type: "json", consistency: "strong" })));
  const accounts = records.filter(Boolean).map(accountView);
  accounts.sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)));
  const stats = { total: accounts.length, licensed: 0, expired: 0, none: 0, blocked: 0 };
  for (const acc of accounts) {
    if (acc.license.active) stats.licensed += 1;
    else if (acc.license.state === "expired") stats.expired += 1;
    else stats.none += 1;
    if (acc.blocked) stats.blocked += 1;
  }
  let guests = 0;
  try {
    guests = (await listAll(GUEST_PREFIX)).length;
  } catch {
    /* ignore */
  }
  return ok({ accounts, stats, guests, serverTime: new Date().toISOString() });
}

async function handleAdminAccounts(req, parts, method) {
  if (parts.length === 3) {
    if (method === "GET") return handleAccountsList();
    return fail(405, "method", "Метод не поддерживается.");
  }

  if (parts.length === 4 && parts[3] === "grant-all") {
    if (method !== "POST") return fail(405, "method", "Метод не поддерживается.");
    const body = await readBody(req);
    const term = parseTerm(body);
    if (!term) {
      return fail(400, "bad_duration", "Срок должен быть целым числом от 1 до 3650 дней или «Навсегда».");
    }
    const keys = await listAll(ACCOUNT_PREFIX);
    const records = await Promise.all(keys.map((key) => store.get(key, { type: "json", consistency: "strong" })));
    let updated = 0;
    for (const acc of records.filter(Boolean)) {
      if (accountLicenseInfo(acc).active) continue;
      applyGrant(acc, term, body.note);
      await store.setJSON(ACCOUNT_PREFIX + acc.id, acc);
      updated += 1;
    }
    return ok({ updated, total: records.filter(Boolean).length });
  }

  const id = accountId(parts[3]);
  if (!id) return fail(400, "bad_id", "Некорректный идентификатор аккаунта.");

  if (parts.length === 4 && method === "DELETE") {
    const acc = await store.get(ACCOUNT_PREFIX + id, { type: "json", consistency: "strong" });
    if (!acc) return fail(404, "not_found", "Аккаунт не найден.");
    await store.delete(ACCOUNT_PREFIX + id);
    const mKey = emailKey(acc.email);
    const mIdx = await store.get(mKey, { type: "json", consistency: "strong" });
    if (mIdx && mIdx.accountId === id) await store.delete(mKey).catch(() => {});
    if (acc.googleId) {
      const gKey = googleKey(acc.googleId);
      const gIdx = await store.get(gKey, { type: "json", consistency: "strong" });
      if (gIdx && gIdx.accountId === id) await store.delete(gKey).catch(() => {});
    }
    return ok({ deleted: id });
  }

  const action = parts[4];
  if (method !== "POST" || !action) return fail(405, "method", "Метод не поддерживается.");
  const body = await readBody(req);

  if (action === "grant") {
    const term = parseTerm(body);
    if (!term) {
      return fail(400, "bad_duration", "Срок должен быть целым числом от 1 до 3650 дней или «Навсегда».");
    }
    const updated = await mutateAccount(id, (acc) => applyGrant(acc, term, body.note));
    if (!updated) return fail(404, "not_found", "Аккаунт не найден.");
    return ok({ account: accountView(updated) });
  }
  if (action === "revoke") {
    const updated = await mutateAccount(id, (acc) => {
      acc.license = null;
    });
    if (!updated) return fail(404, "not_found", "Аккаунт не найден.");
    return ok({ account: accountView(updated) });
  }
  if (action === "block") {
    const blocked = body.blocked !== false;
    const updated = await mutateAccount(id, (acc) => {
      acc.blocked = blocked;
      if (blocked) acc.blockedAt = new Date().toISOString();
      else delete acc.blockedAt;
    });
    if (!updated) return fail(404, "not_found", "Аккаунт не найден.");
    return ok({ account: accountView(updated) });
  }
  return fail(404, "not_found", "Неизвестное действие.");
}

async function handleAdmin(req, url, method) {
  if (!isAdmin(req)) return fail(401, "unauthorized", "Нужно войти заново.");
  const parts = url.pathname.replace(/\/+$/, "").split("/").filter(Boolean);
  // api / admin / licenses|accounts [ / id [ / action ] ]
  if (parts[2] === "licenses") return handleAdminLicenses(req, parts, method);
  if (parts[2] === "accounts") return handleAdminAccounts(req, parts, method);
  return fail(404, "not_found", "Не найдено.");
}

/* ---------------- router ---------------- */

export default async function handler(req) {
  try {
    const url = new URL(req.url);
    const method = req.method.toUpperCase();
    if (method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "access-control-allow-origin": "*",
          "access-control-allow-headers": "content-type, authorization",
          "access-control-allow-methods": "GET, POST, DELETE, OPTIONS",
        },
      });
    }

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
    if (sub === "/api/activate" && method === "POST") return await handleActivate(req);
    if (sub === "/api/refresh" && method === "POST") return await handleRefresh(req);
    if (sub === "/api/guest/start" && method === "POST") return await handleGuestStart(req);
    if (sub === "/api/admin/login" && method === "POST") return await handleLogin(req);
    if (sub === "/api/admin" || sub.startsWith("/api/admin/")) {
      return await handleAdmin(req, new URL(url.origin + sub), method);
    }

    if (sub === "/api/auth/config" && method === "GET") return await handleAuthConfig();
    if (sub === "/api/auth/register" && method === "POST") return await handleAuthRegister(req);
    if (sub === "/api/auth/resend" && method === "POST") return await handleAuthResend(req);
    if (sub === "/api/auth/verify" && method === "POST") return await handleAuthVerify(req);
    if (sub === "/api/auth/login" && method === "POST") return await handleAuthLogin(req);
    if (sub === "/api/auth/google" && method === "POST") return await handleAuthGoogle(req);
    if (sub === "/api/auth/logout" && method === "POST") return await handleAuthLogout(req);
    if (sub === "/api/auth/me" && method === "GET") return await handleAuthMe(req);
    if (sub === "/api/auth/device/start" && method === "POST") return await handleDeviceStart(req);
    if (sub === "/api/auth/device/poll" && method === "POST") return await handleDevicePoll(req);
    if (sub === "/api/auth/device/approve" && method === "POST") return await handleDeviceApprove(req);

    return fail(404, "not_found", "Метод API не найден.");
  } catch (error) {
    if (error instanceof HttpError) return fail(error.status, error.code, error.message);
    console.error("license api error", error);
    return fail(500, "server_error", "Ошибка сервера. Попробуй ещё раз чуть позже.");
  }
}
