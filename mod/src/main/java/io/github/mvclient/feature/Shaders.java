package io.github.mvclient.feature;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.mvclient.Config;
import io.github.mvclient.MVClient;
import io.github.mvclient.T;
import net.minecraft.client.Minecraft;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;

/**
 * One-click shader presets. Packs are downloaded from Modrinth only when the player picks one,
 * checked with SHA-1, saved in the normal shaderpacks folder and applied through Iris.
 */
public final class Shaders {
	private Shaders() {}

	public enum Preset {
		OFF(null, "", 0),
		LIGHT("makeup-ultra-fast-shaders", "MakeUp - Ultra Fast", 1),
		BALANCED("complementary-reimagined", "Complementary Reimagined", 2),
		ULTRA("complementary-unbound", "Complementary Unbound", 3);

		public final String slug, packName;
		public final int cost;
		Preset(String slug, String packName, int cost) { this.slug = slug; this.packName = packName; this.cost = cost; }
		public String key() { return name().toLowerCase(); }
	}

	private static volatile Preset busy;
	private static volatile float progress;
	private static volatile String error;

	public static boolean available() { return IrisBridge.present(); }
	public static Preset busy() { return busy; }
	public static float progress() { return progress; }
	public static String error() { return error; }

	/** The MV preset in use: OFF when no shaders are drawn, null when Iris uses the player's own pack. */
	public static Preset current() {
		if (!enabled()) return Preset.OFF;
		String pack = IrisBridge.currentPack();
		for (Preset p : Preset.values()) {
			if (p != Preset.OFF && pack.equals(Config.get().shaderFiles.get(p.key()))) return p;
		}
		return null;
	}

	/** File name of the pack Iris uses now, or "" when none. */
	public static String packName() { return available() ? IrisBridge.currentPack() : ""; }

	/** Short text for benchmark results, e.g. "Balanced". */
	public static String label() {
		Preset p = current();
		return p == null ? T.t("shader.custom") : T.t("shader." + p.key());
	}

	/** True when Iris is drawing shaders now, with an MV preset or the player's own pack. */
	public static boolean enabled() {
		return available() && IrisBridge.enabled() && !IrisBridge.currentPack().isEmpty();
	}

	public static void setEnabled(boolean on) {
		if (!available()) return;
		if (on && IrisBridge.currentPack().isEmpty()) return;
		IrisBridge.setEnabled(on);
	}

	public static void choose(Preset p) {
		if (!available() || busy != null) return;
		error = null;
		Config c = Config.get();
		if (p == Preset.OFF) {
			c.shaderPreset = "off";
			Config.save();
			IrisBridge.disable();
			return;
		}
		busy = p;
		progress = 0;
		CompletableFuture.supplyAsync(() -> {
			try { return ensureDownloaded(p); } catch (Exception e) { throw new RuntimeException(e); }
		}).whenComplete((file, err) -> Minecraft.getInstance().execute(() -> {
			busy = null;
			if (err != null) {
				MVClient.LOG.warn("MV Client: shader download failed", err);
				error = T.t("shader.error");
				return;
			}
			try {
				IrisBridge.select(file);
				c.shaderPreset = p.key();
				c.shaderFiles.put(p.key(), file);
				Config.save();
				Notify.show(T.t("shader.applied", T.t("shader." + p.key())));
			} catch (Exception e) {
				MVClient.LOG.warn("MV Client: could not apply shader pack", e);
				error = T.t("shader.error");
			}
		}));
	}

	private static final HttpClient HTTP = HttpClient.newBuilder()
		.connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

	private static String gameVersion() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("minecraft")
			.map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("1.21.11");
	}

	/** Returns the pack's file name inside the shaderpacks folder, downloading it if needed. */
	private static String ensureDownloaded(Preset p) throws Exception {
		Path dir = IrisBridge.dir();
		Files.createDirectories(dir);
		String q = "game_versions=" + URLEncoder.encode("[\"" + gameVersion() + "\"]", StandardCharsets.UTF_8)
			+ "&loaders=" + URLEncoder.encode("[\"iris\"]", StandardCharsets.UTF_8);
		HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.modrinth.com/v2/project/" + p.slug + "/version?" + q))
			.header("User-Agent", MVClient.USER_AGENT).timeout(Duration.ofSeconds(20)).build();
		HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
		if (res.statusCode() != 200) throw new IllegalStateException("Modrinth HTTP " + res.statusCode());
		JsonArray versions = JsonParser.parseString(res.body()).getAsJsonArray();
		if (versions.isEmpty()) throw new IllegalStateException("No version for " + gameVersion());
		JsonArray files = versions.get(0).getAsJsonObject().getAsJsonArray("files");
		JsonObject file = files.get(0).getAsJsonObject();
		for (var f : files) if (f.getAsJsonObject().get("primary").getAsBoolean()) file = f.getAsJsonObject();
		String name = file.get("filename").getAsString();
		if (name.contains("/") || name.contains("\\") || name.startsWith(".")) throw new IllegalStateException("Bad file name");
		String sha1 = file.getAsJsonObject("hashes").get("sha1").getAsString();
		long size = file.get("size").getAsLong();
		Path target = dir.resolve(name);
		if (Files.exists(target) && sha1.equalsIgnoreCase(sha1(target))) return name;

		Path part = dir.resolve(name + ".mvpart");
		HttpRequest dl = HttpRequest.newBuilder(URI.create(file.get("url").getAsString()))
			.header("User-Agent", MVClient.USER_AGENT).timeout(Duration.ofMinutes(5)).build();
		HttpResponse<InputStream> body = HTTP.send(dl, HttpResponse.BodyHandlers.ofInputStream());
		if (body.statusCode() != 200) throw new IllegalStateException("Download HTTP " + body.statusCode());
		try (InputStream in = body.body(); OutputStream out = Files.newOutputStream(part)) {
			byte[] buf = new byte[64 * 1024];
			long done = 0;
			for (int n; (n = in.read(buf)) > 0; ) {
				out.write(buf, 0, n);
				done += n;
				progress = size > 0 ? Math.min(1f, done / (float) size) : 0f;
			}
		}
		if (!sha1.equalsIgnoreCase(sha1(part))) {
			Files.deleteIfExists(part);
			throw new IllegalStateException("Checksum mismatch");
		}
		Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
		return name;
	}

	private static String sha1(Path p) throws Exception {
		MessageDigest md = MessageDigest.getInstance("SHA-1");
		try (InputStream in = Files.newInputStream(p)) {
			byte[] buf = new byte[64 * 1024];
			for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
		}
		return HexFormat.of().formatHex(md.digest());
	}
}
