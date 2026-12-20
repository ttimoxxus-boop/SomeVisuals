use serde::{Deserialize, Serialize};
use std::{
    collections::HashSet,
    fs,
    io::Write,
    path::{Path, PathBuf},
    sync::{
        atomic::{AtomicU64, Ordering},
        Mutex,
    },
    time::{SystemTime, UNIX_EPOCH},
};

pub const VERSION: &str = "1.21.11";
pub const LOADER: &str = "0.20.1";
pub const MAX_BUILD_NAME: usize = 48;

pub type Result<T> = std::result::Result<T, String>;
pub static WRITES: Mutex<()> = Mutex::new(());
static BUILD_SEQ: AtomicU64 = AtomicU64::new(0);

pub fn error(e: impl std::fmt::Display) -> String {
    e.to_string()
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Account {
    pub id: String,
    pub kind: String,
    pub name: String,
    pub uuid: String,
    #[serde(default)]
    pub access_token: String,
    #[serde(default)]
    pub refresh_token: String,
    #[serde(default)]
    pub expires_at: u64,
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct AccountView {
    pub id: String,
    pub kind: String,
    pub name: String,
    pub uuid: String,
}

impl From<&Account> for AccountView {
    fn from(a: &Account) -> Self {
        Self {
            id: a.id.clone(),
            kind: a.kind.clone(),
            name: a.name.clone(),
            uuid: a.uuid.clone(),
        }
    }
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Build {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub version: String,
    #[serde(default)]
    pub loader: String,
    #[serde(default)]
    pub created_at: u64,
}

fn default_ram() -> u32 {
    4096
}
fn default_profile() -> String {
    "visuals".into()
}
fn default_version() -> String {
    VERSION.into()
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Settings {
    #[serde(default = "default_ram")]
    pub ram_mb: u32,
    #[serde(default)]
    pub java_path: String,
    #[serde(default = "default_profile")]
    pub profile: String,
    #[serde(default = "default_version")]
    pub version: String,
    #[serde(default)]
    pub loader: String,
    #[serde(default)]
    pub build: String,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            ram_mb: default_ram(),
            java_path: String::new(),
            profile: default_profile(),
            version: default_version(),
            loader: String::new(),
            build: String::new(),
        }
    }
}

pub fn valid_loader(loader: &str) -> bool {
    loader.is_empty() || matches!(loader, "fabric" | "forge" | "neoforge" | "quilt")
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct UpdateCache {
    #[serde(default)]
    pub latest: String,
    #[serde(default)]
    pub checked_at: u64,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
pub struct Config {
    #[serde(default)]
    pub accounts: Vec<Account>,
    #[serde(default)]
    pub active: String,
    #[serde(default)]
    pub settings: Settings,
    #[serde(default)]
    pub update: UpdateCache,
    #[serde(default)]
    pub builds: Vec<Build>,
}

pub fn appdata() -> Result<PathBuf> {
    std::env::var_os("APPDATA")
        .map(PathBuf::from)
        .ok_or_else(|| "Папка APPDATA недоступна".into())
}

pub fn root() -> Result<PathBuf> {
    Ok(appdata()?.join("SomeVisualsLauncher"))
}

pub fn minecraft() -> Result<PathBuf> {
    Ok(root()?.join("minecraft"))
}

pub fn instances() -> Result<PathBuf> {
    Ok(root()?.join("instances"))
}

pub fn instance_dir(visuals: bool, version: &str, loader: &str) -> Result<PathBuf> {
    if visuals {
        Ok(instances()?.join("some-visuals"))
    } else {
        if !safe_id(version) || version.is_empty() {
            return Err("Некорректная версия Minecraft".into());
        }
        if !valid_loader(loader) {
            return Err("Некорректный загрузчик".into());
        }
        if loader.is_empty() {
            Ok(instances()?.join(format!("vanilla-{version}")))
        } else {
            Ok(instances()?.join(format!("vanilla-{version}-{loader}")))
        }
    }
}

pub fn config_path() -> Result<PathBuf> {
    Ok(root()?.join("config.json"))
}

pub fn safe_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 64
        && id.as_bytes()[0].is_ascii_alphanumeric()
        && id
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, b'.' | b'-' | b'_'))
        && !id.ends_with('.')
}

fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn loader_label(loader: &str) -> &'static str {
    match loader {
        "fabric" => "Fabric",
        "forge" => "Forge",
        "neoforge" => "NeoForge",
        "quilt" => "Quilt",
        _ => "Vanilla",
    }
}

