use crate::library::{array, client, fetch_bytes, get_json, install_files, text};
use crate::store::*;
use reqwest::blocking::Client;
use serde_json::{json, Value};
use sha1::{Digest, Sha1};
use std::{
    cmp::Ordering as CmpOrdering,
    collections::{HashMap, HashSet, VecDeque},
    fs::{self, File},
    io::{Read, Write},
    path::{Path, PathBuf},
    process::{Command, Stdio},
    sync::{
        atomic::{AtomicBool, AtomicUsize, Ordering},
        Mutex, OnceLock,
    },
    time::{Duration, SystemTime, UNIX_EPOCH},
};
use tauri::{AppHandle, Emitter};
use zip::ZipArchive;

const MANIFEST: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
const RESOURCES: &str = "https://resources.download.minecraft.net";
const MOD: &[u8] = include_bytes!("../../../build/libs/some-visuals-1.21.11.jar");
const FABRIC_META: &str = "https://meta.fabricmc.net/v2";
const QUILT_META: &str = "https://meta.quiltmc.org/v3";
const FORGE_META: &str = "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml";
const FORGE_MAVEN: &str = "https://maven.minecraftforge.net/net/minecraftforge/forge";
const NEO_META: &str =
    "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml";
const NEO_MAVEN: &str = "https://maven.neoforged.net/releases/net/neoforged/neoforge";
const NEO_LEGACY_META: &str =
    "https://maven.neoforged.net/releases/net/neoforged/forge/maven-metadata.xml";
const NEO_LEGACY_MAVEN: &str = "https://maven.neoforged.net/releases/net/neoforged/forge";
static LOADER_CACHE: OnceLock<Mutex<HashMap<String, Value>>> = OnceLock::new();

fn emit(app: &AppHandle, stage: &str, message: &str, percent: f64) {
    let _ = app.emit(
        "launch-progress",
        json!({
            "stage": stage,
            "message": message,
            "percent": percent.clamp(0.0, 100.0)
        }),
    );
}

fn hidden_command(program: impl AsRef<std::ffi::OsStr>) -> Command {
    let mut cmd = Command::new(program);
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x08000000);
    }
    cmd
}

fn non_empty(value: &str) -> Option<String> {
    if value.is_empty() {
        None
    } else {
        Some(value.to_string())
    }
}

fn sha1_hex(data: &[u8]) -> String {
    format!("{:x}", Sha1::digest(data))
}

fn file_sha1(path: &Path) -> Option<String> {
    let mut file = File::open(path).ok()?;
    let mut hasher = Sha1::new();
    let mut buf = [0u8; 64 * 1024];
    loop {
        let n = file.read(&mut buf).ok()?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Some(format!("{:x}", hasher.finalize()))
}

#[derive(Clone)]
struct Task {
    url: String,
    path: PathBuf,
    sha1: Option<String>,
    size: Option<u64>,
}

fn task_ok(task: &Task) -> bool {
    let Ok(meta) = fs::metadata(&task.path) else {
        return false;
    };
    if !meta.is_file() {
        return false;
    }
    if let Some(size) = task.size {
        return meta.len() == size;
    }
    if let Some(hash) = &task.sha1 {
        return file_sha1(&task.path)
            .map(|h| h.eq_ignore_ascii_case(hash))
            .unwrap_or(false);
    }
    meta.len() > 0
}

fn fetch_task(client: &Client, task: &Task) -> Result<()> {
    let resp = client
        .get(&task.url)
        .send()
        .map_err(|e| format!("Ошибка загрузки: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!(
            "Сервер вернул ошибку {} при загрузке файла",
            resp.status().as_u16()
        ));
    }
    let data = resp.bytes().map_err(error)?;
    if let Some(size) = task.size {
        if data.len() as u64 != size {
            return Err("Размер загруженного файла не совпадает".into());
        }
    }
    if let Some(hash) = &task.sha1 {
        if !sha1_hex(&data).eq_ignore_ascii_case(hash) {
            return Err("Файл повреждён (неверная контрольная сумма)".into());
        }
    }
    write_atomic(&task.path, &data)
}

fn fetch_task_retry(client: &Client, task: &Task) -> Result<()> {
    let mut last = String::new();
    for attempt in 0..3 {
        match fetch_task(client, task) {
            Ok(()) => return Ok(()),
            Err(e) => {
                last = e;
                std::thread::sleep(Duration::from_millis(350 * (attempt + 1)));
            }
        }
    }
    Err(last)
}

fn download_all(
    app: &AppHandle,
    client: &Client,
    tasks: Vec<Task>,
    label: &str,
    base: f64,
    span: f64,
) -> Result<()> {
    let total = tasks.len();
    let pending: Vec<Task> = tasks.into_iter().filter(|t| !task_ok(t)).collect();
    if pending.is_empty() {
        if total > 0 {
            emit(app, "download", &format!("{label}: всё уже загружено"), base + span);
        }
        return Ok(());
    }
    let skipped = total - pending.len();
    let queue = Mutex::new(VecDeque::from(pending));
    let done = AtomicUsize::new(skipped);
    let failed = AtomicBool::new(false);
    let err: Mutex<Option<String>> = Mutex::new(None);
    let workers = 16.min(total.max(1));
    emit(app, "download", &format!("{label}: 0 / {total}"), base);
    std::thread::scope(|scope| {
        for _ in 0..workers {
            scope.spawn(|| loop {
                if failed.load(Ordering::Relaxed) {
                    break;
                }
                let next = { queue.lock().ok().and_then(|mut q| q.pop_front()) };
                let Some(task) = next else { break };
                if let Err(e) = fetch_task_retry(client, &task) {
                    failed.store(true, Ordering::Relaxed);
                    if let Ok(mut slot) = err.lock() {
                        if slot.is_none() {
                            *slot = Some(e);
                        }
                    }
                    break;
                }
                let n = done.fetch_add(1, Ordering::Relaxed) + 1;
                if n == total || n % 20 == 0 {
                    let pct = base + span * (n as f64 / total as f64);
                    emit(app, "download", &format!("{label}: {n} / {total}"), pct);
                }
            });
        }
    });
    if let Some(message) = err.into_inner().map_err(error)? {
        return Err(message);
    }
    emit(app, "download", &format!("{label}: готово"), base + span);
    Ok(())
}

fn rules_allow(rules: Option<&Vec<Value>>) -> bool {
    let Some(rules) = rules else {
        return true;
    };
    let mut allow = false;
    for rule in rules {
        let mut matches = true;
        if let Some(os) = rule.get("os") {
            if let Some(name) = os.get("name").and_then(Value::as_str) {
                let ours = if cfg!(target_os = "windows") {
                    "windows"
                } else if cfg!(target_os = "macos") {
                    "osx"
                } else {
                    "linux"
                };
                if name != ours {
                    matches = false;
                }
            }
            if let Some(arch) = os.get("arch").and_then(Value::as_str) {
                let ours = if cfg!(target_arch = "x86_64") {
                    "x64"
                } else if cfg!(target_arch = "aarch64") {
                    "arm64"
                } else {
                    "x86"
                };
                if arch != ours {
                    matches = false;
                }
            }
        }
        if let Some(features) = rule.get("features").and_then(Value::as_object) {
            for value in features.values() {
                if value.as_bool() == Some(true) {
                    matches = false;
                }
            }
        }
        if matches {
            allow = rule.get("action").and_then(Value::as_str) == Some("allow");
        }
    }
    allow
}

fn collect_args(list: Option<&Vec<Value>>, out: &mut Vec<String>) {
    let Some(list) = list else { return };
    for item in list {
        match item {
            Value::String(s) => out.push(s.clone()),
            Value::Object(o) => {
                let rules = o.get("rules").and_then(Value::as_array);
                if rules_allow(rules) {
                    match o.get("value") {
                        Some(Value::String(s)) => out.push(s.clone()),
                        Some(Value::Array(a)) => {
                            for v in a {
                                if let Some(s) = v.as_str() {
                                    out.push(s.to_string());
                                }
                            }
                        }
                        _ => {}
                    }
                }
            }
            _ => {}
        }
    }
}

