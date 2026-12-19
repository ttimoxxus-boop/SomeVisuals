use crate::store;
use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine as _};
use ed25519_dalek::{Signature, VerifyingKey};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

pub const API_BASE: &str = "https://somevisuals.netlify.app";
const LICENSE_PUBKEY_B64: &str = "DnNIAjcrQhrDHbU1RlwqW4I9jzhMjeUT42ifxzUMAcI";
const TOKEN_TTL_NOTE: &str = "Проверка лицензии требует интернета не реже раза в 3 дня.";

#[derive(Serialize, Deserialize, Clone)]
struct SavedLicense {
    token: String,
    #[serde(default)]
    info: Value,
    #[serde(default)]
    saved_at: i64,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Claims {
    v: u32,
    #[allow(dead_code)]
    id: String,
    hwid: String,
    /// License expiry (unix seconds); `None` means perpetual.
    exp: Option<i64>,
    /// Offline token expiry (unix seconds).
    tok_exp: i64,
    /// Duration in days at purchase; 0 means perpetual.
    #[serde(default)]
    plan: i64,
}

enum ApiError {
    Network(#[allow(dead_code)] String),
    Api {
        #[allow(dead_code)]
        status: u16,
        code: String,
        message: String,
    },
}

fn unix_now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

fn hex(bytes: &[u8]) -> String {
    const DIGITS: &[u8; 16] = b"0123456789abcdef";
    let mut out = String::with_capacity(bytes.len() * 2);
    for byte in bytes {
        out.push(DIGITS[(byte >> 4) as usize] as char);
        out.push(DIGITS[(byte & 0x0f) as usize] as char);
    }
    out
}

fn iso_utc(secs: i64) -> String {
    let days = secs.div_euclid(86_400);
    let rem = secs.rem_euclid(86_400);
    let z = days + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365;
    let mut year = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let day = doy - (153 * mp + 2) / 5 + 1;
    let month = if mp < 10 { mp + 3 } else { mp - 9 };
    if month <= 2 {
        year += 1;
    }
    format!(
        "{:04}-{:02}-{:02}T{:02}:{:02}:{:02}Z",
        year,
        month,
        day,
        rem / 3600,
        (rem % 3600) / 60,
        rem % 60
    )
}

/* ---------------- hardware id ---------------- */

#[cfg(windows)]
fn machine_guid() -> Option<String> {
    use std::os::windows::process::CommandExt;
    let out = std::process::Command::new("reg")
        .args([
            "query",
            r"HKLM\SOFTWARE\Microsoft\Cryptography",
            "/v",
            "MachineGuid",
        ])
        .creation_flags(0x0800_0000)
        .output()
        .ok()?;
    if !out.status.success() {
        return None;
    }
    let text = String::from_utf8_lossy(&out.stdout);
    for line in text.lines() {
        if let Some(pos) = line.find("REG_SZ") {
            let value = line[pos + "REG_SZ".len()..].trim();
            if !value.is_empty() {
                return Some(value.to_string());
            }
        }
    }
    None
}

#[cfg(not(windows))]
fn machine_guid() -> Option<String> {
    std::env::var("HOSTNAME").ok()
}

pub fn hwid() -> Result<String, String> {
    let guid = machine_guid()
        .ok_or_else(|| "Не удалось определить код устройства. Перезапусти лаунчер.".to_string())?;
    let mut hasher = Sha256::new();
    hasher.update(b"sv-hwid-v1|");
    hasher.update(guid.trim().to_lowercase().as_bytes());
    Ok(hex(&hasher.finalize()))
}

/* ---------------- storage ---------------- */

fn saved_path() -> Result<std::path::PathBuf, String> {
    Ok(store::root()?.join("license.json"))
}

fn backup_path() -> Option<std::path::PathBuf> {
    if let Some(dir) = std::env::var_os("LOCALAPPDATA") {
        return Some(
            std::path::PathBuf::from(dir)
                .join("SomeVisualsLauncher")
                .join("license-backup.json"),
        );
    }
    saved_path().ok().map(|path| path.with_file_name("license-backup.json"))
}

fn read_saved_from(path: &std::path::Path) -> Option<SavedLicense> {
    let raw = std::fs::read_to_string(path).ok()?;
    serde_json::from_str(raw.trim_start_matches('\u{feff}')).ok()
}

fn load_saved() -> Option<SavedLicense> {
    let path = saved_path().ok()?;
    if let Some(saved) = read_saved_from(&path) {
        return Some(saved);
    }
    // The main file is missing or damaged: restore it from the backup copy,
    // which lives outside the launcher's main data folder.
    let backup = backup_path()?;
    let saved = read_saved_from(&backup)?;
    let data = serde_json::to_vec_pretty(&saved).ok()?;
    let _ = store::write_atomic(&path, &data);
    Some(saved)
}

fn save_saved(saved: &SavedLicense) -> Result<(), String> {
    let data = serde_json::to_vec_pretty(saved).map_err(store::error)?;
    store::write_atomic(&saved_path()?, &data)?;
    if let Some(backup) = backup_path() {
        let _ = store::write_atomic(&backup, &data);
    }
    Ok(())
}

fn clear_saved() {
    if let Ok(path) = saved_path() {
        let _ = std::fs::remove_file(path);
    }
    if let Some(backup) = backup_path() {
        let _ = std::fs::remove_file(backup);
    }
}

/* ---------------- token verification ---------------- */

fn public_key() -> Option<VerifyingKey> {
    let raw = URL_SAFE_NO_PAD.decode(LICENSE_PUBKEY_B64).ok()?;
    let bytes: [u8; 32] = raw.try_into().ok()?;
    VerifyingKey::from_bytes(&bytes).ok()
}

fn verify_token(token: &str, hwid: &str) -> Option<Claims> {
    let (payload_b64, sig_b64) = token.split_once('.')?;
    let sig_raw = URL_SAFE_NO_PAD.decode(sig_b64).ok()?;
    let sig = Signature::from_slice(&sig_raw).ok()?;
    let key = public_key()?;
    key.verify_strict(payload_b64.as_bytes(), &sig).ok()?;
    let payload = URL_SAFE_NO_PAD.decode(payload_b64).ok()?;
    let claims: Claims = serde_json::from_slice(&payload).ok()?;
    if claims.v != 1 || claims.hwid != hwid {
        return None;
    }
    Some(claims)
}

/* ---------------- HTTP ---------------- */

fn http_client() -> Result<reqwest::blocking::Client, String> {
    reqwest::blocking::Client::builder()
        .timeout(Duration::from_secs(12))
        .user_agent(format!(
            "SomeVisualsLauncher/{}",
            env!("CARGO_PKG_VERSION")
        ))
        .build()
        .map_err(|e| e.to_string())
}

fn parse_api_error(status: u16, text: &str) -> ApiError {
    if let Ok(value) = serde_json::from_str::<Value>(text) {
        let code = value
            .get("error")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string();
        let message = value
            .get("message")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string();
        if !code.is_empty() || !message.is_empty() {
            return ApiError::Api {
                status,
                code,
                message: if message.is_empty() {
                    "Ошибка сервера лицензий".to_string()
                } else {
                    message
                },
            };
        }
    }
    ApiError::Api {
        status,
        code: String::new(),
        message: format!("Сервер лицензий вернул ошибку {status}. Попробуй позже."),
    }
}

fn post(path: &str, body: &Value) -> Result<Value, ApiError> {
    let client = http_client().map_err(ApiError::Network)?;
    let response = client
        .post(format!("{API_BASE}{path}"))
        .json(body)
        .send()
        .map_err(|e| ApiError::Network(e.to_string()))?;
    let status = response.status().as_u16();
    let text = response
        .text()
        .map_err(|e| ApiError::Network(e.to_string()))?;
    if status == 200 {
        serde_json::from_str::<Value>(&text)
            .map_err(|e| ApiError::Network(format!("Некорректный ответ сервера: {e}")))
    } else {
        Err(parse_api_error(status, &text))
    }
}

/* ---------------- views ---------------- */

fn short_hwid(hwid: &str) -> String {
    hwid.chars().take(8).collect()
}

fn blank_status(state: &str, message: &str, hwid: &str) -> Value {
    json!({
        "state": state,
        "valid": false,
        "offline": false,
        "hasToken": false,
        "message": message,
        "perpetual": false,
        "tokenTtlNote": TOKEN_TTL_NOTE,
        "hwidShort": short_hwid(hwid),
    })
}

pub fn fail_status(message: &str) -> Value {
    let hwid = hwid().unwrap_or_default();
    blank_status("invalid", message, &hwid)
}

fn no_license(hwid: &str) -> Value {
    blank_status(
        "none",
        "Лицензия не активирована. Введи ключ, чтобы играть в Some Visuals.",
        hwid,
    )
}

fn local_status(saved: &SavedLicense, claims: &Claims, offline: bool) -> Value {
    let now = unix_now();
    let (state, valid, message) = if claims.exp.map(|e| e <= now).unwrap_or(false) {
        (
            "expired",
            false,
            "Срок действия лицензии истёк. Продли лицензию или введи новый ключ.",
        )
    } else if claims.tok_exp <= now {
        (
            "offline_expired",
            false,
            "Нужна проверка лицензии онлайн: подключи интернет и нажми «Проверить».",
        )
    } else if offline {
        (
            "active",
            true,
            "Связи с сервером нет — используется сохранённая офлайн-проверка.",
        )
    } else {
        ("active", true, "")
    };

    let info = &saved.info;
    let key_masked = info
        .get("keyMasked")
        .and_then(Value::as_str)
        .unwrap_or("SV-•••••");
    let duration = match info.get("durationDays") {
        Some(Value::Number(n)) => Value::Number(n.clone()),
        _ if claims.plan > 0 => json!(claims.plan),
        _ => Value::Null,
    };
    let activated_at = info
        .get("activatedAt")
        .cloned()
        .unwrap_or(Value::Null);
    let days_left = claims
        .exp
        .map(|e| (((e - now) as f64) / 86_400.0).ceil() as i64)
        .filter(|d| *d > 0);

    json!({
        "state": state,
        "valid": valid,
        "offline": offline && valid,
        "hasToken": true,
        "message": message,
        "keyMasked": key_masked,
        "perpetual": claims.exp.is_none(),
        "durationDays": duration,
        "activatedAt": activated_at,
        "expiresAt": claims.exp.map(iso_utc),
        "daysLeft": days_left,
        "tokenExpiresAt": iso_utc(claims.tok_exp),
        "hwidShort": short_hwid(&claims.hwid),
        "tokenTtlNote": TOKEN_TTL_NOTE,
    })
}

/* ---------------- commands ---------------- */

/// Offline check of the saved token (no network).
pub fn status() -> Value {
    let hwid = match hwid() {
        Ok(value) => value,
        Err(error) => return blank_status("invalid", &error, ""),
    };
    let Some(saved) = load_saved() else {
        return no_license(&hwid);
    };
    match verify_token(&saved.token, &hwid) {
        Some(claims) => local_status(&saved, &claims, true),
        None => {
            clear_saved();
            blank_status(
                "invalid",
                "Сохранённый ключ не подходит этому компьютеру. Введи ключ заново.",
                &hwid,
            )
        }
    }
}

/// Activates a license key on this computer and saves the signed token.
pub fn activate(key: &str) -> Result<Value, String> {
    let key = key.trim();
    if key.is_empty() {
        return Err("Введи ключ лицензии.".into());
    }
    let hwid = hwid()?;
    match post("/api/activate", &json!({ "key": key, "hwid": hwid })) {
        Ok(response) => {
            let token = response
                .get("token")
                .and_then(Value::as_str)
                .ok_or("Сервер не вернул ключ доступа. Попробуй позже.")?
                .to_string();
            let info = response.get("license").cloned().unwrap_or(Value::Null);
            let saved = SavedLicense {
                token,
                info,
                saved_at: unix_now(),
            };
            let Some(claims) = verify_token(&saved.token, &hwid) else {
                return Err("Сервер вернул некорректный ключ доступа. Попробуй позже.".into());
            };
            save_saved(&saved)?;
            Ok(local_status(&saved, &claims, false))
        }
        Err(ApiError::Api { message, .. }) => Err(message),
        Err(ApiError::Network(_)) => {
            Err("Нет связи с сервером лицензий. Проверь интернет и попробуй ещё раз.".into())
        }
    }
}

/// Refreshes the saved token online; falls back to the cached offline token
/// when the server is unreachable.
pub fn refresh() -> Value {
    let hwid = match hwid() {
        Ok(value) => value,
        Err(error) => return blank_status("invalid", &error, ""),
    };
    let Some(saved) = load_saved() else {
        return no_license(&hwid);
    };
    let Some(claims) = verify_token(&saved.token, &hwid) else {
        clear_saved();
        return blank_status(
            "invalid",
            "Сохранённый ключ не подходит этому компьютеру. Введи ключ заново.",
            &hwid,
        );
    };

    match post(
        "/api/refresh",
        &json!({ "token": saved.token, "hwid": hwid }),
    ) {
        Ok(response) => {
            let Some(token) = response.get("token").and_then(Value::as_str) else {
                return blank_status("invalid", "Сервер вернул некорректный ответ.", &hwid);
            };
            let updated = SavedLicense {
                token: token.to_string(),
                info: response.get("license").cloned().unwrap_or(Value::Null),
                saved_at: unix_now(),
            };
            let Some(new_claims) = verify_token(&updated.token, &hwid) else {
                clear_saved();
                return blank_status("invalid", "Сервер вернул некорректный ключ доступа.", &hwid);
            };
            if let Err(error) = save_saved(&updated) {
                return blank_status("invalid", &error, &hwid);
            }
            local_status(&updated, &new_claims, false)
        }
        Err(ApiError::Api { code, message, .. }) => {
            if matches!(
                code.as_str(),
                "revoked" | "expired" | "invalid_token" | "invalid_key" | "hwid_mismatch"
            ) {
                clear_saved();
            }
            let state = match code.as_str() {
                "revoked" => "revoked",
                "expired" => "expired",
                "busy" => {
                    let cached = local_status(&saved, &claims, true);
                    if cached["valid"].as_bool() == Some(true) {
                        return cached;
                    }
                    "offline_expired"
                }
                _ => "invalid",
            };
            blank_status(state, &message, &hwid)
        }
        Err(ApiError::Network(_)) => {
            let cached = local_status(&saved, &claims, true);
            if cached["valid"].as_bool() == Some(true) {
                return cached;
            }
            let expired = claims.exp.map(|e| e <= unix_now()).unwrap_or(false);
            if expired {
                cached
            } else {
                blank_status(
                    "offline_expired",
                    "Нет связи с сервером лицензий, а срок офлайн-проверки истёк. Подключи интернет и нажми «Проверить».",
                    &hwid,
                )
            }
        }
    }
}

/// Forgets the saved license on this computer. The key stays bound to the PC,
/// so it can be entered again later.
pub fn forget() -> Value {
    let hwid = hwid().unwrap_or_default();
    clear_saved();
    no_license(&hwid)
}

/// Called before launching Some Visuals. Tries an online refresh first, then
/// falls back to the cached offline token.
pub fn ensure_for_launch() -> Result<(), String> {
    let status = refresh();
    if status["valid"].as_bool() == Some(true) {
        return Ok(());
    }
    let state = status["state"].as_str().unwrap_or("");
    let message = match state {
        "none" => "Лицензия не активирована. Открой раздел «Лицензия» и введи ключ, чтобы играть в Some Visuals.".to_string(),
        _ => status
            .get("message")
            .and_then(Value::as_str)
            .filter(|text| !text.is_empty())
            .unwrap_or("Лицензия не активна. Открой раздел «Лицензия».")
            .to_string(),
    };
    Err(message)
}
