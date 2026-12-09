package io.github.mvclient.feature;

import io.github.mvclient.Config;
import io.github.mvclient.T;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/** Waypoints are saved per world (or server) and per dimension, on this PC only. */
public final class Waypoints {
	private Waypoints() {}

	public static final int[] COLORS = {0xFFA98BFF, 0xFF3EE6A0, 0xFFFFCF5A, 0xFF6EC1FF, 0xFFFF9BD2, 0xFFFF6B6B, 0xFFF2F4FA};
	private static boolean wasDead;

	public static String key(Minecraft mc) {
		if (mc.level == null) return null;
		String world;
		if (mc.getSingleplayerServer() != null) world = "sp:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		else {
			ServerData s = mc.getCurrentServer();
			world = "mp:" + (s == null ? "unknown" : s.ip.toLowerCase());
		}
		return world + "|" + mc.level.dimension().identifier();
	}

	public static List<Config.Waypoint> list(Minecraft mc) {
		String k = key(mc);
		if (k == null) return List.of();
		return Config.get().waypoints.computeIfAbsent(k, x -> new ArrayList<>());
	}

	public static Config.Waypoint addHere(Minecraft mc) {
		if (mc.player == null) return null;
		List<Config.Waypoint> l = list(mc);
		BlockPos p = mc.player.blockPosition();
		int n = 1;
		for (Config.Waypoint w : l) if (!w.death) n++;
		Config.Waypoint w = new Config.Waypoint(T.t("waypoint.default", n), p.getX(), p.getY(), p.getZ(), COLORS[(n - 1) % COLORS.length]);
		l.add(w);
		Config.save();
		return w;
	}

	/** Called every client tick: drops a waypoint where the player died. */
	public static void tick(Minecraft mc) {
		if (mc.player == null) { wasDead = false; return; }
		boolean dead = mc.player.isDeadOrDying();
		if (dead && !wasDead && Config.get().deathWaypoints) {
			List<Config.Waypoint> l = list(mc);
			l.removeIf(w -> w.death);
			BlockPos p = mc.player.blockPosition();
			Config.Waypoint w = new Config.Waypoint(T.t("waypoint.death"), p.getX(), p.getY(), p.getZ(), 0xFFFF6B6B);
			w.death = true;
			l.add(w);
			Config.save();
		}
		wasDead = dead;
	}
}