fn platform_key() -> &'static str {
    if cfg!(target_os = "windows") {
        "windows"
    } else if cfg!(target_os = "macos") {
        "osx"
    } else {
        "linux"
    }
}

fn classifier_allowed(name: &str) -> bool {
    let parts: Vec<&str> = name.split(':').collect();
    if parts.len() < 4 {
        return true;
    }
    let c = parts[3];
    if !c.starts_with("natives-") {
        return true;
    }
    let expected = if cfg!(target_arch = "aarch64") {
        "natives-windows-arm64"
    } else {
        "natives-windows"
    };
    c == expected
}

#[derive(Clone)]
struct NativeJar {
    path: PathBuf,
    excludes: Vec<String>,
}

fn safe_rel_path(rel: &Path) -> Option<String> {
    let mut parts = Vec::new();
    for component in rel.components() {
        match component {
            std::path::Component::Normal(part) => {
                let s = part.to_str()?;
                if s.contains(':') || s.contains('\\') {
                    return None;
                }
                parts.push(s.to_string());
            }
            _ => return None,
        }
    }
    if parts.is_empty() {
        None
    } else {
        Some(parts.join("/"))
    }
}

fn extract_natives(jar: &Path, dest: &Path, excludes: &[String]) -> Result<()> {
    let file = File::open(jar).map_err(error)?;
    let mut archive = ZipArchive::new(file).map_err(error)?;
    let excludes: Vec<String> = excludes
        .iter()
        .map(|e| e.replace('\\', "/").to_ascii_lowercase())
        .collect();
    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(error)?;
        let Some(rel) = entry.enclosed_name().map(|p| p.to_path_buf()) else {
            continue;
        };
        let Some(rel_str) = safe_rel_path(&rel) else {
            continue;
        };
        let lower = rel_str.to_ascii_lowercase();
        if lower.starts_with("meta-inf/")
            || lower.starts_with("__macosx/")
            || excludes.iter().any(|ex| !ex.is_empty() && lower.starts_with(ex))
        {
            continue;
        }
        let name = rel
            .file_name()
            .map(|n| n.to_string_lossy().to_ascii_lowercase())
            .unwrap_or_default();
        if entry.is_dir()
            || !(name.ends_with(".dll") || name.ends_with(".so") || name.ends_with(".dylib"))
        {
            continue;
        }
        let out = dest.join(&rel);
        if let Some(parent) = out.parent() {
            fs::create_dir_all(parent).map_err(error)?;
        }
        let mut data = Vec::with_capacity(entry.size() as usize);
        entry.read_to_end(&mut data).map_err(error)?;
        if let Ok(meta) = fs::metadata(&out) {
            if meta.is_file()
                && meta.len() == data.len() as u64
                && file_sha1(&out)
                    .map(|h| h.eq_ignore_ascii_case(&sha1_hex(&data)))
                    .unwrap_or(false)
            {
                continue;
            }
        }
        write_atomic(&out, &data)?;
    }
    Ok(())
}

fn extract_zip(zip_path: &Path, dest: &Path) -> Result<()> {
    let file = File::open(zip_path).map_err(error)?;
    let mut archive = ZipArchive::new(file).map_err(error)?;
    fs::create_dir_all(dest).map_err(error)?;
    for i in 0..archive.len() {
        let mut entry = archive.by_index(i).map_err(error)?;
        let Some(rel) = entry.enclosed_name().map(|p| p.to_path_buf()) else {
            continue;
        };
        let out = dest.join(rel);
        if entry.is_dir() {
            fs::create_dir_all(&out).map_err(error)?;
            continue;
        }
        if let Some(parent) = out.parent() {
            fs::create_dir_all(parent).map_err(error)?;
        }
        let mut data = Vec::with_capacity(entry.size() as usize);
        entry.read_to_end(&mut data).map_err(error)?;
        let mut f = File::create(&out).map_err(error)?;
        f.write_all(&data).map_err(error)?;
    }
    Ok(())
}

fn find_java_exes(base: &Path) -> Vec<PathBuf> {
    let mut out = Vec::new();
    for name in ["java.exe", "javaw.exe"] {
        let p = base.join("bin").join(name);
        if p.is_file() {
            out.push(p);
        }
    }
    if let Ok(entries) = fs::read_dir(base) {
        let mut dirs: Vec<PathBuf> = entries
            .flatten()
            .map(|e| e.path())
            .filter(|p| p.is_dir())
            .collect();
        dirs.sort();
        for p in dirs {
            for name in ["java.exe", "javaw.exe"] {
                let j = p.join("bin").join(name);
                if j.is_file() {
                    out.push(j);
                }
            }
        }
    }
    out
}

fn normalize_java(path: &Path) -> Option<PathBuf> {
    if path.is_dir() {
        for name in ["java.exe", "javaw.exe"] {
            let p = path.join("bin").join(name);
            if p.is_file() {
                return normalize_java(&p);
            }
        }
        return None;
    }
    if !path.is_file() {
        return None;
    }
    let name = path.file_name()?.to_string_lossy().to_ascii_lowercase();
    if name == "javaw.exe" {
        let j = path.with_file_name("java.exe");
        if j.is_file() {
            return Some(j);
        }
    }
    Some(path.to_path_buf())
}

fn java_version(java: &Path) -> Option<(u32, String)> {
    let out = hidden_command(java).arg("-version").output().ok()?;
    let text = format!(
        "{}{}",
        String::from_utf8_lossy(&out.stdout),
        String::from_utf8_lossy(&out.stderr)
    );
    let start = text.find('"')? + 1;
    let end = text[start..].find('"')? + start;
    let ver = &text[start..end];
    let mut parts = ver.split(|c: char| c == '.' || c == '_' || c == '-' || c == '+');
    let mut major: u32 = parts.next()?.parse().ok()?;
    if major == 1 {
        major = parts.next()?.parse().ok()?;
    }
    let line = text.lines().next().unwrap_or_default().trim().to_string();
    Some((major, line))
}

fn java_major(java: &Path) -> Option<u32> {
    java_version(java).map(|(major, _)| major)
}

fn jre_major(required: u32) -> u32 {
    if required == 16 {
        17
    } else {
        required.max(8)
    }
}

fn java_compatible(found: u32, required: u32) -> bool {
    found == required
        || (required == 16 && found == 17)
        || (required >= 21 && found > required)
}

fn find_java_candidates(setting: &str) -> Vec<PathBuf> {
    let mut out = Vec::new();
    let configured = setting.trim().trim_matches('"');
    if !configured.is_empty() {
        out.push(PathBuf::from(configured));
    }
    if let Ok(root) = root() {
        let runtime = root.join("runtime");
        if let Ok(entries) = fs::read_dir(&runtime) {
            let mut dirs: Vec<PathBuf> = entries
                .flatten()
                .map(|e| e.path())
                .filter(|p| p.is_dir())
                .collect();
            dirs.sort();
            for dir in dirs {
                out.extend(find_java_exes(&dir));
            }
        }
    }
    if let Some(jh) = std::env::var_os("JAVA_HOME") {
        out.push(PathBuf::from(jh).join("bin").join("java.exe"));
    }
    if let Ok(output) = hidden_command("where").arg("java").output() {
        for line in String::from_utf8_lossy(&output.stdout).lines() {
            let line = line.trim();
            if !line.is_empty() {
                out.push(PathBuf::from(line));
            }
        }
    }
    out
}

fn launch_exe(java: &Path) -> PathBuf {
    let javaw = java.with_file_name("javaw.exe");
    if javaw.is_file() {
        javaw
    } else {
        java.to_path_buf()
    }
}

