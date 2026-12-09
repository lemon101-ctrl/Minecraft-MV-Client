package io.github.mvclient.feature;

import io.github.mvclient.Config;
import io.github.mvclient.T;
import io.github.mvclient.ui.MenuScreen;
import io.github.mvclient.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Measures FPS the same way every time: a 3-second countdown, then N seconds of recording while the
 * camera turns a full circle. Gives average FPS, 1% and 0.1% lows (the average of the slowest frames).
 */
public final class Benchmark {
	private Benchmark() {}
	private static final long COUNTDOWN_MS = 3000;
	private static boolean running;
	private static long start;
	private static float startYaw;
	private static final List<Float> frames = new ArrayList<>();

	public static boolean running() { return running; }

	public static void start(Minecraft mc) {
		if (mc.player == null) return;
		mc.setScreen(null);
		running = true;
		start = System.currentTimeMillis();
		startYaw = mc.player.getYRot();
		frames.clear();
	}

	public static void cancel() {
		running = false;
		frames.clear();
	}

	private static boolean recording() {
		return running && System.currentTimeMillis() - start >= COUNTDOWN_MS;
	}

	static void frame(float ms) {
		if (recording()) frames.add(ms);
	}

	public static void renderOverlay(GuiGraphics g, Minecraft mc) {
		if (!running) return;
		if (mc.player == null) { cancel(); return; }
		if (mc.screen != null) { cancel(); Notify.show(T.t("bench.cancelled")); return; }
		Config c = Config.get();
		long t = System.currentTimeMillis() - start;
		long total = c.benchSeconds * 1000L;
		int w = 200, x = (g.guiWidth() - w) / 2, y = g.guiHeight() / 2 + 30;
		Theme.panel(g, x, y, w, 30, 0xD0101522, Theme.accent());
		if (t < COUNTDOWN_MS) {
			String s = T.t("bench.starting", (int) Math.ceil((COUNTDOWN_MS - t) / 1000.0));
			g.drawCenteredString(mc.font, s, x + w / 2, y + 11, 0xFFFFFFFF);
			return;
		}
		float p = Math.min(1f, (t - COUNTDOWN_MS) / (float) total);
		if (c.benchRotate) {
			float yaw = startYaw + 360f * p;
			mc.player.setYRot(yaw);
			mc.player.yRotO = yaw;
			mc.player.setXRot(0);
			mc.player.xRotO = 0;
		}
		String s = T.t("bench.running", (int) Math.ceil((1 - p) * c.benchSeconds), mc.getFps());
		g.drawCenteredString(mc.font, s, x + w / 2, y + 6, 0xFFFFFFFF);
		g.fill(x + 8, y + 19, x + w - 8, y + 23, 0xFF2A3045);
		Theme.hGradient(g, x + 8, y + 19, Math.round((w - 16) * p), 4, Theme.AMETHYST, Theme.EMERALD);
		if (p >= 1f) finish(mc);
	}

	private static void finish(Minecraft mc) {
		running = false;
		if (frames.size() < 10) return;
		float[] ms = new float[frames.size()];
		double sum = 0;
		for (int i = 0; i < ms.length; i++) { ms[i] = frames.get(i); sum += ms[i]; }
		float[] sorted = ms.clone();
		Arrays.sort(sorted);
		Config.BenchResult r = new Config.BenchResult();
		r.time = System.currentTimeMillis();
		r.avg = (float) (ms.length * 1000.0 / sum);
		r.low1 = low(sorted, 0.01f);
		r.low01 = low(sorted, 0.001f);
		r.min = 1000f / sorted[sorted.length - 1];
		r.max = 1000f / Math.max(0.01f, sorted[0]);
		r.label = Shaders.label() + " · " + T.t("bench.chunks", mc.options.renderDistance().get());
		int n = Math.min(300, ms.length);
		r.frameMs = new float[n];
		for (int i = 0; i < n; i++) r.frameMs[i] = ms[(int) ((long) i * ms.length / n)];
		Config c = Config.get();
		c.benchmarks.add(0, r);
		while (c.benchmarks.size() > 10) c.benchmarks.remove(c.benchmarks.size() - 1);
		Config.save();
		frames.clear();
		mc.setScreen(new MenuScreen(MenuScreen.Page.BENCHMARK));
	}

	/** FPS from the average time of the slowest {@code share} of frames. */
	private static float low(float[] sortedMs, float share) {
		int k = Math.max(1, Math.round(sortedMs.length * share));
		double s = 0;
		for (int i = sortedMs.length - k; i < sortedMs.length; i++) s += sortedMs[i];
		return (float) (1000.0 * k / s);
	}
}
