use crate::store::{
    error, resolve_instance, safe_id, valid_loader, write_atomic, InstanceTarget, Result,
    VERSION, WRITES,
};
use reqwest::blocking::Client;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use sha2::{Digest, Sha512};
use std::{
    collections::{HashMap, HashSet},
    fs,
    io::Read,
    path::Path,
    time::Duration,
};

const API: &str = "https://api.modrinth.com/v2";

pub fn client() -> Result<Client> {
    Client::builder()
        .user_agent(concat!("SomeVisualsLauncher/", env!("CARGO_PKG_VERSION"), " (desktop Minecraft launcher)"))
        .https_only(true)
        .connect_timeout(Duration::from_secs(15))
        .timeout(Duration::from_secs(600))
        .build()
        .map_err(error)
}

pub fn text<'a>(value: &'a Value, key: &str) -> &'a str {
    value.get(key).and_then(Value::as_str).unwrap_or_default()
}

pub fn array(value: &Value) -> &[Value] {
    value.as_array().map(Vec::as_slice).unwrap_or_default()
}

pub fn get_json(client: &Client, url: &str) -> Result<Value> {
    let resp = client
        .get(url)
        .send()
        .map_err(|e| format!("Сеть недоступна: {e}"))?;
    let status = resp.status();
    let bytes = resp.bytes().map_err(error)?;
    if !status.is_success() {
        return Err(format!("Сервер вернул ошибку {}", status.as_u16()));
    }
    serde_json::from_slice(&bytes).map_err(error)
}

pub fn post_json(client: &Client, url: &str, body: &Value) -> Result<Value> {
    let resp = client
        .post(url)
        .json(body)
        .send()
        .map_err(|e| format!("Сеть недоступна: {e}"))?;
    let status = resp.status();
    let bytes = resp.bytes().map_err(error)?;
    if !status.is_success() {
        return Err(format!("Сервер вернул ошибку {}", status.as_u16()));
    }
    serde_json::from_slice(&bytes).map_err(error)
}

pub fn fetch_bytes(client: &Client, url: &str) -> Result<Vec<u8>> {
    let resp = client
        .get(url)
        .send()
        .map_err(|e| format!("Ошибка загрузки: {e}"))?
        .error_for_status()
        .map_err(error)?;
    let mut data = Vec::new();
    resp.take(512 * 1024 * 1024 + 1)
        .read_to_end(&mut data)
        .map_err(error)?;
    if data.len() > 512 * 1024 * 1024 {
        return Err("Файл слишком большой".into());
    }
    Ok(data)
}

pub fn releases() -> Result<Vec<String>> {
    let manifest = get_json(
        &client()?,
        "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json",
    )?;
    Ok(array(&manifest["versions"])
        .iter()
        .filter(|v| text(v, "type") == "release")
        .map(|v| text(v, "id").to_owned())
        .collect())
}

fn destination(kind: &str) -> Result<(&'static str, &'static str)> {
    match kind {
        "mod" => Ok(("mods", ".jar")),
        "resourcepack" => Ok(("resourcepacks", ".zip")),
        "shader" => Ok(("shaderpacks", ".zip")),
        _ => Err("Неизвестный тип проекта".into()),
    }
}

fn check_target(kind: &str, target: &InstanceTarget) -> Result<&'static str> {
    destination(kind)?;
    if target.visuals && target.version != VERSION {
        return Err("Some Visuals поддерживает только Minecraft 1.21.11".into());
    }
    if !valid_loader(&target.loader) {
        return Err("Некорректный загрузчик".into());
    }
    let loader = if target.visuals {
        "fabric"
    } else {
        match target.loader.as_str() {
            "fabric" => "fabric",
            "forge" => "forge",
            "neoforge" => "neoforge",
            "quilt" => "quilt",
            _ => "",
        }
    };
    if kind == "mod" && loader.is_empty() {
        return Err(
            "Моды доступны только в Some Visuals или в сборке с загрузчиком (Fabric, Forge, NeoForge, Quilt)"
                .into(),
        );
    }
    Ok(loader)
}

/* ---------------- installed content ---------------- */

#[derive(Serialize, Deserialize, Clone, Debug, Default, PartialEq)]
struct Receipt {
    #[serde(default)]
    project: String,
    #[serde(default)]
    kind: String,
    #[serde(default)]
    filename: String,
    #[serde(default)]
    version_id: String,
    #[serde(default)]
    version_number: String,
    #[serde(default)]
    title: String,
    #[serde(default)]
    icon_url: String,
    #[serde(default)]
    description: String,
}

fn valid_file_name(name: &str) -> bool {
    !name.is_empty()
        && name.len() <= 220
        && name != "."
        && name != ".."
        && !name
            .chars()
            .any(|c| c.is_control() || "<>:\"/\\|?*".contains(c))
}

fn is_disabled(name: &str) -> bool {
    name.ends_with(".disabled")
}

fn strip_disabled(name: &str) -> &str {
    name.strip_suffix(".disabled").unwrap_or(name)
}

fn matches_kind(name: &str, kind: &str) -> bool {
    let base = strip_disabled(name).to_ascii_lowercase();
    match kind {
        "mod" => base.ends_with(".jar"),
        "resourcepack" | "shader" => base.ends_with(".zip"),
        _ => false,
    }
}

