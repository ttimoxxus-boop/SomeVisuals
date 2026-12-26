#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod auth;
mod launch;
mod library;
mod license;
mod store;

use serde_json::{json, Value};
use std::{
    sync::Mutex,
    time::{Duration, SystemTime, UNIX_EPOCH},
};
use tauri::{Emitter, State};
use tauri_plugin_updater::{Update, UpdaterExt};

const UPDATE_CACHE_TTL: u64 = 72 * 3600;
const UPDATE_VERIFY_FRESH: u64 = 120;

struct PendingUpdate(Mutex<Option<Update>>);

#[derive(Default)]
struct GateState {
    required: bool,
    version: Option<String>,
    verified_at: u64,
}

struct UpdateGate(Mutex<GateState>);

fn now_unix() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn require_update_message(version: &str) -> String {
    format!(
        "Для запуска Minecraft нужно обновить лаунчер до версии {version}. Обновление обязательно."
    )
}

fn remember_update_check(latest: &str) {
    let _ = store::update_config(|cfg| {
        cfg.update.latest = latest.to_string();
        cfg.update.checked_at = now_unix();
        Ok(())
    });
}

fn offline_check_valid(current: &str) -> bool {
    let cfg = store::load_config();
    let age = now_unix().saturating_sub(cfg.update.checked_at);
    !cfg.update.latest.is_empty() && cfg.update.latest == current && age <= UPDATE_CACHE_TTL
}

async fn lookup_update(app: &tauri::AppHandle) -> Result<Option<Update>, String> {
    let updater = app
        .updater_builder()
        .timeout(Duration::from_secs(20))
        .build()
        .map_err(|e| e.to_string())?;
    updater.check().await.map_err(|e| e.to_string())
}

async fn ensure_launch_allowed(
    app: &tauri::AppHandle,
    pending: &PendingUpdate,
    gate: &UpdateGate,
) -> Result<(), String> {
    let current = app_version();
    let now = now_unix();
    {
        let state = gate
            .0
            .lock()
            .map_err(|_| "Состояние обновления недоступно".to_string())?;
        if state.required {
            let version = state.version.as_deref().unwrap_or("новую версию");
            return Err(require_update_message(version));
        }
        if state.verified_at > 0 && now.saturating_sub(state.verified_at) < UPDATE_VERIFY_FRESH {
            return Ok(());
        }
    }
    match lookup_update(app).await {
        Ok(Some(update)) => {
            let version = update.version.clone();
            if let Ok(mut slot) = pending.0.lock() {
                *slot = Some(update);
            }
            if let Ok(mut state) = gate.0.lock() {
                state.required = true;
                state.version = Some(version.clone());
                state.verified_at = 0;
            }
            remember_update_check(&version);
            Err(require_update_message(&version))
        }
        Ok(None) => {
            if let Ok(mut state) = gate.0.lock() {
                state.required = false;
                state.version = None;
                state.verified_at = now_unix();
            }
            remember_update_check(&current);
            Ok(())
        }
        Err(err) => {
            if offline_check_valid(&current) {
                if let Ok(mut state) = gate.0.lock() {
                    if !state.required {
                        state.verified_at = now_unix();
                    }
                }
                Ok(())
            } else {
                Err(format!(
                    "Не удалось проверить обновления перед запуском: {err}. Подключись к интернету и повтори."
                ))
            }
        }
    }
}

#[tauri::command]
fn open_releases() -> Result<(), String> {
    std::process::Command::new("rundll32.exe")
        .args([
            "url.dll,FileProtocolHandler",
            "https://github.com/ttimoxxus-boop/SomeVisuals/releases/latest",
        ])
        .spawn()
        .map_err(|e| e.to_string())?;
    Ok(())
}

#[tauri::command]
fn app_version() -> String {
    env!("CARGO_PKG_VERSION").to_string()
}