fn default_build_name(loader: &str, version: &str) -> String {
    format!("{} {version}", loader_label(loader))
}

fn legacy_build_id(version: &str, loader: &str) -> String {
    if loader.is_empty() {
        format!("vanilla-{version}")
    } else {
        format!("vanilla-{version}-{loader}")
    }
}

fn parse_legacy_build_id(id: &str) -> Option<(String, String)> {
    let rest = id.strip_prefix("vanilla-")?;
    for (suffix, loader) in [
        ("-neoforge", "neoforge"),
        ("-quilt", "quilt"),
        ("-fabric", "fabric"),
        ("-forge", "forge"),
    ] {
        if let Some(version) = rest.strip_suffix(suffix) {
            if !version.is_empty() && safe_id(version) {
                return Some((version.to_string(), loader.to_string()));
            }
        }
    }
    if !rest.is_empty() && safe_id(rest) {
        Some((rest.to_string(), String::new()))
    } else {
        None
    }
}

fn unique_build_name(cfg: &Config, base: &str) -> String {
    let base: String = base.chars().take(40).collect();
    let mut candidate = base.clone();
    let mut n = 2u32;
    loop {
        let key = candidate.to_lowercase();
        if key != "some visuals"
            && !cfg
                .builds
                .iter()
                .any(|b| b.name.trim().to_lowercase() == key)
        {
            return candidate;
        }
        candidate = format!("{base} ({n})");
        n += 1;
    }
}

fn ensure_unique_build_name(cfg: &Config, name: &str, except_id: Option<&str>) -> Result<()> {
    let key = name.to_lowercase();
    if cfg
        .builds
        .iter()
        .any(|b| Some(b.id.as_str()) != except_id && b.name.trim().to_lowercase() == key)
    {
        return Err("Сборка с таким названием уже есть".into());
    }
    Ok(())
}

fn sanitize_build_name(raw: &str) -> Result<String> {
    let name = raw.split_whitespace().collect::<Vec<_>>().join(" ");
    let len = name.chars().count();
    if len == 0 {
        return Err("Введи название сборки".into());
    }
    if len > MAX_BUILD_NAME {
        return Err(format!("Название сборки — до {MAX_BUILD_NAME} символов"));
    }
    if name.chars().any(|c| c.is_control()) {
        return Err("Название сборки содержит недопустимые символы".into());
    }
    if name.to_lowercase() == "some visuals" {
        return Err("Это название занято встроенной сборкой Some Visuals".into());
    }
    Ok(name)
}