fn valid_kind(kind: &str) -> bool {
    matches!(kind, "mod" | "resourcepack" | "shader")
}

fn read_receipt(base: &Path, project: &str) -> Option<Receipt> {
    if !safe_id(project) {
        return None;
    }
    let raw = fs::read_to_string(base.join("installed").join(project)).ok()?;
    let raw = raw.trim_start_matches('\u{feff}').trim();
    if raw.is_empty() {
        return None;
    }
    if raw.starts_with('{') {
        let mut receipt: Receipt = serde_json::from_str(raw).ok()?;
        if receipt.project.is_empty() {
            receipt.project = project.to_string();
        }
        if receipt.filename.is_empty() {
            return None;
        }
        Some(receipt)
    } else {
        // Older launcher versions stored just the installed filename.
        Some(Receipt {
            project: project.to_string(),
            filename: raw.to_string(),
            ..Default::default()
        })
    }
}

fn write_receipt(base: &Path, receipt: &Receipt) -> Result<()> {
    if !safe_id(&receipt.project) {
        return Err("Некорректный проект Modrinth".into());
    }
    let data = serde_json::to_vec(receipt).map_err(error)?;
    write_atomic(&base.join("installed").join(&receipt.project), &data)
}

fn read_all_receipts(base: &Path) -> Vec<Receipt> {
    let Ok(entries) = fs::read_dir(base.join("installed")) else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for entry in entries.flatten() {
        if !entry.file_type().map(|t| t.is_file()).unwrap_or(false) {
            continue;
        }
        let Ok(project) = entry.file_name().into_string() else {
            continue;
        };
        if !safe_id(&project) {
            continue;
        }
        if let Some(receipt) = read_receipt(base, &project) {
            out.push(receipt);
        }
    }
    out.sort_by(|a, b| a.project.cmp(&b.project));
    out
}

fn receipt_file_in(base: &Path, kind: &str, receipt: &Receipt) -> Option<(String, bool)> {
    let folder = destination(kind).ok()?.0;
    let dir = base.join(folder);
    let name = receipt.filename.as_str();
    if !valid_file_name(name) || !matches_kind(name, kind) {
        return None;
    }
    let candidates: Vec<String> = if is_disabled(name) {
        vec![name.to_string(), strip_disabled(name).to_string()]
    } else {
        vec![name.to_string(), format!("{name}.disabled")]
    };
    for candidate in candidates {
        if dir.join(&candidate).is_file() {
            return Some((candidate.clone(), !is_disabled(&candidate)));
        }
    }
    None
}

fn receipt_kind(base: &Path, receipt: &Receipt) -> Option<&'static str> {
    if valid_kind(&receipt.kind) {
        return Some(match receipt.kind.as_str() {
            "mod" => "mod",
            "resourcepack" => "resourcepack",
            _ => "shader",
        });
    }
    for kind in ["mod", "resourcepack", "shader"] {
        if receipt_file_in(base, kind, receipt).is_some() {
            return Some(kind);
        }
    }
    let lower = strip_disabled(&receipt.filename).to_ascii_lowercase();
    if lower.ends_with(".jar") {
        Some("mod")
    } else if lower.ends_with(".zip") {
        Some("resourcepack")
    } else {
        None
    }
}

fn is_project_installed(base: &Path, kind: &str, project: &str) -> bool {
    let Some(receipt) = read_receipt(base, project) else {
        return false;
    };
    if !receipt.kind.is_empty() && receipt.kind != kind {
        return false;
    }
    receipt_file_in(base, kind, &receipt).is_some()
}

fn folder_files(base: &Path, kind: &str) -> Vec<(String, bool)> {
    let Ok((folder, _)) = destination(kind) else {
        return Vec::new();
    };
    let Ok(entries) = fs::read_dir(base.join(folder)) else {
        return Vec::new();
    };
    let mut files = Vec::new();
    for entry in entries.flatten() {
        if !entry.file_type().map(|t| t.is_file()).unwrap_or(false) {
            continue;
        }
        let Ok(name) = entry.file_name().into_string() else {
            continue;
        };
        if valid_file_name(&name) && matches_kind(&name, kind) {
            files.push((name.clone(), !is_disabled(&name)));
        }
    }
    files.sort();
    files
}

fn protected_reason(target: &InstanceTarget, kind: &str, project: &str, filename: &str) -> Option<&'static str> {
    if !target.visuals || kind != "mod" {
        return None;
    }
    let base = strip_disabled(filename).to_ascii_lowercase();
    if base == "some-visuals-1.21.11.jar" {
        return Some("встроенный мод Some Visuals");
    }
    if project == "P7dR8mSH" || project == "fabric-api" || base.starts_with("fabric-api-") {
        return Some("зависимость Some Visuals");
    }
    None
}

fn sha512_file(path: &Path) -> Result<String> {
    let mut file = fs::File::open(path).map_err(error)?;
    let mut hasher = Sha512::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let n = file.read(&mut buf).map_err(error)?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(format!("{:x}", hasher.finalize()))
}

