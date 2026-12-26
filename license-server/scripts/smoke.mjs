// End-to-end smoke test of the license API. Uses the admin password from
// <repo>/.keys/admin-password.txt and removes all licenses it creates.
// Usage: node license-server/scripts/smoke.mjs [baseUrl]
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const base = (process.argv[2] || "https://somevisuals.netlify.app").replace(/\/+$/, "");
const here = path.dirname(fileURLToPath(import.meta.url));
const keysDir = path.resolve(here, "..", "..", ".keys");
const password = fs.readFileSync(path.join(keysDir, "admin-password.txt"), "utf8").trim();
const publicRaw = Buffer.from(fs.readFileSync(path.join(keysDir, "license-public.raw.b64url"), "utf8").trim(), "base64url");
const spkiPrefix = Buffer.from("302a300506032b6570032100", "hex");
const publicKey = crypto.createPublicKey({ key: Buffer.concat([spkiPrefix, publicRaw]), format: "der", type: "spki" });

let passed = 0;
function check(name, cond, detail = "") {
  if (!cond) {
    console.error(`FAIL  ${name} ${detail}`);
    process.exitCode = 1;
  } else {
    passed += 1;
    console.log(`ok    ${name}`);
  }
}

async function call(method, url, body, token) {
  const headers = {};
  if (body !== undefined) headers["content-type"] = "application/json";
  if (token) headers.authorization = `Bearer ${token}`;
  const res = await fetch(base + url, { method, headers, body: body !== undefined ? JSON.stringify(body) : undefined });
  let data = null;
  try { data = await res.json(); } catch { /* ignore */ }
  return { status: res.status, data };
}

function decodeToken(token) {
  const [b64, sig] = token.split(".");
  const good = crypto.verify(null, Buffer.from(b64, "ascii"), publicKey, Buffer.from(sig, "base64url"));
  return { good, payload: JSON.parse(Buffer.from(b64, "base64url").toString("utf8")) };
}

const hwid1 = crypto.createHash("sha256").update("smoke-device-1").digest("hex");
const hwid2 = crypto.createHash("sha256").update("smoke-device-2").digest("hex");
const hwidGuest = crypto.createHash("sha256").update("smoke-guest-device-1").digest("hex");
const createdIds = [];
const createdAccounts = [];