pub fn check_java(setting: &str) -> Result<Value> {
    for cand in find_java_candidates(setting) {
        let Some(java) = normalize_java(&cand) else {
            continue;
        };
        if let Some((major, version)) = java_version(&java) {
            return Ok(json!({
                "found": true,
                "major": major,
                "compatible": true,
                "path": java.to_string_lossy(),
                "version": version,
            }));
        }
    }
    Ok(json!({ "found": false, "compatible": false, "path": "", "version": "" }))
}

fn jre_url(major: u32) -> String {
    format!(
        "https://api.adoptium.net/v3/binary/latest/{major}/ga/windows/x64/jre/hotspot/normal/eclipse"
    )
}

fn ensure_java(app: &AppHandle, client: &Client, setting: &str, required: u32) -> Result<PathBuf> {
    for cand in find_java_candidates(setting) {
        let Some(java) = normalize_java(&cand) else {
            continue;
        };
        if java_major(&java)
            .map(|m| java_compatible(m, required))
            .unwrap_or(false)
        {
            return Ok(launch_exe(&java));
        }
    }
    let major = jre_major(required);
    let runtime = root()?.join("runtime");
    fs::create_dir_all(&runtime).map_err(error)?;
    let zip_path = runtime.join(format!("jre{major}.zip"));
    let dest = runtime.join(format!("jre{major}"));
    emit(
        app,
        "java",
        &format!("Загрузка Java {major} (JRE)…"),
        3.0,
    );
    for attempt in 0..2 {
        if attempt == 1 || !zip_path.is_file() {
            if zip_path.exists() {
                let _ = fs::remove_file(&zip_path);
            }
            let task = Task {
                url: jre_url(major),
                path: zip_path.clone(),
                sha1: None,
                size: None,
            };
            fetch_task(client, &task).map_err(|e| format!("Не удалось скачать Java {major}: {e}"))?;
        }
        emit(
            app,
            "java",
            &format!("Распаковка Java {major}…"),
            4.5,
        );
        if dest.exists() {
            let _ = fs::remove_dir_all(&dest);
        }
        match extract_zip(&zip_path, &dest) {
            Ok(()) => {
                if let Some(java) = find_java_exes(&dest)
                    .into_iter()
                    .find_map(|p| normalize_java(&p))
                {
                    if java_major(&java)
                        .map(|m| java_compatible(m, required))
                        .unwrap_or(false)
                    {
                        let _ = fs::remove_file(&zip_path);
                        return Ok(launch_exe(&java));
                    }
                }
                let _ = fs::remove_file(&zip_path);
            }
            Err(_) => {
                let _ = fs::remove_file(&zip_path);
                if attempt == 1 {
                    return Err(format!("Не удалось распаковать Java {major}"));
                }
            }
        }
    }
    Err(format!("Не удалось установить Java {major}"))
}

fn get_text(client: &Client, url: &str) -> Result<String> {
    let resp = client
        .get(url)
        .send()
        .map_err(|e| format!("Сеть недоступна: {e}"))?;
    let status = resp.status();
    if !status.is_success() {
        return Err(format!("Сервер вернул ошибку {}", status.as_u16()));
    }
    resp.text().map_err(error)
}

fn get_text_opt(client: &Client, url: &str) -> Result<Option<String>> {
    let resp = client
        .get(url)
        .send()
        .map_err(|e| format!("Сеть недоступна: {e}"))?;
    let status = resp.status();
    let body = resp.text().map_err(error)?;
    if !status.is_success() {
        return Ok(None);
    }
    Ok(Some(body))
}

fn get_json_opt(client: &Client, url: &str) -> Result<Option<Value>> {
    let resp = client
        .get(url)
        .send()
        .map_err(|e| format!("Сеть недоступна: {e}"))?;
    let status = resp.status();
    if matches!(status.as_u16(), 400 | 404) {
        return Ok(None);
    }
    let bytes = resp.bytes().map_err(error)?;
    if !status.is_success() {
        return Err(format!("Сервер вернул ошибку {}", status.as_u16()));
    }
    serde_json::from_slice(&bytes).map(Some).map_err(error)
}

fn version_tokens(value: &str) -> Vec<(bool, u64, String)> {
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut digits: Option<bool> = None;
    let push = |out: &mut Vec<(bool, u64, String)>, cur: &mut String, is_num: bool| {
        let s = std::mem::take(cur);
        if is_num {
            out.push((true, s.parse().unwrap_or(0), String::new()));
        } else {
            out.push((false, 0, s.to_ascii_lowercase()));
        }
    };
    for ch in value.chars() {
        if ch.is_ascii_alphanumeric() {
            let is_num = ch.is_ascii_digit();
            if let Some(prev) = digits {
                if prev != is_num && !cur.is_empty() {
                    push(&mut out, &mut cur, prev);
                }
            }
            digits = Some(is_num);
            cur.push(ch);
        } else if !cur.is_empty() {
            push(&mut out, &mut cur, digits.unwrap_or(false));
            digits = None;
        }
    }
    if !cur.is_empty() {
        push(&mut out, &mut cur, digits.unwrap_or(false));
    }
    out
}

fn version_cmp(a: &str, b: &str) -> CmpOrdering {
    let ta = version_tokens(a);
    let tb = version_tokens(b);
    for i in 0..ta.len().max(tb.len()) {
        match (ta.get(i), tb.get(i)) {
            (Some(x), Some(y)) => {
                let ord = match (x.0, y.0) {
                    (true, true) => x.1.cmp(&y.1),
                    (false, false) => x.2.cmp(&y.2),
                    (true, false) => CmpOrdering::Greater,
                    (false, true) => CmpOrdering::Less,
                };
                if ord != CmpOrdering::Equal {
                    return ord;
                }
            }
            (Some(_), None) => return CmpOrdering::Greater,
            (None, Some(_)) => return CmpOrdering::Less,
            (None, None) => break,
        }
    }
    CmpOrdering::Equal
}

fn xml_versions(xml: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut rest = xml;
    while let Some(start) = rest.find("<version>") {
        let after = &rest[start + "<version>".len()..];
        let Some(end) = after.find("</version>") else {
            break;
        };
        let value = after[..end].trim();
        if !value.is_empty() {
            out.push(value.to_string());
        }
        rest = &after[end + "</version>".len()..];
    }
    out
}

fn pick_newest(list: &[String], exclude: &[&str]) -> Option<String> {
    let allowed: Vec<&String> = list
        .iter()
        .filter(|v| {
            let lower = v.to_ascii_lowercase();
            !exclude.iter().any(|word| lower.contains(word))
        })
        .collect();
    let pool = if allowed.is_empty() {
        list.iter().collect::<Vec<_>>()
    } else {
        allowed
    };
    pool.into_iter()
        .max_by(|a, b| version_cmp(a, b))
        .cloned()
}

pub fn fabric_latest(client: &Client, mc: &str) -> Result<Option<String>> {
    let url = format!("{FABRIC_META}/versions/loader/{mc}");
    let Some(list) = get_json_opt(client, &url)? else {
        return Ok(None);
    };
    for item in array(&list) {
        let ver = text(&item["loader"], "version");
        if !ver.is_empty() && safe_id(ver) {
            return Ok(Some(ver.to_string()));
        }
    }
    Ok(None)
}

pub fn quilt_latest(client: &Client, mc: &str) -> Result<Option<String>> {
    let url = format!("{QUILT_META}/versions/loader/{mc}");
    let Some(list) = get_json_opt(client, &url)? else {
        return Ok(None);
    };
    let mut versions: Vec<String> = Vec::new();
    for item in array(&list) {
        let ver = text(&item["loader"], "version");
        if !ver.is_empty() && safe_id(ver) && !versions.iter().any(|v| v == ver) {
            versions.push(ver.to_string());
        }
    }
    Ok(pick_newest(&versions, &["beta", "alpha", "rc", "pre", "snapshot"]))
}

