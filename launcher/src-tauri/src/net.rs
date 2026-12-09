//! Parallel, verified downloads. Every file with a known SHA-1 is checked
//! after download so a broken or tampered file is never used.

use anyhow::{anyhow, bail, Context, Result};
use futures::{stream, StreamExt};
use sha1::{Digest, Sha1};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicUsize, Ordering};
use std::sync::{Arc, OnceLock};
use std::time::Duration;

const PARALLEL: usize = 16;

pub fn client() -> &'static reqwest::Client {
    static CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
    CLIENT.get_or_init(|| {
        reqwest::Client::builder()
            .user_agent(concat!("MVClient-Launcher/", env!("CARGO_PKG_VERSION")))
            .connect_timeout(Duration::from_secs(15))
            .timeout(Duration::from_secs(300))
            .build()
            .expect("http client")
    })
}

pub async fn get_json<T: serde::de::DeserializeOwned>(url: &str) -> Result<T> {
    let resp = client().get(url).send().await.with_context(|| format!("GET {url}"))?;
    if !resp.status().is_success() {
        bail!("GET {url} -> HTTP {}", resp.status());
    }
    Ok(resp.json::<T>().await.with_context(|| format!("JSON from {url}"))?)
}

#[derive(Clone, Debug)]
pub struct Download {
    pub url: String,
    pub path: PathBuf,
    pub sha1: Option<String>,
    pub size: Option<u64>,
    pub executable: bool,
}

impl Download {
    pub fn new(url: impl Into<String>, path: impl Into<PathBuf>) -> Self {
        Self { url: url.into(), path: path.into(), sha1: None, size: None, executable: false }
    }
    pub fn sha1(mut self, sha1: Option<String>) -> Self {
        self.sha1 = sha1;
        self
    }
    pub fn size(mut self, size: Option<u64>) -> Self {
        self.size = size;
        self
    }
}

pub fn sha1_file(path: &Path) -> Result<String> {
    let mut f = std::fs::File::open(path)?;
    let mut h = Sha1::new();
    std::io::copy(&mut f, &mut h)?;
    Ok(hex::encode(h.finalize()))
}

/// A file is considered present when it exists and its size matches. Hashing
/// thousands of asset files on every start would make launches slow on weak
/// disks, so hashes are checked right after each download instead.
fn is_present(d: &Download) -> bool {
    match std::fs::metadata(&d.path) {
        Ok(m) if m.is_file() => match d.size {
            Some(size) => m.len() == size,
            None => match &d.sha1 {
                Some(expected) => sha1_file(&d.path).map(|h| h.eq_ignore_ascii_case(expected)).unwrap_or(false),
                None => true,
            },
        },
        _ => false,
    }
}

async fn fetch_one(d: &Download) -> Result<()> {
    if let Some(parent) = d.path.parent() {
        tokio::fs::create_dir_all(parent).await?;
    }
    let tmp = d.path.with_extension("mvpart");
    let mut last_err = anyhow!("no attempt");
    for attempt in 0..3 {
        if attempt > 0 {
            tokio::time::sleep(Duration::from_millis(500 * attempt)).await;
        }
        match try_fetch(d, &tmp).await {
            Ok(()) => {
                tokio::fs::rename(&tmp, &d.path).await?;
                #[cfg(unix)]
                if d.executable {
                    use std::os::unix::fs::PermissionsExt;
                    std::fs::set_permissions(&d.path, std::fs::Permissions::from_mode(0o755))?;
                }
                return Ok(());
            }
            Err(e) => last_err = e,
        }
    }
    let _ = tokio::fs::remove_file(&tmp).await;
    Err(last_err.context(format!("download {}", d.url)))
}

async fn try_fetch(d: &Download, tmp: &Path) -> Result<()> {
    use tokio::io::AsyncWriteExt;
    let resp = client().get(&d.url).send().await?;
    if !resp.status().is_success() {
        bail!("HTTP {}", resp.status());
    }
    let mut file = tokio::fs::File::create(tmp).await?;
    let mut hasher = Sha1::new();
    let mut stream = resp.bytes_stream();
    while let Some(chunk) = stream.next().await {
        let chunk = chunk?;
        hasher.update(&chunk);
        file.write_all(&chunk).await?;
    }
    file.flush().await?;
    drop(file);
    if let Some(expected) = &d.sha1 {
        let got = hex::encode(hasher.finalize());
        if !got.eq_ignore_ascii_case(expected) {
            bail!("checksum mismatch (expected {expected}, got {got})");
        }
    }
    Ok(())
}

/// Downloads every missing file, `PARALLEL` at a time. `progress(done, total)`
/// is called as files complete.
pub async fn download_all<F>(downloads: Vec<Download>, progress: F) -> Result<()>
where
    F: Fn(usize, usize) + Send + Sync + 'static,
{
    let missing: Vec<Download> = tokio::task::spawn_blocking(move || {
        downloads.into_iter().filter(|d| !is_present(d)).collect()
    })
    .await?;
    let total = missing.len();
    progress(0, total);
    if total == 0 {
        return Ok(());
    }
    let done = Arc::new(AtomicUsize::new(0));
    let progress = Arc::new(progress);
    let results: Vec<Result<()>> = stream::iter(missing)
        .map(|d| {
            let done = done.clone();
            let progress = progress.clone();
            async move {
                let r = fetch_one(&d).await;
                let n = done.fetch_add(1, Ordering::SeqCst) + 1;
                progress(n, total);
                r
            }
        })
        .buffer_unordered(PARALLEL)
        .collect()
        .await;
    for r in results {
        r?;
    }
    Ok(())
}
