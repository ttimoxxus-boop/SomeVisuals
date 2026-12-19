package com.somevisuals.client.license;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Checks the signed license token written by Some Visuals Launcher to
 * {@code %APPDATA%\SomeVisualsLauncher\license.json}.
 *
 * <p>The token is {@code base64url(payload).base64url(signature)} signed with
 * Ed25519 on the license server. Verification uses only the JDK (Ed25519 is
 * built into Java 15+) and the public key baked into this class. No network
 * calls are made here: the launcher is responsible for refreshing the token
 * online, the mod only re-verifies it locally and enforces expiry.</p>
 */
public final class LicenseManager {

    public enum State {
        ACTIVE,
        MISSING,
        INVALID,
        HWID_MISMATCH,
        EXPIRED,
        OFFLINE_EXPIRED,
        ERROR
    }

    public record Status(
            State state,
            String message,
            String keyMasked,
            boolean perpetual,
            long expiresAt,
            long daysLeft,
            long tokenExpiresAt,
            String hwidShort
    ) {
        public boolean licensed() {
            return state == State.ACTIVE;
        }

        public boolean hasInfo() {
            return state == State.ACTIVE || state == State.EXPIRED || state == State.OFFLINE_EXPIRED;
        }
    }

    /** Raw 32-byte Ed25519 public key (base64url, no padding). */
    private static final String PUBLIC_KEY_B64 = "DnNIAjcrQhrDHbU1RlwqW4I9jzhMjeUT42ifxzUMAcI";

    /** DER prefix of an X.509 SubjectPublicKeyInfo wrapping a raw Ed25519 key. */
    private static final byte[] SPKI_PREFIX = {
            0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00
    };

    private static final long RECHECK_INTERVAL_MS = 5_000L;
    private static final long HWID_RETRY_MS = 10_000L;
    private static final long DAY_SECONDS = 86_400L;

    private static volatile Status current = new Status(
            State.ERROR, "Проверка лицензии…", null, false, 0L, 0L, 0L, "");
    private static volatile String cachedHwid;
    private static long nextCheckAt;
    private static long nextHwidAt;

    private LicenseManager() {
    }

    public static boolean isLicensed() {
        return current.licensed();
    }

    public static Status status() {
        return current;
    }

    /** Called once when the client starts. */
    public static synchronized void initialize() {
        nextCheckAt = 0L;
        refresh();
    }

    /** Cheap periodic re-check driven from the client tick. */
    public static void tick() {
        long now = System.currentTimeMillis();
        if (now >= nextCheckAt) {
            refresh();
        }
    }

    /** Re-reads the token file and re-verifies signature, HWID and expiry. */
    public static synchronized void refresh() {
        long nowMs = System.currentTimeMillis();
        nextCheckAt = nowMs + RECHECK_INTERVAL_MS;
        long now = nowMs / 1000L;
        try {
            String id = resolveHwid(nowMs);
            if (id == null) {
                current = new Status(State.ERROR,
                        "Не удалось определить код устройства. Перезапусти игру через лаунчер Some Visuals.",
                        null, false, 0L, 0L, 0L, "");
                return;
            }
            String shortId = id.substring(0, 8);

            Path file = tokenFile();
            if (file == null || !Files.isRegularFile(file)) {
                current = missing(shortId);
                return;
            }
            String raw;
            try {
                raw = Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception e) {
                current = missing(shortId);
                return;
            }
            if (raw.startsWith("\uFEFF")) raw = raw.substring(1);

            JsonObject root;
            String token;
            try {
                root = JsonParser.parseString(raw).getAsJsonObject();
                token = root.get("token").getAsString();
            } catch (Exception e) {
                current = new Status(State.INVALID,
                        "Сохранённые данные ключа повреждены. Открой лаунчер Some Visuals и активируй ключ заново.",
                        null, false, 0L, 0L, 0L, shortId);
                return;
            }
            if (token == null || token.isBlank()) {
                current = missing(shortId);
                return;
            }

            JsonObject payload = verifiedPayload(token);
            if (payload == null) {
                current = new Status(State.INVALID,
                        "Сохранённый ключ не подходит этому компьютеру. Активируй ключ заново в лаунчере Some Visuals.",
                        null, false, 0L, 0L, 0L, shortId);
                return;
            }

            int version = payload.has("v") ? payload.get("v").getAsInt() : -1;
            String tokenHwid = payload.has("hwid") && payload.get("hwid").isJsonPrimitive()
                    ? payload.get("hwid").getAsString() : "";
            if (version != 1) {
                current = new Status(State.INVALID,
                        "Сохранённый ключ не подходит этому компьютеру. Активируй ключ заново в лаунчере Some Visuals.",
                        null, false, 0L, 0L, 0L, shortId);
                return;
            }
            if (!id.equals(tokenHwid)) {
                current = new Status(State.HWID_MISMATCH,
                        "Ключ привязан к другому компьютеру. Активируй ключ на этом ПК в лаунчере Some Visuals.",
                        null, false, 0L, 0L, 0L, shortId);
                return;
            }

            Long exp = payload.has("exp") && !payload.get("exp").isJsonNull()
                    ? payload.get("exp").getAsLong() : null;
            long tokExp = payload.has("tokExp") && !payload.get("tokExp").isJsonNull()
                    ? payload.get("tokExp").getAsLong() : 0L;

            String keyMasked = null;
            if (root.has("info") && root.get("info").isJsonObject()) {
                JsonObject info = root.getAsJsonObject("info");
                if (info.has("keyMasked") && info.get("keyMasked").isJsonPrimitive()) {
                    keyMasked = info.get("keyMasked").getAsString();
                }
            }

            boolean perpetual = exp == null;
            long expiresAt = perpetual ? 0L : exp;
            long daysLeft = perpetual ? 0L : Math.max(0L, (long) Math.ceil((expiresAt - now) / (double) DAY_SECONDS));

            if (!perpetual && now >= expiresAt) {
                current = new Status(State.EXPIRED,
                        "Срок действия лицензии истёк. Продли лицензию или введи новый ключ в лаунчере Some Visuals.",
                        keyMasked, false, expiresAt, 0L, tokExp, shortId);
                return;
            }
            if (now >= tokExp) {
                current = new Status(State.OFFLINE_EXPIRED,
                        "Нужна проверка лицензии онлайн. Открой лаунчер Some Visuals с интернетом и нажми «Проверить сейчас».",
                        keyMasked, perpetual, expiresAt, daysLeft, tokExp, shortId);
                return;
            }

            current = new Status(State.ACTIVE, "", keyMasked, perpetual, expiresAt, daysLeft, tokExp, shortId);
        } catch (Throwable error) {
            current = new Status(State.ERROR,
                    "Ошибка проверки лицензии. Перезапусти игру через лаунчер Some Visuals.",
                    null, false, 0L, 0L, 0L, "");
        }
    }

