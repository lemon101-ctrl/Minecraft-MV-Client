package io.github.mvclient;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything MV remembers. Saved as config/mvclient.json in the game folder, on this PC only. */
public final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mvclient.json");
	private static Config instance;

	/** Module id -> on/off. Missing ids use the module's default. */
	public Map<String, Boolean> enabled = new LinkedHashMap<>();
	/** HUD element id -> position and size. */
	public Map<String, HudPos> hud = new LinkedHashMap<>();

	public int accent = 0;              // index into Theme.ACCENTS
	public boolean hudBackground = true;
	public boolean hudShadow = true;

	public float zoomLevel = 4f;        // zoom factor while the key is held
	public boolean zoomSmooth = true;

	public int minimapSize = 96;        // pixels at GUI scale
	public int minimapZoom = 1;         // blocks per pixel: 1 or 2
	public boolean minimapCircle = false;
	public boolean minimapRotate = false;
	public boolean deathWaypoints = true;
	/** "world key|dimension" -> waypoints. */
	public Map<String, List<Waypoint>> waypoints = new LinkedHashMap<>();

	public String shaderPreset = "off";
	/** preset -> pack file name it downloaded */
	public Map<String, String> shaderFiles = new LinkedHashMap<>();

	/** True once MV has lowered the costly video settings in this game folder. */
	public boolean videoTuned = false;
	/** Weak PC mode: the video settings it replaced (null when off). */
	public Map<String, String> weakPcSaved = null;

	public int benchSeconds = 20;
	public boolean benchRotate = true;
	public List<BenchResult> benchmarks = new ArrayList<>();

	public Map<String, Profile> profiles = new LinkedHashMap<>();
	/** server address -> profile name */
	public Map<String, String> serverProfiles = new LinkedHashMap<>();

	public static final class HudPos {
		public float x, y;      // 0 = left/top edge, 0.5 = centred, 1 = right/bottom edge
		public float scale = 1f;
		public HudPos() {}
		public HudPos(float x, float y) { this.x = x; this.y = y; }
	}

	public static final class Waypoint {
		public String name;
		public int x, y, z;
		public int color;
		public boolean visible = true;
		public boolean death;
		public Waypoint() {}
		public Waypoint(String name, int x, int y, int z, int color) {
			this.name = name; this.x = x; this.y = y; this.z = z; this.color = color;
		}
	}

	public static final class BenchResult {
		public long time;
		public float avg, low1, low01, min, max;
		public String label;
		public float[] frameMs;
	}

	public static final class Profile {
		public Map<String, Boolean> enabled = new LinkedHashMap<>();
		public boolean shaders;
	}

	public static Config get() {
		if (instance == null) load();
		return instance;
	}

	public static void load() {
		Config c = null;
		if (Files.exists(FILE)) {
			try {
				c = GSON.fromJson(Files.readString(FILE), Config.class);
			} catch (Exception e) {
				MVClient.LOG.warn("MV Client: could not read {}, starting fresh", FILE, e);
			}
		}
		instance = c != null ? c : new Config();
		instance.fixNulls();
	}

	private void fixNulls() {
		if (enabled == null) enabled = new LinkedHashMap<>();
		if (hud == null) hud = new LinkedHashMap<>();
		if (waypoints == null) waypoints = new LinkedHashMap<>();
		if (benchmarks == null) benchmarks = new ArrayList<>();
		if (profiles == null) profiles = new LinkedHashMap<>();
		if (serverProfiles == null) serverProfiles = new LinkedHashMap<>();
		if (shaderPreset == null) shaderPreset = "off";
		if (shaderFiles == null) shaderFiles = new LinkedHashMap<>();
		minimapZoom = minimapZoom == 2 ? 2 : 1;
		minimapSize = Math.max(64, Math.min(160, minimapSize));
		zoomLevel = Math.max(1.5f, Math.min(50f, zoomLevel));
		benchSeconds = benchSeconds == 10 || benchSeconds == 30 || benchSeconds == 60 ? benchSeconds : 20;
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Path tmp = FILE.resolveSibling("mvclient.json.tmp");
			Files.writeString(tmp, GSON.toJson(get()));
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			MVClient.LOG.warn("MV Client: could not save settings", e);
		}
	}

	public boolean isOn(Module m) {
		return enabled.getOrDefault(m.id, m.defaultOn);
	}

	public void set(Module m, boolean on) {
		enabled.put(m.id, on);
	}
}