fn project_meta(client: &Client, ids: &[String]) -> HashMap<String, Value> {
    let mut unique: Vec<String> = Vec::new();
    let mut seen = HashSet::new();
    for id in ids {
        if safe_id(id) && seen.insert(id.clone()) {
            unique.push(id.clone());
        }
    }
    let mut out = HashMap::new();
    if unique.is_empty() {
        return out;
    }
    let ids_json = json!(unique).to_string();
    let Ok(value) = client
        .get(format!("{API}/projects"))
        .query(&[("ids", ids_json)])
        .send()
        .and_then(|r| r.error_for_status())
        .and_then(|r| r.json::<Value>())
        .map_err(error)
    else {
        return out;
    };
    for project in array(&value) {
        let id = text(project, "id");
        if !id.is_empty() {
            out.insert(id.to_string(), project.clone());
        }
    }
    out
}

fn latest_version_by_project(
    client: &Client,
    project: &str,
    kind: &str,
    loader: &str,
    version: &str,
) -> Option<Value> {
    if !safe_id(project) {
        return None;
    }
    let mut request = client
        .get(format!("{API}/project/{project}/version"))
        .query(&[("game_versions", json!([version]).to_string())]);
    if kind == "mod" {
        request = request.query(&[("loaders", json!([loader]).to_string())]);
    }
    let versions: Vec<Value> = request
        .send()
        .ok()?
        .error_for_status()
        .ok()?
        .json()
        .ok()?;
    versions
        .iter()
        .find(|v| text(v, "version_type") == "release")
        .or(versions.first())
        .cloned()
}

fn version_file<'a>(version: &'a Value, kind: &str) -> Option<(&'a str, &'a str)> {
    let (_, extension) = destination(kind).ok()?;
    let candidates = array(&version["files"]);
    let suitable = |file: &&Value| {
        text(file, "filename")
            .to_ascii_lowercase()
            .ends_with(extension)
    };
    let file = candidates
        .iter()
        .filter(suitable)
        .find(|f| f["primary"] == true)
        .or_else(|| candidates.iter().find(suitable))?;
    Some((text(file, "filename"), text(&file["hashes"], "sha512")))
}

fn installed_inner(target: &InstanceTarget, kind: &str) -> Result<Value> {
    let base = &target.dir;
    let receipts = read_all_receipts(base);
    let files = folder_files(base, kind);

    let mut receipt_by_actual: HashMap<String, Receipt> = HashMap::new();
    let mut kind_receipts: Vec<Receipt> = Vec::new();
    for receipt in receipts {
        if receipt_kind(base, &receipt) != Some(kind) {
            continue;
        }
        if let Some((actual, _)) = receipt_file_in(base, kind, &receipt) {
            receipt_by_actual.insert(actual, receipt.clone());
        }
        kind_receipts.push(receipt);
    }

    let mut items: Vec<Value> = Vec::new();
    let mut seen_projects: HashSet<String> = HashSet::new();

    for (filename, enabled) in &files {
        let receipt = receipt_by_actual.get(filename);
        let project = receipt.map(|r| r.project.clone()).unwrap_or_default();
        if !project.is_empty() {
            seen_projects.insert(project.clone());
        }
        let protected = protected_reason(target, kind, &project, filename);
        let managed = receipt.is_some();
        let title = receipt
            .map(|r| r.title.clone())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| strip_disabled(filename).to_string());
        let mut description = receipt.map(|r| r.description.clone()).unwrap_or_default();
        if description.is_empty() && !managed {
            description = "Файл добавлен вручную. Обновления можно проверить через Modrinth.".into();
        }
        items.push(json!({
            "project": project,
            "kind": kind,
            "title": title,
            "icon_url": receipt.map(|r| r.icon_url.clone()).unwrap_or_default(),
            "description": description,
            "filename": filename,
            "enabled": enabled,
            "managed": managed,
            "missing": false,
            "protected": protected.is_some(),
            "protected_reason": protected.unwrap_or(""),
            "version_number": receipt.map(|r| r.version_number.clone()).unwrap_or_default(),
            "version_id": receipt.map(|r| r.version_id.clone()).unwrap_or_default(),
            "update": Value::Null,
        }));
    }

    for receipt in &kind_receipts {
        if receipt.project.is_empty() || seen_projects.contains(&receipt.project) {
            continue;
        }
        if receipt_file_in(base, kind, receipt).is_some() {
            continue;
        }
        let protected = protected_reason(target, kind, &receipt.project, &receipt.filename);
        items.push(json!({
            "project": receipt.project,
            "kind": kind,
            "title": if receipt.title.is_empty() { receipt.project.clone() } else { receipt.title.clone() },
            "icon_url": receipt.icon_url,
            "description": receipt.description,
            "filename": receipt.filename,
            "enabled": false,
            "managed": true,
            "missing": true,
            "protected": protected.is_some(),
            "protected_reason": protected.unwrap_or(""),
            "version_number": receipt.version_number,
            "version_id": receipt.version_id,
            "update": Value::Null,
        }));
    }

    sort_installed_items(&mut items);
    Ok(json!({ "items": items }))
}

fn sort_installed_items(items: &mut [Value]) {
    items.sort_by(|a, b| {
        let missing_a = a["missing"].as_bool().unwrap_or(false);
        let missing_b = b["missing"].as_bool().unwrap_or(false);
        let title_a = text(a, "title").to_lowercase();
        let title_b = text(b, "title").to_lowercase();
        (missing_a, title_a).cmp(&(missing_b, title_b))
    });
}

fn receipt_changed(a: &Receipt, b: &Receipt) -> bool {
    a.project != b.project
        || a.kind != b.kind
        || a.filename != b.filename
        || a.version_id != b.version_id
        || a.version_number != b.version_number
        || a.title != b.title
        || a.icon_url != b.icon_url
        || a.description != b.description
}