/// Brings configs from older launcher versions up to date:
/// - adopts existing `vanilla-*` instance folders as named builds;
/// - turns the old single Vanilla profile (version + loader) into an active build;
/// - keeps settings.version / settings.loader in sync with the selected build.
pub fn normalize_config(cfg: &mut Config) -> bool {
    let mut changed = false;

    let old_len = cfg.builds.len();
    let mut seen = HashSet::new();
    cfg.builds.retain(|b| {
        safe_id(&b.id)
            && b.id != "some-visuals"
            && !b.version.is_empty()
            && safe_id(&b.version)
            && valid_loader(&b.loader)
            && seen.insert(b.id.clone())
    });
    if cfg.builds.len() != old_len {
        changed = true;
    }

    if let Ok(root) = instances() {
        if let Ok(entries) = fs::read_dir(&root) {
            let mut legacy: Vec<String> = entries
                .flatten()
                .filter(|entry| entry.file_type().map(|kind| kind.is_dir()).unwrap_or(false))
                .filter_map(|entry| entry.file_name().into_string().ok())
                .filter(|name| name.starts_with("vanilla-") && safe_id(name))
                .collect();
            legacy.sort();
            for id in legacy {
                if cfg.builds.iter().any(|b| b.id == id) {
                    continue;
                }
                let Some((version, loader)) = parse_legacy_build_id(&id) else {
                    continue;
                };
                let name = unique_build_name(cfg, &default_build_name(&loader, &version));
                cfg.builds.push(Build {
                    id,
                    name,
                    version,
                    loader,
                    created_at: 0,
                });
                changed = true;
            }
        }
    }

    for index in 0..cfg.builds.len() {
        if cfg.builds[index].name.trim().is_empty() {
            let base = default_build_name(&cfg.builds[index].loader, &cfg.builds[index].version);
            let used: Vec<String> = cfg
                .builds
                .iter()
                .enumerate()
                .filter(|(other, _)| *other != index)
                .map(|(_, b)| b.name.trim().to_lowercase())
                .collect();
            let mut name = base.clone();
            let mut n = 2u32;
            while name.to_lowercase() == "some visuals" || used.contains(&name.to_lowercase()) {
                name = format!("{base} ({n})");
                n += 1;
            }
            cfg.builds[index].name = name;
            changed = true;
        }
    }

    if cfg.settings.profile != "visuals" && cfg.settings.profile != "vanilla" {
        cfg.settings.profile = if cfg.builds.is_empty() {
            "visuals".into()
        } else {
            "vanilla".into()
        };
        changed = true;
    }
    if !valid_loader(&cfg.settings.loader) {
        cfg.settings.loader.clear();
        changed = true;
    }

    if cfg.settings.profile == "vanilla" {
        let mut index = cfg.builds.iter().position(|b| b.id == cfg.settings.build);
        if index.is_none() && cfg.settings.build.is_empty() {
            if !cfg.settings.version.is_empty() && safe_id(&cfg.settings.version) {
                let loader = if valid_loader(&cfg.settings.loader) {
                    cfg.settings.loader.clone()
                } else {
                    String::new()
                };
                let id = legacy_build_id(&cfg.settings.version, &loader);
                if let Some(position) = cfg.builds.iter().position(|b| b.id == id) {
                    cfg.settings.build = id;
                    changed = true;
                    index = Some(position);
                } else {
                    let name =
                        unique_build_name(cfg, &default_build_name(&loader, &cfg.settings.version));
                    cfg.builds.push(Build {
                        id: id.clone(),
                        name,
                        version: cfg.settings.version.clone(),
                        loader,
                        created_at: 0,
                    });
                    cfg.settings.build = id;
                    changed = true;
                    index = Some(cfg.builds.len() - 1);
                }
            }
        }
        if index.is_none() && !cfg.builds.is_empty() {
            index = Some(0);
        }
        if let Some(position) = index {
            let id = cfg.builds[position].id.clone();
            let version = cfg.builds[position].version.clone();
            let loader = cfg.builds[position].loader.clone();
            if cfg.settings.build != id {
                cfg.settings.build = id;
                changed = true;
            }
            if cfg.settings.version != version {
                cfg.settings.version = version;
                changed = true;
            }
            if cfg.settings.loader != loader {
                cfg.settings.loader = loader;
                changed = true;
            }
        } else {
            cfg.settings.profile = "visuals".into();
            if !cfg.settings.build.is_empty() {
                cfg.settings.build.clear();
            }
            cfg.settings.version = VERSION.into();
            changed = true;
        }
    }

    if cfg.settings.profile == "visuals" {
        if cfg.settings.version != VERSION {
            cfg.settings.version = VERSION.into();
            changed = true;
        }
        if cfg.settings.loader != "fabric" {
            cfg.settings.loader = "fabric".into();
            changed = true;
        }
        if !cfg.settings.build.is_empty() {
            cfg.settings.build.clear();
            changed = true;
        }
    }

    changed
}

fn new_build_id(cfg: &Config) -> String {
    let millis = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis())
        .unwrap_or(0);
    let seq = BUILD_SEQ.fetch_add(1, Ordering::Relaxed) + 1;
    let root = instances().ok();
    for attempt in 0..1000u32 {
        let id = if attempt == 0 {
            format!("build-{millis:x}-{seq:x}")
        } else {
            format!("build-{millis:x}-{seq:x}-{attempt:x}")
        };
        let exists_on_disk = root
            .as_ref()
            .map(|base| base.join(&id).exists())
            .unwrap_or(false);
        if !exists_on_disk && !cfg.builds.iter().any(|b| b.id == id) {
            return id;
        }
    }
    format!("build-{millis:x}-{seq:x}-{}", std::process::id())
}

