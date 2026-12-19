#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod auth;
mod launch;
mod library;
mod store;

use serde_json::Value;

async fn run<T: Send + 'static>(
    task: impl FnOnce() -> Result<T, String> + Send + 'static,
) -> Result<T, String> {
    tauri::async_runtime::spawn_blocking(task)
        .await
        .map_err(|error| error.to_string())?
}

#[tauri::command]
fn state() -> Value {
    auth::state_view()
}

#[tauri::command]
async fn releases() -> Result<Vec<String>, String> {
    run(library::releases).await
}

#[tauri::command]
async fn catalog(
    query: String,
    kind: String,
    page: u32,
    visuals: bool,
    loader: String,
    version: String,
) -> Result<Value, String> {
    run(move || library::catalog(&query, &kind, page, visuals, &loader, &version)).await
}

#[tauri::command]
async fn install(
    project: String,
    kind: String,
    visuals: bool,
    loader: String,
    version: String,
) -> Result<usize, String> {
    run(move || library::install(&project, &kind, visuals, &loader, &version)).await
}

#[tauri::command]
async fn loaders(version: String) -> Result<Value, String> {
    run(move || launch::loader_versions(&version)).await
}

#[tauri::command]
async fn ms_start() -> Result<Value, String> {
    run(auth::ms_start).await
}

#[tauri::command]
async fn ms_poll(device_code: String) -> Result<Value, String> {
    run(move || auth::ms_poll(&device_code)).await
}

#[tauri::command]
async fn offline_login(name: String) -> Result<Value, String> {
    run(move || {
        let view = auth::offline_login(&name)?;
        serde_json::to_value(view).map_err(|e| e.to_string())
    })
    .await
}

#[tauri::command]
async fn select_account(id: String) -> Result<(), String> {
    run(move || auth::select_account(&id)).await
}

#[tauri::command]
async fn remove_account(id: String) -> Result<(), String> {
    run(move || auth::remove_account(&id)).await
}

#[tauri::command]
async fn save_settings(
    ram_mb: u32,
    java_path: String,
    profile: String,
    version: String,
    loader: String,
) -> Result<Value, String> {
    run(move || {
        if !(512..=65536).contains(&ram_mb) {
            return Err("Некорректный объём памяти".into());
        }
        if profile != "visuals" && profile != "vanilla" {
            return Err("Некорректный профиль".into());
        }
        if !store::safe_id(&version) {
            return Err("Некорректная версия Minecraft".into());
        }
        if !store::valid_loader(&loader) {
            return Err("Некорректный загрузчик".into());
        }
        let java_path = java_path.trim().to_string();
        if java_path.len() > 400 {
            return Err("Слишком длинный путь к Java".into());
        }
        store::update_config(|cfg| {
            cfg.settings.ram_mb = ram_mb;
            cfg.settings.java_path = java_path;
            if profile == "visuals" {
                cfg.settings.version = store::VERSION.into();
            } else {
                cfg.settings.version = version;
                cfg.settings.loader = loader;
            }
            cfg.settings.profile = profile;
            Ok(())
        })?;
        Ok(auth::state_view())
    })
    .await
}

#[tauri::command]
async fn check_java(java_path: String) -> Result<Value, String> {
    run(move || launch::check_java(&java_path)).await
}

#[tauri::command]
async fn open_url(url: String) -> Result<(), String> {
    run(move || auth::open_url(&url)).await
}

#[tauri::command]
async fn launch_game(
    app: tauri::AppHandle,
    visuals: bool,
    loader: String,
    version: String,
) -> Result<Value, String> {
    let worker = app.clone();
    run(move || {
        let cfg = store::load_config();
        let base_account = cfg
            .accounts
            .iter()
            .find(|a| a.id == cfg.active)
            .cloned()
            .ok_or_else(|| "Сначала добавь аккаунт в разделе «Аккаунты»".to_string())?;
        let account = auth::ensure_account(&base_account)?;
        launch::launch(
            &worker,
            launch::LaunchRequest {
                visuals,
                loader: &loader,
                version: &version,
                account: &account,
                ram_mb: cfg.settings.ram_mb,
                java_setting: &cfg.settings.java_path,
            },
        )
    })
    .await
}

#[tauri::command]
async fn open_folder(visuals: bool, loader: String, version: String) -> Result<(), String> {
    run(move || library::open_folder(visuals, &loader, &version)).await
}

#[tauri::command]
async fn open_mods_folder(visuals: bool, loader: String, version: String) -> Result<(), String> {
    run(move || library::open_mods_folder(visuals, &loader, &version)).await
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![
            state,
            releases,
            catalog,
            install,
            loaders,
            ms_start,
            ms_poll,
            offline_login,
            select_account,
            remove_account,
            save_settings,
            check_java,
            open_url,
            launch_game,
            open_folder,
            open_mods_folder
        ])
        .run(tauri::generate_context!())
        .expect("Some Visuals Launcher failed to start");
}