struct CheckedFile {
    filename: String,
    enabled: bool,
    receipt: Option<Receipt>,
    project: String,
    latest: Option<Value>,
    update_available: bool,
    local_hash: String,
}

fn check_updates_inner(
    client: &Client,
    target: &InstanceTarget,
    kind: &str,
    loader: &str,
) -> Result<Value> {
    let base = &target.dir;
    let files = folder_files(base, kind);
    let receipts = read_all_receipts(base);

    let mut receipt_by_actual: HashMap<String, Receipt> = HashMap::new();
    let mut kind_receipts: Vec<Receipt> = Vec::new();
    for receipt in receipts {
        if receipt_kind(base, &receipt) != Some(kind) {
            continue;
        }
        if let Some((actual, _)) = receipt_file_in(base, kind, &receipt) {
            receipt_by_actual.insert(actual, receipt.clone());
        }
        kind_receipts.push(receipt);
    }

    let (folder, _) = destination(kind)?;
    let mut hashes: Vec<String> = Vec::new();
    let mut local: Vec<(String, bool, Option<Receipt>, String)> = Vec::new();
    for (filename, enabled) in &files {
        let hash = sha512_file(&base.join(folder).join(filename)).unwrap_or_default();
        if !hash.is_empty() {
            hashes.push(hash.clone());
        }
        local.push((filename.clone(), *enabled, receipt_by_actual.get(filename).cloned(), hash));
    }

    let mut latest_by_hash: HashMap<String, Value> = HashMap::new();
    if !hashes.is_empty() {
        let mut body = json!({
            "hashes": hashes,
            "algorithm": "sha512",
            "game_versions": [target.version],
        });
        if kind == "mod" {
            body["loaders"] = json!([loader]);
        }
        let result = post_json(client, &format!("{API}/version_files/update"), &body)?;
        if let Some(map) = result.as_object() {
            for (hash, version) in map {
                latest_by_hash.insert(hash.clone(), version.clone());
            }
        }
    }

    let mut checked: Vec<CheckedFile> = Vec::new();
    let mut meta_needed: Vec<String> = Vec::new();
    for (filename, enabled, receipt, hash) in local {
        let mut latest = latest_by_hash.get(&hash).cloned();
        let project = receipt
            .as_ref()
            .map(|r| r.project.clone())
            .filter(|p| !p.is_empty())
            .or_else(|| latest.as_ref().map(|v| text(v, "project_id").to_string()))
            .unwrap_or_default();
        if latest.is_none() && !project.is_empty() && !hash.is_empty() {
            latest = latest_version_by_project(client, &project, kind, loader, &target.version);
        }
        let update_available = latest
            .as_ref()
            .and_then(|v| version_file(v, kind))
            .map(|(_, latest_hash)| {
                !hash.is_empty() && !latest_hash.is_empty() && !latest_hash.eq_ignore_ascii_case(&hash)
            })
            .unwrap_or(false);
        if !project.is_empty() {
            let needs_meta = receipt
                .as_ref()
                .map(|r| r.title.is_empty() || r.icon_url.is_empty() || r.description.is_empty())
                .unwrap_or(true);
            if needs_meta {
                meta_needed.push(project.clone());
            }
        }
        checked.push(CheckedFile {
            filename,
            enabled,
            receipt,
            project,
            latest,
            update_available,
            local_hash: hash,
        });
    }

    let meta = project_meta(client, &meta_needed);
    let mut items: Vec<Value> = Vec::new();
    let mut seen_projects: HashSet<String> = HashSet::new();
    let mut checked_count = 0usize;
    let mut updates = 0usize;

    for file in &checked {
        checked_count += 1;
        let project = file.project.clone();
        if !project.is_empty() {
            seen_projects.insert(project.clone());
        }
        let latest = file.latest.as_ref();
        let latest_id = latest.map(|v| text(v, "id").to_string()).unwrap_or_default();
        let latest_number = latest.map(|v| text(v, "version_number").to_string()).unwrap_or_default();
        let latest_filename = latest
            .and_then(|v| version_file(v, kind))
            .map(|(name, _)| name.to_string())
            .unwrap_or_default();
        let project_meta_value = meta.get(&project);
        let protected = protected_reason(target, kind, &project, &file.filename);

        let mut receipt = file.receipt.clone();
        let was_managed = receipt.is_some();
        if protected.is_none() {
            if let Some(existing) = receipt.as_mut() {
                existing.kind = kind.to_string();
                existing.filename = file.filename.clone();
                if let Some(project_value) = project_meta_value {
                    existing.title = text(project_value, "title").to_string();
                    existing.icon_url = text(project_value, "icon_url").to_string();
                    existing.description = text(project_value, "description").to_string();
                }
                if !file.update_available && existing.version_id.is_empty() && !latest_id.is_empty() {
                    existing.version_id = latest_id.clone();
                    existing.version_number = latest_number.clone();
                }
                if file.receipt.as_ref().map(|old| receipt_changed(old, existing)).unwrap_or(true) {
                    write_receipt(base, existing)?;
                }
            } else if !project.is_empty() && !file.local_hash.is_empty() {
                let (title, icon_url, description) = if let Some(project_value) = project_meta_value {
                    (
                        text(project_value, "title").to_string(),
                        text(project_value, "icon_url").to_string(),
                        text(project_value, "description").to_string(),
                    )
                } else {
                    (String::new(), String::new(), String::new())
                };
                let created = Receipt {
                    project: project.clone(),
                    kind: kind.to_string(),
                    filename: file.filename.clone(),
                    version_id: if file.update_available { String::new() } else { latest_id.clone() },
                    version_number: if file.update_available { String::new() } else { latest_number.clone() },
                    title,
                    icon_url,
                    description,
                };
                write_receipt(base, &created)?;
                receipt = Some(created);
            }
        }

        let managed = was_managed || receipt.is_some();
        let title = receipt
            .as_ref()
            .map(|r| r.title.clone())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                project_meta_value
                    .map(|v| text(v, "title").to_string())
                    .filter(|s| !s.is_empty())
            })
            .unwrap_or_else(|| {
                if !project.is_empty() && !managed {
                    project.clone()
                } else {
                    strip_disabled(&file.filename).to_string()
                }
            });
        let mut description = receipt
            .as_ref()
            .map(|r| r.description.clone())
            .unwrap_or_default();
        if description.is_empty() && !managed {
            description = "Файл добавлен вручную. Обновления можно проверить через Modrinth.".into();
        }
        let update = if file.update_available && protected.is_none() {
            updates += 1;
            json!({
                "version_id": latest_id,
                "version_number": latest_number,
                "filename": latest_filename,
            })
        } else {
            Value::Null
        };
        items.push(json!({
            "project": project,
            "kind": kind,
            "title": title,
            "icon_url": receipt.as_ref().map(|r| r.icon_url.clone()).unwrap_or_default(),
            "description": description,
            "filename": file.filename,
            "enabled": file.enabled,
            "managed": managed,
            "missing": false,
            "protected": protected.is_some(),
            "protected_reason": protected.unwrap_or(""),
            "version_number": receipt.as_ref().map(|r| r.version_number.clone()).unwrap_or_default(),
            "version_id": receipt.as_ref().map(|r| r.version_id.clone()).unwrap_or_default(),
            "update": update,
        }));
    }

    for receipt in &kind_receipts {
        if receipt.project.is_empty()
            || seen_projects.contains(&receipt.project)
            || receipt_file_in(base, kind, receipt).is_some()
        {
            continue;
        }
        let protected = protected_reason(target, kind, &receipt.project, &receipt.filename);
        items.push(json!({
            "project": receipt.project,
            "kind": kind,
            "title": if receipt.title.is_empty() { receipt.project.clone() } else { receipt.title.clone() },
            "icon_url": receipt.icon_url,
            "description": receipt.description,
            "filename": receipt.filename,
            "enabled": false,
            "managed": true,
            "missing": true,
            "protected": protected.is_some(),
            "protected_reason": protected.unwrap_or(""),
            "version_number": receipt.version_number,
            "version_id": receipt.version_id,
            "update": Value::Null,
        }));
    }

    sort_installed_items(&mut items);
    Ok(json!({ "items": items, "checked": checked_count, "updates": updates }))
}