struct InstallerSpec {
    version: String,
    profile_id: String,
    installer_url: String,
    file_name: String,
}

pub fn forge_spec(client: &Client, mc: &str) -> Result<Option<InstallerSpec>> {
    if version_cmp(mc, "1.12.2") == CmpOrdering::Less {
        return Ok(None);
    }
    let xml = get_text(client, FORGE_META)?;
    let prefix = format!("{mc}-");
    let mut list: Vec<String> = xml_versions(&xml)
        .into_iter()
        .filter(|v| v.starts_with(&prefix) && v.len() > prefix.len())
        .collect();
    if list.is_empty() {
        return Ok(None);
    }
    let stable: Vec<String> = list
        .iter()
        .filter(|v| !v.to_ascii_lowercase().contains("beta"))
        .cloned()
        .collect();
    if !stable.is_empty() {
        list = stable;
    }
    let Some(coord) = list
        .into_iter()
        .max_by(|a, b| version_cmp(a, b))
    else {
        return Ok(None);
    };
    let short = coord[prefix.len()..].to_string();
    Ok(Some(InstallerSpec {
        profile_id: format!("{mc}-forge-{short}"),
        installer_url: format!("{FORGE_MAVEN}/{coord}/forge-{coord}-installer.jar"),
        file_name: format!("forge-{coord}-installer.jar"),
        version: short,
    }))
}

pub fn neoforge_spec(client: &Client, mc: &str) -> Result<Option<InstallerSpec>> {
    if mc == "1.20.1" {
        let xml = get_text(client, NEO_LEGACY_META)?;
        let prefix = "1.20.1-";
        let mut list: Vec<String> = xml_versions(&xml)
            .into_iter()
            .filter(|v| v.starts_with(prefix) && v.len() > prefix.len())
            .collect();
        if list.is_empty() {
            return Ok(None);
        }
        let stable: Vec<String> = list
            .iter()
            .filter(|v| !v.to_ascii_lowercase().contains("beta"))
            .cloned()
            .collect();
        if !stable.is_empty() {
            list = stable;
        }
        let Some(coord) = list.into_iter().max_by(|a, b| version_cmp(a, b)) else {
            return Ok(None);
        };
        let short = coord[prefix.len()..].to_string();
        return Ok(Some(InstallerSpec {
            profile_id: format!("{mc}-forge-{short}"),
            installer_url: format!(
                "{NEO_LEGACY_MAVEN}/{coord}/forge-{coord}-installer.jar"
            ),
            file_name: format!("forge-{coord}-installer.jar"),
            version: short,
        }));
    }
    let parts: Vec<&str> = mc.split('.').collect();
    let prefix = if parts.first() == Some(&"1") {
        match parts.as_slice() {
            [_, minor, patch, ..] => format!("{minor}.{patch}."),
            [_, minor] => format!("{minor}.0."),
            _ => return Ok(None),
        }
    } else if parts.len() >= 3 {
        format!("{mc}.")
    } else if !parts.is_empty() {
        format!("{mc}.0.")
    } else {
        return Ok(None);
    };
    let xml = get_text(client, NEO_META)?;
    let list: Vec<String> = xml_versions(&xml)
        .into_iter()
        .filter(|v| {
            let lower = v.to_ascii_lowercase();
            v.starts_with(&prefix) && !lower.contains("alpha") && !lower.contains("snapshot")
        })
        .collect();
    if list.is_empty() {
        return Ok(None);
    }
    let excluded = ["-beta", "-alpha", "snapshot"];
    let Some(ver) = pick_newest(&list, &excluded) else {
        return Ok(None);
    };
    Ok(Some(InstallerSpec {
        profile_id: format!("neoforge-{ver}"),
        installer_url: format!("{NEO_MAVEN}/{ver}/neoforge-{ver}-installer.jar"),
        file_name: format!("neoforge-{ver}-installer.jar"),
        version: ver,
    }))
}

pub fn loader_versions(version: &str) -> Result<Value> {
    if !safe_id(version) {
        return Err("Некорректная версия Minecraft".into());
    }
    let cache = LOADER_CACHE.get_or_init(|| Mutex::new(HashMap::new()));
    if let Ok(guard) = cache.lock() {
        if let Some(hit) = guard.get(version) {
            return Ok(hit.clone());
        }
    }
    let client = client()?;
    let (fabric, quilt, forge, neoforge) = std::thread::scope(|scope| {
        let c = client.clone();
        let v = version.to_string();
        let fabric = scope.spawn(move || fabric_latest(&c, &v));
        let c = client.clone();
        let v = version.to_string();
        let quilt = scope.spawn(move || quilt_latest(&c, &v));
        let c = client.clone();
        let v = version.to_string();
        let forge = scope.spawn(move || forge_spec(&c, &v));
        let c = client.clone();
        let v = version.to_string();
        let neoforge = scope.spawn(move || neoforge_spec(&c, &v));
        let fabric = fabric
            .join()
            .unwrap_or_else(|_| Err("Ошибка проверки Fabric".into()));
        let quilt = quilt
            .join()
            .unwrap_or_else(|_| Err("Ошибка проверки Quilt".into()));
        let forge = forge
            .join()
            .unwrap_or_else(|_| Err("Ошибка проверки Forge".into()))
            .map(|spec| spec.map(|s| s.version));
        let neoforge = neoforge
            .join()
            .unwrap_or_else(|_| Err("Ошибка проверки NeoForge".into()))
            .map(|spec| spec.map(|s| s.version));
        (fabric, quilt, forge, neoforge)
    });
    let mut map = serde_json::Map::new();
    for (id, result) in [
        ("fabric", fabric),
        ("forge", forge),
        ("neoforge", neoforge),
        ("quilt", quilt),
    ] {
        match result {
            Ok(Some(value)) => {
                map.insert(id.into(), Value::String(value));
            }
            Ok(None) => {}
            Err(message) => return Err(message),
        }
    }
    let value = Value::Object(map);
    if let Ok(mut guard) = cache.lock() {
        guard.insert(version.to_string(), value.clone());
    }
    Ok(value)
}

fn console_java(launch_java: &Path) -> PathBuf {
    let java = launch_java.with_file_name("java.exe");
    if java.is_file() {
        java
    } else {
        launch_java.to_path_buf()
    }
}

fn ensure_logging(client: &Client, json: &Value) -> Result<()> {
    let Some(file) = json
        .get("logging")
        .and_then(|l| l.get("client"))
        .and_then(|c| c.get("file"))
    else {
        return Ok(());
    };
    let id = text(file, "id");
    if id.is_empty() || !safe_id(id) || !id.ends_with(".xml") {
        return Ok(());
    }
    let path = minecraft()?.join("assets/log_configs").join(id);
    let task = Task {
        url: text(file, "url").into(),
        path,
        sha1: non_empty(text(file, "sha1")),
        size: file["size"].as_u64(),
    };
    if !task_ok(&task) {
        fetch_task_retry(client, &task)?;
    }
    Ok(())
}

fn legacy_assets(mc: &Path, index_id: &str) -> bool {
    if !safe_id(index_id) {
        return false;
    }
    let Ok(raw) = fs::read(mc.join("assets/indexes").join(format!("{index_id}.json"))) else {
        return false;
    };
    let Ok(index) = serde_json::from_slice::<Value>(&raw) else {
        return false;
    };
    index["virtual"].as_bool() == Some(true) || index["map_to_resources"].as_bool() == Some(true)
}

fn copy_if_needed(src: &Path, dest: &Path) -> Result<()> {
    if let Ok(meta) = fs::metadata(dest) {
        if meta.is_file() && meta.len() == fs::metadata(src).map(|m| m.len()).unwrap_or(u64::MAX) {
            return Ok(());
        }
    }
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(error)?;
    }
    fs::copy(src, dest).map_err(error)?;
    Ok(())
}

