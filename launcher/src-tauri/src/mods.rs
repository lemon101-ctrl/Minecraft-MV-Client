//! The MV performance pack: Fabric Loader plus well-known open optimisation
//! mods, downloaded from their official sources (Fabric's servers and
//! Modrinth) at install time. MV Client does not repackage them.

use crate::mojang::VersionJson;
use crate::net::{self, Download};
use crate::paths::Paths;
use anyhow::{anyhow, Result};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::path::Path;

const FABRIC_META: &str = "https://meta.fabricmc.net/v2";
const MODRINTH: &str = "https://api.modrinth.com/v2";

/// A mod of the pack. `optional` mods can be switched off in Settings.
pub struct PackMod {
    pub slug: &'static str,
    pub optional: Option<&'static str>,
}

/// Core optimisations: always on in MV mode.
/// - sodium: modern rendering engine (biggest FPS gain)
/// - lithium: game logic / tick optimisations
/// - ferrite-core: lower memory use
/// - entityculling: skips rendering entities you cannot see
/// - immediatelyfast: faster HUD, text and entity rendering
/// - moreculling: skips block faces you cannot see
/// - badoptimizations: small CPU savings in vanilla code
/// - c2me-fabric: chunk loading on several cores
/// - krypton: faster networking stack
/// - clumps: merges XP orbs
/// - fabric-api: shared library several mods need
pub const PACK: &[PackMod] = &[
    PackMod { slug: "fabric-api", optional: None },
    PackMod { slug: "sodium", optional: None },
    PackMod { slug: "lithium", optional: None },
    PackMod { slug: "ferrite-core", optional: None },
    PackMod { slug: "entityculling", optional: None },
    PackMod { slug: "immediatelyfast", optional: None },
    PackMod { slug: "moreculling", optional: None },
    PackMod { slug: "badoptimizations", optional: None },
    PackMod { slug: "c2me-fabric", optional: None },
    PackMod { slug: "krypton", optional: None },
    PackMod { slug: "clumps", optional: None },
    PackMod { slug: "iris", optional: Some("shaders") },
    PackMod { slug: "dynamic-fps", optional: Some("dynamic_fps") },
];

// ------------------------------------------------------------------ fabric

#[derive(Deserialize)]
struct LoaderEntry {
    loader: LoaderInfo,
}

#[derive(Deserialize)]
struct LoaderInfo {
    version: String,
    stable: bool,
}

/// Returns the Fabric profile for `game` (merged later with vanilla).
pub async fn fabric_profile(paths: &Paths, game: &str) -> Result<VersionJson> {
    let loaders: Vec<LoaderEntry> = net::get_json(&format!("{FABRIC_META}/versions/loader/{game}")).await?;
    let loader = loaders
        .iter()
        .find(|l| l.loader.stable)
        .or_else(|| loaders.first())
        .ok_or_else(|| anyhow!("Fabric does not support Minecraft {game} yet"))?;
    let id = format!("fabric-loader-{}-{game}", loader.loader.version);
    let file = paths.version_dir(&id).join(format!("{id}.json"));
    if !file.exists() {
        let url = format!("{FABRIC_META}/versions/loader/{game}/{}/profile/json", loader.loader.version);
        net::download_all(vec![Download::new(url, &file)], |_, _| {}).await?;
    }
    Ok(serde_json::from_str(&tokio::fs::read_to_string(&file).await?)?)
}

// ---------------------------------------------------------------- modrinth

#[derive(Deserialize)]
struct Project {
    game_versions: Vec<String>,
}

/// Which Minecraft versions the MV experience supports, read from Modrinth.
#[derive(Serialize, Clone, Default)]
pub struct Support {
    /// versions with Sodium (performance)
    pub performance: HashSet<String>,
    /// versions with Iris (shaders)
    pub shaders: HashSet<String>,
}

pub async fn fetch_support() -> Result<Support> {
    let sodium_url = format!("{MODRINTH}/project/sodium");
    let iris_url = format!("{MODRINTH}/project/iris");
    let (s, i) = tokio::join!(net::get_json::<Project>(&sodium_url), net::get_json::<Project>(&iris_url));
    Ok(Support {
        performance: s?.game_versions.into_iter().collect(),
        shaders: i.map(|p| p.game_versions.into_iter().collect()).unwrap_or_default(),
    })
}

