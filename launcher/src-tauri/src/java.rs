//! Java is installed automatically from Mojang's own Java runtimes, the same
//! ones the official launcher uses, so players never have to install Java.

use crate::net::{self, Download};
use crate::paths::Paths;
use anyhow::{anyhow, bail, Result};
use serde::Deserialize;
use std::collections::HashMap;
use std::path::PathBuf;

const RUNTIMES_URL: &str =
    "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";

type AllRuntimes = HashMap<String, HashMap<String, Vec<RuntimeEntry>>>;

#[derive(Deserialize)]
struct RuntimeEntry {
    manifest: ManifestRef,
}

#[derive(Deserialize)]
struct ManifestRef {
    sha1: String,
    url: String,
}

#[derive(Deserialize)]
struct RuntimeManifest {
    files: HashMap<String, RuntimeFile>,
}

#[derive(Deserialize)]
struct RuntimeFile {
    #[serde(rename = "type")]
    kind: String,
    #[serde(default)]
    executable: bool,
    #[serde(default)]
    downloads: Option<RuntimeDownloads>,
    #[serde(default)]
    target: Option<String>,
}

#[derive(Deserialize)]
struct RuntimeDownloads {
    raw: RawDownload,
}

#[derive(Deserialize)]
struct RawDownload {
    sha1: String,
    size: u64,
    url: String,
}

/// Mojang platform keys, best first. Apple Silicon and Windows on ARM fall
/// back to x64 runtimes (run through Rosetta / emulation) for old versions.
fn platforms() -> Vec<&'static str> {
    match (std::env::consts::OS, std::env::consts::ARCH) {
        ("windows", "x86_64") => vec!["windows-x64"],
        ("windows", "x86") => vec!["windows-x86"],
        ("windows", "aarch64") => vec!["windows-arm64", "windows-x64"],
        ("macos", "aarch64") => vec!["mac-os-arm64", "mac-os"],
        ("macos", _) => vec!["mac-os"],
        ("linux", "x86") => vec!["linux-i386"],
        ("linux", "x86_64") => vec!["linux"],
        _ => vec![],
    }
}

pub fn java_binary(dir: &std::path::Path) -> PathBuf {
    let mac = dir.join("jre.bundle/Contents/Home/bin/java");
    if mac.exists() {
        return mac;
    }
    if cfg!(windows) {
        dir.join("bin").join("javaw.exe")
    } else {
        dir.join("bin").join("java")
    }
}

/// Makes sure the Java runtime `component` is installed and returns the path to its `java` binary.
pub async fn ensure_runtime<F>(paths: &Paths, component: &str, progress: F) -> Result<PathBuf>
where
    F: Fn(usize, usize) + Send + Sync + 'static,
{
    let all: AllRuntimes = net::get_json(RUNTIMES_URL).await?;
    let mut chosen = None;
    for p in platforms() {
        if let Some(entry) = all.get(p).and_then(|m| m.get(component)).and_then(|v| v.first()) {
            chosen = Some((p, entry));
            break;
        }
    }
    let Some((platform, entry)) = chosen else {
        bail!(
            "Mojang does not provide Java '{component}' for this system ({} {}). Set a custom Java path in Settings.",
            std::env::consts::OS,
            std::env::consts::ARCH
        );
    };
    let dir = paths.runtimes().join(component).join(platform);
    let stamp = dir.join(".mv-manifest-sha1");
    let java = java_binary(&dir);
    if java.exists() && std::fs::read_to_string(&stamp).ok().as_deref() == Some(entry.manifest.sha1.as_str()) {
        progress(0, 0);
        return Ok(java);
    }

    let manifest: RuntimeManifest = net::get_json(&entry.manifest.url).await?;
    let mut downloads = vec![];
    let mut links = vec![];
    for (rel, f) in &manifest.files {
        let target = dir.join(rel);
        match f.kind.as_str() {
            "directory" => std::fs::create_dir_all(&target)?,
            "file" => {
                let d = f.downloads.as_ref().ok_or_else(|| anyhow!("runtime file without download: {rel}"))?;
                let mut dl = Download::new(&d.raw.url, &target).sha1(Some(d.raw.sha1.clone())).size(Some(d.raw.size));
                dl.executable = f.executable;
                downloads.push(dl);
            }
            "link" => {
                if let Some(t) = &f.target {
                    links.push((target, t.clone()));
                }
            }
            _ => {}
        }
    }
    net::download_all(downloads, progress).await?;
    #[cfg(unix)]
    for (link, target) in links {
        if !link.exists() {
            if let Some(parent) = link.parent() {
                std::fs::create_dir_all(parent)?;
            }
            let _ = std::os::unix::fs::symlink(target, &link);
        }
    }
    #[cfg(not(unix))]
    let _ = links;
    std::fs::write(&stamp, &entry.manifest.sha1)?;
    if !java.exists() {
        bail!("Java runtime installed but {} is missing", java.display());
    }
    Ok(java)
}