fn ensure_assets(app: &AppHandle, client: &Client, json: &Value, instance: &Path) -> Result<()> {
    let mc = minecraft()?;
    let idx = &json["assetIndex"];
    let id = text(idx, "id");
    if id.is_empty() || !safe_id(id) {
        return Err("Некорректный индекс ресурсов".into());
    }
    let index_path = mc.join("assets/indexes").join(format!("{id}.json"));
    let index_task = Task {
        url: text(idx, "url").into(),
        path: index_path.clone(),
        sha1: non_empty(text(idx, "sha1")),
        size: idx["size"].as_u64(),
    };
    if !task_ok(&index_task) {
        fetch_task_retry(client, &index_task)?;
    }
    let index: Value =
        serde_json::from_slice(&fs::read(&index_path).map_err(error)?).map_err(error)?;
    let mut tasks = Vec::with_capacity(4096);
    if let Some(objects) = index["objects"].as_object() {
        for obj in objects.values() {
            let hash = text(obj, "hash");
            if hash.len() < 2 || !hash.bytes().all(|b| b.is_ascii_hexdigit()) {
                continue;
            }
            let prefix = &hash[..2];
            tasks.push(Task {
                url: format!("{RESOURCES}/{prefix}/{hash}"),
                path: mc.join("assets/objects").join(prefix).join(hash),
                sha1: Some(hash.to_string()),
                size: obj["size"].as_u64(),
            });
        }
    }
    download_all(app, client, tasks, "Загрузка ресурсов", 32.0, 46.0)?;

    let virtual_assets = index["virtual"].as_bool() == Some(true);
    let map_resources = index["map_to_resources"].as_bool() == Some(true);
    if (virtual_assets || map_resources) && index["objects"].is_object() {
        let virtual_dir = mc.join("assets/virtual").join(id);
        let resources_dir = instance.join("resources");
        if let Some(objects) = index["objects"].as_object() {
            for (key, obj) in objects {
                let hash = text(obj, "hash");
                if hash.len() < 2 || !hash.bytes().all(|b| b.is_ascii_hexdigit()) {
                    continue;
                }
                let rel = Path::new(key);
                let Some(rel) = safe_rel_path(rel) else {
                    continue;
                };
                let src = mc.join("assets/objects").join(&hash[..2]).join(hash);
                if !src.is_file() {
                    continue;
                }
                let _ = copy_if_needed(&src, &virtual_dir.join(&rel));
                if map_resources {
                    let _ = copy_if_needed(&src, &resources_dir.join(&rel));
                }
            }
        }
    }
    Ok(())
}

fn fetch_vanilla_json(app: &AppHandle, client: &Client, version: &str) -> Result<Value> {
    let mc = minecraft()?;
    let vdir = mc.join("versions").join(version);
    let json_path = vdir.join(format!("{version}.json"));
    let json: Value = if json_path.is_file() {
        serde_json::from_slice(&fs::read(&json_path).map_err(error)?).map_err(error)?
    } else {
        emit(app, "download", "Получение данных версии…", 2.0);
        let manifest = get_json(client, MANIFEST)?;
        let entry = array(&manifest["versions"])
            .iter()
            .find(|v| text(v, "id") == version)
            .ok_or_else(|| format!("Версия {version} не найдена в каталоге Mojang"))?;
        let url = text(entry, "url");
        if !url.starts_with("https://") {
            return Err("Некорректный адрес версии".into());
        }
        let data = fetch_bytes(client, url)?;
        let sha = text(entry, "sha1");
        if !sha.is_empty() && !sha1_hex(&data).eq_ignore_ascii_case(sha) {
            return Err("Данные версии повреждены".into());
        }
        write_atomic(&json_path, &data)?;
        serde_json::from_slice(&data).map_err(error)?
    };
    if text(&json, "id") != version {
        return Err(format!("Повреждён файл версии {version}"));
    }
    Ok(json)
}

fn required_java(json: &Value) -> u32 {
    json.get("javaVersion")
        .and_then(|j| j.get("majorVersion"))
        .and_then(Value::as_u64)
        .map(|v| v.clamp(8, 64) as u32)
        .unwrap_or(8)
}

fn task_from_json(
    entry: &Value,
    mc: &Path,
    tasks: &mut Vec<Task>,
    seen: &mut HashSet<PathBuf>,
) -> Option<PathBuf> {
    let rel = text(entry, "path");
    if rel.is_empty() || rel.contains("..") || rel.starts_with('/') || rel.starts_with('\\') {
        return None;
    }
    let url = text(entry, "url");
    if !url.starts_with("https://") {
        return None;
    }
    let path = mc.join("libraries").join(rel);
    if seen.insert(path.clone()) {
        tasks.push(Task {
            url: url.to_string(),
            path: path.clone(),
            sha1: non_empty(text(entry, "sha1")),
            size: entry["size"].as_u64(),
        });
    }
    Some(path)
}

fn collect_library_tasks(json: &Value, mc: &Path) -> Result<(Vec<Task>, Vec<NativeJar>)> {
    let mut tasks = Vec::new();
    let mut seen: HashSet<PathBuf> = HashSet::new();
    let mut natives: Vec<NativeJar> = Vec::new();
    let mut native_seen: HashSet<PathBuf> = HashSet::new();
    let mut add_native = |path: PathBuf, excludes: Vec<String>, natives: &mut Vec<NativeJar>| {
        if native_seen.insert(path.clone()) {
            natives.push(NativeJar { path, excludes });
        }
    };
    for lib in array(&json["libraries"]) {
        if !rules_allow(lib.get("rules").and_then(Value::as_array)) {
            continue;
        }
        let name = text(lib, "name");
        if !classifier_allowed(name) {
            continue;
        }
        if let Some(artifact) = lib.get("downloads").and_then(|d| d.get("artifact")) {
            if let Some(path) = task_from_json(artifact, mc, &mut tasks, &mut seen) {
                if name.ends_with(":natives-windows") {
                    add_native(path, Vec::new(), &mut natives);
                }
            }
        }
        if let Some(map) = lib.get("natives").and_then(Value::as_object) {
            if let Some(template) = map.get(platform_key()).and_then(Value::as_str) {
                let classifier = template.replace(
                    "${arch}",
                    if cfg!(target_pointer_width = "64") {
                        "64"
                    } else {
                        "32"
                    },
                );
                if let Some(classifier_entry) = lib
                    .get("downloads")
                    .and_then(|d| d.get("classifiers"))
                    .and_then(|c| c.get(&classifier))
                {
                    if let Some(path) = task_from_json(classifier_entry, mc, &mut tasks, &mut seen) {
                        let mut excludes = Vec::new();
                        if let Some(list) = lib
                            .get("extract")
                            .and_then(|e| e.get("exclude"))
                            .and_then(Value::as_array)
                        {
                            for item in list {
                                if let Some(s) = item.as_str() {
                                    if !s.is_empty()
                                        && !s.contains("..")
                                        && !s.starts_with('/')
                                        && !s.starts_with('\\')
                                    {
                                        excludes.push(s.to_string());
                                    }
                                }
                            }
                        }
                        add_native(path, excludes, &mut natives);
                    }
                }
            }
        }
    }
    Ok((tasks, natives))
}