#[tauri::command]
async fn check_update(
    app: tauri::AppHandle,
    pending: State<'_, PendingUpdate>,
    gate: State<'_, UpdateGate>,
) -> Result<Value, String> {
    let current = env!("CARGO_PKG_VERSION").to_string();
    match lookup_update(&app).await {
        Ok(Some(update)) => {
            let version = update.version.clone();
            let info = json!({
                "available": true,
                "current": current,
                "version": version,
                "notes": update.body.clone().unwrap_or_default(),
                "date": update.date.map(|date| date.to_string()),
                "mandatory": true,
                "canLaunch": false,
            });
            {
                let mut slot = pending
                    .0
                    .lock()
                    .map_err(|_| "Состояние обновления недоступно".to_string())?;
                *slot = Some(update);
            }
            if let Ok(mut state) = gate.0.lock() {
                state.required = true;
                state.version = Some(version.clone());
                state.verified_at = 0;
            }
            remember_update_check(&version);
            Ok(info)
        }
        Ok(None) => {
            if let Ok(mut slot) = pending.0.lock() {
                *slot = None;
            }
            if let Ok(mut state) = gate.0.lock() {
                state.required = false;
                state.version = None;
                state.verified_at = now_unix();
            }
            remember_update_check(&current);
            Ok(json!({
                "available": false,
                "current": current,
                "mandatory": true,
                "canLaunch": true,
            }))
        }
        Err(err) => {
            if offline_check_valid(&current) {
                if let Ok(mut state) = gate.0.lock() {
                    if !state.required {
                        state.verified_at = now_unix();
                    }
                }
                Ok(json!({
                    "available": false,
                    "current": current,
                    "offline": true,
                    "mandatory": true,
                    "canLaunch": true,
                }))
            } else {
                Err(format!("Не удалось проверить обновления: {err}"))
            }
        }
    }
}

#[tauri::command]
async fn install_update(
    app: tauri::AppHandle,
    pending: State<'_, PendingUpdate>,
) -> Result<Value, String> {
    let update = {
        let mut slot = pending
            .0
            .lock()
            .map_err(|_| "Состояние обновления недоступно".to_string())?;
        slot.take()
    }
    .ok_or_else(|| "Обновление не найдено. Нажми «Проверить обновления» ещё раз.".to_string())?;

    let mut downloaded: u64 = 0;
    let progress_app = app.clone();
    let finish_app = app.clone();
    let result = update
        .clone()
        .download_and_install(
            move |chunk, total| {
                downloaded += chunk as u64;
                let _ = progress_app.emit(
                    "update-progress",
                    json!({ "stage": "downloading", "downloaded": downloaded, "total": total }),
                );
            },
            move || {
                let _ = finish_app.emit("update-progress", json!({ "stage": "installing" }));
            },
        )
        .await;

    match result {
        Ok(()) => Ok(json!({ "installing": true })),
        Err(err) => {
            if let Ok(mut slot) = pending.0.lock() {
                *slot = Some(update);
            }
            Err(err.to_string())
        }
    }
}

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
    build: String,
    loader: String,
    version: String,
) -> Result<Value, String> {
    run(move || library::catalog(&query, &kind, page, visuals, &build, &loader, &version)).await
}

