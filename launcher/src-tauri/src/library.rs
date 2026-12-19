use crate::store::{
    error, resolve_instance, safe_id, valid_loader, write_atomic, InstanceTarget, Result,
    VERSION, WRITES,
};
use reqwest::blocking::Client;
use serde_json::{json, Value};
use sha2::{Digest, Sha512};
use std::{
    collections::HashMap,
    fs,
    io::Read,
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
            hit["installed"] = json!(
                safe_id(id)
                    && (base.join("installed").join(id).exists()
                        || (target.visuals && kind == "mod" && id == "AANobbMI"))
            );
        }
    }
    Ok(result)
}

struct Download {
    project: String,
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
        resolve(
            client,
            text(dependency, "project_id"),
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
    for file in &files {
        let path = base.join(directory).join(&file.filename);
        let receipt = base.join("installed").join(&file.project);
        if let Ok(previous) = fs::read_to_string(&receipt) {
            if previous != file.filename && base.join(directory).join(&previous).exists() {
                return Err(format!(
                    "Сначала убери старую версию из папки сборки: {previous}"
                ));
            }
        }
        if path.exists() {
            let hash = format!("{:x}", Sha512::digest(fs::read(&path).map_err(error)?));
            if !hash.eq_ignore_ascii_case(&file.hash) {
                return Err(format!("Файл уже есть и отличается: {}", file.filename));
            }
        } else {
            let response = client
                .get(&file.url)
                .send()
                .and_then(|r| r.error_for_status())
                .map_err(error)?;
            if response.url().host_str() != Some("cdn.modrinth.com") {
                return Err("Недопустимый адрес загрузки".into());
            }
            use std::io::Read;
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
            write_atomic(&path, &data)?;
        }
        write_atomic(&receipt, file.filename.as_bytes())?;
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
