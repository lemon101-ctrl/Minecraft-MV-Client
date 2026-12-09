package io.github.mvclient.hud;

import io.github.mvclient.Config;
import io.github.mvclient.feature.Benchmark;
import io.github.mvclient.feature.Notify;
import io.github.mvclient.ui.HudEditorScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

/** All HUD elements, drawn once per frame through Fabric's HUD layer (under the chat). */
public final class Hud {
	private Hud() {}

	public static final Minimap MINIMAP = new Minimap();
	public static final List<HudElement> ELEMENTS = List.of(
		new Elements.Fps(), new Elements.CpsEl(), new Elements.Ping(), new Elements.Coords(),
		new Elements.Armor(), new Elements.Potions(), new Elements.Keystrokes(), new Elements.Clock(),
		new Elements.Memory(), new Elements.Server(), new Elements.FpsGraph(), new Compass(), MINIMAP
	);

	public static void render(GuiGraphics g, DeltaTracker dt) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) return;
		if (!(mc.screen instanceof HudEditorScreen)) {
			for (HudElement e : ELEMENTS) {
				if (e.module.on() && e.hasContent(mc)) draw(g, e, false);
			}
		}
		Benchmark.renderOverlay(g, mc);
		Notify.render(g, mc);
	}

	/** Screen rectangle of an element: {x, y, w, h} after scaling. */
	public static int[] rect(HudElement e, int sw, int sh) {
		Config.HudPos p = e.pos();
		int ew = Math.round(e.w * p.scale), eh = Math.round(e.h * p.scale);
		int x = Math.round(p.x * Math.max(0, sw - ew));
		int y = Math.round(p.y * Math.max(0, sh - eh));
		return new int[]{x, y, ew, eh};
	}

	public static void draw(GuiGraphics g, HudElement e, boolean preview) {
		int[] r = rect(e, g.guiWidth(), g.guiHeight());
		float s = e.pos().scale;
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(r[0], r[1]);
		pose.scale(s, s);
		e.render(g, Minecraft.getInstance(), preview);
		pose.popMatrix();
	}
}