fn ensure_vanilla_downloads(
    app: &AppHandle,
    client: &Client,
    version: &str,
    json: &Value,
    instance: &Path,
) -> Result<()> {
    let mc = minecraft()?;
    let vdir = mc.join("versions").join(version);

    // Client jar
    let client_dl = &json["downloads"]["client"];
    let client_url = text(client_dl, "url");
    if client_url.is_empty() {
        return Err("В версии отсутствует клиентский файл".into());
    }
    let client_jar = vdir.join(format!("{version}.jar"));
    let client_task = Task {
        url: client_url.into(),
        path: client_jar,
        sha1: non_empty(text(client_dl, "sha1")),
        size: client_dl["size"].as_u64(),
    };
    if !task_ok(&client_task) {
        fetch_task_retry(client, &client_task)?;
    }

    // Libraries and native classifiers
    let (tasks, _natives) = collect_library_tasks(json, &mc)?;
    download_all(app, client, tasks, "Загрузка библиотек", 8.0, 22.0)?;

    ensure_assets(app, client, json, instance)?;
    ensure_logging(client, json)?;
    Ok(())
}

fn maven_path(coord: &str) -> Result<String> {
    let (coord, ext) = match coord.split_once('@') {
        Some((c, e)) => (c, e),
        None => (coord, "jar"),
    };
    let parts: Vec<&str> = coord.split(':').collect();
    if parts.len() < 3 {
        return Err("Некорректная библиотека Fabric".into());
    }
    let (group, artifact, ver) = (parts[0], parts[1], parts[2]);
    let classifier = parts
        .get(3)
        .map(|c| format!("-{c}"))
        .unwrap_or_default();
    let rel_parts: Vec<&str> = group.split('.').collect();
    if rel_parts.iter().any(|p| p.is_empty() || *p == "..")
        || artifact.is_empty()
        || artifact.contains("..")
        || artifact.contains('/')
        || artifact.contains('\\')
        || ver.contains('/')
        || ver.contains('\\')
        || ver.contains("..")
        || ext.contains('/')
        || ext.contains('\\')
        || ext.contains("..")
    {
        return Err("Некорректная библиотека Fabric".into());
    }
    Ok(format!(
        "{}/{artifact}/{ver}/{artifact}-{ver}{classifier}.{ext}",
        rel_parts.join("/")
    ))
}

fn load_or_fetch_profile(
    app: &AppHandle,
    client: &Client,
    url: &str,
    path: &Path,
    expected_id: &str,
    version: &str,
    label: &str,
) -> Result<Value> {
    if path.is_file() {
        if let Ok(raw) = fs::read(path) {
            if let Ok(profile) = serde_json::from_slice::<Value>(&raw) {
                if text(&profile, "id") == expected_id
                    && text(&profile, "inheritsFrom") == version
                {
                    return Ok(profile);
                }
            }
        }
        let _ = fs::remove_file(path);
    }
    emit(
        app,
        "download",
        &format!("Получение профиля {label}…"),
        79.0,
    );
    let profile = get_json(client, url)?;
    if text(&profile, "id") != expected_id || text(&profile, "inheritsFrom") != version {
        return Err(format!("Неверный профиль {label}"));
    }
    write_atomic(path, &serde_json::to_vec_pretty(&profile).map_err(error)?)?;
    Ok(profile)
}

fn ensure_profile_libs(
    app: &AppHandle,
    client: &Client,
    profile: &Value,
    label: &str,
    percent: f64,
    default_base: &str,
) -> Result<()> {
    let mc = minecraft()?;
    let mut tasks = Vec::new();
    for lib in array(&profile["libraries"]) {
        let name = text(lib, "name");
        if name.is_empty() {
            continue;
        }
        let rel = maven_path(name)?;
        let base = lib
            .get("url")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .unwrap_or(default_base);
        if !base.starts_with("https://") {
            return Err(format!("Некорректный адрес библиотеки {label}"));
        }
        tasks.push(Task {
            url: format!("{}/{}", base.trim_end_matches('/'), rel),
            path: mc.join("libraries").join(&rel),
            sha1: non_empty(text(lib, "sha1")),
            size: lib["size"].as_u64(),
        });
    }
    download_all(app, client, tasks, &format!("Загрузка {label}"), percent, 10.0)
}

fn ensure_fabric_profile(
    app: &AppHandle,
    client: &Client,
    version: &str,
    loader_ver: &str,
) -> Result<(String, Value)> {
    if !safe_id(loader_ver) {
        return Err("Некорректная версия Fabric".into());
    }
    let mc = minecraft()?;
    let id = format!("fabric-loader-{loader_ver}-{version}");
    let path = mc.join("versions").join(&id).join(format!("{id}.json"));
    let url = format!("{FABRIC_META}/versions/loader/{version}/{loader_ver}/profile/json");
    let profile = load_or_fetch_profile(app, client, &url, &path, &id, version, "Fabric")?;
    ensure_profile_libs(
        app,
        client,
        &profile,
        "Fabric",
        79.0,
        "https://maven.fabricmc.net/",
    )?;
    Ok((id, profile))
}

fn ensure_quilt_profile(
    app: &AppHandle,
    client: &Client,
    version: &str,
    loader_ver: &str,
) -> Result<(String, Value)> {
    if !safe_id(loader_ver) {
        return Err("Некорректная версия Quilt".into());
    }
    let mc = minecraft()?;
    let id = format!("quilt-loader-{loader_ver}-{version}");
    let path = mc.join("versions").join(&id).join(format!("{id}.json"));
    let url = format!("{QUILT_META}/versions/loader/{version}/{loader_ver}/profile/json");
    let profile = load_or_fetch_profile(app, client, &url, &path, &id, version, "Quilt")?;
    ensure_profile_libs(
        app,
        client,
        &profile,
        "Quilt",
        79.0,
        "https://maven.quiltmc.org/repository/release/",
    )?;
    Ok((id, profile))
}

