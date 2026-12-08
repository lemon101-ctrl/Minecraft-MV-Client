//! Official Minecraft metadata: version list, version files, libraries,
//! assets and the rule system Mojang uses to pick OS-specific pieces.
//! The game itself is always downloaded from Mojang's own servers.

use crate::net::{self, Download};
use crate::paths::{maven_path, Paths};
use anyhow::{anyhow, Context, Result};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};

pub const MANIFEST_URL: &str = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
const LIBRARIES_URL: &str = "https://libraries.minecraft.net/";
const RESOURCES_URL: &str = "https://resources.download.minecraft.net/";

// ---------------------------------------------------------------- manifest

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct Manifest {
    pub latest: Latest,
    pub versions: Vec<ManifestVersion>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct Latest {
    pub release: String,
    pub snapshot: String,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct ManifestVersion {
    pub id: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub url: String,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub release_time: Option<String>,
}

pub async fn fetch_manifest() -> Result<Manifest> {
    net::get_json(MANIFEST_URL).await
}

// ------------------------------------------------------------ version json

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
#[serde(rename_all = "camelCase")]
pub struct VersionJson {
    pub id: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub inherits_from: Option<String>,
    #[serde(default)]
    pub main_class: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub arguments: Option<Arguments>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub minecraft_arguments: Option<String>,
    #[serde(default)]
    pub libraries: Vec<Library>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub asset_index: Option<AssetIndexRef>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub assets: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub downloads: Option<VersionDownloads>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub java_version: Option<JavaVersion>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub logging: Option<Logging>,
    #[serde(default, rename = "type", skip_serializing_if = "Option::is_none")]
    pub kind: Option<String>,
}

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
pub struct Arguments {
    #[serde(default)]
    pub game: Vec<Arg>,
    #[serde(default)]
    pub jvm: Vec<Arg>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
#[serde(untagged)]
pub enum Arg {
    Plain(String),
    Ruled { rules: Vec<Rule>, value: ArgValue },
}

#[derive(Deserialize, Serialize, Clone, Debug)]
#[serde(untagged)]
pub enum ArgValue {
    One(String),
    Many(Vec<String>),
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct Rule {
    pub action: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub os: Option<OsRule>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub features: Option<HashMap<String, bool>>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct OsRule {
    #[serde(default)]
    pub name: Option<String>,
    #[serde(default)]
    pub arch: Option<String>,
}

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
pub struct Library {
    pub name: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub downloads: Option<LibDownloads>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub url: Option<String>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub rules: Vec<Rule>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub natives: Option<HashMap<String, String>>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub extract: Option<Extract>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub sha1: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub size: Option<u64>,
}

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
pub struct LibDownloads {
    #[serde(default)]
    pub artifact: Option<Artifact>,
    #[serde(default)]
    pub classifiers: Option<HashMap<String, Artifact>>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct Artifact {
    #[serde(default)]
    pub path: Option<String>,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    pub url: String,
}

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
pub struct Extract {
    #[serde(default)]
    pub exclude: Vec<String>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct AssetIndexRef {
    pub id: String,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    pub url: String,
}

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
pub struct VersionDownloads {
    #[serde(default)]
    pub client: Option<Artifact>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct JavaVersion {
    pub component: String,
    pub major_version: u32,
}

#[derive(Deserialize, Serialize, Clone, Debug, Default)]
pub struct Logging {
    #[serde(default)]
    pub client: Option<LoggingClient>,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct LoggingClient {
    pub argument: String,
    pub file: LoggingFile,
}

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct LoggingFile {
    pub id: String,
    #[serde(default)]
    pub sha1: Option<String>,
    #[serde(default)]
    pub size: Option<u64>,
    pub url: String,
}

/// Downloads (or reuses) the vanilla version JSON for `id`.
pub async fn vanilla_version(paths: &Paths, manifest: &Manifest, id: &str) -> Result<VersionJson> {
    let entry = manifest
        .versions
        .iter()
        .find(|v| v.id == id)
        .ok_or_else(|| anyhow!("unknown Minecraft version {id}"))?;
    let file = paths.version_dir(id).join(format!("{id}.json"));
    net::download_all(
        vec![Download::new(&entry.url, &file).sha1(entry.sha1.clone())],
        |_, _| {},
    )
    .await?;
    let text = tokio::fs::read_to_string(&file).await?;
    Ok(serde_json::from_str(&text).with_context(|| format!("parse {}", file.display()))?)
}

fn library_key(name: &str) -> String {
    let p: Vec<&str> = name.split(':').collect();
    match p.len() {
        0..=2 => name.to_string(),
        3 => format!("{}:{}", p[0], p[1]),
        _ => format!("{}:{}:{}", p[0], p[1], p[3]),
    }
}

/// Merges a child profile (e.g. Fabric) on top of the vanilla version it inherits from.
pub fn merge(child: VersionJson, parent: VersionJson) -> VersionJson {
    let mut out = parent;
    let child_keys: HashSet<String> = child.libraries.iter().map(|l| library_key(&l.name)).collect();
    let mut libs = child.libraries;
    libs.extend(out.libraries.into_iter().filter(|l| !child_keys.contains(&library_key(&l.name))));
    out.libraries = libs;
    out.id = child.id;
    if !child.main_class.is_empty() {
        out.main_class = child.main_class;
    }
    if let Some(ca) = child.arguments {
        let mut pa = out.arguments.unwrap_or_default();
        pa.game.extend(ca.game);
        pa.jvm.extend(ca.jvm);
        out.arguments = Some(pa);
    }
    if child.minecraft_arguments.is_some() {
        out.minecraft_arguments = child.minecraft_arguments;
    }
    out.inherits_from = None;
    out
}

// ------------------------------------------------------------------ rules

pub fn os_name() -> &'static str {
    match std::env::consts::OS {
        "windows" => "windows",
        "macos" => "osx",
        _ => "linux",
    }
}

fn arch_matches(arch: &str) -> bool {
    let cur = std::env::consts::ARCH;
    match arch {
        "x86" => cur == "x86",
        "x86_64" | "amd64" => cur == "x86_64",
        "arm64" | "aarch64" => cur == "aarch64",
        other => other == cur,
    }
}

pub type Features = HashMap<&'static str, bool>;

fn rule_matches(rule: &Rule, features: &Features) -> bool {
    if let Some(os) = &rule.os {
        if let Some(name) = &os.name {
            if name != os_name() {
                return false;
            }
        }
        if let Some(arch) = &os.arch {
            if !arch_matches(arch) {
                return false;
            }
        }
    }
    if let Some(f) = &rule.features {
        for (k, v) in f {
            if features.get(k.as_str()).copied().unwrap_or(false) != *v {
                return false;
            }
        }
    }
    true
}

pub fn rules_allow(rules: &[Rule], features: &Features) -> bool {
    if rules.is_empty() {
        return true;
    }
    let mut allowed = false;
    for r in rules {
        if rule_matches(r, features) {
            allowed = r.action == "allow";
        }
    }
    allowed
}

// -------------------------------------------------------------- libraries

pub struct NativeJar {
    pub path: PathBuf,
    pub exclude: Vec<String>,
}

pub struct ResolvedLibraries {
    pub downloads: Vec<Download>,
    pub classpath: Vec<PathBuf>,
    pub natives: Vec<NativeJar>,
}

pub fn resolve_libraries(paths: &Paths, v: &VersionJson) -> ResolvedLibraries {
    let lib_dir = paths.libraries();
    let no_features = Features::new();
    let mut out = ResolvedLibraries { downloads: vec![], classpath: vec![], natives: vec![] };
    let mut seen = HashSet::new();
    for lib in &v.libraries {
        if !rules_allow(&lib.rules, &no_features) {
            continue;
        }
        // Legacy natives (pre-1.19): a classifier jar that must be extracted.
        if let Some(natives) = &lib.natives {
            if let Some(classifier) = natives.get(os_name()) {
                let bits = if cfg!(target_pointer_width = "64") { "64" } else { "32" };
                let classifier = classifier.replace("${arch}", bits);
                if let Some(art) = lib
                    .downloads
                    .as_ref()
                    .and_then(|d| d.classifiers.as_ref())
                    .and_then(|c| c.get(&classifier))
                {
                    let rel = art.path.clone().or_else(|| maven_path(&format!("{}:{}", lib.name, classifier)));
                    if let Some(rel) = rel {
                        let p = lib_dir.join(rel);
                        out.downloads.push(Download::new(&art.url, &p).sha1(art.sha1.clone()).size(art.size));
                        out.natives.push(NativeJar {
                            path: p,
                            exclude: lib.extract.as_ref().map(|e| e.exclude.clone()).unwrap_or_default(),
                        });
                    }
                }
            }
        }
        let (url, rel, sha1, size) = if let Some(art) = lib.downloads.as_ref().and_then(|d| d.artifact.as_ref()) {
            let rel = match art.path.clone().or_else(|| maven_path(&lib.name)) {
                Some(r) => r,
                None => continue,
            };
            (art.url.clone(), rel, art.sha1.clone(), art.size)
        } else if lib.natives.is_some() {
            continue;
        } else {
            let rel = match maven_path(&lib.name) {
                Some(r) => r,
                None => continue,
            };
            let base = lib.url.clone().unwrap_or_else(|| LIBRARIES_URL.to_string());
            let base = if base.ends_with('/') { base } else { format!("{base}/") };
            (format!("{base}{rel}"), rel, lib.sha1.clone(), lib.size)
        };
        let p = lib_dir.join(&rel);
        if !seen.insert(p.clone()) {
            continue;
        }
        if !url.is_empty() {
            out.downloads.push(Download::new(url, &p).sha1(sha1).size(size));
        }
        out.classpath.push(p);
    }
    out
}

/// Extracts legacy native libraries (.dll/.so/.dylib) for old versions.
pub fn extract_natives(natives: &[NativeJar], dest: &Path) -> Result<()> {
    if natives.is_empty() {
        return Ok(());
    }
    std::fs::create_dir_all(dest)?;
    for n in natives {
        let file = std::fs::File::open(&n.path).with_context(|| format!("open {}", n.path.display()))?;
        let mut zip = zip::ZipArchive::new(file)?;
        for i in 0..zip.len() {
            let mut entry = zip.by_index(i)?;
            let name = entry.name().to_string();
            if entry.is_dir() || n.exclude.iter().any(|ex| name.starts_with(ex.as_str())) {
                continue;
            }
            let Some(rel) = entry.enclosed_name() else { continue };
            let out = dest.join(rel);
            if out.exists() {
                continue;
            }
            if let Some(parent) = out.parent() {
                std::fs::create_dir_all(parent)?;
            }
            let mut f = std::fs::File::create(&out)?;
            std::io::copy(&mut entry, &mut f)?;
        }
    }
    Ok(())
}

// ----------------------------------------------------------------- assets

#[derive(Deserialize, Debug)]
pub struct AssetIndex {
    pub objects: HashMap<String, AssetObject>,
    #[serde(default, rename = "virtual")]
    pub is_virtual: bool,
    #[serde(default)]
    pub map_to_resources: bool,
}

#[derive(Deserialize, Debug)]
pub struct AssetObject {
    pub hash: String,
    pub size: u64,
}

pub struct ResolvedAssets {
    pub index_id: String,
    pub index: AssetIndex,
    pub downloads: Vec<Download>,
}

pub async fn resolve_assets(paths: &Paths, v: &VersionJson) -> Result<ResolvedAssets> {
    let r = v.asset_index.as_ref().ok_or_else(|| anyhow!("version has no asset index"))?;
    let index_file = paths.assets().join("indexes").join(format!("{}.json", r.id));
    net::download_all(
        vec![Download::new(&r.url, &index_file).sha1(r.sha1.clone()).size(r.size)],
        |_, _| {},
    )
    .await?;
    let index: AssetIndex = serde_json::from_str(&tokio::fs::read_to_string(&index_file).await?)?;
    let objects = paths.assets().join("objects");
    let mut seen = HashSet::new();
    let downloads = index
        .objects
        .values()
        .filter(|o| seen.insert(o.hash.clone()))
        .map(|o| {
            let sub = &o.hash[..2];
            Download::new(format!("{RESOURCES_URL}{sub}/{}", o.hash), objects.join(sub).join(&o.hash))
                .sha1(Some(o.hash.clone()))
                .size(Some(o.size))
        })
        .collect();
    Ok(ResolvedAssets { index_id: r.id.clone(), index, downloads })
}

/// Very old versions read assets by name instead of by hash.
pub fn materialize_legacy_assets(paths: &Paths, a: &ResolvedAssets, game_dir: &Path) -> Result<Option<PathBuf>> {
    if !a.index.is_virtual && !a.index.map_to_resources {
        return Ok(None);
    }
    let target = if a.index.map_to_resources {
        game_dir.join("resources")
    } else {
        paths.assets().join("virtual").join(&a.index_id)
    };
    let objects = paths.assets().join("objects");
    for (name, o) in &a.index.objects {
        let dest = target.join(name);
        if dest.exists() {
            continue;
        }
        if let Some(parent) = dest.parent() {
            std::fs::create_dir_all(parent)?;
        }
        std::fs::copy(objects.join(&o.hash[..2]).join(&o.hash), &dest)?;
    }
    Ok(Some(target))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rules_follow_last_match() {
        let f = Features::new();
        let current = os_name().to_string();
        let allow_all_but_current = vec![
            Rule { action: "allow".into(), os: None, features: None },
            Rule { action: "disallow".into(), os: Some(OsRule { name: Some(current.clone()), arch: None }), features: None },
        ];
        assert!(!rules_allow(&allow_all_but_current, &f));
        let only_current = vec![Rule { action: "allow".into(), os: Some(OsRule { name: Some(current), arch: None }), features: None }];
        assert!(rules_allow(&only_current, &f));
        assert!(rules_allow(&[], &f));
    }

    #[test]
    fn feature_rules() {
        let mut features = HashMap::new();
        let mut req = HashMap::new();
        req.insert("is_demo_user".to_string(), true);
        let rules = vec![Rule { action: "allow".into(), os: None, features: Some(req) }];
        assert!(!rules_allow(&rules, &features));
        features.insert("is_demo_user", true);
        assert!(rules_allow(&rules, &features));
    }

    #[test]
    fn merge_prefers_child_libraries() {
        let parent = VersionJson {
            id: "1.0".into(),
            main_class: "Main".into(),
            libraries: vec![
                Library { name: "org.ow2.asm:asm:9.0".into(), ..Default::default() },
                Library { name: "com.example:keep:1".into(), ..Default::default() },
            ],
            ..Default::default()
        };
        let child = VersionJson {
            id: "fabric".into(),
            main_class: "Knot".into(),
            libraries: vec![Library { name: "org.ow2.asm:asm:9.7".into(), ..Default::default() }],
            ..Default::default()
        };
        let m = merge(child, parent);
        assert_eq!(m.id, "fabric");
        assert_eq!(m.main_class, "Knot");
        let names: Vec<_> = m.libraries.iter().map(|l| l.name.as_str()).collect();
        assert_eq!(names, vec!["org.ow2.asm:asm:9.7", "com.example:keep:1"]);
    }
}