    private static Status missing(String shortId) {
        return new Status(State.MISSING,
                "Лицензия не активирована. Открой лаунчер Some Visuals, раздел «Лицензия», и введи ключ.",
                null, false, 0L, 0L, 0L, shortId);
    }

    /* ---------------- token verification ---------------- */

    private static JsonObject verifiedPayload(String token) {
        try {
            int dot = token.indexOf('.');
            if (dot <= 0 || dot != token.lastIndexOf('.') || dot >= token.length() - 1) return null;
            String payloadB64 = token.substring(0, dot);
            String sigB64 = token.substring(dot + 1);
            byte[] payloadBytes = Base64.getUrlDecoder().decode(payloadB64);
            byte[] sigBytes = Base64.getUrlDecoder().decode(sigB64);
            if (sigBytes.length != 64) return null;

            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(publicKey());
            verifier.update(payloadB64.getBytes(StandardCharsets.US_ASCII));
            if (!verifier.verify(sigBytes)) return null;

            return JsonParser.parseString(new String(payloadBytes, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }

    private static PublicKey publicKey() throws Exception {
        byte[] raw = Base64.getUrlDecoder().decode(PUBLIC_KEY_B64);
        byte[] spki = new byte[SPKI_PREFIX.length + raw.length];
        System.arraycopy(SPKI_PREFIX, 0, spki, 0, SPKI_PREFIX.length);
        System.arraycopy(raw, 0, spki, SPKI_PREFIX.length, raw.length);
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(spki));
    }

    /* ---------------- device id ---------------- */

    private static String resolveHwid(long nowMs) {
        String cached = cachedHwid;
        if (cached != null) return cached;
        if (nowMs < nextHwidAt) return null;
        nextHwidAt = nowMs + HWID_RETRY_MS;
        String guid = machineGuid();
        if (guid == null) return null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(("sv-hwid-v1|" + guid.trim().toLowerCase(Locale.ROOT))
                    .getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            cachedHwid = sb.toString();
            return cachedHwid;
        } catch (Exception e) {
            return null;
        }
    }

    private static String machineGuid() {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    "reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid");
            builder.redirectErrorStream(true);
            process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(6, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            for (String line : output.split("\\R")) {
                int idx = line.indexOf("REG_SZ");
                if (idx >= 0) {
                    String value = line.substring(idx + "REG_SZ".length()).trim();
                    if (!value.isEmpty()) return value;
                }
            }
        } catch (Exception ignored) {
            // fall through
        } finally {
            if (process != null) process.destroy();
        }
        return null;
    }

    private static Path tokenFile() {
        String appdata = System.getenv("APPDATA");
        if (appdata != null && !appdata.isBlank()) {
            return Paths.get(appdata, "SomeVisualsLauncher", "license.json");
        }
        String home = System.getProperty("user.home", "");
        if (home.isBlank()) return null;
        return Paths.get(home, "AppData", "Roaming", "SomeVisualsLauncher", "license.json");
    }
}