pub fn create_build(raw_name: &str, version: &str, loader: &str) -> Result<()> {
    let name = sanitize_build_name(raw_name)?;
    if version.is_empty() || !safe_id(version) {
        return Err("Некорректная версия Minecraft".into());
    }
    if !valid_loader(loader) {
        return Err("Некорректный загрузчик".into());
    }
    update_config(|cfg| {
        ensure_unique_build_name(cfg, &name, None)?;
        let id = new_build_id(cfg);
        let dir = instances()?.join(&id);
        fs::create_dir_all(&dir).map_err(error)?;
        cfg.builds.push(Build {
            id: id.clone(),
            name,
            version: version.to_string(),
            loader: loader.to_string(),
            created_at: now_secs(),
        });
        cfg.settings.profile = "vanilla".into();
        cfg.settings.build = id;
        cfg.settings.version = version.to_string();
        cfg.settings.loader = loader.to_string();
        Ok(())
    })
}

fn copy_build_files(src: &Path, dest: &Path) -> Result<()> {
    fs::create_dir_all(dest).map_err(error)?;
    for entry in fs::read_dir(src).map_err(error)? {
        let entry = entry.map_err(error)?;
        let name = entry.file_name();
        // Caches and logs are recreated on launch and are not part of the build's setup.
        if matches!(name.to_string_lossy().as_ref(), "logs" | "crash-reports" | ".fabric") {
            continue;
        }
        let kind = entry.file_type().map_err(error)?;
        if kind.is_symlink() {
            continue;
        }
        let from = entry.path();
        let to = dest.join(&name);
        if kind.is_dir() {
            copy_build_files(&from, &to)?;
        } else if kind.is_file() {
            fs::copy(&from, &to).map_err(|e| format!("Не удалось скопировать {}: {e}", from.display()))?;
        }
    }
    Ok(())
}

pub fn clone_build(id: &str, raw_name: &str, copy: bool) -> Result<()> {
    let name = sanitize_build_name(raw_name)?;
    if id == "some-visuals" || !safe_id(id) {
        return Err("Сборка не найдена".into());
    }
    update_config(|cfg| {
        let source = cfg
            .builds
            .iter()
            .find(|b| b.id == id)
            .cloned()
            .ok_or_else(|| "Сборка не найдена".to_string())?;
        ensure_unique_build_name(cfg, &name, None)?;
        let new_id = new_build_id(cfg);
        let root = instances()?;
        let src_dir = root.join(&source.id);
        let dst_dir = root.join(&new_id);
        if dst_dir.exists() {
            return Err("Не удалось создать папку копии".into());
        }
        let result = (|| -> Result<()> {
            fs::create_dir_all(&dst_dir).map_err(error)?;
            if copy && src_dir.exists() {
                copy_build_files(&src_dir, &dst_dir)?;
            }
            Ok(())
        })();
        if let Err(err) = result {
            let _ = fs::remove_dir_all(&dst_dir);
            return Err(err);
        }
        cfg.builds.push(Build {
            id: new_id.clone(),
            name,
            version: source.version.clone(),
            loader: source.loader.clone(),
            created_at: now_secs(),
        });
        cfg.settings.profile = "vanilla".into();
        cfg.settings.build = new_id;
        cfg.settings.version = source.version;
        cfg.settings.loader = source.loader;
        Ok(())
    })
}

pub fn rename_build(id: &str, raw_name: &str) -> Result<()> {
    let name = sanitize_build_name(raw_name)?;
    update_config(|cfg| {
        if !cfg.builds.iter().any(|b| b.id == id) {
            return Err("Сборка не найдена".into());
        }
        ensure_unique_build_name(cfg, &name, Some(id))?;
        if let Some(build) = cfg.builds.iter_mut().find(|b| b.id == id) {
            build.name = name;
        }
        Ok(())
    })
}

pub fn select_build(id: &str) -> Result<()> {
    if id == "some-visuals" || !safe_id(id) {
        return Err("Сборка не найдена".into());
    }
    update_config(|cfg| {
        let build = cfg
            .builds
            .iter()
            .find(|b| b.id == id)
            .cloned()
            .ok_or_else(|| "Сборка не найдена".to_string())?;
        cfg.settings.profile = "vanilla".into();
        cfg.settings.build = build.id;
        cfg.settings.version = build.version;
        cfg.settings.loader = build.loader;
        Ok(())
    })
}

