package io.github.mvclient.feature;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mvclient.MVClient;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The performance mods installed by the MV launcher. They can't be unloaded while the game runs, so
 * switching one off is saved in config/mvclient-launcher.json and the launcher leaves it out next time.
 */
public final class PerfMods {
	private PerfMods() {}

	public record Mod(String modId, String slug, String name) {}

	public static final List<Mod> MODS = List.of(
		new Mod("sodium", "sodium", "Sodium"),
		new Mod("lithium", "lithium", "Lithium"),
		new Mod("ferritecore", "ferrite-core", "FerriteCore"),
		new Mod("entityculling", "entityculling", "EntityCulling"),
		new Mod("immediatelyfast", "immediatelyfast", "ImmediatelyFast"),
		new Mod("moreculling", "moreculling", "More Culling"),
		new Mod("badoptimizations", "badoptimizations", "BadOptimizations"),
		new Mod("c2me", "c2me-fabric", "C2ME"),
		new Mod("krypton", "krypton", "Krypton"),
		new Mod("clumps", "clumps", "Clumps"),
		new Mod("iris", "iris", "Iris Shaders"),
		new Mod("dynamic_fps", "dynamic-fps", "Dynamic FPS")
	);

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mvclient-launcher.json");
	private static Set<String> disabled;

	public static boolean loaded(Mod m) { return FabricLoader.getInstance().isModLoaded(m.modId()); }

	public static Set<String> disabled() {
		if (disabled == null) {
			disabled = new LinkedHashSet<>();
			try {
				if (Files.exists(FILE)) {
					JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
					for (var e : o.getAsJsonArray("disabled")) disabled.add(e.getAsString());
				}
			} catch (Exception e) {
				MVClient.LOG.warn("MV Client: could not read {}", FILE, e);
			}
		}
		return disabled;
	}

	public static boolean wanted(Mod m) { return !disabled().contains(m.slug()); }

	public static void setWanted(Mod m, boolean on) {
		Set<String> d = disabled();
		if (on) d.remove(m.slug()); else d.add(m.slug());
		// Iris needs Sodium: keep the pair consistent.
		if (m.slug().equals("sodium") && !on) d.add("iris");
		if (m.slug().equals("iris") && on) d.remove("sodium");
		JsonObject o = new JsonObject();
		JsonArray a = new JsonArray();
		d.forEach(a::add);
		o.add("disabled", a);
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, new Gson().toJson(o));
		} catch (Exception e) {
			MVClient.LOG.warn("MV Client: could not save {}", FILE, e);
		}
	}
}
