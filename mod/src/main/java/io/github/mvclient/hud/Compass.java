package io.github.mvclient.hud;

import io.github.mvclient.Config;
import io.github.mvclient.Module;
import io.github.mvclient.T;
import io.github.mvclient.feature.Waypoints;
import io.github.mvclient.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** A compass bar with the cardinal points and your waypoints, with their distance. */
final class Compass extends HudElement {
	private static final int SPAN = 180; // degrees visible

	Compass() { super(Module.COMPASS, 0.5f, 0.0f); }

	@Override public void render(GuiGraphics g, Minecraft mc, boolean preview) {
		Font f = mc.font;
		w = 182; h = 24;
		bg(g, w, 12);
		float heading = mc.player == null ? 0 : Mth.wrapDegrees(mc.player.getYRot() + 180f); // 0 = north
		String[] names = {T.t("dir.n"), "NE", T.t("dir.e"), "SE", T.t("dir.s"), "SW", T.t("dir.w"), "NW"};
		for (int deg = 0; deg < 360; deg += 15) {
			float rel = Mth.wrapDegrees(deg - heading);
			if (Math.abs(rel) > SPAN / 2f - 3) continue;
			int x = Math.round(w / 2f + rel / SPAN * w);
			if (deg % 45 == 0) {
				String s = names[deg / 45];
				int col = deg == 0 ? 0xFFFF6B6B : deg % 90 == 0 ? 0xFFFFFFFF : 0xFFB8BED0;
				str(g, f, s, x - f.width(s) / 2 + 1, 2, col);
			} else {
				g.fill(x, 4, x + 1, 8, 0x80FFFFFF);
			}
		}
		g.fill(w / 2, 0, w / 2 + 1, 2, Theme.accent());
		if (mc.player == null) return;
		for (Config.Waypoint wp : Waypoints.list(mc)) {
			if (!wp.visible) continue;
			double dx = wp.x + 0.5 - mc.player.getX(), dz = wp.z + 0.5 - mc.player.getZ();
			float bearing = (float) Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north
			float rel = Mth.wrapDegrees(bearing - heading);
			rel = Mth.clamp(rel, -SPAN / 2f + 4, SPAN / 2f - 4);
			int x = Math.round(w / 2f + rel / SPAN * w);
			g.fill(x - 2, 9, x + 3, 12, 0xFF000000);
			g.fill(x - 1, 10, x + 2, 11, wp.color);
			if (Math.abs(rel) < 12) {
				String dist = (int) Math.sqrt(dx * dx + dz * dz) + "m";
				String label = Theme.fit(f, wp.name, 80) + " · " + dist;
				int lw = f.width(label);
				Theme.panel(g, x - lw / 2 - 3, 13, lw + 6, 11, 0x8C000000, 0);
				str(g, f, label, x - lw / 2, 15, wp.color);
			}
		}
	}
}
