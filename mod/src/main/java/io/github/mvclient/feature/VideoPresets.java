package io.github.mvclient.feature;

import io.github.mvclient.Config;
import io.github.mvclient.MVClient;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.server.level.ParticleStatus;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Video settings MV chooses for the player.
 * - {@link #tuneOnce}: on the first start of an MV game folder, settings that cost a lot of FPS for
 *   little visible difference are lowered once. The player can change them afterwards as usual.
 * - Weak PC mode: everything at its lightest. The values it replaces are saved and put back when it is switched off.
 */
public final class VideoPresets {
	private VideoPresets() {}

	/** One video option, read and written as the text options.txt uses, so it can be saved in our config. */
	private record Opt<T>(String key, Function<Options, OptionInstance<T>> get, T tuned, T light) {
		String read(Options o) { return text(get.apply(o).get()); }
		@SuppressWarnings({"unchecked", "rawtypes"})
		void write(Options o, String value) {
			OptionInstance<T> inst = get.apply(o);
			T cur = inst.get();
			Object v;
			if (cur instanceof Integer) v = Integer.parseInt(value);
			else if (cur instanceof Double) v = Double.parseDouble(value);
			else if (cur instanceof Boolean) v = Boolean.parseBoolean(value);
			else v = Enum.valueOf((Class) ((Enum<?>) cur).getDeclaringClass(), value);
			inst.set((T) v);
		}
	}

	// tuned: balanced (looks the same, costs less). light: weak PC mode.
	private static final Opt<?>[] OPTS = {
		new Opt<>("renderDistance", Options::renderDistance, null, 6),
		new Opt<>("simulationDistance", Options::simulationDistance, 8, 5),
		new Opt<>("biomeBlendRadius", Options::biomeBlendRadius, 1, 0),
		new Opt<>("ambientOcclusion", Options::ambientOcclusion, null, false),
		new Opt<>("cloudStatus", Options::cloudStatus, CloudStatus.FAST, CloudStatus.OFF),
		new Opt<>("particles", Options::particles, ParticleStatus.DECREASED, ParticleStatus.MINIMAL),
		new Opt<>("mipmapLevels", Options::mipmapLevels, null, 0),
		new Opt<>("entityShadows", Options::entityShadows, false, false),
		new Opt<>("entityDistanceScaling", Options::entityDistanceScaling, 0.75, 0.5),
		new Opt<>("prioritizeChunkUpdates", Options::prioritizeChunkUpdates, PrioritizeChunkUpdates.NONE, PrioritizeChunkUpdates.NONE),
		new Opt<>("cutoutLeaves", Options::cutoutLeaves, null, false),
		new Opt<>("improvedTransparency", Options::improvedTransparency, false, false),
		new Opt<>("weatherRadius", Options::weatherRadius, 5, 3),
		new Opt<>("cloudRange", Options::cloudRange, null, 32),
		new Opt<>("menuBackgroundBlurriness", Options::menuBackgroundBlurriness, 2, 0),
		new Opt<>("textureFiltering", Options::textureFiltering, null, TextureFilteringMethod.NONE),
		new Opt<>("enableVsync", Options::enableVsync, false, false),
	};

	/** First start in this game folder: lower the settings that cost the most for the least. */
	public static void tuneOnce(Minecraft mc) {
		Config c = Config.get();
		if (c.videoTuned) return;
		Options o = mc.options;
		for (Opt<?> opt : OPTS) setIf(o, opt, opt.tuned());
		if (o.renderDistance().get() > 12) o.renderDistance().set(12);
		if (o.framerateLimit().get() < 260) o.framerateLimit().set(260); // 260 = unlimited
		o.graphicsPreset().set(GraphicsPreset.CUSTOM);
		o.save();
		c.videoTuned = true;
		Config.save();
		MVClient.LOG.info("MV video settings applied");
	}

	public static boolean weakPc() { return Config.get().weakPcSaved != null; }

	public static void setWeakPc(Minecraft mc, boolean on) {
		Config c = Config.get();
		Options o = mc.options;
		if (on && c.weakPcSaved == null) {
			Map<String, String> saved = new LinkedHashMap<>();
			for (Opt<?> opt : OPTS) saved.put(opt.key(), opt.read(o));
			saved.put("graphicsPreset", text(o.graphicsPreset().get()));
			saved.put("shaders", String.valueOf(Shaders.enabled()));
			c.weakPcSaved = saved;
			for (Opt<?> opt : OPTS) setIf(o, opt, opt.light());
			o.graphicsPreset().set(GraphicsPreset.CUSTOM);
			Shaders.setEnabled(false);
		} else if (!on && c.weakPcSaved != null) {
			Map<String, String> saved = c.weakPcSaved;
			for (Opt<?> opt : OPTS) {
				String v = saved.get(opt.key());
				if (v == null) continue;
				try { opt.write(o, v); } catch (RuntimeException e) { MVClient.LOG.warn("Could not restore {}", opt.key()); }
			}
			try { o.graphicsPreset().set(GraphicsPreset.valueOf(saved.getOrDefault("graphicsPreset", "CUSTOM"))); }
			catch (IllegalArgumentException ignored) {}
			if (Boolean.parseBoolean(saved.get("shaders"))) Shaders.setEnabled(true);
			c.weakPcSaved = null;
		} else {
			return;
		}
		o.save();
		Config.save();
	}

	private static String text(Object v) { return v instanceof Enum<?> e ? e.name() : String.valueOf(v); }

	@SuppressWarnings("unchecked")
	private static <T> void setIf(Options o, Opt<T> opt, Object value) {
		if (value != null) opt.get().apply(o).set((T) value);
	}
}
