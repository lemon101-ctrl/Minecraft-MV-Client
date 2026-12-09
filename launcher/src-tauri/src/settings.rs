use crate::paths::Paths;
use serde::{Deserialize, Serialize};

#[derive(Serialize, Deserialize, Clone, Debug)]
#[serde(default)]
pub struct Settings {
    /// UI language code ("auto" = follow the system)
    pub language: String,
    /// Maximum Java heap in MB
    pub memory_mb: u32,
    /// Custom Java executable (empty = automatic)
    pub java_path: String,
    /// Extra JVM arguments
    pub jvm_args: String,
    /// Last selected Minecraft version (empty = latest release)
    pub version: String,
    /// true = MV mode (Fabric + performance pack), false = vanilla
    pub mv_mode: bool,
    pub show_snapshots: bool,
    pub show_old: bool,
    /// Optional pack mods
    pub shaders: bool,
    pub dynamic_fps: bool,
    /// Hide the launcher while the game runs (saves memory on weak PCs)
    pub hide_on_launch: bool,
    /// "official": MV prepares everything and the official Minecraft Launcher signs in
    /// and starts the game. "direct": MV signs in and starts the game itself.
    pub launch_mode: String,
    /// The player has read the notice about the official launcher mode.
    pub official_notice_seen: bool,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            language: "auto".into(),
            memory_mb: recommended_memory_mb(),
            java_path: String::new(),
            jvm_args: String::new(),
            version: String::new(),
            mv_mode: true,
            show_snapshots: false,
            show_old: false,
            shaders: true,
            dynamic_fps: true,
            hide_on_launch: true,
            launch_mode: "official".into(),
            official_notice_seen: false,
        }
    }
}

impl Settings {
    pub fn load(paths: &Paths) -> Self {
        std::fs::read_to_string(paths.settings_file())
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default()
    }
    pub fn save(&self, paths: &Paths) -> anyhow::Result<()> {
        std::fs::create_dir_all(&paths.root)?;
        std::fs::write(paths.settings_file(), serde_json::to_string_pretty(self)?)?;
        Ok(())
    }
}

pub fn total_memory_mb() -> u64 {
    let mut sys = sysinfo::System::new();
    sys.refresh_memory();
    sys.total_memory() / 1024 / 1024
}

/// A safe default heap size: enough for the game, while leaving room for the
/// operating system on PCs with little RAM.
pub fn recommended_memory_mb() -> u32 {
    match total_memory_mb() {
        0..=4096 => 1536,
        4097..=8192 => 2560,
        8193..=16384 => 4096,
        _ => 6144,
    }
}