pub fn delete_build(id: &str) -> Result<()> {
    if id == "some-visuals" || !safe_id(id) {
        return Err("Эту сборку нельзя удалить".into());
    }
    let _guard = WRITES.lock().map_err(error)?;
    let mut cfg = load_config();
    let build = cfg
        .builds
        .iter()
        .find(|b| b.id == id)
        .cloned()
        .ok_or_else(|| "Сборка не найдена".to_string())?;
    if !safe_id(&build.id) {
        return Err("Некорректный путь сборки".into());
    }
    let root = instances()?;
    let dir = root.join(&build.id);
    if dir.parent() != Some(root.as_path()) {
        return Err("Некорректный путь сборки".into());
    }
    if dir.exists() {
        fs::remove_dir_all(&dir)
            .map_err(|e| format!("Не удалось удалить папку сборки: {e}"))?;
    }
    cfg.builds.retain(|b| b.id != id);
    if cfg.settings.profile == "vanilla" && cfg.settings.build == id {
        if let Some(next) = cfg.builds.first() {
            cfg.settings.build = next.id.clone();
            cfg.settings.version = next.version.clone();
            cfg.settings.loader = next.loader.clone();
        } else {
            cfg.settings.profile = "visuals".into();
            cfg.settings.build.clear();
            cfg.settings.version = VERSION.into();
        }
    }
    normalize_config(&mut cfg);
    let data = serde_json::to_vec_pretty(&cfg).map_err(error)?;
    write_atomic(&config_path()?, &data)
}

/// Resolved target for launch, catalog and folder actions.
#[derive(Clone, Debug)]
pub struct InstanceTarget {
    pub visuals: bool,
    pub version: String,
    pub loader: String,
    pub dir: PathBuf,
}

/// Resolves an instance by build id. `visuals` always points to the built-in
/// Some Visuals instance; an empty `build` keeps the legacy version+loader path.
pub fn resolve_instance(
    visuals: bool,
    build: &str,
    version: &str,
    loader: &str,
) -> Result<InstanceTarget> {
    if visuals {
        if version != VERSION {
            return Err("Some Visuals доступен только для Minecraft 1.21.11".into());
        }
        return Ok(InstanceTarget {
            visuals: true,
            version: VERSION.into(),
            loader: "fabric".into(),
            dir: instance_dir(true, VERSION, "fabric")?,
        });
    }
    let build = build.trim();
    if !build.is_empty() {
        let cfg = load_config();
        let found = cfg
            .builds
            .into_iter()
            .find(|b| b.id == build)
            .ok_or_else(|| "Сборка не найдена. Выбери сборку заново.".to_string())?;
        if !safe_id(&found.id) || found.version.is_empty() || !safe_id(&found.version) {
            return Err("Некорректная версия сборки".into());
        }
        if !valid_loader(&found.loader) {
            return Err("Некорректный загрузчик сборки".into());
        }
        let dir = instances()?.join(&found.id);
        return Ok(InstanceTarget {
            visuals: false,
            version: found.version,
            loader: found.loader,
            dir,
        });
    }
    if version.is_empty() || !safe_id(version) {
        return Err("Некорректная версия Minecraft".into());
    }
    if !valid_loader(loader) {
        return Err("Некорректный загрузчик".into());
    }
    let dir = instance_dir(false, version, loader)?;
    Ok(InstanceTarget {
        visuals: false,
        version: version.to_string(),
        loader: loader.to_string(),
        dir,
    })
}

pub fn write_atomic(path: &Path, data: &[u8]) -> Result<()> {
    let parent = path.parent().ok_or("Некорректный путь")?;
    fs::create_dir_all(parent).map_err(error)?;
    let mut tmp = tempfile::NamedTempFile::new_in(parent).map_err(error)?;
    tmp.write_all(data).map_err(error)?;
    tmp.persist(path).map_err(error)?;
    Ok(())
}

pub fn load_config() -> Config {
    let mut config = (|| {
        let path = config_path().ok()?;
        let raw = fs::read_to_string(path).ok()?;
        serde_json::from_str(raw.trim_start_matches('\u{feff}')).ok()
    })()
    .unwrap_or_default();
    normalize_config(&mut config);
    config
}

fn write_config_unlocked(config: &Config) -> Result<()> {
    let data = serde_json::to_vec_pretty(config).map_err(error)?;
    write_atomic(&config_path()?, &data)
}

pub fn update_config<T>(f: impl FnOnce(&mut Config) -> Result<T>) -> Result<T> {
    let _guard = WRITES.lock().map_err(error)?;
    let mut config = load_config();
    let value = f(&mut config)?;
    normalize_config(&mut config);
    write_config_unlocked(&config)?;
    Ok(value)
}