#[tauri::command]
async fn install(
    project: String,
    kind: String,
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<usize, String> {
    run(move || library::install(&project, &kind, visuals, &build, &loader, &version)).await
}

#[tauri::command]
async fn installed(
    visuals: bool,
    build: String,
    loader: String,
    version: String,
    kind: String,
) -> Result<Value, String> {
    run(move || library::installed(visuals, &build, &loader, &version, &kind)).await
}

#[tauri::command]
async fn check_mod_updates(
    visuals: bool,
    build: String,
    loader: String,
    version: String,
    kind: String,
) -> Result<Value, String> {
    run(move || library::check_updates(visuals, &build, &loader, &version, &kind)).await
}

#[tauri::command]
async fn set_installed_enabled(
    filename: String,
    kind: String,
    enabled: bool,
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<Value, String> {
    run(move || {
        library::set_installed_enabled(&filename, &kind, enabled, visuals, &build, &loader, &version)
    })
    .await
}

#[tauri::command]
async fn delete_installed(
    filename: String,
    project: String,
    kind: String,
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<Value, String> {
    run(move || {
        library::delete_installed(&filename, &project, &kind, visuals, &build, &loader, &version)
    })
    .await
}

#[tauri::command]
async fn update_installed(
    project: String,
    kind: String,
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<Value, String> {
    run(move || library::update_installed(&project, &kind, visuals, &build, &loader, &version)).await
}

#[tauri::command]
async fn update_all_installed(
    visuals: bool,
    build: String,
    loader: String,
    version: String,
    kind: String,
) -> Result<Value, String> {
    run(move || library::update_all_installed(visuals, &build, &loader, &version, &kind)).await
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
    build: String,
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
        let build = build.trim().to_string();
        if build.len() > 64 {
            return Err("Некорректная сборка".into());
        }
        store::update_config(|cfg| {
            cfg.settings.ram_mb = ram_mb;
            cfg.settings.java_path = java_path;
            if profile == "visuals" {
                cfg.settings.profile = "visuals".into();
                cfg.settings.build.clear();
                cfg.settings.version = store::VERSION.into();
                cfg.settings.loader = "fabric".into();
            } else if !build.is_empty() {
                let found = cfg
                    .builds
                    .iter()
                    .find(|b| b.id == build)
                    .cloned()
                    .ok_or_else(|| "Сборка не найдена. Выбери сборку заново.".to_string())?;
                cfg.settings.profile = "vanilla".into();
                cfg.settings.build = found.id;
                cfg.settings.version = found.version;
                cfg.settings.loader = found.loader;
            } else {
                cfg.settings.profile = "vanilla".into();
                cfg.settings.build.clear();
                cfg.settings.version = version;
                cfg.settings.loader = loader;
            }
            Ok(())
        })?;
        Ok(auth::state_view())
    })
    .await
}

#[tauri::command]
async fn create_build(name: String, version: String, loader: String) -> Result<Value, String> {
    run(move || {
        store::create_build(&name, &version, &loader)?;
        Ok(auth::state_view())
    })
    .await
}

#[tauri::command]
async fn clone_build(id: String, name: String, copy: bool) -> Result<Value, String> {
    run(move || {
        store::clone_build(&id, &name, copy)?;
        Ok(auth::state_view())
    })
    .await
}

#[tauri::command]
async fn rename_build(id: String, name: String) -> Result<Value, String> {
    run(move || {
        store::rename_build(&id, &name)?;
        Ok(auth::state_view())
    })
    .await
}

#[tauri::command]
async fn delete_build(id: String) -> Result<Value, String> {
    run(move || {
        store::delete_build(&id)?;
        Ok(auth::state_view())
    })
    .await
}

#[tauri::command]
async fn select_build(id: String) -> Result<Value, String> {
    run(move || {
        store::select_build(&id)?;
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
    pending: State<'_, PendingUpdate>,
    gate: State<'_, UpdateGate>,
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<Value, String> {
    ensure_launch_allowed(&app, &pending, &gate).await?;
    let worker = app.clone();
    run(move || {
        if visuals {
            license::ensure_for_launch()?;
        }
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
                build: &build,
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
async fn open_folder(
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<(), String> {
    run(move || library::open_folder(visuals, &build, &loader, &version)).await
}

#[tauri::command]
async fn open_mods_folder(
    visuals: bool,
    build: String,
    loader: String,
    version: String,
) -> Result<(), String> {
    run(move || library::open_mods_folder(visuals, &build, &loader, &version)).await
}

#[tauri::command]
fn license_status() -> Value {
    license::status()
}

#[tauri::command]
async fn license_activate(key: String) -> Result<Value, String> {
    run(move || license::activate(&key)).await
}

#[tauri::command]
async fn license_refresh() -> Value {
    match run(|| Ok::<Value, String>(license::refresh())).await {
        Ok(status) => status,
        Err(error) => license::fail_status(&error),
    }
}

#[tauri::command]
fn license_forget() -> Value {
    license::forget()
}

#[tauri::command]
async fn guest_start() -> Result<Value, String> {
    run(license::guest_start).await
}

#[tauri::command]
async fn account_login_start() -> Result<Value, String> {
    run(license::login_start).await
}

#[tauri::command]
async fn account_login_poll(device_code: String) -> Result<Value, String> {
    run(move || license::login_poll(&device_code)).await
}

fn main() {
    tauri::Builder::default()
        .plugin(tauri_plugin_updater::Builder::new().build())
        .manage(PendingUpdate(Mutex::new(None)))
        .manage(UpdateGate(Mutex::new(GateState::default())))
        .invoke_handler(tauri::generate_handler![
            open_releases,
            app_version,
            check_update,
            install_update,
            state,
            releases,
            catalog,
            install,
            installed,
            check_mod_updates,
            set_installed_enabled,
            delete_installed,
            update_installed,
            update_all_installed,
            loaders,
            ms_start,
            ms_poll,
            offline_login,
            select_account,
            remove_account,
            save_settings,
            create_build,
            clone_build,
            rename_build,
            delete_build,
            select_build,
            check_java,
            open_url,
            launch_game,
            open_folder,
            open_mods_folder,
            license_status,
            license_activate,
            license_refresh,
            license_forget,
            guest_start,
            account_login_start,
            account_login_poll
        ])
        .run(tauri::generate_context!())
        .expect("Some Visuals Launcher failed to start");
}
