package io.github.mvclient.feature;

import io.github.mvclient.Config;
import io.github.mvclient.Module;
import io.github.mvclient.T;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Map;

/**
 * Server profiles: a saved set of MV modules (and shaders on/off). A profile linked to a server is
 * applied when you join it, and your normal settings come back when you leave.
 */
public final class Profiles {
	private Profiles() {}
	private static Config.Profile backup;

	public static String server(Minecraft mc) {
		if (mc.isLocalServer()) return null;
		ServerData s = mc.getCurrentServer();
		return s == null ? null : s.ip.toLowerCase();
	}

	public static Config.Profile snapshot() {
		Config.Profile p = new Config.Profile();
		for (Module m : Module.values()) p.enabled.put(m.id, m.on());
		p.shaders = Shaders.enabled();
		return p;
	}

	public static void apply(Config.Profile p) {
		Config c = Config.get();
		for (Map.Entry<String, Boolean> e : p.enabled.entrySet()) c.enabled.put(e.getKey(), e.getValue());
		boolean shadersNow = Shaders.enabled();
		if (p.shaders != shadersNow) Shaders.setEnabled(p.shaders);
		Config.save();
	}

	public static void onJoin(Minecraft mc) {
		String server = server(mc);
		if (server == null) return;
		String name = Config.get().serverProfiles.get(server);
		Config.Profile p = name == null ? null : Config.get().profiles.get(name);
		if (p == null) return;
		if (backup == null) backup = snapshot();
		apply(p);
		Notify.show(T.t("profile.applied", name));
	}

	public static void onLeave() {
		if (backup == null) return;
		apply(backup);
		backup = null;
	}

	/** Saving while a server profile is active must not lose the player's normal settings. */
	public static boolean active() { return backup != null; }
}
