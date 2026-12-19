use serde::{Deserialize, Serialize};
use std::{
    fs,
    io::Write,
    path::{Path, PathBuf},
    sync::Mutex,
};

pub const VERSION: &str = "1.21.11";
pub const LOADER: &str = "0.20.1";

pub type Result<T> = std::result::Result<T, String>;
pub static WRITES: Mutex<()> = Mutex::new(());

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
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            ram_mb: default_ram(),
            java_path: String::new(),
            profile: default_profile(),
            version: default_version(),
            loader: String::new(),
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
        if !safe_id(version) {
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

pub fn write_atomic(path: &Path, data: &[u8]) -> Result<()> {
    let parent = path.parent().ok_or("Некорректный путь")?;
    fs::create_dir_all(parent).map_err(error)?;
    let mut tmp = tempfile::NamedTempFile::new_in(parent).map_err(error)?;
    tmp.write_all(data).map_err(error)?;
    tmp.persist(path).map_err(error)?;
    Ok(())
}

pub fn load_config() -> Config {
    let Ok(path) = config_path() else {
        return Config::default();
    };
    let Ok(raw) = fs::read_to_string(path) else {
        return Config::default();
    };
    serde_json::from_str(raw.trim_start_matches('\u{feff}')).unwrap_or_default()
}

fn write_config_unlocked(config: &Config) -> Result<()> {
    let data = serde_json::to_vec_pretty(config).map_err(error)?;
    write_atomic(&config_path()?, &data)
}

pub fn update_config<T>(f: impl FnOnce(&mut Config) -> Result<T>) -> Result<T> {
    let _guard = WRITES.lock().map_err(error)?;
    let mut config = load_config();
    let value = f(&mut config)?;
    write_config_unlocked(&config)?;
    Ok(value)
}