fn ensure_installer_profile(
    app: &AppHandle,
    client: &Client,
    label: &str,
    mc_version: &str,
    spec: &InstallerSpec,
    java: &Path,
) -> Result<(String, Value)> {
    let mc = minecraft()?;
    let json_path = mc
        .join("versions")
        .join(&spec.profile_id)
        .join(format!("{}.json", spec.profile_id));
    if json_path.is_file() {
        if let Ok(raw) = fs::read(&json_path) {
            if let Ok(profile) = serde_json::from_slice::<Value>(&raw) {
                if text(&profile, "id") == spec.profile_id
                    && text(&profile, "inheritsFrom") == mc_version
                {
                    return Ok((spec.profile_id.clone(), profile));
                }
            }
        }
    }
    emit(
        app,
        "loader",
        &format!("Установка {label} {}…", spec.version),
        79.0,
    );
    let dir = mc.join("installers");
    fs::create_dir_all(&dir).map_err(error)?;
    let installer_path = dir.join(&spec.file_name);
    let sha1 = get_text_opt(client, &format!("{}.sha1", spec.installer_url))?
        .and_then(|body| {
            body.split_whitespace()
                .next()
                .map(|token| token.trim().to_ascii_lowercase())
        })
        .filter(|hash| hash.len() == 40 && hash.bytes().all(|b| b.is_ascii_hexdigit()));
    let task = Task {
        url: spec.installer_url.clone(),
        path: installer_path.clone(),
        sha1,
        size: None,
    };
    if !task_ok(&task) {
        emit(
            app,
            "loader",
            &format!("Загрузка установщика {label}…"),
            80.0,
        );
        fetch_task_retry(client, &task)?;
    }
    let profiles = mc.join("launcher_profiles.json");
    if !profiles.is_file() {
        write_atomic(&profiles, br#"{"profiles":{},"version":3}"#)?;
    }
    emit(
        app,
        "loader",
        &format!("{label} устанавливает библиотеки…"),
        82.0,
    );
    let output = hidden_command(console_java(java))
        .arg("-jar")
        .arg(&installer_path)
        .arg("--installClient")
        .arg(&mc)
        .current_dir(&mc)
        .stdin(Stdio::null())
        .output()
        .map_err(|e| format!("Не удалось запустить установщик {label}: {e}"))?;
    let console_log = format!(
        "{}{}",
        String::from_utf8_lossy(&output.stdout),
        String::from_utf8_lossy(&output.stderr)
    );
    if !output.status.success() {
        let tail: Vec<&str> = console_log
            .lines()
            .map(str::trim)
            .filter(|line| !line.is_empty())
            .rev()
            .take(4)
            .collect::<Vec<_>>()
            .into_iter()
            .rev()
            .collect();
        let detail = if tail.is_empty() {
            "нет вывода установщика".to_string()
        } else {
            tail.join(" · ")
        };
        let _ = fs::write(dir.join(format!("{}-error.log", spec.profile_id)), &console_log);
        return Err(format!("Установщик {label} завершился с ошибкой: {detail}"));
    }
    let profile: Value = serde_json::from_slice(
        &fs::read(&json_path)
            .map_err(|_| format!("Установщик {label} не создал профиль {}", spec.profile_id))?,
    )
    .map_err(error)?;
    if text(&profile, "id") != spec.profile_id
        || text(&profile, "inheritsFrom") != mc_version
    {
        return Err(format!("Неверный профиль {label}"));
    }
    let _ = fs::remove_file(&installer_path);
    Ok((spec.profile_id.clone(), profile))
}

fn ensure_fabric(app: &AppHandle, client: &Client, version: &str) -> Result<(String, Value)> {
    let (id, profile) = ensure_fabric_profile(app, client, version, LOADER)?;
    let base = instance_dir(true, version, "fabric")?;
    let mod_path = base.join("mods/some-visuals-1.21.11.jar");
    let needs_mod = fs::read(&mod_path).map(|d| d != MOD).unwrap_or(true);
    if needs_mod {
        write_atomic(&mod_path, MOD)?;
    }
    if !base.join("installed/P7dR8mSH").exists() && !base.join("installed/fabric-api").exists() {
        emit(app, "download", "Установка Fabric API…", 91.0);
        install_files(client, "fabric-api", "mod", true, "fabric", version)?;
    }
    Ok((id, profile))
}

fn maven_key(name: &str) -> Option<String> {
    let coord = name.split('@').next().unwrap_or(name);
    let parts: Vec<&str> = coord.split(':').collect();
    if parts.len() < 3 || parts[0].is_empty() || parts[1].is_empty() {
        return None;
    }
    let classifier = parts.get(3).copied().unwrap_or("");
    Some(format!("{}:{}:{}", parts[0], parts[1], classifier))
}

fn collect_vanilla_libraries(
    vanilla: &Value,
    mc: &Path,
    libs: &mut Vec<PathBuf>,
    index: &mut HashMap<String, usize>,
) {
    let mut seen: HashSet<PathBuf> = HashSet::new();
    for lib in array(&vanilla["libraries"]) {
        if !rules_allow(lib.get("rules").and_then(Value::as_array)) {
            continue;
        }
        let name = text(lib, "name");
        if !classifier_allowed(name) {
            continue;
        }
        let Some(artifact) = lib.get("downloads").and_then(|d| d.get("artifact")) else {
            continue;
        };
        let rel = text(artifact, "path");
        if rel.is_empty() || rel.contains("..") {
            continue;
        }
        let path = mc.join("libraries").join(rel);
        if seen.insert(path.clone()) {
            if let Some(key) = maven_key(name) {
                index.entry(key).or_insert(libs.len());
            }
            libs.push(path);
        }
    }
}

fn apply_loader_libraries(
    loader_json: &Value,
    mc: &Path,
    libs: &mut Vec<PathBuf>,
    index: &mut HashMap<String, usize>,
) -> Result<()> {
    for lib in array(&loader_json["libraries"]) {
        if !rules_allow(lib.get("rules").and_then(Value::as_array)) {
            continue;
        }
        let name = text(lib, "name");
        if !classifier_allowed(name) {
            continue;
        }
        let path = if let Some(artifact) = lib.get("downloads").and_then(|d| d.get("artifact")) {
            let rel = text(artifact, "path");
            if rel.is_empty()
                || rel.contains("..")
                || rel.starts_with('/')
                || rel.starts_with('\\')
            {
                return Err("Некорректная библиотека загрузчика".into());
            }
            mc.join("libraries").join(rel)
        } else if !name.is_empty() {
            let rel = maven_path(name)?;
            let base = lib
                .get("url")
                .and_then(Value::as_str)
                .filter(|s| !s.is_empty())
                .unwrap_or("https://maven.fabricmc.net/");
            if !base.starts_with("https://") {
                return Err("Некорректный адрес библиотеки загрузчика".into());
            }
            mc.join("libraries").join(&rel)
        } else {
            continue;
        };
        let key = maven_key(name).unwrap_or_else(|| format!("path:{}", path.display()));
        if let Some(&slot) = index.get(&key) {
            libs[slot] = path;
        } else {
            index.insert(key, libs.len());
            libs.push(path);
        }
    }
    Ok(())
}

fn now_millis() -> u128 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis())
        .unwrap_or(0)
}

pub struct LaunchRequest<'a> {
    pub visuals: bool,
    pub loader: &'a str,
    pub version: &'a str,
    pub account: &'a Account,
    pub ram_mb: u32,
    pub java_setting: &'a str,
}

