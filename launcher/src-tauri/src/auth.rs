use crate::library::{client, text};
use crate::store::*;
use md5::{Digest as Md5Digest, Md5};
use serde_json::{json, Value};
use std::{
    process::Command,
    time::{SystemTime, UNIX_EPOCH},
};

const CLIENT_ID: &str = "c36a9fb6-4f2a-41ff-90bd-ae7cc92031eb";
const SCOPE: &str = "XboxLive.signin offline_access";
const DEVICE_URL: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
const TOKEN_URL: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";

fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn net(e: reqwest::Error) -> String {
    format!("Не удалось связаться с сервером авторизации: {e}")
}

fn oauth_error(body: &Value) -> String {
    let err = text(body, "error");
    let desc = text(body, "error_description");
    match err {
        "authorization_declined" => "Вход отклонён в браузере. Попробуй снова.".into(),
        "expired_token" | "code_expired" => "Код подтверждения истёк. Начни вход заново.".into(),
        "bad_verification_code" => "Неверный код подтверждения. Начни вход заново.".into(),
        "invalid_grant" | "interaction_required" => {
            "Сессия Microsoft истекла. Войди в аккаунт заново в разделе «Аккаунты».".into()
        }
        _ => {
            if !desc.is_empty() {
                let short: String = desc.chars().take(160).collect();
                format!("Ошибка Microsoft: {short}")
            } else if !err.is_empty() {
                format!("Ошибка Microsoft: {err}")
            } else {
                "Неизвестная ошибка Microsoft".into()
            }
        }
    }
}

pub fn state_view() -> Value {
    let cfg = load_config();
    let accounts: Vec<AccountView> = cfg.accounts.iter().map(AccountView::from).collect();
    json!({ "accounts": accounts, "active": cfg.active, "settings": cfg.settings, "builds": cfg.builds })
}

pub fn select_account(id: &str) -> Result<()> {
    update_config(|cfg| {
        if !cfg.accounts.iter().any(|a| a.id == id) {
            return Err("Аккаунт не найден".into());
        }
        cfg.active = id.into();
        Ok(())
    })
}

pub fn remove_account(id: &str) -> Result<()> {
    update_config(|cfg| {
        cfg.accounts.retain(|a| a.id != id);
        if cfg.active == id {
            cfg.active = cfg.accounts.first().map(|a| a.id.clone()).unwrap_or_default();
        }
        Ok(())
    })
}

