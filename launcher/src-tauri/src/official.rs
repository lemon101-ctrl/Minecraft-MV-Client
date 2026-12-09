//! "Official launcher" mode.
//!
//! MV prepares everything (Fabric, the performance pack, the MV mod, memory
//! settings) and writes an "MV Client" installation into the official
//! Minecraft Launcher, then opens it with that installation selected. The
//! official launcher signs the player in with their Microsoft account and
//! starts the game, so MV never handles the login in this mode.

use crate::launch::{self, Progress, Reporter};
use crate::mods::{self, Support};
use crate::paths::Paths;
use crate::settings::Settings;
use anyhow::{anyhow, Context, Result};
use serde::Serialize;
use serde_json::{json, Map, Value};
use std::path::{Path, PathBuf};
use std::process::Command;

/// Key of the installation MV writes in `launcher_profiles.json`.
const PROFILE_KEY: &str = "mv-client";
/// Microsoft Store / Xbox app package of the official launcher (Windows).
#[cfg(windows)]
const STORE_PACKAGE: &str = "Microsoft.4297127D64EC6_8wekyb3d8bbwe";

enum Launcher {
    /// A program started directly (Windows installer version, Linux package).
    Exe(PathBuf),
    /// The Microsoft Store / Xbox app version, started through its app id.
    #[cfg(windows)]
    StoreApp,
    /// A macOS app bundle, started with `open -a`.
    #[cfg(target_os = "macos")]
    MacApp(PathBuf),
    /// The Flathub package on Linux.
    #[cfg(target_os = "linux")]
    Flatpak,
}

struct Found {
    launcher: Launcher,
    /// The official `.minecraft` folder that launcher uses.
    minecraft_dir: PathBuf,
}

fn default_minecraft_dir() -> Option<PathBuf> {
    if cfg!(windows) {
        dirs::config_dir().map(|d| d.join(".minecraft"))
    } else if cfg!(target_os = "macos") {
        dirs::data_dir().map(|d| d.join("minecraft"))
    } else {
        dirs::home_dir().map(|d| d.join(".minecraft"))
    }
}

#[cfg(windows)]
fn find_launcher() -> Option<Found> {
    let mc = default_minecraft_dir()?;
    for var in ["ProgramFiles(x86)", "ProgramFiles"] {
        if let Some(pf) = std::env::var_os(var) {
            let exe = PathBuf::from(pf).join("Minecraft Launcher").join("MinecraftLauncher.exe");
            if exe.is_file() {
                return Some(Found { launcher: Launcher::Exe(exe), minecraft_dir: mc });
            }
        }
    }
    let store = dirs::data_local_dir().map(|d| d.join("Packages").join(STORE_PACKAGE));
    if store.is_some_and(|p| p.is_dir()) {
        return Some(Found { launcher: Launcher::StoreApp, minecraft_dir: mc });
    }
    None
}

#[cfg(target_os = "macos")]
fn find_launcher() -> Option<Found> {
    let mc = default_minecraft_dir()?;
    let mut apps = vec![PathBuf::from("/Applications/Minecraft.app")];
    if let Some(home) = dirs::home_dir() {
        apps.push(home.join("Applications").join("Minecraft.app"));
    }
    apps.into_iter()
        .find(|a| a.is_dir())
        .map(|a| Found { launcher: Launcher::MacApp(a), minecraft_dir: mc })
}

#[cfg(target_os = "linux")]
fn find_launcher() -> Option<Found> {
    let in_path = std::env::var_os("PATH").and_then(|p| {
        std::env::split_paths(&p).map(|d| d.join("minecraft-launcher")).find(|f| f.is_file())
    });
    if let Some(exe) = in_path {
        return Some(Found { launcher: Launcher::Exe(exe), minecraft_dir: default_minecraft_dir()? });
    }
    let home = dirs::home_dir()?;
    let flatpak = [
        PathBuf::from("/var/lib/flatpak/app/com.mojang.Minecraft"),
        home.join(".local/share/flatpak/app/com.mojang.Minecraft"),
    ];
    if flatpak.iter().any(|p| p.is_dir()) {
        return Some(Found {
            launcher: Launcher::Flatpak,
            minecraft_dir: home.join(".var/app/com.mojang.Minecraft/.minecraft"),
        });
    }
    None
}

#[cfg(not(any(windows, target_os = "macos", target_os = "linux")))]
fn find_launcher() -> Option<Found> {
    None
}

/// True when the official launcher is open. It rewrites its profiles file when it
/// closes, so MV must not change the file while it runs.
fn launcher_running() -> bool {
    use sysinfo::{ProcessRefreshKind, ProcessesToUpdate, System, UpdateKind};
    let mut sys = System::new();
    sys.refresh_processes_specifics(
        ProcessesToUpdate::All,
        true,
        ProcessRefreshKind::nothing().with_exe(UpdateKind::OnlyIfNotSet),
    );
    sys.processes().values().any(|p| {
        let name = p.name().to_string_lossy().to_lowercase();
        let exe = p.exe().map(|e| e.to_string_lossy().to_lowercase().replace('\\', "/")).unwrap_or_default();
        name.contains("minecraftlauncher")
            || name == "minecraft-launcher"
            || exe.contains("microsoft.4297127d64ec6")
            || exe.contains("minecraft launcher/content/minecraft.exe")
            || exe.contains("minecraft.app/contents/macos/launcher")
    })
}