pub fn installed(
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
    kind: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    check_target(kind, &target)?;
    installed_inner(&target, kind)
}

pub fn check_updates(
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
    kind: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    let loader = check_target(kind, &target)?;
    let _guard = WRITES.lock().map_err(error)?;
    let client = client()?;
    check_updates_inner(&client, &target, kind, loader)
}

pub fn set_installed_enabled(
    filename: &str,
    kind: &str,
    enabled: bool,
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    check_target(kind, &target)?;
    if !valid_file_name(filename) || !matches_kind(filename, kind) {
        return Err("Некорректное имя файла".into());
    }
    let _guard = WRITES.lock().map_err(error)?;
    let base = &target.dir;
    let (folder, _) = destination(kind)?;
    let src = base.join(folder).join(filename);
    if !src.is_file() {
        return Err("Файл не найден в папке сборки".into());
    }
    let receipts = read_all_receipts(base);
    let matched = receipts.into_iter().find(|r| {
        receipt_kind(base, r) == Some(kind)
            && receipt_file_in(base, kind, r)
                .map(|(actual, _)| actual == filename)
                .unwrap_or(false)
    });
    let project = matched.as_ref().map(|r| r.project.clone()).unwrap_or_default();
    if let Some(reason) = protected_reason(&target, kind, &project, filename) {
        return Err(format!("Этот файл защищён: {reason}"));
    }
    let desired = if enabled {
        strip_disabled(filename).to_string()
    } else if is_disabled(filename) {
        filename.to_string()
    } else {
        format!("{filename}.disabled")
    };
    if desired != filename {
        let dest = base.join(folder).join(&desired);
        if dest.exists() {
            return Err(format!("Файл уже есть в папке сборки: {desired}"));
        }
        fs::rename(&src, &dest).map_err(|e| format!("Не удалось переименовать файл: {e}"))?;
        if let Some(mut receipt) = matched {
            receipt.filename = desired;
            receipt.kind = kind.to_string();
            write_receipt(base, &receipt)?;
        }
    }
    installed_inner(&target, kind)
}

