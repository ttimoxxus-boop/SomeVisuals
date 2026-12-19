// Generates the Ed25519 key pair used to sign license tokens, a random admin
// password and a random session secret. Files are written to <repo>/.keys/
// which is gitignored. Run once:  node license-server/scripts/gen-keys.mjs
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const dir = path.resolve(here, "..", "..", ".keys");
fs.mkdirSync(dir, { recursive: true });

const write = (name, data) => {
  const file = path.join(dir, name);
  fs.writeFileSync(file, data, { encoding: "utf8" });
  return file;
};
const exists = (name) => fs.existsSync(path.join(dir, name));

if (exists("license-private.pem") && !process.argv.includes("--force")) {
  console.log("Keys already exist in .keys/ (use --force to regenerate).");
  const raw = fs.readFileSync(path.join(dir, "license-public.raw.b64url"), "utf8").trim();
  console.log("public key:", raw);
  process.exit(0);
}

const { publicKey, privateKey } = crypto.generateKeyPairSync("ed25519");
const privatePem = privateKey.export({ type: "pkcs8", format: "pem" }).toString();
const spki = publicKey.export({ type: "spki", format: "der" });
const rawPublic = spki.subarray(spki.length - 32);

write("license-private.pem", privatePem);
write("license-private.pem.b64", Buffer.from(privatePem, "utf8").toString("base64"));
write("license-public.raw.b64url", rawPublic.toString("base64url") + "\n");

if (!exists("admin-password.txt") || process.argv.includes("--force")) {
  // 20 chars from an unambiguous alphabet (~100 bits).
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
  let pw = "";
  for (const b of crypto.randomBytes(20)) pw += alphabet[b % alphabet.length];
  write("admin-password.txt", pw + "\n");
}
if (!exists("session-secret.txt") || process.argv.includes("--force")) {
  write("session-secret.txt", crypto.randomBytes(32).toString("base64url") + "\n");
}

console.log("Wrote keys to", dir);
console.log("public key (raw, base64url):", rawPublic.toString("base64url"));