fn offline_uuid(name: &str) -> String {
    let mut hasher = Md5::new();
    hasher.update(format!("OfflinePlayer:{name}").as_bytes());
    let mut bytes: [u8; 16] = hasher.finalize().into();
    bytes[6] = (bytes[6] & 0x0f) | 0x30;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

pub fn offline_login(raw: &str) -> Result<AccountView> {
    let name = raw.trim();
    let len = name.chars().count();
    if !(3..=16).contains(&len) || !name.chars().all(|c| c.is_ascii_alphanumeric() || c == '_') {
        return Err("Ник: 3–16 символов, латинские буквы, цифры и _".into());
    }
    let uuid = offline_uuid(name);
    let view = AccountView {
        id: uuid.clone(),
        kind: "offline".into(),
        name: name.into(),
        uuid: uuid.clone(),
    };
    let account = Account {
        id: uuid.clone(),
        kind: "offline".into(),
        name: name.into(),
        uuid: uuid.clone(),
        access_token: String::new(),
        refresh_token: String::new(),
        expires_at: 0,
    };
    update_config(|cfg| {
        if !cfg.accounts.iter().any(|a| a.id == uuid) {
            cfg.accounts.push(account);
        }
        cfg.active = uuid;
        Ok(())
    })?;
    Ok(view)
}

pub fn ms_start() -> Result<Value> {
    let c = client()?;
    let resp = c
        .post(DEVICE_URL)
        .form(&[("client_id", CLIENT_ID), ("scope", SCOPE)])
        .send()
        .map_err(net)?;
    let status = resp.status();
    let body: Value = resp.json().map_err(|e| format!("Некорректный ответ Microsoft: {e}"))?;
    if !status.is_success() {
        return Err(oauth_error(&body));
    }
    Ok(json!({
        "deviceCode": text(&body, "device_code"),
        "userCode": text(&body, "user_code"),
        "verificationUri": text(&body, "verification_uri"),
        "interval": body.get("interval").and_then(Value::as_u64).unwrap_or(5),
        "expiresIn": body.get("expires_in").and_then(Value::as_u64).unwrap_or(900),
    }))
}

fn upsert_account(account: &Account) -> Result<()> {
    update_config(|cfg| {
        if let Some(slot) = cfg.accounts.iter_mut().find(|a| a.id == account.id) {
            *slot = account.clone();
        } else {
            cfg.accounts.push(account.clone());
        }
        cfg.active = account.id.clone();
        Ok(())
    })
}

fn mc_login(msa_access: &str) -> Result<(String, u64, String, String)> {
    let c = client()?;

    // 1. Xbox Live
    let xbl_body = json!({
        "Properties": {
            "AuthMethod": "RPS",
            "SiteName": "user.auth.xboxlive.com",
            "RpsTicket": format!("d={msa_access}")
        },
        "RelyingParty": "http://auth.xboxlive.com",
        "TokenType": "JWT"
    });
    let resp = c
        .post("https://user.auth.xboxlive.com/user/authenticate")
        .json(&xbl_body)
        .send()
        .map_err(net)?;
    let status = resp.status();
    let xbl: Value = resp.json().unwrap_or(Value::Null);
    if !status.is_success() {
        return Err("Xbox Live отклонил вход. Попробуй войти в аккаунт заново.".into());
    }
    let xbl_token = text(&xbl, "Token").to_string();
    let uhs = xbl["DisplayClaims"]["xui"]
        .as_array()
        .and_then(|a| a.first())
        .map(|x| text(x, "uhs"))
        .unwrap_or_default()
        .to_string();
    if xbl_token.is_empty() || uhs.is_empty() {
        return Err("Некорректный ответ Xbox Live".into());
    }

    // 2. XSTS
    let xsts_body = json!({
        "Properties": { "SandboxId": "RETAIL", "UserTokens": [xbl_token] },
        "RelyingParty": "rp://api.minecraftservices.com/",
        "TokenType": "JWT"
    });
    let resp = c
        .post("https://xsts.auth.xboxlive.com/xsts/authorize")
        .json(&xsts_body)
        .send()
        .map_err(net)?;
    let status = resp.status();
    let xsts: Value = resp.json().unwrap_or(Value::Null);
    if status.as_u16() == 401 {
        let code = xsts.get("XErr").and_then(Value::as_u64).unwrap_or(0);
        return Err(match code {
            2148916233 => {
                "У аккаунта Microsoft нет профиля Xbox. Создай его на xbox.com и повтори вход.".into()
            }
            2148916235 => "Xbox Live недоступен в регионе аккаунта.".into(),
            2148916236 | 2148916237 => {
                "Нужна проверка возраста (родительский контроль Microsoft).".into()
            }
            2148916238 => {
                "Аккаунт ребёнка: добавь его в семейную группу Microsoft и повтори вход.".into()
            }
            2148916227 => "Аккаунт заблокирован в Xbox Live.".into(),
            _ => format!("Xbox Live отклонил авторизацию (код {code})."),
        });
    }
    if !status.is_success() {
        return Err("Xbox Live временно недоступен. Попробуй позже.".into());
    }
    let xsts_token = text(&xsts, "Token").to_string();
    if xsts_token.is_empty() {
        return Err("Некорректный ответ XSTS".into());
    }

    // 3. Minecraft services
    let resp = c
        .post("https://api.minecraftservices.com/authentication/login_with_xbox")
        .json(&json!({ "identityToken": format!("XBL3.0 x={uhs};{xsts_token}") }))
        .send()
        .map_err(net)?;
    let status = resp.status();
    let mc: Value = resp.json().unwrap_or(Value::Null);
    if !status.is_success() {
        return Err("Minecraft отклонил вход. Попробуй позже.".into());
    }
    let token = text(&mc, "access_token").to_string();
    let expires_in = mc.get("expires_in").and_then(Value::as_u64).unwrap_or(86400);
    if token.is_empty() {
        return Err("Minecraft не вернул токен доступа".into());
    }

    // 4. Profile / ownership
    let resp = c
        .get("https://api.minecraftservices.com/minecraft/profile")
        .bearer_auth(&token)
        .send()
        .map_err(net)?;
    let status = resp.status();
    let profile: Value = resp.json().unwrap_or(Value::Null);
    if status.as_u16() == 404 {
        return Err("На этом аккаунте Microsoft нет лицензии Minecraft Java Edition.".into());
    }
    if !status.is_success() {
        return Err(format!(
            "Не удалось получить профиль Minecraft (код {}).",
            status.as_u16()
        ));
    }
    let uuid = text(&profile, "id").to_string();
    let name = text(&profile, "name").to_string();
    if uuid.is_empty() || name.is_empty() || !uuid.bytes().all(|b| b.is_ascii_hexdigit()) {
        return Err("Некорректный профиль Minecraft".into());
    }
    Ok((token, expires_in, uuid, name))
}

fn finish_login(msa_access: &str, refresh: &str) -> Result<Account> {
    let (mc_token, expires_in, uuid, name) = mc_login(msa_access)?;
    let account = Account {
        id: uuid.clone(),
        kind: "microsoft".into(),
        name,
        uuid,
        access_token: mc_token,
        refresh_token: refresh.to_string(),
        expires_at: now_secs() + expires_in.saturating_sub(60),
    };
    upsert_account(&account)?;
    Ok(account)
}

pub fn ms_poll(device_code: &str) -> Result<Value> {
    let c = client()?;
    let resp = c
        .post(TOKEN_URL)
        .form(&[
            ("grant_type", "urn:ietf:params:oauth:grant-type:device_code"),
            ("client_id", CLIENT_ID),
            ("device_code", device_code),
        ])
        .send()
        .map_err(net)?;
    let status = resp.status();
    let body: Value = resp.json().map_err(|e| format!("Некорректный ответ Microsoft: {e}"))?;
    if status.is_success() {
        let msa_access = text(&body, "access_token");
        let refresh = text(&body, "refresh_token");
        if msa_access.is_empty() {
            return Err("Microsoft не вернул токен".into());
        }
        let account = finish_login(msa_access, refresh)?;
        return Ok(json!({ "pending": false, "account": AccountView::from(&account) }));
    }
    let err = text(&body, "error");
    if err == "authorization_pending" || err == "slow_down" {
        return Ok(json!({ "pending": true }));
    }
    Err(oauth_error(&body))
}

pub fn ensure_account(account: &Account) -> Result<Account> {
    if account.kind != "microsoft" {
        return Ok(account.clone());
    }
    if !account.access_token.is_empty() && account.expires_at > now_secs() + 120 {
        return Ok(account.clone());
    }
    if account.refresh_token.is_empty() {
        return Err("Сессия Microsoft истекла. Войди в аккаунт заново в разделе «Аккаунты».".into());
    }
    let c = client()?;
    let resp = c
        .post(TOKEN_URL)
        .form(&[
            ("grant_type", "refresh_token"),
            ("client_id", CLIENT_ID),
            ("refresh_token", account.refresh_token.as_str()),
            ("scope", SCOPE),
        ])
        .send()
        .map_err(|e| format!("Не удалось обновить сессию Microsoft: {e}"))?;
    let status = resp.status();
    let body: Value = resp.json().map_err(|e| format!("Некорректный ответ Microsoft: {e}"))?;
    if !status.is_success() {
        return Err(oauth_error(&body));
    }
    let msa_access = text(&body, "access_token");
    let new_refresh = body
        .get("refresh_token")
        .and_then(Value::as_str)
        .unwrap_or(&account.refresh_token)
        .to_string();
    if msa_access.is_empty() {
        return Err("Microsoft не вернул токен обновления".into());
    }
    let (mc_token, expires_in, uuid, name) = mc_login(msa_access)?;
    let mut updated = account.clone();
    updated.id = uuid.clone();
    updated.uuid = uuid;
    updated.name = name;
    updated.access_token = mc_token;
    updated.refresh_token = new_refresh;
    updated.expires_at = now_secs() + expires_in.saturating_sub(60);
    update_config(|cfg| {
        if let Some(slot) = cfg
            .accounts
            .iter_mut()
            .find(|a| a.id == account.id || a.id == updated.id)
        {
            *slot = updated.clone();
        } else {
            cfg.accounts.push(updated.clone());
        }
        cfg.active = updated.id.clone();
        Ok(())
    })?;
    Ok(updated)
}

pub fn open_url(url: &str) -> Result<()> {
    let parsed = reqwest::Url::parse(url).map_err(error)?;
    let host = parsed.host_str().unwrap_or_default();
    if parsed.scheme() != "https"
        || !(host == "www.microsoft.com"
            || host.ends_with(".microsoft.com")
            || host.ends_with(".microsoftonline.com")
            || host == "somevisuals.netlify.app"
            || host == "some-visuals.netlify.app")
    {
        return Err("Недопустимая ссылка".into());
    }
    Command::new("rundll32.exe")
        .args(["url.dll,FileProtocolHandler", parsed.as_str()])
        .spawn()
        .map_err(error)?;
    Ok(())
}