pub fn delete_installed(
    filename: &str,
    project: &str,
    kind: &str,
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    check_target(kind, &target)?;
    if !filename.is_empty() && !valid_file_name(filename) {
        return Err("Некорректное имя файла".into());
    }
    if filename.is_empty() && !safe_id(project) {
        return Err("Файл не найден в папке сборки".into());
    }
    let _guard = WRITES.lock().map_err(error)?;
    let base = &target.dir;
    let (folder, _) = destination(kind)?;
    let receipts = read_all_receipts(base);
    let matched = if safe_id(project) {
        receipts.iter().find(|r| r.project == project).cloned()
    } else {
        receipts
            .into_iter()
            .find(|r| {
                receipt_kind(base, r) == Some(kind)
                    && receipt_file_in(base, kind, r)
                        .map(|(actual, _)| actual == filename)
                        .unwrap_or(false)
            })
    };
    let project_id = matched
        .as_ref()
        .map(|r| r.project.clone())
        .unwrap_or_else(|| project.to_string());
    if let Some(reason) = protected_reason(&target, kind, &project_id, filename) {
        return Err(format!("Этот файл защищён: {reason}"));
    }
    let mut removed_file = false;
    if !filename.is_empty() {
        let path = base.join(folder).join(filename);
        if path.is_file() {
            fs::remove_file(&path).map_err(|e| format!("Не удалось удалить файл: {e}"))?;
            removed_file = true;
        }
    }
    let mut removed_receipt = false;
    if let Some(receipt) = matched {
        if safe_id(&receipt.project) {
            let receipt_path = base.join("installed").join(&receipt.project);
            if receipt_path.is_file() {
                fs::remove_file(&receipt_path).map_err(error)?;
                removed_receipt = true;
            }
        }
    }
    if !removed_file && !removed_receipt {
        return Err("Файл не найден в папке сборки".into());
    }
    installed_inner(&target, kind)
}

fn update_project_locked(
    client: &Client,
    target: &InstanceTarget,
    kind: &str,
    loader: &str,
    project: &str,
) -> Result<(usize, Vec<String>)> {
    if !safe_id(project) {
        return Err("Некорректный проект Modrinth".into());
    }
    if target.visuals && kind == "mod" && (project == "P7dR8mSH" || project == "fabric-api") {
        return Err("Этот файл защищён: зависимость Some Visuals".into());
    }
    let base = &target.dir;
    let (folder, _) = destination(kind)?;
    let mut files = Vec::new();
    resolve(
        client,
        project,
        "",
        kind,
        loader,
        target.visuals,
        &target.version,
        &mut HashMap::new(),
        &mut files,
    )?;
    let meta = project_meta(client, &files.iter().map(|f| f.project.clone()).collect::<Vec<_>>());
    let mut changed = 0usize;
    let mut projects = Vec::new();
    for file in &files {
        projects.push(file.project.clone());
        let previous = read_receipt(base, &file.project);
        let previous_actual = previous
            .as_ref()
            .and_then(|r| receipt_file_in(base, kind, r));
        let was_disabled = previous_actual
            .as_ref()
            .map(|(_, enabled)| !*enabled)
            .unwrap_or(false);
        if let Some((old_name, _)) = &previous_actual {
            if strip_disabled(old_name) != file.filename {
                let old_path = base.join(folder).join(old_name);
                match fs::remove_file(&old_path) {
                    Ok(()) => {}
                    Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
                    Err(e) => {
                        return Err(format!(
                            "Не удалось удалить старый файл {}: {e}",
                            old_name
                        ))
                    }
                }
            }
        }
        let final_name = if was_disabled {
            format!("{}.disabled", file.filename)
        } else {
            file.filename.clone()
        };
        let path = base.join(folder).join(&final_name);
        let changed_file = previous
            .as_ref()
            .map(|r| r.version_id != file.version_id)
            .unwrap_or(true)
            || previous_actual
                .as_ref()
                .map(|(old, _)| strip_disabled(old) != file.filename)
                .unwrap_or(true)
            || !path.exists();
        ensure_download(client, file, &path, true)?;
        let receipt = receipt_for(file, kind, meta.get(&file.project), &final_name);
        write_receipt(base, &receipt)?;
        if changed_file {
            changed += 1;
        }
    }
    Ok((changed, projects))
}

pub fn update_installed(
    project: &str,
    kind: &str,
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    let loader = check_target(kind, &target)?;
    if !safe_id(project) {
        return Err("Некорректный проект Modrinth".into());
    }
    let _guard = WRITES.lock().map_err(error)?;
    let client = client()?;
    let (changed, _) = update_project_locked(&client, &target, kind, loader, project)?;
    Ok(json!({ "updated": changed }))
}

pub fn update_all_installed(
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
    kind: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    let loader = check_target(kind, &target)?;
    let _guard = WRITES.lock().map_err(error)?;
    let client = client()?;
    let report = check_updates_inner(&client, &target, kind, loader)?;
    let items = array(&report["items"]);
    let mut done: HashSet<String> = HashSet::new();
    let mut updated = 0usize;
    let mut files_changed = 0usize;
    let mut errors: Vec<String> = Vec::new();
    for item in items {
        if item["update"].is_null()
            || item["missing"].as_bool() == Some(true)
            || item["protected"].as_bool() == Some(true)
        {
            continue;
        }
        let project = text(item, "project");
        if !safe_id(project) || done.contains(project) {
            continue;
        }
        match update_project_locked(&client, &target, kind, loader, project) {
            Ok((changed, projects)) => {
                for touched in projects {
                    done.insert(touched);
                }
                if changed > 0 {
                    updated += 1;
                    files_changed += changed;
                }
            }
            Err(err) => {
                done.insert(project.to_string());
                errors.push(format!("{}: {err}", text(item, "title")));
            }
        }
    }
    if updated == 0 && !errors.is_empty() {
        return Err(errors.join("; "));
    }
    Ok(json!({ "updated": updated, "files": files_changed, "errors": errors }))
}

