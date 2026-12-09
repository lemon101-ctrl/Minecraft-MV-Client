package io.github.mvclient.feature;

import io.github.mvclient.Config;
import io.github.mvclient.Module;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Hold the zoom key to zoom in; scroll while zooming to change how far. */
public final class Zoom {
	private Zoom() {}
	public static KeyMapping key;
	private static boolean active, smoothBefore;
	private static float current = 1f;
	private static long lastNs;

	public static boolean active() { return active; }

	public static void tick(Minecraft mc) {
		boolean want = Module.ZOOM.on() && key != null && key.isDown() && mc.screen == null && mc.player != null;
		if (want && !active) {
			smoothBefore = mc.options.smoothCamera;
			if (Config.get().zoomSmooth) mc.options.smoothCamera = true;
		} else if (!want && active) {
			mc.options.smoothCamera = smoothBefore;
		}
		active = want;
	}

	/** Called with the vanilla field of view, returns the zoomed one. Animated per frame. */
	public static float apply(float fov) {
		long now = System.nanoTime();
		float dt = lastNs == 0 ? 0.016f : Math.min(0.1f, (now - lastNs) / 1e9f);
		lastNs = now;
		float target = active ? Config.get().zoomLevel : 1f;
		current += (target - current) * Math.min(1f, dt * 14f);
		if (Math.abs(current - target) < 0.01f) current = target;
		return current <= 1.001f ? fov : fov / current;
	}

	/** Returns true when the scroll was used for zoom (the hotbar must not move). */
	public static boolean scroll(double amount) {
		if (!active || amount == 0) return false;
		Config c = Config.get();
		c.zoomLevel = Math.max(1.5f, Math.min(50f, c.zoomLevel * (amount > 0 ? 1.25f : 0.8f)));
		return true;
	}
}