fn open(launcher: &Launcher) -> Result<()> {
    match launcher {
        Launcher::Exe(exe) => {
            Command::new(exe).spawn()?;
        }
        #[cfg(windows)]
        Launcher::StoreApp => {
            Command::new("explorer.exe").arg(format!("shell:AppsFolder\\{STORE_PACKAGE}!Minecraft")).spawn()?;
        }
        #[cfg(target_os = "macos")]
        Launcher::MacApp(app) => {
            Command::new("open").arg("-a").arg(app).spawn()?;
        }
        #[cfg(target_os = "linux")]
        Launcher::Flatpak => {
            Command::new("flatpak").args(["run", "com.mojang.Minecraft"]).spawn()?;
        }
    }
    Ok(())
}

/// ISO-8601 time in UTC, as the official launcher writes it ("2026-12-09T15:04:05.000Z").
fn now_iso() -> String {
    let secs = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    let (days, rem) = (secs.div_euclid(86_400), secs.rem_euclid(86_400));
    // Civil date from days since 1970-01-01 (Howard Hinnant's algorithm).
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = yoe + era * 400 + i64::from(m <= 2);
    format!("{y:04}-{m:02}-{d:02}T{:02}:{:02}:{:02}.000Z", rem / 3600, rem % 3600 / 60, rem % 60)
}

fn base64(bytes: &[u8]) -> String {
    const T: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity(bytes.len().div_ceil(3) * 4);
    for c in bytes.chunks(3) {
        let n = (u32::from(c[0]) << 16) | (u32::from(*c.get(1).unwrap_or(&0)) << 8) | u32::from(*c.get(2).unwrap_or(&0));
        out.push(T[(n >> 18) as usize & 63] as char);
        out.push(T[(n >> 12) as usize & 63] as char);
        out.push(if c.len() > 1 { T[(n >> 6) as usize & 63] as char } else { '=' });
        out.push(if c.len() > 2 { T[n as usize & 63] as char } else { '=' });
    }
    out
}

/// Adds or updates the "MV Client" installation and makes it the selected one
/// (the official launcher opens on the most recently used installation).
fn write_profile(minecraft_dir: &Path, version_id: &str, game_dir: &Path, settings: &Settings) -> Result<()> {
    std::fs::create_dir_all(minecraft_dir)?;
    let file = minecraft_dir.join("launcher_profiles.json");
    let mut root: Value = match std::fs::read_to_string(&file) {
        Ok(s) => {
            // Keep one copy of the player's file exactly as it was before MV touched it.
            let backup = minecraft_dir.join("launcher_profiles.json.mv-backup");
            if !backup.exists() {
                std::fs::write(&backup, &s)?;
            }
            serde_json::from_str(&s).context("launcher_profiles.json is not valid JSON")?
        }
        Err(_) => json!({ "profiles": {}, "settings": {}, "version": 3 }),
    };
    let obj = root.as_object_mut().ok_or_else(|| anyhow!("launcher_profiles.json has an unexpected format"))?;
    let profiles = obj.entry("profiles").or_insert_with(|| Value::Object(Map::new()));
    let profiles = profiles.as_object_mut().ok_or_else(|| anyhow!("launcher_profiles.json has an unexpected format"))?;

    let now = now_iso();
    let created = profiles
        .get(PROFILE_KEY)
        .and_then(|p| p.get("created"))
        .cloned()
        .unwrap_or_else(|| Value::String(now.clone()));
    let mut java_args = launch::tuned_jvm_flags(settings.memory_mb);
    java_args.extend(settings.jvm_args.split_whitespace().map(String::from));
    let mut profile = json!({
        "name": "MV Client",
        "type": "custom",
        "lastVersionId": version_id,
        "gameDir": game_dir.to_string_lossy(),
        "javaArgs": java_args.join(" "),
        "icon": format!("data:image/png;base64,{}", base64(include_bytes!("../icons/128x128.png"))),
        "created": created,
        "lastUsed": now,
    });
    if !settings.java_path.trim().is_empty() {
        profile["javaDir"] = Value::String(settings.java_path.trim().to_string());
    }
    profiles.insert(PROFILE_KEY.into(), profile);

    let tmp = minecraft_dir.join("launcher_profiles.json.mv-tmp");
    std::fs::write(&tmp, serde_json::to_string_pretty(&root)?)?;
    std::fs::rename(&tmp, &file)?;
    Ok(())
}

#[derive(Serialize)]
pub struct Opened {
    pub mv: bool,
    pub skipped_mods: Vec<String>,
}