/* ---------------- catalog / install ---------------- */

pub fn catalog(
    query: &str,
    kind: &str,
    page: u32,
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
) -> Result<Value> {
    let target = resolve_instance(visuals, build, version, loader)?;
    let loader = check_target(kind, &target)?;
    let mut facets = vec![
        vec![format!("project_type:{kind}")],
        vec![format!("versions:{}", target.version)],
    ];
    if kind == "mod" {
        facets.push(vec![format!("categories:{loader}")]);
    }
    let client = client()?;
    let mut result: Value = client
        .get(format!("{API}/search"))
        .query(&[
            ("query", query.chars().take(100).collect::<String>()),
            ("facets", json!(facets).to_string()),
            ("offset", (page.min(1000) * 20).to_string()),
            ("limit", "20".into()),
        ])
        .send()
        .and_then(|r| r.error_for_status())
        .and_then(|r| r.json())
        .map_err(error)?;
    let base = &target.dir;
    if let Some(hits) = result["hits"].as_array_mut() {
        for hit in hits {
            let id = text(hit, "project_id");
            let installed = safe_id(id)
                && (is_project_installed(base, kind, id)
                    || (target.visuals && kind == "mod" && id == "AANobbMI"));
            hit["installed"] = json!(installed);
        }
    }
    Ok(result)
}

struct Download {
    project: String,
    version_id: String,
    version_number: String,
    filename: String,
    url: String,
    hash: String,
}

fn resolve(
    client: &Client,
    project: &str,
    pinned: &str,
    kind: &str,
    loader: &str,
    skip_sodium: bool,
    version: &str,
    seen: &mut HashMap<String, String>,
    files: &mut Vec<Download>,
) -> Result<()> {
    if project == "AANobbMI" && kind == "mod" && skip_sodium {
        return Ok(());
    }
    if seen.len() >= 64 {
        return Err("Слишком много зависимостей".into());
    }
    if let Some(prev) = seen.get(project) {
        return if pinned.is_empty() || pinned == prev {
            Ok(())
        } else {
            Err("Конфликт версий зависимостей".into())
        };
    }
    let chosen_version = if !pinned.is_empty() {
        if !safe_id(pinned) {
            return Err("Некорректная версия Modrinth".into());
        }
        get_json(client, &format!("{API}/version/{pinned}"))?
    } else {
        if !safe_id(project) {
            return Err("Некорректный проект Modrinth".into());
        }
        let mut request = client
            .get(format!("{API}/project/{project}/version"))
            .query(&[("game_versions", json!([version]).to_string())]);
        if kind == "mod" {
            request = request.query(&[("loaders", json!([loader]).to_string())]);
        }
        let versions: Vec<Value> = request
            .send()
            .and_then(|r| r.error_for_status())
            .and_then(|r| r.json())
            .map_err(error)?;
        versions
            .iter()
            .find(|v| text(v, "version_type") == "release")
            .or(versions.first())
            .cloned()
            .ok_or("Нет совместимой версии для этой сборки")?
    };
    let id = text(&chosen_version, "project_id");
    if id == "AANobbMI" && kind == "mod" && skip_sodium {
        return Ok(());
    }
    if !safe_id(id)
        || !array(&chosen_version["game_versions"])
            .iter()
            .any(|v| v == version)
        || kind == "mod"
            && !array(&chosen_version["loaders"])
                .iter()
                .any(|v| v == loader)
    {
        return Err("Зависимость несовместима с выбранной сборкой".into());
    }
    let chosen = text(&chosen_version, "id");
    if let Some(previous) = seen.insert(id.into(), chosen.into()) {
        return if previous == chosen {
            Ok(())
        } else {
            Err("Конфликт версий зависимостей".into())
        };
    }
    for dependency in array(&chosen_version["dependencies"])
        .iter()
        .filter(|d| text(d, "dependency_type") == "required")
    {
        let dependency_project = text(dependency, "project_id");
        if skip_sodium && kind == "mod" && dependency_project == "P7dR8mSH" {
            continue;
        }
        resolve(
            client,
            dependency_project,
            text(dependency, "version_id"),
            kind,
            loader,
            skip_sodium,
            version,
            seen,
            files,
        )?;
    }
    let (_, extension) = destination(kind)?;
    let suitable = |file: &&Value| {
        text(file, "filename")
            .to_ascii_lowercase()
            .ends_with(extension)
    };
    let candidates = array(&chosen_version["files"]);
    let file = candidates
        .iter()
        .filter(suitable)
        .find(|f| f["primary"] == true)
        .or_else(|| candidates.iter().find(suitable))
        .ok_or("Подходящий файл отсутствует")?;
    let filename = text(file, "filename");
    if filename.len() > 200
        || filename
            .chars()
            .any(|c| c.is_control() || "<>:\"/\\|?*".contains(c))
    {
        return Err("Некорректное имя файла".into());
    }
    let url = reqwest::Url::parse(text(file, "url")).map_err(error)?;
    if url.scheme() != "https" || url.host_str() != Some("cdn.modrinth.com") {
        return Err("Неизвестный источник файла".into());
    }
    files.push(Download {
        project: id.into(),
        version_id: chosen.into(),
        version_number: text(&chosen_version, "version_number").into(),
        filename: filename.into(),
        url: url.to_string(),
        hash: text(&file["hashes"], "sha512").into(),
    });
    Ok(())
}

