//! Prepares and starts the game: downloads what is missing, installs the MV
//! performance pack when available and builds the Java command line.

use crate::auth::Account;
use crate::mods::{self, Support};
use crate::mojang::{self, Arg, ArgValue, Features, Manifest, VersionJson};
use crate::net::{self, Download};
use crate::paths::Paths;
use crate::settings::Settings;
use crate::java;
use anyhow::{anyhow, Result};
use serde::Serialize;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::Arc;

#[derive(Serialize, Clone, Debug)]
pub struct Progress {
    pub stage: &'static str,
    pub done: usize,
    pub total: usize,
}

pub type Reporter = Arc<dyn Fn(Progress) + Send + Sync>;

fn stage(report: &Reporter, stage: &'static str) -> impl Fn(usize, usize) + Send + Sync + 'static {
    let r = report.clone();
    move |done, total| r(Progress { stage, done, total })
}

pub struct Prepared {
    pub java: PathBuf,
    pub args: Vec<String>,
    pub game_dir: PathBuf,
    pub mv: bool,
    pub skipped_mods: Vec<String>,
}

/// Performance-oriented JVM flags for the client (G1 tuned for short pauses,
/// which means fewer stutters on any PC).
pub fn tuned_jvm_flags(memory_mb: u32) -> Vec<String> {
    let mut f = vec![
        format!("-Xmx{memory_mb}M"),
        format!("-Xms{}M", memory_mb.min(1024)),
        "-XX:+UnlockExperimentalVMOptions".into(),
        "-XX:+UseG1GC".into(),
        "-XX:G1NewSizePercent=20".into(),
        "-XX:G1ReservePercent=20".into(),
        "-XX:MaxGCPauseMillis=50".into(),
        "-XX:G1HeapRegionSize=16M".into(),
        "-XX:+ParallelRefProcEnabled".into(),
        "-XX:+DisableExplicitGC".into(),
    ];
    if memory_mb <= 2048 {
        // Tight on memory: return unused heap to the system sooner.
        f.push("-XX:MinHeapFreeRatio=10".into());
        f.push("-XX:MaxHeapFreeRatio=30".into());
    }
    f
}

fn substitute(s: &str, vars: &HashMap<&'static str, String>) -> String {
    let mut out = s.to_string();
    for (k, v) in vars {
        let key = format!("${{{k}}}");
        if out.contains(&key) {
            out = out.replace(&key, v);
        }
    }
    out
}

fn resolve_args(args: &[Arg], features: &Features, vars: &HashMap<&'static str, String>) -> Vec<String> {
    let mut out = vec![];
    for a in args {
        match a {
            Arg::Plain(s) => out.push(substitute(s, vars)),
            Arg::Ruled { rules, value } => {
                if mojang::rules_allow(rules, features) {
                    match value {
                        ArgValue::One(s) => out.push(substitute(s, vars)),
                        ArgValue::Many(v) => out.extend(v.iter().map(|s| substitute(s, vars))),
                    }
                }
            }
        }
    }
    out
}

/// Installs the MV pack (performance mods, MV mod) in `game_dir/mods`.
/// Returns the mods that are not available for this version yet.
pub async fn install_pack(version: &str, game_dir: &Path, settings: &Settings, report: &Reporter) -> Result<Vec<String>> {
    report(Progress { stage: "mods", done: 0, total: 1 });
    let mods_dir = game_dir.join("mods");
    let s = settings.clone();
    let enabled = move |key: &str| match key {
        "shaders" => s.shaders,
        "dynamic_fps" => s.dynamic_fps,
        _ => true,
    };
    let disabled = mods::disabled_in_game(game_dir);
    let plan = mods::plan(version, &mods_dir, &enabled, &disabled).await?;
    net::download_all(plan.downloads, stage(report, "mods")).await?;
    mods::cleanup(&mods_dir, &plan.keep)?;
    Ok(plan.skipped)
}

#[allow(clippy::too_many_arguments)]
pub async fn prepare(
    paths: &Paths,
    manifest: &Manifest,
    support: &Support,
    version: &str,
    settings: &Settings,
    account: &Account,
    access_token: &str,
    report: Reporter,
) -> Result<Prepared> {
    report(Progress { stage: "version", done: 0, total: 1 });
    let vanilla = mojang::vanilla_version(paths, manifest, version).await?;
    let mv = settings.mv_mode && support.performance.contains(version);
    let v: VersionJson = if mv {
        mojang::merge(mods::fabric_profile(paths, version).await?, vanilla.clone())
    } else {
        vanilla.clone()
    };
    let game_dir = paths.instance(version, mv);
    std::fs::create_dir_all(&game_dir)?;

    // Libraries, client jar and logging configuration.
    let libs = mojang::resolve_libraries(paths, &v);
    let mut downloads = libs.downloads;
    let mut classpath = libs.classpath;
    let client = vanilla
        .downloads
        .as_ref()
        .and_then(|d| d.client.as_ref())
        .ok_or_else(|| anyhow!("{version} has no client download"))?;
    let client_jar = paths.version_dir(version).join(format!("{version}.jar"));
    downloads.push(Download::new(&client.url, &client_jar).sha1(client.sha1.clone()).size(client.size));
    classpath.push(client_jar);
    let logging = vanilla.logging.as_ref().and_then(|l| l.client.as_ref()).map(|l| {
        let path = paths.assets().join("log_configs").join(&l.file.id);
        downloads.push(Download::new(&l.file.url, &path).sha1(l.file.sha1.clone()).size(l.file.size));
        (l.argument.clone(), path)
    });
    net::download_all(downloads, stage(&report, "libraries")).await?;

    // Assets (sounds, languages, textures).
    let assets = mojang::resolve_assets(paths, &vanilla).await?;
    net::download_all(assets.downloads.clone(), stage(&report, "assets")).await?;
    let legacy_assets = mojang::materialize_legacy_assets(paths, &assets, &game_dir)?;

    // MV performance pack.
    let skipped_mods = if mv { install_pack(version, &game_dir, settings, &report).await? } else { vec![] };

    // Java.
    let java = if !settings.java_path.trim().is_empty() {
        PathBuf::from(settings.java_path.trim())
    } else {
        let component = vanilla
            .java_version
            .as_ref()
            .map(|j| j.component.clone())
            .unwrap_or_else(|| "jre-legacy".into());
        java::ensure_runtime(paths, &component, stage(&report, "java")).await?
    };

    // Natives for old versions.
    let natives_dir = paths.natives(&v.id);
    let nat = libs.natives;
    let nd = natives_dir.clone();
    tokio::task::spawn_blocking(move || mojang::extract_natives(&nat, &nd)).await??;
    std::fs::create_dir_all(&natives_dir)?;

    // Command line.
    let sep = if cfg!(windows) { ";" } else { ":" };
    let cp = classpath.iter().map(|p| p.to_string_lossy().to_string()).collect::<Vec<_>>().join(sep);
    let assets_root = paths.assets();
    let game_assets = legacy_assets.clone().unwrap_or_else(|| assets_root.clone());
    let mut vars: HashMap<&'static str, String> = HashMap::new();
    vars.insert("auth_player_name", account.name.clone());
    vars.insert("auth_uuid", account.uuid.clone());
    vars.insert("auth_access_token", access_token.to_string());
    vars.insert("auth_session", format!("token:{access_token}:{}", account.uuid));
    vars.insert("auth_xuid", "0".into());
    vars.insert("clientid", String::new());
    vars.insert("user_type", "msa".into());
    vars.insert("user_properties", "{}".into());
    vars.insert("version_name", version.to_string());
    vars.insert("version_type", "MV Client".into());
    vars.insert("game_directory", game_dir.to_string_lossy().to_string());
    vars.insert("assets_root", assets_root.to_string_lossy().to_string());
    vars.insert("game_assets", game_assets.to_string_lossy().to_string());
    vars.insert("assets_index_name", assets.index_id.clone());
    vars.insert("natives_directory", natives_dir.to_string_lossy().to_string());
    vars.insert("library_directory", paths.libraries().to_string_lossy().to_string());
    vars.insert("classpath_separator", sep.to_string());
    vars.insert("classpath", cp.clone());
    vars.insert("launcher_name", "mv-client".into());
    vars.insert("launcher_version", env!("CARGO_PKG_VERSION").into());

    let features = Features::new();
    let mut args = tuned_jvm_flags(settings.memory_mb);
    match v.arguments.as_ref().filter(|a| !a.jvm.is_empty()) {
        Some(a) => args.extend(resolve_args(&a.jvm, &features, &vars)),
        None => {
            args.push(format!("-Djava.library.path={}", natives_dir.to_string_lossy()));
            args.push("-Dminecraft.launcher.brand=mv-client".into());
            args.push("-cp".into());
            args.push(cp);
        }
    }
    if let Some((argument, path)) = logging {
        args.push(argument.replace("${path}", &path.to_string_lossy()));
    }
    args.extend(settings.jvm_args.split_whitespace().map(String::from));
    args.push(v.main_class.clone());
    match (&v.arguments, &v.minecraft_arguments) {
        (_, Some(legacy)) => args.extend(legacy.split_whitespace().map(|s| substitute(s, &vars))),
        (Some(a), None) => args.extend(resolve_args(&a.game, &features, &vars)),
        (None, None) => {}
    }

    Ok(Prepared { java, args, game_dir, mv, skipped_mods })
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Downloads a real version end to end (network required):
    /// `MV_TEST_VERSION=26.4 MV_CLIENT_HOME=/tmp/mv cargo test -- --ignored --nocapture`
    #[tokio::test]
    #[ignore]
    async fn prepare_real_version() {
        let version = std::env::var("MV_TEST_VERSION").unwrap_or_else(|_| "1.8.9".into());
        let paths = Paths::new();
        let manifest = mojang::fetch_manifest().await.unwrap();
        let support = mods::fetch_support().await.unwrap();
        let settings = Settings::default();
        let account = Account { uuid: "00000000000000000000000000000000".into(), name: "MVTest".into() };
        let report: Reporter = Arc::new(|p: Progress| {
            if p.done == p.total {
                eprintln!("{:>10} {}/{}", p.stage, p.done, p.total)
            }
        });
        let prepared = prepare(&paths, &manifest, &support, &version, &settings, &account, "0", report)
            .await
            .unwrap();
        assert!(prepared.java.exists(), "java missing");
        let out = std::process::Command::new(&prepared.java).arg("-version").output().unwrap();
        eprintln!("{}", String::from_utf8_lossy(&out.stderr));
        eprintln!("mv={} skipped={:?}", prepared.mv, prepared.skipped_mods);
        std::fs::write(
            paths.root.join(format!("cmd-{version}.txt")),
            format!("{}\n{}", prepared.java.display(), prepared.args.join("\n")),
        )
        .unwrap();
    }
}