#[derive(Deserialize, Clone)]
struct MrVersion {
    project_id: String,
    version_type: String,
    files: Vec<MrFile>,
    #[serde(default)]
    dependencies: Vec<MrDependency>,
}

#[derive(Deserialize, Clone)]
struct MrFile {
    url: String,
    filename: String,
    primary: bool,
    size: u64,
    hashes: HashMap<String, String>,
}

#[derive(Deserialize, Clone)]
struct MrDependency {
    project_id: Option<String>,
    dependency_type: String,
}

async fn best_version(project: &str, game: &str) -> Result<Option<MrVersion>> {
    let url = format!(
        "{MODRINTH}/project/{project}/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%22{game}%22%5D"
    );
    let resp = net::client().get(&url).send().await?;
    if resp.status() == reqwest::StatusCode::NOT_FOUND {
        return Ok(None);
    }
    let list: Vec<MrVersion> = resp.error_for_status()?.json().await?;
    Ok(list
        .iter()
        .find(|v| v.version_type == "release")
        .or_else(|| list.first())
        .cloned())
}

/// Record of the jar files MV installed, so updates never touch mods the player added.
#[derive(Serialize, Deserialize, Default)]
struct Installed {
    files: Vec<String>,
}

pub struct ModPlan {
    pub downloads: Vec<Download>,
    pub keep: Vec<String>,
    pub skipped: Vec<String>,
}

/// Mods the player switched off from the in-game MV menu (Performance page).
/// The game writes `config/mvclient-launcher.json` in the instance folder: `{"disabled": ["dynamic-fps"]}`.
pub fn disabled_in_game(game_dir: &Path) -> HashSet<String> {
    #[derive(Deserialize)]
    struct File {
        #[serde(default)]
        disabled: Vec<String>,
    }
    std::fs::read_to_string(game_dir.join("config").join("mvclient-launcher.json"))
        .ok()
        .and_then(|s| serde_json::from_str::<File>(&s).ok())
        .map(|f| f.disabled.into_iter().filter(|s| s != "fabric-api").collect())
        .unwrap_or_default()
}

/// Works out which mod jars the instance needs for `game`, including required dependencies.
pub async fn plan(
    game: &str,
    mods_dir: &Path,
    enabled: &(dyn Fn(&str) -> bool + Send + Sync),
    disabled: &HashSet<String>,
) -> Result<ModPlan> {
    let mut queue: Vec<String> = PACK
        .iter()
        .filter(|m| m.optional.map(|key| enabled(key)).unwrap_or(true))
        .filter(|m| !disabled.contains(m.slug))
        .map(|m| m.slug.to_string())
        .collect();
    let mut seen_projects = HashSet::new();
    let mut plan = ModPlan { downloads: vec![], keep: vec![], skipped: vec![] };
    while let Some(project) = queue.pop() {
        let Some(v) = best_version(&project, game).await? else {
            plan.skipped.push(project);
            continue;
        };
        if !seen_projects.insert(v.project_id.clone()) {
            continue;
        }
        for d in &v.dependencies {
            if d.dependency_type == "required" {
                if let Some(id) = &d.project_id {
                    if !seen_projects.contains(id) {
                        queue.push(id.clone());
                    }
                }
            }
        }
        let Some(file) = v.files.iter().find(|f| f.primary).or_else(|| v.files.first()) else { continue };
        let name = crate::paths::sanitize(&file.filename);
        plan.downloads.push(
            Download::new(&file.url, mods_dir.join(&name))
                .sha1(file.hashes.get("sha1").cloned())
                .size(Some(file.size)),
        );
        plan.keep.push(name);
    }
    match mv_mod(game, mods_dir).await {
        Ok(Some(MvMod::Download(d, name))) => {
            plan.downloads.push(d);
            plan.keep.push(name);
        }
        Ok(Some(MvMod::Local(name))) => plan.keep.push(name),
        Ok(None) => {}
        Err(e) => {
            eprintln!("MV mod not available: {e:#}");
            // Offline or GitHub unreachable: keep the copy installed last time, if there is one.
            match installed_mv_mod(mods_dir, game) {
                Some(name) => plan.keep.push(name),
                None => plan.skipped.push("MV Client mod".into()),
            }
        }
    }
    Ok(plan)
}