/// Prepares `version` and opens the official launcher with it selected.
/// Error codes for the UI: OFFICIAL_LAUNCHER_MISSING, OFFICIAL_LAUNCHER_OPEN.
pub async fn prepare_and_open(
    paths: &Paths,
    support: &Support,
    version: &str,
    settings: &Settings,
    report: Reporter,
) -> Result<Opened> {
    let found = find_launcher().ok_or_else(|| anyhow!("OFFICIAL_LAUNCHER_MISSING"))?;
    if launcher_running() {
        return Err(anyhow!("OFFICIAL_LAUNCHER_OPEN"));
    }
    report(Progress { stage: "version", done: 0, total: 1 });
    let mv = settings.mv_mode && support.performance.contains(version);
    let game_dir = paths.instance(version, mv);
    std::fs::create_dir_all(&game_dir)?;

    let (version_id, skipped_mods) = if mv {
        // The Fabric profile goes into the official versions folder; the official
        // launcher downloads Minecraft, the libraries and Java itself.
        let fabric = mods::fabric_profile(paths, version).await?;
        let src = paths.version_dir(&fabric.id).join(format!("{}.json", fabric.id));
        let dst_dir = found.minecraft_dir.join("versions").join(&fabric.id);
        std::fs::create_dir_all(&dst_dir)?;
        std::fs::copy(&src, dst_dir.join(format!("{}.json", fabric.id)))?;
        let skipped = launch::install_pack(version, &game_dir, settings, &report).await?;
        (fabric.id, skipped)
    } else {
        (version.to_string(), vec![])
    };

    write_profile(&found.minecraft_dir, &version_id, &game_dir, settings)?;
    report(Progress { stage: "official", done: 1, total: 1 });
    open(&found.launcher)?;
    Ok(Opened { mv, skipped_mods })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn base64_matches_known_values() {
        assert_eq!(base64(b""), "");
        assert_eq!(base64(b"f"), "Zg==");
        assert_eq!(base64(b"fo"), "Zm8=");
        assert_eq!(base64(b"foo"), "Zm9v");
        assert_eq!(base64(b"foobar"), "Zm9vYmFy");
    }

    #[test]
    fn iso_time_has_launcher_format() {
        let t = now_iso();
        assert_eq!(t.len(), 24, "{t}");
        assert!(t.ends_with(".000Z") && t.as_bytes()[10] == b'T', "{t}");
    }

    #[test]
    fn profile_is_added_and_selected_without_losing_others() {
        let dir = std::env::temp_dir().join(format!("mv-official-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let original = r#"{"profiles":{"abc":{"name":"Mine","type":"custom","lastVersionId":"1.20.1","lastUsed":"2026-01-01T00:00:00.000Z"}},"settings":{"locale":"it-it"},"version":3}"#;
        std::fs::write(dir.join("launcher_profiles.json"), original).unwrap();
        let settings = Settings::default();
        write_profile(&dir, "fabric-loader-0.20.1-1.21.11", Path::new("/games/mv"), &settings).unwrap();

        let v: Value = serde_json::from_str(&std::fs::read_to_string(dir.join("launcher_profiles.json")).unwrap()).unwrap();
        assert_eq!(v["profiles"]["abc"]["name"], "Mine", "other installations stay");
        assert_eq!(v["settings"]["locale"], "it-it", "launcher settings stay");
        let p = &v["profiles"][PROFILE_KEY];
        assert_eq!(p["lastVersionId"], "fabric-loader-0.20.1-1.21.11");
        assert_eq!(p["gameDir"], "/games/mv");
        assert!(p["javaArgs"].as_str().unwrap().contains("-Xmx"));
        assert!(p["icon"].as_str().unwrap().starts_with("data:image/png;base64,iVBOR"));
        assert!(p["lastUsed"].as_str().unwrap() > "2026-01-01", "MV is the most recent, so it is selected");
        assert_eq!(std::fs::read_to_string(dir.join("launcher_profiles.json.mv-backup")).unwrap(), original);

        // A second run keeps the first backup and the creation date.
        let created = p["created"].clone();
        write_profile(&dir, "1.21.11", Path::new("/games/mv2"), &settings).unwrap();
        let v: Value = serde_json::from_str(&std::fs::read_to_string(dir.join("launcher_profiles.json")).unwrap()).unwrap();
        assert_eq!(v["profiles"][PROFILE_KEY]["created"], created);
        assert_eq!(std::fs::read_to_string(dir.join("launcher_profiles.json.mv-backup")).unwrap(), original);
        std::fs::remove_dir_all(dir).ok();
    }

    /// End to end with real downloads (network required). Put a fake `minecraft-launcher`
    /// in PATH and point HOME at a test folder:
    /// `MV_TEST_VERSION=1.21.11 cargo test official_end_to_end -- --ignored --nocapture`
    #[tokio::test]
    #[ignore]
    async fn official_end_to_end() {
        let version = std::env::var("MV_TEST_VERSION").unwrap_or_else(|_| "1.21.11".into());
        let paths = Paths::new();
        let support = mods::fetch_support().await.unwrap();
        let report: Reporter = std::sync::Arc::new(|p: Progress| eprintln!("{} {}/{}", p.stage, p.done, p.total));
        let opened = prepare_and_open(&paths, &support, &version, &Settings::default(), report).await.unwrap();
        eprintln!("mv={} skipped={:?}", opened.mv, opened.skipped_mods);
    }
}