try {
  const health = await call("GET", "/api/health");
  check("health", health.status === 200 && health.data.ok === true);

  const bad = await call("POST", "/api/admin/login", { password: "wrong-password" });
  check("login rejects wrong password", bad.status === 401 && bad.data.ok === false);

  const login = await call("POST", "/api/admin/login", { password });
  check("admin login", login.status === 200 && !!login.data.token, JSON.stringify(login.data));
  const admin = login.data.token;

  const unauth = await call("GET", "/api/admin/licenses");
  check("admin list requires auth", unauth.status === 401);
  const forged = await call("GET", "/api/admin/licenses", undefined, "a1.eyJzdWIiOiJhZG1pbiJ9.invalid");
  check("admin list rejects forged token", forged.status === 401);

  const create = await call("POST", "/api/admin/licenses", { durationDays: 30, note: "smoke test", count: 1 }, admin);
  const lic = create.data && create.data.licenses && create.data.licenses[0];
  check("create 30d license", create.status === 200 && lic && /^SV(-[0-9A-Z]{5}){4}$/.test(lic.key), JSON.stringify(create.data));
  if (!lic) throw new Error("no license created");
  createdIds.push(lic.id);
  check("new license is unused", lic.state === "unused" && lic.durationDays === 30);

  const badFormat = await call("POST", "/api/activate", { key: "SV-BAD", hwid: hwid1 });
  check("activate rejects bad format", badFormat.status === 400 && badFormat.data.error === "invalid_format");

  const missing = await call("POST", "/api/activate", { key: "SV-00000-00000-00000-00000", hwid: hwid1 });
  check("activate rejects unknown key", missing.status === 404 && missing.data.error === "invalid_key");

  // Lowercase, no dashes, O->0 style normalization should still work.
  const messy = "  " + lic.key.toLowerCase().replace(/-/g, " ") + " ";
  const act = await call("POST", "/api/activate", { key: messy, hwid: hwid1 });
  check("first activation succeeds", act.status === 200 && !!act.data.token, JSON.stringify(act.data));
  const token1 = act.data.token;
  const dec1 = decodeToken(token1);
  check("token signature verifies with public key", dec1.good === true);
  check("token bound to hwid1 and 30d expiry",
    dec1.payload.hwid === hwid1 && dec1.payload.id === lic.id && dec1.payload.plan === 30 &&
    dec1.payload.exp - dec1.payload.iat === 30 * 86400 && dec1.payload.tokExp - dec1.payload.iat === 72 * 3600,
    JSON.stringify(dec1.payload));
  check("license expiresAt ~30 days ahead",
    Math.abs(new Date(act.data.license.expiresAt).getTime() - Date.now() - 30 * 86400000) < 60000,
    act.data.license.expiresAt);

  const stolen = await call("POST", "/api/activate", { key: lic.key, hwid: hwid2 });
  check("second PC is rejected (anti-sharing)", stolen.status === 409 && stolen.data.error === "already_activated", JSON.stringify(stolen.data));

  const again = await call("POST", "/api/activate", { key: lic.key, hwid: hwid1 });
  check("same PC can re-activate", again.status === 200 && !!again.data.token);

  const refresh = await call("POST", "/api/refresh", { token: token1, hwid: hwid1 });
  check("refresh on same PC succeeds", refresh.status === 200 && !!refresh.data.token);
  const wrongHwidRefresh = await call("POST", "/api/refresh", { token: token1, hwid: hwid2 });
  check("refresh from another PC rejected", wrongHwidRefresh.status === 403 && wrongHwidRefresh.data.error === "hwid_mismatch");

  const tampered = token1.slice(0, -3) + (token1.endsWith("AAA") ? "BBB" : "AAA");
  const badToken = await call("POST", "/api/refresh", { token: tampered, hwid: hwid1 });
  check("tampered token rejected", badToken.status === 401 && badToken.data.error === "invalid_token");

  const list = await call("GET", "/api/admin/licenses", undefined, admin);
  const found = list.data.licenses.find((x) => x.id === lic.id);
  check("admin list shows active bound license", list.status === 200 && found && found.state === "active" && found.boundHwid === hwid1);
  check("stats include the license", list.data.stats.total >= 1 && list.data.stats.active >= 1);

  const reset = await call("POST", `/api/admin/licenses/${lic.id}/reset`, {}, admin);
  check("admin reset binding", reset.status === 200 && reset.data.license.boundHwid === null && reset.data.license.expiresAt === lic.expiresAt ? true : reset.status === 200 && reset.data.license.boundHwid === null);

  const rebind = await call("POST", "/api/activate", { key: lic.key, hwid: hwid2 });
  check("after reset key activates on new PC", rebind.status === 200 && !!rebind.data.token, JSON.stringify(rebind.data));
  const token2 = rebind.data.token;
  const oldToken = await call("POST", "/api/refresh", { token: token1, hwid: hwid1 });
  check("old PC token no longer refreshes", oldToken.status === 403 && oldToken.data.error === "hwid_mismatch");

  const revoke = await call("POST", `/api/admin/licenses/${lic.id}/revoke`, { revoked: true }, admin);
  check("admin revoke", revoke.status === 200 && revoke.data.license.revoked === true && revoke.data.license.state === "revoked");
  const revoked = await call("POST", "/api/refresh", { token: token2, hwid: hwid2 });
  check("revoked license refresh rejected", revoked.status === 403 && revoked.data.error === "revoked");

  const restore = await call("POST", `/api/admin/licenses/${lic.id}/revoke`, { revoked: false }, admin);
  check("admin restore", restore.status === 200 && restore.data.license.revoked === false);

  const before = new Date(restore.data.license.expiresAt).getTime();
  const extend = await call("POST", `/api/admin/licenses/${lic.id}/extend`, { days: 30 }, admin);
  const after = new Date(extend.data.license.expiresAt).getTime();
  check("admin extend +30d", extend.status === 200 && Math.abs(after - before - 30 * 86400000) < 1000);

  // Perpetual key
  const forever = await call("POST", "/api/admin/licenses", { durationDays: null, note: "smoke forever", count: 2 }, admin);
  check("create perpetual keys", forever.status === 200 && forever.data.licenses.length === 2 && forever.data.licenses.every((l) => l.durationDays === null));
  for (const l of forever.data.licenses || []) createdIds.push(l.id);
  const f = forever.data.licenses[0];
  const fAct = await call("POST", "/api/activate", { key: f.key, hwid: hwid1 });
  const fDec = decodeToken(fAct.data.token);
  check("perpetual activation has no expiry", fAct.status === 200 && fDec.good && fDec.payload.exp === null && fAct.data.license.perpetual === true);
  check("perpetual extend is a no-op", (await call("POST", `/api/admin/licenses/${f.id}/extend`, { days: 5 }, admin)).status === 200);

  // Expired license
  const short = await call("POST", "/api/admin/licenses", { durationDays: 1, note: "smoke short", count: 1 }, admin);
  const s = short.data.licenses[0];
  createdIds.push(s.id);
  // Expire artificially is not possible through the API, so verify validation of duration instead.
  const badDuration = await call("POST", "/api/admin/licenses", { durationDays: -5, count: 1 }, admin);
  check("rejects invalid duration", badDuration.status === 400 && badDuration.data.error === "bad_duration");

  // ---------- auth config ----------
  const cfg = await call("GET", "/api/auth/config");
  check("auth config shape", cfg.status === 200 && cfg.data.ok === true && cfg.data.siteUrl === "https://some-visuals.netlify.app" && typeof cfg.data.emailConfigured === "boolean" && typeof cfg.data.googleEnabled === "boolean");

  // ---------- account registration / email code ----------
  let webSession = null;
  let accountId = null;
  let testEmail = "";
  const testPassword = "SmokePass123!";
  if (!cfg.data.emailConfigured) {
    console.log("skip  account email flow (SMTP credentials are not configured)");
  } else {
    const stamp = Date.now();
    testEmail = `smoke${stamp}@example.com`;
    const reg = await call("POST", "/api/auth/register", { email: testEmail, password: testPassword, name: "Smoke Tester" });
    const devCode = reg.data && reg.data.devCode;
    check("register creates pending email verification", reg.status === 200 && reg.data.pending === true && reg.data.email === testEmail && typeof reg.data.retryAfter === "number", JSON.stringify(reg.data));
    const dupReg = await call("POST", "/api/auth/register", { email: testEmail, password: testPassword });
    check("duplicate pending register rejected", [409, 429].includes(dupReg.status) && ["email_taken", "too_soon"].includes(dupReg.data.error), JSON.stringify(dupReg.data));
    const tooSoon = await call("POST", "/api/auth/resend", { email: testEmail });
    check("resend cooldown enforced", tooSoon.status === 429 && tooSoon.data.error === "too_soon", JSON.stringify(tooSoon.data));
    if (devCode) {
      const wrongCode = devCode === "000000" ? "111111" : "000000";
      const badCode = await call("POST", "/api/auth/verify", { email: testEmail, code: wrongCode });
      check("verify rejects wrong code", badCode.status === 400 && badCode.data.error === "bad_code", JSON.stringify(badCode.data));
      const verify = await call("POST", "/api/auth/verify", { email: testEmail, code: devCode });
      webSession = verify.data && verify.data.session && verify.data.session.token;
      accountId = verify.data && verify.data.account && verify.data.account.id;
      check("verify creates account and web session", verify.status === 200 && !!webSession && !!accountId && verify.data.account.email === testEmail && verify.data.account.provider === "email" && verify.data.account.emailVerified === true, JSON.stringify(verify.data));
      if (accountId) createdAccounts.push(accountId);
    } else {
      console.log("skip  email verification flow (code is delivered to the mailbox, not to the API)");
    }
  }

  const meNoAuth = await call("GET", "/api/auth/me");
  check("me requires session", meNoAuth.status === 401);

  if (webSession && accountId) {
    const me = await call("GET", "/api/auth/me", undefined, webSession);
    check("me returns account with no license", me.status === 200 && me.data.account.id === accountId && me.data.account.license.state === "none" && me.data.account.license.active === false, JSON.stringify(me.data));

    const wrongPass = await call("POST", "/api/auth/login", { email: testEmail, password: "wrong-password" });
    check("login rejects wrong password", wrongPass.status === 401 && wrongPass.data.error === "bad_credentials");
    const login2 = await call("POST", "/api/auth/login", { email: testEmail, password: testPassword });
    check("email login succeeds", login2.status === 200 && !!login2.data.session.token && login2.data.account.id === accountId);
    webSession = login2.data.session.token;

    // ---------- device login flow ----------
    const devStart = await call("POST", "/api/auth/device/start", { hwid: hwid1 });
    check("device/start returns codes and verify url", devStart.status === 200 && !!devStart.data.deviceCode && /^[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(devStart.data.userCode || "") && devStart.data.verifyUrl === `https://some-visuals.netlify.app/login.html?code=${encodeURIComponent(devStart.data.userCode)}` && devStart.data.expiresIn === 600, JSON.stringify(devStart.data));
    const devPending = await call("POST", "/api/auth/device/poll", { deviceCode: devStart.data.deviceCode, hwid: hwid1 });
    check("device/poll pending before approval", devPending.status === 200 && devPending.data.status === "pending", JSON.stringify(devPending.data));
    const devApproveNoAuth = await call("POST", "/api/auth/device/approve", { userCode: devStart.data.userCode });
    check("device/approve requires web session", devApproveNoAuth.status === 401);
    const devApprove = await call("POST", "/api/auth/device/approve", { userCode: devStart.data.userCode }, webSession);
    check("device/approve succeeds", devApprove.status === 200 && devApprove.data.approved === true && devApprove.data.account.id === accountId && devApprove.data.license.kind === "account" && devApprove.data.license.licenseActive === false, JSON.stringify(devApprove.data));
    const devPoll = await call("POST", "/api/auth/device/poll", { deviceCode: devStart.data.deviceCode, hwid: hwid1 });
    const accountToken1 = devPoll.data && devPoll.data.token;
    check("device/poll returns account token", devPoll.status === 200 && devPoll.data.status === "approved" && !!accountToken1 && devPoll.data.account.id === accountId && devPoll.data.license.licenseActive === false, JSON.stringify(devPoll.data));
    if (accountToken1) {
      const decNoLic = decodeToken(accountToken1);
      check("account no-license token claims lic=false, exp=0, kind=account", decNoLic.good && decNoLic.payload.kind === "account" && decNoLic.payload.lic === false && decNoLic.payload.exp === 0 && decNoLic.payload.tokExp > decNoLic.payload.iat, JSON.stringify(decNoLic.payload));
      const refreshNoLic = await call("POST", "/api/refresh", { token: accountToken1, hwid: hwid1 });
      const decRefreshNoLic = refreshNoLic.data && refreshNoLic.data.token && decodeToken(refreshNoLic.data.token);
      check("refresh account without license keeps lic=false", refreshNoLic.status === 200 && decRefreshNoLic && decRefreshNoLic.good && decRefreshNoLic.payload.lic === false && decRefreshNoLic.payload.exp === 0, JSON.stringify(refreshNoLic.data));
    }
    const devPollAgain = await call("POST", "/api/auth/device/poll", { deviceCode: devStart.data.deviceCode, hwid: hwid1 });
    check("device login code is single-use", devPollAgain.status === 410 && devPollAgain.data.error === "expired_token", JSON.stringify(devPollAgain.data));

    // ---------- admin account license management ----------
    const accList = await call("GET", "/api/admin/accounts", undefined, admin);
    const listed = accList.data && accList.data.accounts && accList.data.accounts.find((a) => a.id === accountId);
    check("admin accounts list contains account", accList.status === 200 && !!listed && listed.license.state === "none" && accList.data.stats.total >= 1 && typeof accList.data.guests === "number", JSON.stringify(accList.data && accList.data.stats));
    const grant30 = await call("POST", `/api/admin/accounts/${accountId}/grant`, { days: 30, note: "smoke grant" }, admin);
    const grantLic = grant30.data && grant30.data.account && grant30.data.account.license;
    check("admin grant +30d to account", grant30.status === 200 && grantLic && grantLic.active === true && grantLic.state === "active" && grantLic.daysLeft === 30 && grantLic.note === "smoke grant", JSON.stringify(grantLic));
    if (accountToken1) {
      const refreshLic = await call("POST", "/api/refresh", { token: accountToken1, hwid: hwid1 });
      const decLic = refreshLic.data && refreshLic.data.token && decodeToken(refreshLic.data.token);
      check("refresh account with active license returns licensed token", refreshLic.status === 200 && decLic && decLic.good && decLic.payload.kind === "account" && decLic.payload.lic === true && Number.isInteger(decLic.payload.exp) && decLic.payload.exp > decLic.payload.iat + 29 * 86400, JSON.stringify(decLic && decLic.payload));
      const accountToken2 = refreshLic.data.token;
      const revokeAcc = await call("POST", `/api/admin/accounts/${accountId}/revoke`, {}, admin);
      check("admin revoke account license", revokeAcc.status === 200 && revokeAcc.data.account.license.state === "none" && revokeAcc.data.account.license.active === false);
      const refreshAfterRevoke = await call("POST", "/api/refresh", { token: accountToken2, hwid: hwid1 });
      const decRevoked = refreshAfterRevoke.data && refreshAfterRevoke.data.token && decodeToken(refreshAfterRevoke.data.token);
      check("refresh after revoke returns no-license token", refreshAfterRevoke.status === 200 && decRevoked && decRevoked.good && decRevoked.payload.lic === false && decRevoked.payload.exp === 0);
    }
    const grantForever = await call("POST", `/api/admin/accounts/${accountId}/grant`, { days: null }, admin);
    check("admin grant perpetual to account", grantForever.status === 200 && grantForever.data.account.license.active === true && grantForever.data.account.license.perpetual === true && grantForever.data.account.license.expiresAt === null, JSON.stringify(grantForever.data.account.license));

    // ---------- block / unblock ----------
    const blockAcc = await call("POST", `/api/admin/accounts/${accountId}/block`, { blocked: true }, admin);
    check("admin block account", blockAcc.status === 200 && blockAcc.data.account.blocked === true);
    const blockedLogin = await call("POST", "/api/auth/login", { email: testEmail, password: testPassword });
    check("blocked account cannot log in", blockedLogin.status === 403 && blockedLogin.data.error === "account_blocked", JSON.stringify(blockedLogin.data));
    const unblockAcc = await call("POST", `/api/admin/accounts/${accountId}/block`, { blocked: false }, admin);
    check("admin unblock account", unblockAcc.status === 200 && unblockAcc.data.account.blocked === false);

    // ---------- logout ----------
    const logout = await call("POST", "/api/auth/logout", {}, webSession);
    check("logout succeeds", logout.status === 200 && logout.data.ok === true);
    const meAfterLogout = await call("GET", "/api/auth/me", undefined, webSession);
    check("session invalid after logout", meAfterLogout.status === 401);
  }

  // ---------- google token validation endpoint ----------
  const badGoogle = await call("POST", "/api/auth/google", { credential: "not-a-jwt" });
  check("google endpoint rejects bad/missing config", [400, 503].includes(badGoogle.status) && ["invalid_google_token", "google_not_configured"].includes(badGoogle.data.error), JSON.stringify(badGoogle.data));

  // ---------- guest 3-day trial ----------
  const badGuest = await call("POST", "/api/guest/start", { hwid: "not-a-hwid" });
  check("guest/start validates hwid", badGuest.status === 400 && badGuest.data.error === "invalid_hwid");
  const guest1 = await call("POST", "/api/guest/start", { hwid: hwidGuest });
  const decGuest = guest1.data && guest1.data.token && decodeToken(guest1.data.token);
  check("guest/start issues 3-day guest token", guest1.status === 200 && decGuest && decGuest.good && decGuest.payload.kind === "guest" && decGuest.payload.plan === 3 && decGuest.payload.exp - decGuest.payload.iat > 2.9 * 86400 && decGuest.payload.exp - decGuest.payload.iat <= 3 * 86400, JSON.stringify(decGuest && decGuest.payload));
  check("guest license info shape", guest1.status === 200 && guest1.data.license.kind === "guest" && guest1.data.license.keyMasked === "Гостевой доступ" && guest1.data.license.durationDays === 3 && guest1.data.license.perpetual === false);
  const guest2 = await call("POST", "/api/guest/start", { hwid: hwidGuest });
  const decGuest2 = guest2.data && guest2.data.token && decodeToken(guest2.data.token);
  check("guest/start on same PC resumes same trial", guest2.status === 200 && decGuest2 && decGuest2.good && decGuest && decGuest2.payload.id === decGuest.payload.id);
  if (guest1.data && guest1.data.token) {
    const guestRefresh = await call("POST", "/api/refresh", { token: guest1.data.token, hwid: hwidGuest });
    const decGuestRefresh = guestRefresh.data && guestRefresh.data.token && decodeToken(guestRefresh.data.token);
    check("guest token refreshes on same PC", guestRefresh.status === 200 && decGuestRefresh && decGuestRefresh.good && decGuestRefresh.payload.kind === "guest", JSON.stringify(guestRefresh.data));
    const guestWrongHwid = await call("POST", "/api/refresh", { token: guest1.data.token, hwid: hwid2 });
    check("guest token rejected on another PC", guestWrongHwid.status === 403 && guestWrongHwid.data.error === "hwid_mismatch");
  }
} catch (error) {
  console.error("SMOKE ERROR", error);
  process.exitCode = 1;
} finally {
  try {
    const login = await call("POST", "/api/admin/login", { password });
    const admin = login.data && login.data.token;
    if (admin) {
      for (const id of createdIds) await call("DELETE", `/api/admin/licenses/${id}`, undefined, admin);
      console.log(`cleaned up ${createdIds.length} test license(s)`);
      for (const id of createdAccounts) await call("DELETE", `/api/admin/accounts/${id}`, undefined, admin);
      if (createdAccounts.length) console.log(`cleaned up ${createdAccounts.length} test account(s)`);
    }
  } catch (error) {
    console.error("cleanup failed", error);
  }
  console.log(`\n${passed} check(s) passed${process.exitCode ? " (with failures)" : ""}`);
}
