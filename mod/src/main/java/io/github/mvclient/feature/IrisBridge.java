package io.github.mvclient.feature;

import net.fabricmc.loader.api.FabricLoader;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;

import java.nio.file.Path;

/** Talks to Iris. Only touched when Iris is installed, so MV works without it too. */
final class IrisBridge {
	private IrisBridge() {}

	static boolean present() { return FabricLoader.getInstance().isModLoaded("iris"); }

	static boolean enabled() {
		try { return IrisApi.getInstance().getConfig().areShadersEnabled(); } catch (Throwable t) { return false; }
	}

	static Path dir() { return Iris.getShaderpacksDirectory(); }

	static String currentPack() {
		try {
			String name = Iris.getIrisConfig().getShaderPackName().orElse("");
			return name.equals("(off)") || name.equals("(internal)") ? "" : name;
		} catch (Throwable t) { return ""; }
	}

	static void disable() {
		IrisApi.getInstance().getConfig().setShadersEnabledAndApply(false);
	}

	static void select(String packFile) throws Exception {
		var cfg = Iris.getIrisConfig();
		cfg.setShaderPackName(packFile);
		cfg.setShadersEnabled(true);
		cfg.save();
		Iris.reload();
	}

	static void setEnabled(boolean on) {
		IrisApi.getInstance().getConfig().setShadersEnabledAndApply(on);
	}
}
