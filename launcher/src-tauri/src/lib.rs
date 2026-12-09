mod auth;
mod java;
mod launch;
mod mods;
mod mojang;
mod net;
mod official;
mod paths;
mod settings;

use auth::{Account, AccountStore, DeviceCode};
use paths::Paths;
use serde::Serialize;
use settings::Settings;
use std::sync::Arc;
use tauri::{AppHandle, Emitter, Manager, State};
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::sync::Mutex;

struct AppState {
    paths: Paths,
    manifest: Mutex<Option<mojang::Manifest>>,
    support: Mutex<Option<mods::Support>>,
    running: Mutex<bool>,
}

type Res<T> = Result<T, String>;

fn err(e: anyhow::Error) -> String {
    format!("{e:#}")
}

#[derive(Serialize)]
struct AppInfo {
    version: &'static str,
    os: &'static str,
    arch: &'static str,
    total_memory_mb: u64,
    recommended_memory_mb: u32,
    data_dir: String,
    login_configured: bool,
}

#[tauri::command]
fn app_info(state: State<'_, AppState>) -> AppInfo {
    AppInfo {
        version: env!("CARGO_PKG_VERSION"),
        os: std::env::consts::OS,
        arch: std::env::consts::ARCH,
        total_memory_mb: settings::total_memory_mb(),
        recommended_memory_mb: settings::recommended_memory_mb(),
        data_dir: state.paths.root.to_string_lossy().to_string(),
        login_configured: auth::client_id().is_some(),
    }
}

#[tauri::command]
fn get_settings(state: State<'_, AppState>) -> Settings {
    Settings::load(&state.paths)
}

#[tauri::command]
fn save_settings(state: State<'_, AppState>, settings: Settings) -> Res<()> {
    settings.save(&state.paths).map_err(err)
}

#[derive(Serialize)]
struct VersionItem {
    id: String,
    kind: String,
    release_time: Option<String>,
    /// "full" (performance + shaders), "performance" or "vanilla"
    support: &'static str,
}

#[derive(Serialize)]
struct VersionList {
    latest_release: String,
    versions: Vec<VersionItem>,
    support_known: bool,
}

async fn manifest(state: &AppState) -> anyhow::Result<mojang::Manifest> {
    let mut m = state.manifest.lock().await;
    if m.is_none() {
        *m = Some(mojang::fetch_manifest().await?);
    }
    Ok(m.clone().unwrap())
}

async fn support(state: &AppState) -> Option<mods::Support> {
    let mut s = state.support.lock().await;
    if s.is_none() {
        *s = mods::fetch_support().await.ok();
    }
    s.clone()
}

#[tauri::command]
async fn list_versions(state: State<'_, AppState>) -> Res<VersionList> {
    let m = manifest(&state).await.map_err(err)?;
    let s = support(&state).await;
    let versions = m
        .versions
        .iter()
        .map(|v| {
            let support = match &s {
                Some(s) if s.performance.contains(&v.id) && s.shaders.contains(&v.id) => "full",
                Some(s) if s.performance.contains(&v.id) => "performance",
                _ => "vanilla",
            };
            VersionItem { id: v.id.clone(), kind: v.kind.clone(), release_time: v.release_time.clone(), support }
        })
        .collect();
    Ok(VersionList { latest_release: m.latest.release.clone(), versions, support_known: s.is_some() })
}

#[tauri::command]
fn accounts(state: State<'_, AppState>) -> AccountStore {
    AccountStore::load(&state.paths)
}

#[tauri::command]
fn select_account(state: State<'_, AppState>, uuid: String) -> Res<()> {
    let mut store = AccountStore::load(&state.paths);
    store.selected = Some(uuid);
    store.save(&state.paths).map_err(err)
}

#[tauri::command]
fn remove_account(state: State<'_, AppState>, uuid: String) -> Res<()> {
    auth::forget(&state.paths, &uuid);
    let mut store = AccountStore::load(&state.paths);
    store.accounts.retain(|a| a.uuid != uuid);
    if store.selected.as_deref() == Some(uuid.as_str()) {
        store.selected = store.accounts.first().map(|a| a.uuid.clone());
    }
    store.save(&state.paths).map_err(err)
}

#[derive(Serialize, Clone)]
struct LoginResult {
    ok: bool,
    account: Option<Account>,
    error: Option<String>,
}