pub fn install(
    project: &str,
    kind: &str,
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
) -> Result<usize> {
    let target = resolve_instance(visuals, build, version, loader)?;
    check_target(kind, &target)?;
    if !safe_id(project) {
        return Err("Некорректный проект Modrinth".into());
    }
    install_resolved(&client()?, project, kind, &target)
}

pub fn install_files(
    client: &Client,
    project: &str,
    kind: &str,
    visuals: bool,
    build: &str,
    loader: &str,
    version: &str,
) -> Result<usize> {
    let target = resolve_instance(visuals, build, version, loader)?;
    check_target(kind, &target)?;
    install_resolved(client, project, kind, &target)
}

fn receipt_for(file: &Download, kind: &str, meta: Option<&Value>, filename: &str) -> Receipt {
    let title = meta.map(|m| text(m, "title")).unwrap_or_default();
    let icon_url = meta.map(|m| text(m, "icon_url")).unwrap_or_default();
    let description = meta.map(|m| text(m, "description")).unwrap_or_default();
    Receipt {
        project: file.project.clone(),
        kind: kind.to_string(),
        filename: filename.to_string(),
        version_id: file.version_id.clone(),
        version_number: file.version_number.clone(),
        title: if title.is_empty() {
            file.project.clone()
        } else {
            title.to_string()
        },
        icon_url: icon_url.to_string(),
        description: description.to_string(),
    }
}

fn ensure_download(client: &Client, file: &Download, path: &Path, replace: bool) -> Result<()> {
    if path.exists() {
        let hash = sha512_file(path)?;
        if hash.eq_ignore_ascii_case(&file.hash) {
            return Ok(());
        }
        if !replace {
            return Err(format!("Файл уже есть и отличается: {}", file.filename));
        }
        fs::remove_file(path).map_err(error)?;
    }
    let response = client
        .get(&file.url)
        .send()
        .and_then(|r| r.error_for_status())
        .map_err(error)?;
    if response.url().host_str() != Some("cdn.modrinth.com") {
        return Err("Недопустимый адрес загрузки".into());
    }
    let mut data = Vec::new();
    response
        .take(128 * 1024 * 1024 + 1)
        .read_to_end(&mut data)
        .map_err(error)?;
    if data.len() > 128 * 1024 * 1024
        || !format!("{:x}", Sha512::digest(&data)).eq_ignore_ascii_case(&file.hash)
    {
        return Err(format!("Не прошла проверка файла: {}", file.filename));
    }
    write_atomic(path, &data)
}

fn install_resolved(
    client: &Client,
    project: &str,
    kind: &str,
    target: &InstanceTarget,
) -> Result<usize> {
    let loader = check_target(kind, target)?;
    let _guard = WRITES.lock().map_err(error)?;
    let (directory, _) = destination(kind)?;
    let base = &target.dir;
    let mut files = Vec::new();
    resolve(
        client,
        project,
        "",
        kind,
        loader,
        target.visuals,
        &target.version,
        &mut HashMap::new(),
        &mut files,
    )?;
    let meta = project_meta(client, &files.iter().map(|f| f.project.clone()).collect::<Vec<_>>());
    for file in &files {
        let previous = read_receipt(base, &file.project);
        let previous_actual = previous
            .as_ref()
            .and_then(|r| receipt_file_in(base, kind, r));
        let mut keep_disabled = false;
        if let Some((old_name, old_enabled)) = &previous_actual {
            if strip_disabled(old_name) != file.filename {
                return Err(format!(
                    "Сначала убери старую версию из папки сборки: {old_name}"
                ));
            }
            keep_disabled = !*old_enabled;
        }
        let final_name = if keep_disabled {
            format!("{}.disabled", file.filename)
        } else {
            file.filename.clone()
        };
        let path = base.join(directory).join(&final_name);
        ensure_download(client, file, &path, false)?;
        let receipt = receipt_for(file, kind, meta.get(&file.project), &final_name);
        write_receipt(base, &receipt)?;
    }
    Ok(files.len())
}

pub fn open_folder(visuals: bool, build: &str, loader: &str, version: &str) -> Result<()> {
    let target = resolve_instance(visuals, build, version, loader)?;
    let path = target.dir;
    fs::create_dir_all(&path).map_err(error)?;
    std::process::Command::new("explorer.exe")
        .arg(&path)
        .spawn()
        .map_err(error)?;
    Ok(())
}

pub fn open_mods_folder(visuals: bool, build: &str, loader: &str, version: &str) -> Result<()> {
    let target = resolve_instance(visuals, build, version, loader)?;
    let path = target.dir.join(if target.visuals || !target.loader.is_empty() {
        "mods"
    } else {
        "resourcepacks"
    });
    fs::create_dir_all(&path).map_err(error)?;
    std::process::Command::new("explorer.exe")
        .arg(&path)
        .spawn()
        .map_err(error)?;
    Ok(())
}