pub fn launch(app: &AppHandle, req: LaunchRequest) -> Result<Value> {
    let version = req.version;
    if !safe_id(version) {
        return Err("Некорректная версия Minecraft".into());
    }
    if req.visuals && version != VERSION {
        return Err("Some Visuals доступен только для Minecraft 1.21.11".into());
    }
    if !valid_loader(req.loader) {
        return Err("Некорректный загрузчик".into());
    }
    let loader = if req.visuals { "fabric" } else { req.loader };
    let client = client()?;

    emit(app, "java", "Проверка Java…", 1.0);
    let vanilla = fetch_vanilla_json(app, &client, version)?;
    let required = required_java(&vanilla);
    let java = ensure_java(app, &client, req.java_setting, required)?;

    let instance = instance_dir(req.visuals, version, loader)?;
    emit(app, "download", "Подготовка файлов игры…", 6.0);
    ensure_vanilla_downloads(app, &client, version, &vanilla, &instance)?;
    let active: Option<(String, Value)> = if req.visuals {
        Some(ensure_fabric(app, &client, version)?)
    } else {
        match loader {
            "fabric" => {
                let loader_ver = fabric_latest(&client, version)?
                    .ok_or_else(|| format!("Fabric недоступен для Minecraft {version}"))?;
                Some(ensure_fabric_profile(app, &client, version, &loader_ver)?)
            }
            "quilt" => {
                let loader_ver = quilt_latest(&client, version)?
                    .ok_or_else(|| format!("Quilt недоступен для Minecraft {version}"))?;
                Some(ensure_quilt_profile(app, &client, version, &loader_ver)?)
            }
            "forge" => {
                let spec = forge_spec(&client, version)?
                    .ok_or_else(|| format!("Forge недоступен для Minecraft {version}"))?;
                Some(ensure_installer_profile(
                    app, &client, "Forge", version, &spec, &java,
                )?)
            }
            "neoforge" => {
                let spec = neoforge_spec(&client, version)?
                    .ok_or_else(|| format!("NeoForge недоступен для Minecraft {version}"))?;
                Some(ensure_installer_profile(
                    app, &client, "NeoForge", version, &spec, &java,
                )?)
            }
            _ => None,
        }
    };

    emit(app, "build", "Сборка classpath…", 92.0);
    let mc = minecraft()?;
    let mut lib_paths: Vec<PathBuf> = Vec::new();
    let mut lib_index: HashMap<String, usize> = HashMap::new();
    collect_vanilla_libraries(&vanilla, &mc, &mut lib_paths, &mut lib_index);
    if let Some((_, profile)) = &active {
        apply_loader_libraries(profile, &mc, &mut lib_paths, &mut lib_index)?;
    }
    let has_modern_args = vanilla["arguments"]["game"].as_array().is_some();
    let version_id = active
        .as_ref()
        .map(|(id, _)| id.clone())
        .unwrap_or_else(|| version.to_string());
    let jar_version = active
        .as_ref()
        .and_then(|(_, profile)| profile.get("jar").and_then(Value::as_str))
        .filter(|jar| !jar.is_empty() && safe_id(jar))
        .unwrap_or(version);
    let client_jar = mc
        .join("versions")
        .join(jar_version)
        .join(format!("{jar_version}.jar"));
    let mut cp_paths = lib_paths.clone();
    cp_paths.push(client_jar.clone());
    for path in &cp_paths {
        if !path.is_file() {
            return Err(format!("Отсутствует библиотека: {}", path.display()));
        }
    }
    let classpath = cp_paths
        .iter()
        .map(|p| p.to_string_lossy().to_string())
        .collect::<Vec<_>>()
        .join(";");

    let natives_dir = mc.join("natives").join(&version_id);
    fs::create_dir_all(&natives_dir).map_err(error)?;
    let (_, native_jars) = collect_library_tasks(&vanilla, &mc)?;
    for native in &native_jars {
        extract_natives(&native.path, &natives_dir, &native.excludes)?;
    }

    let loader_args = active
        .as_ref()
        .and_then(|(_, profile)| profile.get("arguments"));
    let mut jvm_list: Vec<String> = Vec::new();
    let mut game_list: Vec<String> = Vec::new();
    if has_modern_args {
        collect_args(vanilla["arguments"]["jvm"].as_array(), &mut jvm_list);
        collect_args(vanilla["arguments"]["game"].as_array(), &mut game_list);
        if let Some(args) = loader_args {
            collect_args(args.get("jvm").and_then(Value::as_array), &mut jvm_list);
            collect_args(args.get("game").and_then(Value::as_array), &mut game_list);
        }
    } else {
        let loader_legacy = active
            .as_ref()
            .map(|(_, profile)| text(profile, "minecraftArguments"))
            .unwrap_or("");
        let legacy = if !loader_legacy.trim().is_empty() {
            loader_legacy
        } else {
            text(&vanilla, "minecraftArguments")
        };
        if legacy.trim().is_empty() {
            return Err("В версии не указаны параметры запуска".into());
        }
        game_list = legacy.split_whitespace().map(|s| s.to_string()).collect();
        if let Some(args) = loader_args {
            collect_args(args.get("jvm").and_then(Value::as_array), &mut jvm_list);
        }
    }
    let main_class = active
        .as_ref()
        .map(|(_, profile)| text(profile, "mainClass"))
        .filter(|name| !name.is_empty())
        .unwrap_or_else(|| text(&vanilla, "mainClass"))
        .to_string();
    if main_class.is_empty() {
        return Err("В версии не указан главный класс".into());
    }

    let mut extra_jvm: Vec<String> = Vec::new();
    if let Some(logging) = vanilla.get("logging").and_then(|l| l.get("client")) {
        let argument = text(logging, "argument");
        let file_id = text(&logging["file"], "id");
        if !argument.is_empty() && safe_id(file_id) && file_id.ends_with(".xml") {
            let log_path = mc.join("assets/log_configs").join(file_id);
            if log_path.is_file() {
                extra_jvm.push(argument.replace("${path}", &log_path.to_string_lossy()));
            }
        }
    }

    fs::create_dir_all(instance.join("logs")).map_err(error)?;

    let token = if req.account.kind == "offline" {
        "0".to_string()
    } else {
        req.account.access_token.clone()
    };
    let assets_index = text(&vanilla["assetIndex"], "id").to_string();
    let assets_root = mc.join("assets");
    let game_assets = if legacy_assets(&mc, &assets_index) {
        assets_root.join("virtual").join(&assets_index)
    } else {
        assets_root.clone()
    };
    let raw_type = text(&vanilla, "type");
    let version_type = if raw_type.is_empty() { "release" } else { raw_type };
    let mut vars: HashMap<&str, String> = HashMap::new();
    vars.insert(
        "natives_directory",
        natives_dir.to_string_lossy().to_string(),
    );
    vars.insert("launcher_name", "SomeVisualsLauncher".into());
    vars.insert("launcher_version", env!("CARGO_PKG_VERSION").into());
    vars.insert("classpath", classpath.clone());
    vars.insert("classpath_separator", ";".into());
    vars.insert(
        "library_directory",
        mc.join("libraries").to_string_lossy().to_string(),
    );
    vars.insert("primary_jar", client_jar.to_string_lossy().to_string());
    vars.insert("primary_jar_name", format!("{jar_version}.jar"));
    vars.insert("version_name", version_id.clone());
    vars.insert("game_directory", instance.to_string_lossy().to_string());
    vars.insert("assets_root", assets_root.to_string_lossy().to_string());
    vars.insert("game_assets", game_assets.to_string_lossy().to_string());
    vars.insert("assets_index_name", assets_index);
    vars.insert("auth_player_name", req.account.name.clone());
    vars.insert("auth_uuid", req.account.uuid.clone());
    vars.insert("auth_access_token", token.clone());
    vars.insert(
        "auth_session",
        format!("token:{}:{}", token, req.account.uuid),
    );
    vars.insert("auth_xuid", "0".into());
    vars.insert("clientid", "0".into());
    vars.insert("profile_name", req.account.name.clone());
    vars.insert(
        "user_type",
        if req.account.kind == "microsoft" {
            "msa".into()
        } else {
            "legacy".into()
        },
    );
    vars.insert("version_type", version_type.to_string());
    vars.insert("user_properties", "{}".into());

    let subst = |arg: &str| -> String {
        let mut out = arg.to_string();
        for (key, value) in &vars {
            out = out.replace(&format!("${{{key}}}"), value);
        }
        out
    };

    let ram = req.ram_mb.clamp(512, 65536);
    let mut jvm_args: Vec<String> = Vec::new();
    jvm_args.push(format!("-Xms{}M", (ram / 2).clamp(256, 2048)));
    jvm_args.push(format!("-Xmx{ram}M"));
    for arg in extra_jvm {
        jvm_args.push(subst(&arg));
    }
    if !has_modern_args {
        jvm_args.push(format!(
            "-Djava.library.path={}",
            natives_dir.to_string_lossy()
        ));
        jvm_args.push("-Dminecraft.launcher.brand=SomeVisualsLauncher".into());
        jvm_args.push(format!("-Dminecraft.launcher.version={}", env!("CARGO_PKG_VERSION")));
    }
    let mut has_cp = false;
    for arg in &jvm_list {
        let s = subst(arg);
        if s == "-cp" || s == "-classpath" {
            has_cp = true;
        }
        jvm_args.push(s);
    }
    if !has_cp {
        jvm_args.push("-cp".into());
        jvm_args.push(classpath.clone());
    }
    jvm_args.push(main_class);
    let game_args: Vec<String> = game_list.iter().map(|a| subst(a)).collect();

    emit(app, "launch", "Запуск Minecraft…", 97.0);
    let mut command = Command::new(&java);
    command.args(&jvm_args).args(&game_args);
    command.current_dir(&instance);
    command.stdin(Stdio::null());
    let log_path = instance
        .join("logs")
        .join(format!("launcher-{}.log", now_millis()));
    let log = File::create(&log_path).map_err(error)?;
    let log_err = log.try_clone().map_err(error)?;
    command.stdout(Stdio::from(log));
    command.stderr(Stdio::from(log_err));
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        command.creation_flags(0x08000000);
    }
    let child = command
        .spawn()
        .map_err(|e| format!("Не удалось запустить Java ({}): {e}", java.display()))?;
    emit(app, "done", "Minecraft запущен", 100.0);
    Ok(json!({
        "pid": child.id(),
        "log": log_path.to_string_lossy(),
        "message": "Minecraft запущен"
    }))
}