#[tauri::command]
async fn login_start(app: AppHandle, state: State<'_, AppState>) -> Res<DeviceCode> {
    let code = auth::start_device_login().await.map_err(err)?;
    let paths = state.paths.clone();
    let c = code.clone();
    tauri::async_runtime::spawn(async move {
        let result = match auth::finish_device_login(&paths, &c).await {
            Ok((account, _)) => {
                let mut store = AccountStore::load(&paths);
                store.upsert(account.clone());
                let _ = store.save(&paths);
                LoginResult { ok: true, account: Some(account), error: None }
            }
            Err(e) => LoginResult { ok: false, account: None, error: Some(err(e)) },
        };
        let _ = app.emit("login-done", result);
    });
    Ok(code)
}

#[derive(Serialize)]
struct LaunchInfo {
    mv: bool,
    skipped_mods: Vec<String>,
}

#[derive(Serialize, Clone)]
struct GameExit {
    code: Option<i32>,
}

#[tauri::command]
async fn launch(app: AppHandle, state: State<'_, AppState>, version: String) -> Res<LaunchInfo> {
    {
        let mut running = state.running.lock().await;
        if *running {
            return Err("ALREADY_RUNNING".into());
        }
        *running = true;
    }
    let result = do_launch(&app, &state, &version).await;
    if result.is_err() {
        *state.running.lock().await = false;
    }
    result.map_err(err)
}

async fn do_launch(app: &AppHandle, state: &AppState, version: &str) -> anyhow::Result<LaunchInfo> {
    let paths = state.paths.clone();
    let settings = Settings::load(&paths);
    let store = AccountStore::load(&paths);
    let uuid = store.selected.clone().ok_or_else(|| anyhow::anyhow!("LOGIN_REQUIRED"))?;
    let (account, token) = auth::refresh(&paths, &uuid).await?;

    let m = manifest(state).await?;
    let s = support(state).await.unwrap_or_default();
    let emitter = app.clone();
    let report: launch::Reporter = Arc::new(move |p| {
        let _ = emitter.emit("progress", p);
    });
    let prepared = launch::prepare(&paths, &m, &s, version, &settings, &account, &token, report).await?;

    let mut cmd = tokio::process::Command::new(&prepared.java);
    cmd.args(&prepared.args)
        .current_dir(&prepared.game_dir)
        .stdout(std::process::Stdio::piped())
        .stderr(std::process::Stdio::piped())
        .kill_on_drop(false);
    #[cfg(windows)]
    {
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        cmd.creation_flags(CREATE_NO_WINDOW);
    }
    let mut child = cmd.spawn()?;
    let _ = app.emit("game-started", ());

    for pipe in [child.stdout.take().map(|p| Box::new(p) as Box<dyn tokio::io::AsyncRead + Send + Unpin>),
                 child.stderr.take().map(|p| Box::new(p) as Box<dyn tokio::io::AsyncRead + Send + Unpin>)]
        .into_iter()
        .flatten()
    {
        let app = app.clone();
        tauri::async_runtime::spawn(async move {
            let mut lines = BufReader::new(pipe).lines();
            while let Ok(Some(line)) = lines.next_line().await {
                let _ = app.emit("game-log", line);
            }
        });
    }

    let window = app.get_webview_window("main");
    if settings.hide_on_launch {
        if let Some(w) = &window {
            let _ = w.hide();
        }
    }
    let app2 = app.clone();
    tauri::async_runtime::spawn(async move {
        let status = child.wait().await.ok();
        if let Some(w) = app2.get_webview_window("main") {
            let _ = w.show();
            let _ = w.set_focus();
        }
        *app2.state::<AppState>().running.lock().await = false;
        let _ = app2.emit("game-exit", GameExit { code: status.and_then(|s| s.code()) });
    });

    Ok(LaunchInfo { mv: prepared.mv, skipped_mods: prepared.skipped_mods })
}

/// Official launcher mode: prepare everything, then open the official Minecraft
/// Launcher with the "MV Client" installation selected.
#[tauri::command]
async fn launch_official(app: AppHandle, state: State<'_, AppState>, version: String) -> Res<official::Opened> {
    let paths = state.paths.clone();
    let settings = Settings::load(&paths);
    let s = support(&state).await.unwrap_or_default();
    let emitter = app.clone();
    let report: launch::Reporter = Arc::new(move |p| {
        let _ = emitter.emit("progress", p);
    });
    official::prepare_and_open(&paths, &s, &version, &settings, report).await.map_err(err)
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .plugin(tauri_plugin_process::init())
        .manage(AppState {
            paths: Paths::new(),
            manifest: Mutex::new(None),
            support: Mutex::new(None),
            running: Mutex::new(false),
        })
        .invoke_handler(tauri::generate_handler![
            app_info,
            get_settings,
            save_settings,
            list_versions,
            accounts,
            select_account,
            remove_account,
            login_start,
            launch,
            launch_official
        ])
        .run(tauri::generate_context!())
        .expect("error while running MV Client launcher");
}