// ------------------------------------------------------------------ MV mod

/// The in-game MV mod (HUD, menu, minimap...) is published with each release of this repository.
const MV_MOD_MANIFEST: &str =
    "https://github.com/lemon101-ctrl/Minecraft-MV-Client/releases/latest/download/mv-mod.json";

#[derive(Deserialize)]
struct MvModManifest {
    mods: Vec<MvModEntry>,
}

#[derive(Deserialize)]
struct MvModEntry {
    game: String,
    file: String,
    url: String,
    sha1: String,
    size: u64,
}

enum MvMod {
    Download(Download, String),
    Local(String),
}

/// Finds the MV mod build for `game`. `Ok(None)` means there is no MV mod for that version yet.
/// In development builds, `MV_MOD_JAR=/path/to/mod.jar` installs a local build instead.
async fn mv_mod(game: &str, mods_dir: &Path) -> Result<Option<MvMod>> {
    // Development builds only: installed releases always use the published mod.
    if let Some(local) = std::env::var("MV_MOD_JAR").ok().filter(|_| cfg!(debug_assertions)) {
        let src = Path::new(&local);
        let name = crate::paths::sanitize(&src.file_name().unwrap_or_default().to_string_lossy());
        std::fs::create_dir_all(mods_dir)?;
        std::fs::copy(src, mods_dir.join(&name))?;
        return Ok(Some(MvMod::Local(name)));
    }
    let manifest: MvModManifest = net::get_json(MV_MOD_MANIFEST).await?;
    let Some(entry) = manifest.mods.into_iter().find(|m| m.game == game) else { return Ok(None) };
    if !entry.url.starts_with("https://github.com/lemon101-ctrl/Minecraft-MV-Client/") {
        return Err(anyhow!("unexpected MV mod URL"));
    }
    let name = crate::paths::sanitize(&entry.file);
    let d = Download::new(&entry.url, mods_dir.join(&name)).sha1(Some(entry.sha1)).size(Some(entry.size));
    Ok(Some(MvMod::Download(d, name)))
}

/// The MV mod jar for `game` already in the mods folder, if any.
fn installed_mv_mod(mods_dir: &Path, game: &str) -> Option<String> {
    std::fs::read_dir(mods_dir)
        .ok()?
        .filter_map(|e| e.ok())
        .map(|e| e.file_name().to_string_lossy().into_owned())
        .filter(|n| n.starts_with("mv-client-mod-") && n.ends_with(".jar"))
        .find(|n| n.trim_end_matches(".jar").ends_with(game))
}

/// Removes jars MV installed earlier that are no longer part of the pack.
pub fn cleanup(mods_dir: &Path, keep: &[String]) -> Result<()> {
    let record = mods_dir.join(".mv-installed.json");
    let old: Installed = std::fs::read_to_string(&record)
        .ok()
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default();
    for f in old.files {
        if !keep.contains(&f) {
            let _ = std::fs::remove_file(mods_dir.join(&f));
        }
    }
    std::fs::create_dir_all(mods_dir)?;
    std::fs::write(record, serde_json::to_string_pretty(&Installed { files: keep.to_vec() })?)?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reads_mods_disabled_in_game() {
        let dir = std::env::temp_dir().join(format!("mv-disabled-{}", std::process::id()));
        std::fs::create_dir_all(dir.join("config")).unwrap();
        assert!(disabled_in_game(&dir).is_empty(), "no file: nothing disabled");
        std::fs::write(
            dir.join("config").join("mvclient-launcher.json"),
            r#"{"disabled":["dynamic-fps","fabric-api"]}"#,
        )
        .unwrap();
        let d = disabled_in_game(&dir);
        assert!(d.contains("dynamic-fps"));
        assert!(!d.contains("fabric-api"), "Fabric API is never switched off");
        std::fs::write(dir.join("config").join("mvclient-launcher.json"), "not json").unwrap();
        assert!(disabled_in_game(&dir).is_empty(), "broken file: nothing disabled");
        std::fs::remove_dir_all(dir).ok();
    }
}
